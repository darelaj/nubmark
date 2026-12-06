from datetime import UTC, date, datetime
from hashlib import sha256
from json import dumps
from re import fullmatch

from flask import Blueprint, Response, abort, g, request
from sqlalchemy import select
from sqlalchemy.dialects.postgresql import insert
from sqlalchemy.exc import OperationalError, ProgrammingError

from app.auth.routes import database_unavailable, disable_cache
from app.kits.routes import (
    _expected_revision,
    _json_object,
    _page,
    _response,
    check_revision,
    require_account,
)
from app.kits.validation import MAX_REVISION, canonical_id, valid_text
from app.models import CloudExpense, CloudKit, db

expenses = Blueprint("expenses", __name__)
expenses.before_request(require_account)
expenses.after_request(disable_cache)
expenses.register_error_handler(OperationalError, database_unavailable)
expenses.register_error_handler(ProgrammingError, database_unavailable)

CATEGORIES = {"KIT", "PAINT", "TOOL", "OTHER"}
REQUIRED = {"category", "amount", "date"}
TEXT_LIMITS = {"shop": 120, "note": 2000}


def _fields(fields: dict) -> dict:
    if REQUIRED - fields.keys() or fields.keys() - REQUIRED - TEXT_LIMITS.keys():
        abort(422)
    category, amount, spent_on = (fields[key] for key in ("category", "amount", "date"))
    if not isinstance(category, str) or category not in CATEGORIES:
        abort(422)
    if type(amount) is not int or not 0 <= amount <= MAX_REVISION:
        abort(422)
    if not isinstance(spent_on, str) or not fullmatch(
        r"[0-9]{4}-[0-9]{2}-[0-9]{2}", spent_on
    ):
        abort(422)
    try:
        date.fromisoformat(spent_on)
    except ValueError:
        abort(422)
    for key in fields.keys() & TEXT_LIMITS.keys():
        if fields[key] is not None:
            valid_text(fields[key], TEXT_LIMITS[key])
    return fields


def _scope():
    return select(CloudExpense).where(
        CloudExpense.user_id == g.kit_owner, CloudExpense.deleted_at.is_(None)
    )


def _existing(expense_id: str, *, lock: bool = False) -> CloudExpense:
    query = _scope().where(CloudExpense.id == canonical_id(expense_id, 404))
    expense = db.session.scalar(query.with_for_update() if lock else query)
    if expense is None:
        abort(404)
    return expense


@expenses.get("")
def list_expenses() -> Response:
    return _page(_scope(), CloudExpense.id)


def create_expense_record(body: dict) -> tuple[CloudExpense, int]:
    expense_id = canonical_id(body.pop("id", None))
    parent = body.pop("kitId", None)
    kit_id = canonical_id(parent) if parent is not None else None
    fields = _fields(body)
    digest = sha256(
        dumps({**fields, "kitId": parent}, sort_keys=True).encode("utf-8")
    ).digest()

    if kit_id is not None:
        kit = db.session.scalar(
            select(CloudKit)
            .where(
                CloudKit.user_id == g.kit_owner,
                CloudKit.id == kit_id,
                CloudKit.deleted_at.is_(None),
            )
            .with_for_update()
        )
        if kit is None:
            existing = db.session.scalar(_scope().where(CloudExpense.id == expense_id))
            if existing is not None and existing.create_digest == digest:
                return existing, 200
            abort(404)
    inserted = db.session.scalar(
        insert(CloudExpense)
        .values(
            user_id=g.kit_owner,
            id=expense_id,
            kit_id=kit_id,
            fields=fields,
            create_digest=digest,
        )
        .on_conflict_do_nothing(index_elements=[CloudExpense.user_id, CloudExpense.id])
        .returning(CloudExpense)
    )
    if inserted is None:
        existing = db.session.scalar(_scope().where(CloudExpense.id == expense_id))
        if existing is None or existing.create_digest != digest:
            abort(409)
        return existing, 200
    return inserted, 201


@expenses.post("")
def create_expense() -> Response:
    expense, status = create_expense_record(_json_object())
    response = _response(expense, status)
    db.session.commit()
    return response


@expenses.get("/<expense_id>")
def get_expense(expense_id: str) -> Response:
    return _response(_existing(expense_id))


def write_expense_record(expense: CloudExpense, patch: dict | None) -> None:
    expense.revision += 1
    expense.updated_at = datetime.now(UTC)
    if patch is None:
        expense.deleted_at = expense.updated_at
        expense.kit_id = None
        expense.fields = {}
    else:
        if not patch:
            abort(422)
        expense.fields = _fields({**expense.fields, **patch})


@expenses.patch("/<expense_id>")
@expenses.delete("/<expense_id>")
def mutate_expense(expense_id: str) -> Response:
    expense = _existing(expense_id, lock=True)
    check_revision(expense.revision, _expected_revision())
    deleting = request.method == "DELETE"
    write_expense_record(expense, None if deleting else _json_object())
    response = Response(status=204) if deleting else _response(expense)
    db.session.commit()
    return response
