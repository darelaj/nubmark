"""Session operations used within a transaction owned by the caller."""

from dataclasses import dataclass, field
from datetime import UTC, datetime, timedelta
from hashlib import sha256
from re import fullmatch
from secrets import token_urlsafe
from uuid import UUID

from sqlalchemy import delete, select

from app.models import AuthSession, ConsumedRefreshToken, db

ACCESS_LIFETIME_SECONDS = 900
REFRESH_LIFETIME = timedelta(days=30)


@dataclass(frozen=True)
class TokenPair:
    access_token: str = field(repr=False)
    refresh_token: str = field(repr=False)


def token_digest(token: str) -> bytes | None:
    if fullmatch(r"[A-Za-z0-9_-]{43}", token) is None:
        return None
    return sha256(token.encode("ascii")).digest()


def _renew(session: AuthSession, now: datetime) -> TokenPair:
    access_token = token_urlsafe(32)
    refresh_token = token_urlsafe(32)
    session.access_digest = sha256(access_token.encode("ascii")).digest()
    session.refresh_digest = sha256(refresh_token.encode("ascii")).digest()
    session.access_expires_at = now + timedelta(seconds=ACCESS_LIFETIME_SECONDS)
    session.refresh_expires_at = now + REFRESH_LIFETIME
    return TokenPair(access_token, refresh_token)


def issue_session(user_id: UUID) -> TokenPair:
    session = AuthSession(user_id=user_id)
    pair = _renew(session, datetime.now(UTC))
    db.session.add(session)
    return pair


def rotate_session(refresh_token: str) -> TokenPair | None:
    digest = token_digest(refresh_token)
    if digest is None:
        return None
    session = db.session.scalar(
        select(AuthSession)
        .where(AuthSession.refresh_digest == digest)
        .with_for_update()
        .execution_options(populate_existing=True)
    )
    now = datetime.now(UTC)
    if session is None:
        consumed_session = (
            select(ConsumedRefreshToken.session_id)
            .where(ConsumedRefreshToken.digest == digest)
            .scalar_subquery()
        )
        db.session.execute(
            delete(AuthSession).where(AuthSession.id == consumed_session)
        )
        return None
    if session.refresh_expires_at <= now:
        return None
    db.session.add(ConsumedRefreshToken(digest=digest, session_id=session.id))
    return _renew(session, now)


def revoke_session(refresh_token: str) -> None:
    digest = token_digest(refresh_token)
    if digest is None:
        return
    db.session.execute(delete(AuthSession).where(AuthSession.refresh_digest == digest))


def authenticated_user_id(access_token: str) -> UUID | None:
    digest = token_digest(access_token)
    if digest is None:
        return None
    return db.session.scalar(
        select(AuthSession.user_id).where(
            AuthSession.access_digest == digest,
            AuthSession.access_expires_at > datetime.now(UTC),
        )
    )
