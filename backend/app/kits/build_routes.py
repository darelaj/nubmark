from datetime import UTC, datetime
from hashlib import sha256
from json import dumps

from flask import Blueprint, Response, abort, request
from sqlalchemy import select, update
from sqlalchemy.dialects.postgresql import insert
from sqlalchemy.exc import OperationalError, ProgrammingError

from app.auth.routes import database_unavailable, disable_cache
from app.kits.routes import (
    _existing,
    _expected_revision,
    _json_object,
    _page,
    _response,
    check_revision,
    require_account,
)
from app.kits.validation import MAX_REVISION, canonical_id, timestamp_text, valid_text
from app.models import CloudBuildRecord, CloudKit, CloudKitPhoto, db

build_records = Blueprint("build_records", __name__)
build_records.before_request(require_account)
build_records.after_request(disable_cache)
build_records.register_error_handler(OperationalError, database_unavailable)
build_records.register_error_handler(ProgrammingError, database_unavailable)

REQUIRED = {
    "stage": {"template", "position", "state"},
    "journal": {"loggedAt", "body"},
    "session": {"startedAt", "endedAt", "durationMs"},
}
OPTIONAL = {
    "stage": {"name", "completedAt"},
    "journal": {"title"},
    "session": {"note"},
}
TEXT_LIMITS = {"body": 16000, "name": 80, "title": 256, "note": 16000}
CHOICES = {
    "template": {
        "UNBOXING",
        "FRAME",
        "ARMOR",
        "WEAPONS",
        "DETAILING",
        "FINISH",
        "FINAL_PHOTOS",
    },
    "state": {"TODO", "DONE", "SKIPPED"},
}


def _checked_fields(kind: str, fields: dict) -> dict:
    required = REQUIRED[kind]
    if required - fields.keys() or fields.keys() - required - OPTIONAL[kind]:
        abort(422)
    checked = {}
    for key, value in fields.items():
        if value is None and key in OPTIONAL[kind]:
            checked[key] = None
        elif key in TEXT_LIMITS:
            checked[key] = valid_text(value, TEXT_LIMITS[key], nonblank=key == "body")
        elif key in CHOICES:
            if not isinstance(value, str) or value not in CHOICES[key]:
                abort(422)
            checked[key] = value
        elif key in {"position", "durationMs"}:
            limit = (1 << 31) - 1 if key == "position" else MAX_REVISION
            if type(value) is not int or not 0 <= value <= limit:
                abort(422)
            checked[key] = value
        else:
            checked[key] = timestamp_text(value)
    if kind == "session" and datetime.fromisoformat(
        checked["endedAt"]
    ) < datetime.fromisoformat(checked["startedAt"]):
        abort(422)
    return checked


def _scope(kit: CloudKit, kind: str):
    return select(CloudBuildRecord).where(
        CloudBuildRecord.user_id == kit.user_id,
        CloudBuildRecord.kit_id == kit.id,
        CloudBuildRecord.kind == kind,
        CloudBuildRecord.deleted_at.is_(None),
    )


def _child(
    kit_id: str, kind: str, record_id: str, *, lock: bool = False
) -> CloudBuildRecord:
    kit = _existing(kit_id, lock=lock)
    query = _scope(kit, kind).where(CloudBuildRecord.id == canonical_id(record_id, 404))
    record = db.session.scalar(query)
    if record is None:
        abort(404)
    return record


@build_records.get("/<kit_id>/<any(stage, journal, session):kind>")
def list_records(kit_id: str, kind: str) -> Response:
    return _page(_scope(_existing(kit_id), kind), CloudBuildRecord.id)


def create_build_record(
    kit: CloudKit, kind: str, body: dict
) -> tuple[CloudBuildRecord, int]:
    record_id = canonical_id(body.pop("id", None))
    fields = _checked_fields(kind, body)
    digest = sha256(dumps(fields, sort_keys=True).encode("utf-8")).digest()
    inserted = db.session.scalar(
        insert(CloudBuildRecord)
        .values(
            user_id=kit.user_id,
            kind=kind,
            id=record_id,
            kit_id=kit.id,
            fields=fields,
            create_digest=digest,
        )
        .on_conflict_do_nothing(
            index_elements=[
                CloudBuildRecord.user_id,
                CloudBuildRecord.kind,
                CloudBuildRecord.id,
            ]
        )
        .returning(CloudBuildRecord)
    )
    if inserted is None:
        existing = db.session.scalar(
            _scope(kit, kind).where(CloudBuildRecord.id == record_id)
        )
        if existing is None or existing.create_digest != digest:
            abort(409)
        return existing, 200
    return inserted, 201


@build_records.post("/<kit_id>/<any(stage, journal, session):kind>")
def create_record(kit_id: str, kind: str) -> Response:
    kit = _existing(kit_id, lock=True)
    record, status = create_build_record(kit, kind, _json_object())
    response = _response(record, status)
    db.session.commit()
    return response


@build_records.get("/<kit_id>/<any(stage, journal, session):kind>/<record_id>")
def get_record(kit_id: str, kind: str, record_id: str) -> Response:
    return _response(_child(kit_id, kind, record_id))


def write_build_record(record: CloudBuildRecord, patch: dict | None) -> None:
    kind = record.kind
    now = datetime.now(UTC)
    if patch is None:
        if kind == "journal":
            linked = (
                CloudKitPhoto.user_id == record.user_id,
                CloudKitPhoto.kit_id == record.kit_id,
                CloudKitPhoto.entry_id == record.id,
                CloudKitPhoto.deleted_at.is_(None),
            )
            if (
                db.session.scalar(
                    select(CloudKitPhoto.id)
                    .where(*linked, CloudKitPhoto.revision == MAX_REVISION)
                    .limit(1)
                )
                is not None
            ):
                abort(409)
            db.session.execute(
                update(CloudKitPhoto)
                .where(*linked)
                .values(
                    entry_id=None,
                    updated_at=now,
                    revision=CloudKitPhoto.revision + 1,
                )
            )
        record.deleted_at = now
        record.fields = {}
    else:
        if not patch:
            abort(422)
        record.fields = _checked_fields(kind, {**record.fields, **patch})
    record.updated_at = now
    record.revision += 1


@build_records.patch("/<kit_id>/<any(stage, journal, session):kind>/<record_id>")
@build_records.delete("/<kit_id>/<any(stage, journal, session):kind>/<record_id>")
def mutate_record(kit_id: str, kind: str, record_id: str) -> Response:
    record = _child(kit_id, kind, record_id, lock=True)
    check_revision(record.revision, _expected_revision())
    deleting = request.method == "DELETE"
    write_build_record(record, None if deleting else _json_object())
    response = Response(status=204) if request.method == "DELETE" else _response(record)
    db.session.commit()
    return response
