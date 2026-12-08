"""Shared authentication attempt limits across WSGI workers."""

from datetime import timedelta
from hashlib import sha256
from ipaddress import IPv6Address, ip_address

from sqlalchemy import case, func, or_
from sqlalchemy.dialects.postgresql import insert

from app.models import AuthAttempt, db

WINDOW_SECONDS = 60
MAX_ATTEMPTS = 12


def consume_attempt(source_address: str | None) -> bool:
    try:
        address = ip_address(source_address or "")
    except ValueError:
        source = b"unknown"
    else:
        if isinstance(address, IPv6Address) and address.ipv4_mapped:
            address = address.ipv4_mapped
        source = address.packed

    source_digest = sha256(source).digest()
    expired = AuthAttempt.reset_at <= func.now()
    next_reset = func.now() + timedelta(seconds=WINDOW_SECONDS)
    attempt = insert(AuthAttempt).values(
        source_digest=source_digest, attempts=1, reset_at=next_reset
    )
    attempt = attempt.on_conflict_do_update(
        index_elements=[AuthAttempt.source_digest],
        set_={
            "attempts": case((expired, 1), else_=AuthAttempt.attempts + 1),
            "reset_at": case((expired, next_reset), else_=AuthAttempt.reset_at),
        },
        where=or_(expired, AuthAttempt.attempts < MAX_ATTEMPTS),
    )
    with db.session.begin():
        return db.session.scalar(attempt.returning(AuthAttempt.attempts)) is not None
