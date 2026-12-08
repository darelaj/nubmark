from base64 import urlsafe_b64decode, urlsafe_b64encode
from re import fullmatch
from uuid import UUID

from flask import Blueprint, Response, abort, g, jsonify, request
from sqlalchemy import select
from sqlalchemy.exc import OperationalError, ProgrammingError
from werkzeug.exceptions import HTTPException

from app.auth.routes import database_unavailable, disable_cache
from app.kits.routes import _json_object, require_account
from app.models import SyncChange, SyncState, db
from app.sync.push import apply_batch

sync = Blueprint("sync", __name__)
sync.before_request(require_account)
sync.after_request(disable_cache)
sync.register_error_handler(OperationalError, database_unavailable)
sync.register_error_handler(ProgrammingError, database_unavailable)


def _encode_cursor(stream_id: UUID, sequence: int) -> str:
    return urlsafe_b64encode(stream_id.bytes + sequence.to_bytes(8, "big")).decode(
        "ascii"
    )


def _decode_cursor(cursor: str, state: SyncState) -> int:
    if not fullmatch(r"[A-Za-z0-9_-]{32}", cursor):
        abort(422)
    value = urlsafe_b64decode(cursor)
    sequence = int.from_bytes(value[16:], "big")
    if value[:16] != state.stream_id.bytes or not 0 < sequence <= state.last_sequence:
        abort(422)
    return sequence


@sync.get("/changes")
def changes() -> Response:
    limit = request.args.get("limit", "50")
    if (
        request.args.keys() - {"limit", "cursor"}
        or any(len(request.args.getlist(key)) != 1 for key in request.args)
        or not fullmatch(r"[1-9][0-9]{0,2}", limit)
        or int(limit) > 100
    ):
        abort(422)
    count = int(limit)
    state = db.session.get(SyncState, g.kit_owner)
    cursor = request.args.get("cursor")
    if state is None:
        if cursor is not None:
            abort(422)
        return jsonify(changes=[], nextCursor=None, hasMore=False)

    after = _decode_cursor(cursor, state) if cursor is not None else 0
    events = db.session.scalars(
        select(SyncChange)
        .where(
            SyncChange.user_id == g.kit_owner,
            SyncChange.sequence > after,
            SyncChange.sequence <= state.last_sequence,
        )
        .order_by(SyncChange.sequence)
        .limit(count + 1)
    ).all()
    page = events[:count]
    next_cursor = _encode_cursor(state.stream_id, page[-1].sequence) if page else cursor
    return jsonify(
        changes=[row.value for row in page],
        nextCursor=next_cursor,
        hasMore=len(events) > count,
    )


@sync.post("/push")
def push() -> Response:
    try:
        results = apply_batch(_json_object())
    except HTTPException:
        db.session.rollback()
        raise
    db.session.commit()
    return jsonify(results=results)
