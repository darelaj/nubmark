from datetime import UTC, datetime
from hashlib import sha256
from json import dumps
from re import fullmatch

from flask import Blueprint, Response, abort, current_app, g, jsonify, request
from sqlalchemy import select, update
from sqlalchemy.dialects.postgresql import insert
from sqlalchemy.exc import OperationalError, ProgrammingError

from app.auth.routes import bearer_user_id, database_unavailable, disable_cache
from app.kits.validation import MAX_REVISION, canonical_id, kit_fields, utc_text
from app.models import CloudBuildRecord, CloudExpense, CloudKit, CloudKitPhoto, User, db

kits = Blueprint("kits", __name__)
kits.after_request(disable_cache)
kits.register_error_handler(OperationalError, database_unavailable)
kits.register_error_handler(ProgrammingError, database_unavailable)


@kits.before_request
def require_account() -> None:
    if "sqlalchemy" not in current_app.extensions:
        abort(503)
    g.kit_owner = bearer_user_id()
    if request.method not in {"GET", "HEAD", "OPTIONS"}:
        # Acquire the owner lock before touching records or advancing the change stream.
        owner = db.session.scalar(
            select(User.id).where(User.id == g.kit_owner).with_for_update()
        )
        if owner is None:
            abort(401)


def _lookup(query):
    return query.where(CloudKit.user_id == g.kit_owner, CloudKit.deleted_at.is_(None))


def _record(kit: CloudKit | CloudBuildRecord | CloudExpense | CloudKitPhoto) -> dict:
    record = {
        **kit.fields,
        "id": str(kit.id),
        "createdAt": utc_text(kit.created_at),
        "updatedAt": utc_text(kit.updated_at),
        "revision": kit.revision,
    }
    if isinstance(kit, CloudBuildRecord | CloudExpense | CloudKitPhoto):
        record["kitId"] = str(kit.kit_id) if kit.kit_id is not None else None
    if isinstance(kit, CloudKit):
        record["coverPhotoId"] = str(kit.cover_photo_id) if kit.cover_photo_id else None
    return record


def _response(
    kit: CloudKit | CloudBuildRecord | CloudExpense | CloudKitPhoto, status: int = 200
) -> Response:
    response = jsonify(_record(kit))
    response.status_code = status
    response.set_etag(str(kit.revision))
    return response


def _json_object() -> dict:
    body = request.get_json()
    if not isinstance(body, dict):
        abort(422)
    return body


def _existing(kit_id: str, *, lock: bool = False) -> CloudKit:
    query = _lookup(select(CloudKit)).where(CloudKit.id == canonical_id(kit_id, 404))
    kit = db.session.scalar(query.with_for_update() if lock else query)
    if kit is None:
        abort(404)
    return kit


def _expected_revision() -> int:
    header = request.headers.get("If-Match")
    if header is None:
        abort(428)
    match = fullmatch(r'"([1-9][0-9]{0,18})"', header)
    if match is None or int(match[1]) > MAX_REVISION:
        abort(422)
    return int(match[1])


def _page(query, id_column) -> Response:
    limit = request.args.get("limit", "50")
    if (
        request.args.keys() - {"limit", "after"}
        or any(len(request.args.getlist(key)) != 1 for key in request.args)
        or not fullmatch(r"[1-9][0-9]{0,2}", limit)
        or int(limit) > 100
    ):
        abort(422)
    count = int(limit)
    query = query.order_by(id_column).limit(count + 1)
    if (after := request.args.get("after")) is not None:
        query = query.where(id_column > canonical_id(after))
    records = db.session.scalars(query).all()
    next_after = str(records[count - 1].id) if len(records) > count else None
    return jsonify(
        items=[_record(kit) for kit in records[:count]], nextAfter=next_after
    )


@kits.get("")
def list_kits() -> Response:
    return _page(_lookup(select(CloudKit)), CloudKit.id)


def create_kit_record(body: dict) -> tuple[CloudKit, int]:
    kit_id = canonical_id(body.pop("id", None))
    fields = kit_fields(body, create=True)
    digest = sha256(dumps(fields, sort_keys=True).encode("utf-8")).digest()
    inserted = db.session.scalar(
        insert(CloudKit)
        .values(user_id=g.kit_owner, id=kit_id, fields=fields, create_digest=digest)
        .on_conflict_do_nothing(index_elements=[CloudKit.user_id, CloudKit.id])
        .returning(CloudKit)
    )
    if inserted is None:
        existing = db.session.get(CloudKit, (g.kit_owner, kit_id), with_for_update=True)
        if (
            existing is None
            or existing.deleted_at is not None
            or existing.create_digest != digest
        ):
            abort(409)
        return existing, 200
    return inserted, 201


