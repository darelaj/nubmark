from datetime import UTC
from secrets import token_urlsafe
from typing import NoReturn
from uuid import UUID

from argon2 import PasswordHasher
from argon2.exceptions import InvalidHashError, VerificationError
from email_validator import EmailNotValidError, validate_email
from flask import Blueprint, Response, abort, current_app, jsonify, request
from sqlalchemy import select
from sqlalchemy.dialects.postgresql import insert
from sqlalchemy.exc import OperationalError, ProgrammingError
from werkzeug.datastructures import WWWAuthenticate
from werkzeug.exceptions import ServiceUnavailable, TooManyRequests, Unauthorized

from app.auth.sessions import (
    ACCESS_LIFETIME_SECONDS,
    TokenPair,
    authenticated_user_id,
    issue_session,
    revoke_session,
    rotate_session,
    token_digest,
)
from app.auth.throttle import WINDOW_SECONDS, consume_attempt
from app.models import User, db

auth = Blueprint("auth", __name__)
passwords = PasswordHasher()
# Spend equivalent password verification effort for an unknown address.
dummy_hash = passwords.hash(token_urlsafe(32))


@auth.before_request
def prepare_request() -> None:
    request.max_content_length = min(request.max_content_length or 4096, 4096)
    if "sqlalchemy" not in current_app.extensions:
        abort(503)
    if request.method == "POST" and not consume_attempt(request.remote_addr):
        raise TooManyRequests(retry_after=WINDOW_SECONDS)


@auth.after_request
def disable_cache(response: Response) -> Response:
    response.headers["Cache-Control"] = "no-store"
    return response


@auth.errorhandler(OperationalError)
@auth.errorhandler(ProgrammingError)
def database_unavailable(_error: Exception) -> Response:
    return current_app.handle_http_exception(ServiceUnavailable())


def _unauthorized() -> NoReturn:
    raise Unauthorized(www_authenticate=WWWAuthenticate("Bearer"))


def _credentials(minimum_password_length: int) -> tuple[str, str]:
    payload = request.get_json()
    if not isinstance(payload, dict) or set(payload) != {"email", "password"}:
        abort(422)
    email, password = payload["email"], payload["password"]
    if not isinstance(email, str) or not 3 <= len(email) <= 254:
        abort(422)
    if (
        not isinstance(password, str)
        or not minimum_password_length <= len(password) <= 128
    ):
        abort(422)

    try:
        password.encode("utf-8")
        normalized = validate_email(
            email.strip(), allow_smtputf8=False, check_deliverability=False
        ).ascii_email
    except (EmailNotValidError, UnicodeError):
        abort(422)
    if normalized is None:
        abort(422)
    return normalized.lower(), password


def _refresh_token() -> str:
    payload = request.get_json()
    if not isinstance(payload, dict) or set(payload) != {"refreshToken"}:
        abort(422)
    token = payload["refreshToken"]
    if not isinstance(token, str) or token_digest(token) is None:
        abort(422)
    return token


def _account(user: User) -> Response:
    return jsonify(
        id=str(user.id),
        email=user.email,
        createdAt=user.created_at.astimezone(UTC).isoformat().replace("+00:00", "Z"),
    )


def _tokens(pair: TokenPair) -> Response:
    return jsonify(
        tokenType="Bearer",
        accessToken=pair.access_token,
        expiresIn=ACCESS_LIFETIME_SECONDS,
        refreshToken=pair.refresh_token,
    )


@auth.post("/register")
def register() -> tuple[Response, int]:
    email, password = _credentials(minimum_password_length=15)
    password_hash = passwords.hash(password)
    with db.session.begin():
        user = db.session.scalar(
            insert(User)
            .values(email=email, password_hash=password_hash)
            .on_conflict_do_nothing(index_elements=[User.email])
            .returning(User)
        )
        if user is None:
            abort(409)
        return _account(user), 201


@auth.post("/login")
def login() -> Response:
    email, password = _credentials(minimum_password_length=1)
    with db.session.begin():
        user = db.session.scalar(select(User).where(User.email == email))
        stored_hash = user.password_hash if user else dummy_hash
        try:
            passwords.verify(stored_hash, password)
        except (InvalidHashError, VerificationError):
            _unauthorized()
        if user is None:
            _unauthorized()
        if passwords.check_needs_rehash(stored_hash):
            user.password_hash = passwords.hash(password)
        return _tokens(issue_session(user.id))


@auth.post("/refresh")
def refresh() -> Response:
    token = _refresh_token()
    with db.session.begin():
        pair = rotate_session(token)
    if pair is None:
        _unauthorized()
    return _tokens(pair)


@auth.post("/logout")
def logout() -> tuple[str, int]:
    token = _refresh_token()
    with db.session.begin():
        revoke_session(token)
    return "", 204


def bearer_user_id() -> UUID:
    credential = request.authorization
    if credential is None or credential.type != "bearer" or credential.token is None:
        _unauthorized()
    user_id = authenticated_user_id(credential.token)
    if user_id is None:
        _unauthorized()
    return user_id


@auth.get("/me")
def me() -> Response:
    user = db.session.get(User, bearer_user_id())
    if user is None:
        _unauthorized()
    return _account(user)
