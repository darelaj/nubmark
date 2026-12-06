from base64 import b64encode
from datetime import UTC, datetime
from hashlib import file_digest, sha256

from flask import Blueprint, Response, abort, current_app, request, send_file
from sqlalchemy import select
from sqlalchemy.dialects.postgresql import insert
from sqlalchemy.exc import OperationalError, ProgrammingError

from app.auth.routes import database_unavailable, disable_cache
from app.kits.routes import (
    _existing,
    _expected_revision,
    _page,
    _response,
    require_account,
)
from app.kits.validation import MAX_REVISION, canonical_id
from app.models import CloudBuildRecord, CloudKit, CloudKitPhoto, db
from app.storage.photos import (
    MAX_UPLOAD_BYTES,
    InvalidPhoto,
    PhotoTooLarge,
    normalize_photo,
)
from app.storage.reconcile import lock_photo_upload

kit_photos = Blueprint("kit_photos", __name__)
kit_photos.before_request(require_account)
kit_photos.after_request(disable_cache)
kit_photos.register_error_handler(OperationalError, database_unavailable)
kit_photos.register_error_handler(ProgrammingError, database_unavailable)


def _store():
    store = current_app.extensions.get("local_photo_store")
    if store is None:
        abort(503)
    return store


def _scope(kit: CloudKit):
    return select(CloudKitPhoto).where(
        CloudKitPhoto.user_id == kit.user_id,
        CloudKitPhoto.kit_id == kit.id,
        CloudKitPhoto.deleted_at.is_(None),
    )


def _photo(kit_id: str, photo_id: str, *, lock: bool = False) -> CloudKitPhoto:
    kit = _existing(kit_id, lock=lock)
    photo = db.session.scalar(
        _scope(kit).where(CloudKitPhoto.id == canonical_id(photo_id, 404))
    )
    if photo is None:
        abort(404)
    return photo


@kit_photos.get("/<kit_id>/photos")
def list_photos(kit_id: str) -> Response:
    return _page(_scope(_existing(kit_id)), CloudKitPhoto.id)


@kit_photos.post("/<kit_id>/photos")
def upload_photo(kit_id: str) -> Response:
    kit = _existing(kit_id, lock=True)
    store = _store()
    request.max_content_length = MAX_UPLOAD_BYTES + 16 * 1024
    request.max_form_memory_size = 128 * 1024
    request.max_form_parts = 4
    if request.mimetype != "multipart/form-data":
        abort(415)
    if (
        request.form.keys() - {"id", "type", "entryId"}
        or any(len(request.form.getlist(key)) != 1 for key in request.form)
        or request.files.keys() != {"image"}
        or len(request.files.getlist("image")) != 1
    ):
        abort(422)
    photo_id = canonical_id(request.form.get("id"))
    photo_type = request.form.get("type")
    if photo_type not in {"BOX", "WIP", "FINAL"}:
        abort(422)
    entry_id = (
        canonical_id(entry)
        if (entry := request.form.get("entryId")) is not None
        else None
    )
    upload = request.files["image"]
    try:
        normalized = normalize_photo(upload.stream, upload.mimetype)
    except PhotoTooLarge:
        abort(413)
    except InvalidPhoto:
        abort(422)

    digest = sha256()
    digest.update(photo_type.encode("ascii"))
    digest.update(entry_id.bytes if entry_id else bytes(16))
    digest.update(normalized.image)
    existing = db.session.get(CloudKitPhoto, (kit.user_id, photo_id))
    if existing is not None:
        if (
            existing.kit_id != kit.id
            or existing.deleted_at is not None
            or existing.create_digest != digest.digest()
        ):
            abort(409)
        return _response(existing)

    if (
        entry_id is not None
        and db.session.scalar(
            select(CloudBuildRecord.id).where(
                CloudBuildRecord.user_id == kit.user_id,
                CloudBuildRecord.kit_id == kit.id,
                CloudBuildRecord.kind == "journal",
                CloudBuildRecord.id == entry_id,
                CloudBuildRecord.deleted_at.is_(None),
            )
        )
        is None
    ):
        abort(404)

    lock_photo_upload()
    try:
        key = store.write(normalized)
    except OSError:
        abort(503)
    photo = db.session.scalar(
        insert(CloudKitPhoto)
        .values(
            user_id=kit.user_id,
            id=photo_id,
            kit_id=kit.id,
            entry_id=entry_id,
            photo_type=photo_type,
            object_key=key,
            create_digest=digest.digest(),
        )
        .on_conflict_do_nothing(
            index_elements=[CloudKitPhoto.user_id, CloudKitPhoto.id]
        )
        .returning(CloudKitPhoto)
    )
    if photo is None:
        try:
            store.delete(key)
        except OSError:
            current_app.logger.warning("Private photo cleanup deferred.")
        abort(409)
    # A failed or uncertain commit can leave an unreferenced object. Keep the file
    # until reconciliation can prove it has no owner instead of losing a live image.
    db.session.commit()
    return _response(photo, 201)


@kit_photos.get("/<kit_id>/photos/<photo_id>")
def get_photo(kit_id: str, photo_id: str) -> Response:
    photo = _photo(kit_id, photo_id)
    variant = request.args.get("variant", "full")
    if (
        variant not in {"full", "thumbnail"}
        or request.args.keys() - {"variant"}
        or len(request.args.getlist("variant")) > 1
    ):
        abort(422)
    try:
        image = _store().open(photo.object_key, thumbnail=variant == "thumbnail")
        try:
            digest = b64encode(file_digest(image, "sha256").digest()).decode("ascii")
            image.seek(0)
        except OSError:
            image.close()
            raise
    except OSError:
        abort(503)
    reply = send_file(image, mimetype="image/jpeg", download_name="kit-photo.jpg")
    reply.headers["Content-Digest"] = f"sha-256=:{digest}:"
    reply.headers["X-Content-Type-Options"] = "nosniff"
    return reply


@kit_photos.delete("/<kit_id>/photos/<photo_id>")
def delete_photo(kit_id: str, photo_id: str) -> Response:
    photo = _photo(kit_id, photo_id, lock=True)
    if photo.revision != _expected_revision() or photo.revision == MAX_REVISION:
        abort(409)
    key = photo.object_key
    kit = db.session.get(CloudKit, (photo.user_id, photo.kit_id))
    if kit.cover_photo_id == photo.id:
        if kit.revision == MAX_REVISION:
            abort(409)
        kit.cover_photo_id = None
        kit.revision += 1
        kit.updated_at = datetime.now(UTC)
    photo.deleted_at = photo.updated_at = datetime.now(UTC)
    photo.revision += 1
    photo.entry_id = None
    db.session.commit()
    if (store := current_app.extensions.get("local_photo_store")) is not None:
        try:
            store.delete(key)
        except OSError:
            # The tombstone retains the key for later cleanup.
            current_app.logger.warning("Private photo cleanup deferred.")
    return Response(status=204)
