"""Apply a bounded outbox batch in the transaction holding the account write lock."""

from hashlib import sha256
from json import dumps

from flask import abort, g

from app.expenses.routes import _existing as lookup_expense
from app.expenses.routes import create_expense_record, write_expense_record
from app.kits.build_routes import _child as lookup_build_record
from app.kits.build_routes import create_build_record, write_build_record
from app.kits.routes import _existing as lookup_kit
from app.kits.routes import check_revision, create_kit_record, write_kit_record
from app.kits.validation import MAX_REVISION, canonical_id
from app.models import ProcessedSyncOperation, db

BUILD_KINDS = {
    "buildStage": "stage",
    "buildLogEntry": "journal",
    "buildSession": "session",
}


def _envelope(operation: dict) -> None:
    core_keys = {"operationId", "entity", "recordId", "action"}
    if not isinstance(operation, dict) or core_keys - operation.keys():
        abort(422)
    canonical_id(operation["recordId"])
    entity, action = operation["entity"], operation["action"]
    if not isinstance(entity, str) or entity not in {"kit", "expense", *BUILD_KINDS}:
        abort(422)
    if not isinstance(action, str) or action not in {"create", "update", "delete"}:
        abort(422)
    if entity in BUILD_KINDS:
        core_keys.add("parentKitId")
        canonical_id(operation.get("parentKitId"))
    if action != "create":
        core_keys.add("expectedRevision")
        expected = operation.get("expectedRevision")
        if type(expected) is not int or not 0 < expected <= MAX_REVISION:
            abort(422)
    if action != "delete":
        core_keys.add("values")
        values = operation.get("values")
        if not isinstance(values, dict) or not values or "id" in values:
            abort(422)
    if operation.keys() != core_keys:
        abort(422)


def _apply(operation: dict) -> int:
    record_id, entity, action = (
        operation[key] for key in ("recordId", "entity", "action")
    )
    if action == "create":
        values = {**operation["values"], "id": record_id}
        if entity == "kit":
            record, _ = create_kit_record(values)
        elif entity == "expense":
            record, _ = create_expense_record(values)
        else:
            kit = lookup_kit(operation["parentKitId"], lock=True)
            record, _ = create_build_record(kit, BUILD_KINDS[entity], values)
        return record.revision

    patch = operation.get("values")
    expected = operation["expectedRevision"]
    if entity == "kit":
        record = lookup_kit(record_id, lock=True)
        check_revision(record.revision, expected)
        write_kit_record(record, patch)
    elif entity == "expense":
        record = lookup_expense(record_id, lock=True)
        check_revision(record.revision, expected)
        write_expense_record(record, patch)
    else:
        record = lookup_build_record(
            operation["parentKitId"], BUILD_KINDS[entity], record_id, lock=True
        )
        check_revision(record.revision, expected)
        write_build_record(record, patch)
    return record.revision


def apply_batch(payload: dict) -> list[dict]:
    if set(payload) != {"operations"}:
        abort(422)
    operations = payload["operations"]
    if not isinstance(operations, list) or not 1 <= len(operations) <= 50:
        abort(422)

    seen = set()
    results = []
    for operation in operations:
        _envelope(operation)
        operation_id = canonical_id(operation["operationId"])
        if operation_id in seen:
            abort(422)
        seen.add(operation_id)
        try:
            encoded = dumps(operation, sort_keys=True, allow_nan=False).encode("utf-8")
        except ValueError:
            abort(422)
        digest = sha256(encoded).digest()
        stored = db.session.get(ProcessedSyncOperation, (g.kit_owner, operation_id))
        if stored is not None:
            if stored.request_digest != digest:
                abort(409)
            revision = stored.revision
            outcome = "replayed"
        else:
            revision = _apply(operation)
            db.session.add(
                ProcessedSyncOperation(
                    user_id=g.kit_owner,
                    operation_id=operation_id,
                    request_digest=digest,
                    revision=revision,
                )
            )
            outcome = "applied"
        results.append(
            {
                "operationId": str(operation_id),
                "entity": operation["entity"],
                "recordId": operation["recordId"],
                "revision": revision,
                "outcome": outcome,
            }
        )
    return results