@kits.post("")
def create_kit() -> Response:
    kit, status = create_kit_record(_json_object())
    response = _response(kit, status)
    db.session.commit()
    return response


@kits.get("/<kit_id>")
def get_kit(kit_id: str) -> Response:
    return _response(_existing(kit_id))


def check_revision(current: int, expected: int) -> None:
    if current != expected or current == MAX_REVISION:
        abort(409)


def write_kit_record(kit: CloudKit, patch: dict | None) -> None:
    deleting = patch is None
    now = datetime.now(UTC)
    if deleting:
        active_children = (
            CloudBuildRecord.user_id == kit.user_id,
            CloudBuildRecord.kit_id == kit.id,
            CloudBuildRecord.deleted_at.is_(None),
        )
        if (
            db.session.scalar(
                select(CloudBuildRecord.id)
                .where(*active_children, CloudBuildRecord.revision == MAX_REVISION)
                .limit(1)
            )
            is not None
        ):
            abort(409)
        db.session.execute(
            update(CloudBuildRecord)
            .where(*active_children)
            .values(
                deleted_at=now,
                updated_at=now,
                fields={},
                revision=CloudBuildRecord.revision + 1,
            )
        )
        linked_expenses = (
            CloudExpense.user_id == kit.user_id,
            CloudExpense.kit_id == kit.id,
            CloudExpense.deleted_at.is_(None),
        )
        if (
            db.session.scalar(
                select(CloudExpense.id)
                .where(*linked_expenses, CloudExpense.revision == MAX_REVISION)
                .limit(1)
            )
            is not None
        ):
            abort(409)
        db.session.execute(
            update(CloudExpense)
            .where(*linked_expenses)
            .values(
                kit_id=None,
                updated_at=now,
                revision=CloudExpense.revision + 1,
            )
        )
        active_photos = (
            CloudKitPhoto.user_id == kit.user_id,
            CloudKitPhoto.kit_id == kit.id,
            CloudKitPhoto.deleted_at.is_(None),
        )
        if (
            db.session.scalar(
                select(CloudKitPhoto.id)
                .where(*active_photos, CloudKitPhoto.revision == MAX_REVISION)
                .limit(1)
            )
            is not None
        ):
            abort(409)
        db.session.execute(
            update(CloudKitPhoto)
            .where(*active_photos)
            .values(
                entry_id=None,
                deleted_at=now,
                updated_at=now,
                revision=CloudKitPhoto.revision + 1,
            )
        )
        kit.cover_photo_id = None
        kit.deleted_at = now
        kit.fields = {}
    else:
        if not patch:
            abort(422)
        if "coverPhotoId" in patch:
            candidate = patch.pop("coverPhotoId")
            cover = canonical_id(candidate) if candidate is not None else None
            if (
                cover is not None
                and db.session.scalar(
                    select(CloudKitPhoto.id).where(
                        CloudKitPhoto.user_id == kit.user_id,
                        CloudKitPhoto.kit_id == kit.id,
                        CloudKitPhoto.id == cover,
                        CloudKitPhoto.deleted_at.is_(None),
                    )
                )
                is None
            ):
                abort(404)
            kit.cover_photo_id = cover
        if patch:
            kit.fields = {**kit.fields, **kit_fields(patch, create=False)}
    kit.updated_at = now
    kit.revision += 1


def _mutate(kit_id: str, *, deleting: bool) -> Response:
    kit = _existing(kit_id, lock=True)
    check_revision(kit.revision, _expected_revision())
    write_kit_record(kit, None if deleting else _json_object())
    response = Response(status=204) if deleting else _response(kit)
    db.session.commit()
    return response


@kits.patch("/<kit_id>")
def edit_kit(kit_id: str) -> Response:
    return _mutate(kit_id, deleting=False)


@kits.delete("/<kit_id>")
def delete_kit(kit_id: str) -> Response:
    return _mutate(kit_id, deleting=True)
