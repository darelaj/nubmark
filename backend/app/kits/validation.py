"""Validate the kit fields that the collection API accepts."""

from datetime import UTC, datetime
from re import fullmatch
from uuid import UUID

from flask import abort

IDENTITY = {"name", "grade", "status"}
GRADES = {"SD", "EG", "HG", "RG", "MG", "PG", "MGSD", "OTHER"}
STATUSES = {"WISHLIST", "BACKLOG", "BUILDING", "COMPLETED"}
TEXT_LIMITS = {"name": 256, "series": 256, "scale": 40, "notes": 16000}
DATE_FIELDS = {"startedAt", "completedAt"}
FIELDS = IDENTITY | TEXT_LIMITS.keys() | DATE_FIELDS | {"targetPrice", "rating"}
MAX_REVISION = (1 << 63) - 1


def canonical_id(value, error: int = 422) -> UUID:
    if isinstance(value, str):
        try:
            identifier = UUID(value)
        except ValueError:
            pass
        else:
            if str(identifier) == value:
                return identifier
    abort(error)


def kit_fields(payload: dict, *, create: bool) -> dict:
    if not payload or payload.keys() - FIELDS or (create and IDENTITY - payload.keys()):
        abort(422)
    result = {}
    for key, value in payload.items():
        if value is None and key not in IDENTITY:
            result[key] = None
        elif key in TEXT_LIMITS:
            result[key] = valid_text(value, TEXT_LIMITS[key], nonblank=key == "name")
        elif key in DATE_FIELDS:
            result[key] = timestamp_text(value)
        elif key == "targetPrice":
            if type(value) is not int or not 0 <= value <= MAX_REVISION:
                abort(422)
            result[key] = value
        elif key == "rating":
            if type(value) is not int or not -(1 << 31) <= value < (1 << 31):
                abort(422)
            result[key] = value
        else:
            choices = GRADES if key == "grade" else STATUSES
            if not isinstance(value, str) or value not in choices:
                abort(422)
            result[key] = value
    return result


def valid_text(value, max_length: int, *, nonblank: bool = False) -> str:
    if not isinstance(value, str) or len(value) > max_length:
        abort(422)
    try:
        value.encode("utf-8")
    except UnicodeError:
        abort(422)
    if "\x00" in value or (nonblank and not value.strip()):
        abort(422)
    return value


def timestamp_text(value) -> str:
    if not isinstance(value, str) or not fullmatch(
        r"[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\.[0-9]{1,6})?Z",
        value,
    ):
        abort(422)
    try:
        timestamp = datetime.fromisoformat(value)
    except ValueError:
        abort(422)
    return utc_text(timestamp)


def utc_text(value: datetime) -> str:
    return value.astimezone(UTC).isoformat().replace("+00:00", "Z")
