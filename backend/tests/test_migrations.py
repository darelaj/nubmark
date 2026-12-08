import os
from base64 import b64encode
from concurrent.futures import ThreadPoolExecutor
from datetime import UTC, datetime, timedelta
from hashlib import sha256
from pathlib import Path
from threading import Barrier
from uuid import UUID

import pytest
from sqlalchemy import inspect, text
from sqlalchemy.engine import make_url
from sqlalchemy.exc import IntegrityError

from app import create_app
from app.auth.sessions import (
    authenticated_user_id,
    issue_session,
    revoke_session,
    rotate_session,
)
from app.models import (
    AuthAttempt,
    AuthSession,
    CloudBuildRecord,
    CloudKit,
    ConsumedRefreshToken,
    User,
    db,
)

MIGRATIONS = Path(__file__).resolve().parents[1] / "migrations"


def test_liveness_runs_without_a_database_connection():
    app = create_app(
        {
            "DATABASE_URL": "postgresql://qa@/nubmark_test_missing?host=/nonexistent-nubmark-socket"
        }
    )
    assert app.test_client().get("/api/v1/health").json == {"status": "ok"}


def test_flask_rejects_a_non_postgres_database_configuration():
    with pytest.raises(ValueError, match="must use PostgreSQL"):
        create_app({"DATABASE_URL": "sqlite://"})


def test_invalid_database_configuration_has_a_safe_message():
    with pytest.raises(ValueError) as error:
        create_app({"DATABASE_URL": "not-a-url"})
    assert str(error.value) == "NUBMARK_DATABASE_URL is not a valid database URL."


@pytest.fixture
def postgres_app():
    uri = os.environ.get("NUBMARK_TEST_DATABASE_URL")
    if not uri:
        pytest.skip(
            "requires an empty disposable PostgreSQL database on a local socket"
        )
    url = make_url(uri)
    if url.host or not url.database or not url.database.startswith("nubmark_test_"):
        pytest.fail("use a local socket and a disposable nubmark_test_ database")
    socket = url.query.get("host")
    if not isinstance(socket, str) or not Path(socket).is_absolute() or url.password:
        pytest.fail(
            "test database must use an absolute local socket without a password"
        )

    return create_app({"DATABASE_URL": url})


def test_postgres_migrations_and_user_constraints(postgres_app):
    app = postgres_app
    runner = app.test_cli_runner()
    client = app.test_client()

    def migration(*args: str) -> None:
        result = runner.invoke(args=["db", *args, "--directory", str(MIGRATIONS)])
        assert result.exit_code == 0, result.output

    with app.app_context():
        assert inspect(db.engine).get_table_names() == []
        assert client.get("/api/v1/ready").status_code == 503
        migration("upgrade")
        assert client.get("/api/v1/ready").json == {"status": "ok"}
        migration("check")
        user = User(email="sample@example.invalid", password_hash="synthetic-fixture")
        db.session.add(user)
        db.session.commit()
        assert isinstance(user.id, UUID)
        assert user.created_at.tzinfo
        for invalid in ["sample@example.invalid", "UPPER@example.invalid", " "]:
            db.session.add(User(email=invalid, password_hash="synthetic-fixture"))
            with pytest.raises(IntegrityError):
                db.session.commit()
            db.session.rollback()

        with db.session.begin():
            issue_session(user.id)
        migration("downgrade", "0001_users")
        assert not inspect(db.engine).has_table("auth_sessions")
        assert db.session.get(User, user.id) is not None
        db.session.rollback()
        migration("upgrade")
        assert db.session.query(AuthSession).count() == 0
        db.session.rollback()

        migration("downgrade", "base")
        assert not inspect(db.engine).has_table("users")
        assert client.get("/api/v1/ready").status_code == 503
        migration("upgrade")
        migration("upgrade")
        assert db.session.query(User).count() == 0
        assert (
            db.session.execute(
                text("SELECT version_num FROM alembic_version")
            ).scalar_one()
            == "0011_processed_sync_ops"
        )
        db.session.rollback()
        migration("downgrade", "base")


@pytest.fixture
def migrated_postgres(postgres_app):
    app = postgres_app
    runner = app.test_cli_runner()
    upgrade = runner.invoke(args=["db", "upgrade", "--directory", str(MIGRATIONS)])
    assert upgrade.exit_code == 0, upgrade.output
    try:
        yield app
    finally:
        downgrade = runner.invoke(
            args=["db", "downgrade", "base", "--directory", str(MIGRATIONS)]
        )
        assert downgrade.exit_code == 0, downgrade.output


def test_session_rotation_revocation_expiry_and_account_cascade(migrated_postgres):
    app = migrated_postgres
    with app.app_context(), db.session.begin():
        first = User(email="one@example.invalid", password_hash="synthetic-fixture")
        second = User(email="two@example.invalid", password_hash="synthetic-fixture")
        db.session.add_all([first, second])
        db.session.flush()
        first_id, second_id = first.id, second.id
        pair = issue_session(first_id)
        other = issue_session(second_id)

    with app.app_context(), db.session.begin():
        assert authenticated_user_id(pair.access_token) == first_id
        assert authenticated_user_id(pair.refresh_token) is None
        assert rotate_session(pair.access_token) is None
        assert pair.access_token not in repr(pair)
        row = db.session.query(AuthSession).filter_by(user_id=first_id).one()
        assert len(row.access_digest) == len(row.refresh_digest) == 32
        rotated = rotate_session(pair.refresh_token)
        assert rotated is not None

    with app.app_context(), db.session.begin():
        assert authenticated_user_id(pair.access_token) is None
        assert authenticated_user_id(rotated.access_token) == first_id
        revoke_session(pair.refresh_token)
        assert authenticated_user_id(rotated.access_token) == first_id
        assert rotate_session(pair.refresh_token) is None
        assert authenticated_user_id(rotated.access_token) is None
        assert db.session.query(ConsumedRefreshToken).count() == 0
        revoke_session(rotated.refresh_token)
        revoke_session(rotated.refresh_token)
        assert authenticated_user_id(rotated.access_token) is None
        assert authenticated_user_id(other.access_token) == second_id

    with app.app_context(), db.session.begin():
        row = db.session.query(AuthSession).filter_by(user_id=second_id).one()
        row.access_expires_at = datetime.now(UTC) - timedelta(seconds=1)
        assert authenticated_user_id(other.access_token) is None
        rotated_other = rotate_session(other.refresh_token)
        assert rotated_other is not None
        row.access_expires_at = row.refresh_expires_at = datetime.now(UTC)
        db.session.flush()
        assert authenticated_user_id(rotated_other.access_token) is None
        assert rotate_session(rotated_other.refresh_token) is None
        db.session.delete(db.session.get(User, second_id))
        db.session.flush()
        assert db.session.query(AuthSession).count() == 0


def test_concurrent_refresh_rotates_once_and_revokes_compromised_session(
    migrated_postgres,
):
    app = migrated_postgres
    with app.app_context(), db.session.begin():
        account = User(email="race@example.invalid", password_hash="synthetic-fixture")
        db.session.add(account)
        db.session.flush()
        account_id = account.id
        pair = issue_session(account_id)

    barrier = Barrier(2)

    def refresh():
        with app.app_context(), db.session.begin():
            barrier.wait(timeout=5)
            return rotate_session(pair.refresh_token)

    with ThreadPoolExecutor(max_workers=2) as pool:
        first = pool.submit(refresh)
        second = pool.submit(refresh)
        winners = [result for result in (first.result(8), second.result(8)) if result]
    assert len(winners) == 1
    with app.app_context(), db.session.begin():
        assert authenticated_user_id(winners[0].access_token) is None
        assert authenticated_user_id(pair.access_token) is None


def test_auth_http_lifecycle(migrated_postgres):
    app = migrated_postgres
    client = app.test_client()
    password = "  " + ("synthetic" * 2) + "漢 "
    credentials = {"email": " Fixture@EXAMPLE.COM ", "password": password}

    def post(route, body):
        response = client.post(f"/api/v1/auth/{route}", json=body)
        assert response.headers["Cache-Control"] == "no-store"
        assert response.headers["X-Request-ID"]
        return response

    def account(access_token):
        return client.get(
            "/api/v1/auth/me", headers={"Authorization": f"Bearer {access_token}"}
        )

    response = post("register", credentials)
    assert response.status_code == 201
    identity = response.json
    assert set(identity) == {"id", "email", "createdAt"}
    assert identity["email"] == "fixture@example.com"
    assert identity["createdAt"].endswith("Z")
    assert post("register", credentials).status_code == 409
    with app.app_context():
        user = db.session.get(User, UUID(identity["id"]))
        assert user.password_hash.startswith("$argon2id$")
        assert password not in user.password_hash

    wrong = post("login", {**credentials, "password": password.strip()})
    missing = post("login", {**credentials, "email": "missing@example.com"})
    assert wrong.status_code == missing.status_code == 401
    assert wrong.json["code"] == missing.json["code"] == "UNAUTHORIZED"
    assert wrong.json["message"] == missing.json["message"]
    assert wrong.headers["WWW-Authenticate"] == "Bearer"

    session = post("login", credentials)
    assert session.status_code == 200
    tokens = session.json
    assert tokens["tokenType"] == "Bearer"
    assert tokens["expiresIn"] == 900
    current = account(tokens["accessToken"])
    assert current.json == identity
    assert current.headers["Cache-Control"] == "no-store"
    assert account(tokens["refreshToken"]).status_code == 401

    payload = {"refreshToken": tokens["refreshToken"]}
    rotation = post("refresh", payload)
    assert rotation.status_code == 200
    renewed = rotation.json
    assert renewed["refreshToken"] != tokens["refreshToken"]
    assert account(tokens["accessToken"]).status_code == 401
    assert account(renewed["accessToken"]).status_code == 200
    assert post("refresh", payload).status_code == 401
    assert account(renewed["accessToken"]).status_code == 401
    assert post("refresh", {"refreshToken": renewed["refreshToken"]}).status_code == 401

    new_session = post("login", credentials).json
    logout = post("logout", {"refreshToken": new_session["refreshToken"]})
    assert logout.status_code == 204 and not logout.data
    assert account(new_session["accessToken"]).status_code == 401


def test_auth_input_and_request_limits(migrated_postgres):
    app = migrated_postgres
    first = app.test_client()
    other = app.test_client()
    endpoint = "/api/v1/auth/register"
    for invalid in [
        {"email": "foo", "password": "x" * 15},
        {"email": "fixture@example.com", "password": "x" * 14},
        {"email": "fixture@example.com", "password": "x" * 15, "userId": "x"},
    ]:
        assert first.post(endpoint, json=invalid).status_code == 422
    assert first.post(endpoint, json={"body": "x" * 5000}).status_code == 413
    for _ in range(8):
        assert first.post(endpoint, json={}).status_code == 422
    response = other.post(endpoint, json={}, headers={"X-Forwarded-For": "192.0.2.1"})
    assert response.status_code == 429
    assert response.headers["Retry-After"] == "60"
    assert (
        other.post(
            endpoint, json={}, environ_overrides={"REMOTE_ADDR": "192.0.2.2"}
        ).status_code
        == 422
    )
    with app.app_context(), db.session.begin():
        for attempt in db.session.query(AuthAttempt).all():
            attempt.reset_at = datetime.now(UTC) - timedelta(seconds=1)
    assert other.post(endpoint, json={}).status_code == 422


def test_kits_are_owner_scoped_and_revisioned(migrated_postgres):
    app = migrated_postgres
    with app.app_context(), db.session.begin():
        users = [
            User(email=f"kit-owner-{number}@example.invalid", password_hash="synthetic")
            for number in range(2)
        ]
        db.session.add_all(users)
        db.session.flush()
        first, second = [
            {"Authorization": f"Bearer {issue_session(user.id).access_token}"}
            for user in users
        ]
    client = app.test_client()
    base = "/api/v1/kits"
    owned = {
        "id": "005577aa-2134-4356-8968-010101010101",
        "name": "First sample",
        "grade": "HG",
        "status": "BACKLOG",
        "targetPrice": 150000,
    }
    second_id = "bb5577aa-2134-4356-8968-010101010101"
    detail = f"{base}/{owned['id']}"
    assert client.get(base).status_code == 401
    assert client.get(base, headers=second).json == {"items": [], "nextAfter": None}

    response = client.post(base, headers=first, json=owned)
    assert response.status_code == 201
    assert response.headers["ETag"] == '"1"'
    assert response.json["revision"] == 1
    assert "ownerId" not in response.json
    assert client.get(detail, headers=second).status_code == 404
    assert (
        client.patch(detail, headers=second, json={"name": "Other"}).status_code == 404
    )
    assert client.delete(detail, headers=second).status_code == 404
    assert (
        client.post(
            base, headers=second, json={**owned, "name": "Second owner"}
        ).status_code
        == 201
    )

    assert (
        client.patch(detail, headers=first, json={"name": "Updated"}).status_code == 428
    )
    response = client.patch(
        detail, headers={**first, "If-Match": '"1"'}, json={"name": "Updated"}
    )
    assert response.status_code == 200
    assert response.json["revision"] == 2
    assert (
        client.patch(
            detail, headers={**first, "If-Match": '"1"'}, json={"name": "Stale"}
        ).status_code
        == 409
    )
    repeat = client.post(base, headers=first, json=owned)
    assert repeat.status_code == 200 and repeat.json["name"] == "Updated"
    assert (
        client.post(
            base, headers=first, json={**owned, "name": "Conflicting"}
        ).status_code
        == 409
    )

    assert (
        client.post(base, headers=first, json={**owned, "id": second_id}).status_code
        == 201
    )
    page = client.get(f"{base}?limit=1", headers=first).json
    assert [item["id"] for item in page["items"]] == [owned["id"]]
    assert page["nextAfter"] == owned["id"]
    following = client.get(
        f"{base}?limit=1&after={page['nextAfter']}", headers=first
    ).json
    assert [item["id"] for item in following["items"]] == [second_id]
    assert following["nextAfter"] is None
    assert client.get(f"{base}?limit=101", headers=first).status_code == 422

    assert (
        client.delete(detail, headers={**first, "If-Match": '"2"'}).status_code == 204
    )
    assert client.get(detail, headers=first).status_code == 404
    assert client.get(detail, headers=second).json["name"] == "Second owner"
    assert client.post(base, headers=first, json=owned).status_code == 409
    assert [row["id"] for row in client.get(base, headers=first).json["items"]] == [
        second_id
    ]
    with app.app_context():
        tombstone = (
            db.session.query(CloudKit).filter_by(id=owned["id"], revision=3).one()
        )
        assert tombstone.deleted_at is not None
        assert tombstone.fields == {}


def test_kit_edits_with_the_same_revision_cannot_both_commit(migrated_postgres):
    app = migrated_postgres
    with app.app_context(), db.session.begin():
        user = User(email="kit-race@example.invalid", password_hash="synthetic")
        db.session.add(user)
        db.session.flush()
        token = issue_session(user.id).access_token
    headers = {"Authorization": f"Bearer {token}"}
    kit_id = "71b360c0-9a93-4bc1-9163-2267c0d80d92"
    base = "/api/v1/kits"
    created = app.test_client().post(
        base,
        headers=headers,
        json={"id": kit_id, "name": "Original", "grade": "HG", "status": "BACKLOG"},
    )
    assert created.status_code == 201
    barrier = Barrier(2)

    def edit(name):
        barrier.wait(timeout=5)
        return app.test_client().patch(
            f"{base}/{kit_id}",
            headers={**headers, "If-Match": created.headers["ETag"]},
            json={"name": name},
        )

    with ThreadPoolExecutor(max_workers=2) as pool:
        first = pool.submit(edit, "First edit")
        second = pool.submit(edit, "Second edit")
        responses = (first.result(8), second.result(8))
    assert sorted(response.status_code for response in responses) == [200, 409]
    winner = next(response for response in responses if response.status_code == 200)
    latest = app.test_client().get(f"{base}/{kit_id}", headers=headers)
    assert latest.json == winner.json
    assert latest.json["revision"] == 2


def test_build_records_require_an_owned_kit_and_follow_kit_deletion(migrated_postgres):
    app = migrated_postgres
    with app.app_context(), db.session.begin():
        first = User(email="builder@example.invalid", password_hash="synthetic")
        second = User(email="other-builder@example.invalid", password_hash="synthetic")
        db.session.add_all([first, second])
        db.session.flush()
        first_id, second_id = first.id, second.id
        token = issue_session(first.id).access_token
    kit_id = UUID("71b360c0-9a93-4bc1-9163-2267c0d80d92")
    record_id = UUID("dd482add-638e-4017-9586-ead89c2b2cca")
    client = app.test_client()
    headers = {"Authorization": f"Bearer {token}"}
    path = "/api/v1/kits"
    created = client.post(
        path,
        headers=headers,
        json={
            "id": str(kit_id),
            "name": "Synthetic",
            "grade": "HG",
            "status": "BUILDING",
        },
    )
    assert created.status_code == 201
    fields = {"template": "ARMOR", "state": "TODO", "position": 0}
    with app.app_context(), pytest.raises(IntegrityError), db.session.begin():
        db.session.add(
            CloudBuildRecord(
                user_id=second_id,
                kit_id=kit_id,
                id=record_id,
                kind="stage",
                fields=fields,
                create_digest=b"synthetic",
            )
        )
    with app.app_context(), db.session.begin():
        db.session.add(
            CloudBuildRecord(
                user_id=first_id,
                kit_id=kit_id,
                id=record_id,
                kind="stage",
                fields=fields,
                create_digest=b"synthetic",
            )
        )
    deleted = client.delete(
        f"{path}/{kit_id}",
        headers={**headers, "If-Match": created.headers["ETag"]},
    )
    assert deleted.status_code == 204
    with app.app_context(), db.session.begin():
        stored = db.session.get(CloudBuildRecord, (first_id, "stage", record_id))
        assert stored.deleted_at is not None
        assert stored.fields == {}
        assert stored.revision == 2
        db.session.delete(db.session.get(User, first_id))
        db.session.flush()
        assert db.session.query(CloudBuildRecord).count() == 0


def test_build_record_http_lifecycle(migrated_postgres):
    app = migrated_postgres
    with app.app_context(), db.session.begin():
        first = User(email="records@example.invalid", password_hash="synthetic")
        other = User(email="foreign-records@example.invalid", password_hash="synthetic")
        db.session.add_all([first, other])
        db.session.flush()
        token = issue_session(first.id).access_token
        other_token = issue_session(other.id).access_token
    auth = {"Authorization": f"Bearer {token}"}
    foreign = {"Authorization": f"Bearer {other_token}"}
    client = app.test_client()
    base = "/api/v1/kits"
    kit = "005577aa-2134-4356-8968-010101010101"
    child_id = "bb5577aa-2134-4356-8968-010101010101"
    stage = {"id": child_id, "template": "ARMOR", "position": 0, "state": "TODO"}
    journal = {
        "id": child_id,
        "body": "Trimmed the gates.",
        "loggedAt": "2026-12-05T20:00:00Z",
    }
    session = {
        "id": child_id,
        "startedAt": "2026-12-05T20:00:00Z",
        "endedAt": "2026-12-05T20:30:00Z",
        "durationMs": 1400000,
    }
    parent = {"id": kit, "name": "Synthetic", "grade": "HG", "status": "BUILDING"}
    assert client.post(base, headers=auth, json=parent).status_code == 201
    assert client.get(f"{base}/{kit}/stage", headers=foreign).status_code == 404
    for kind, body in [("stage", stage), ("journal", journal), ("session", session)]:
        target = f"{base}/{kit}/{kind}"
        created = client.post(target, headers=auth, json=body)
        assert created.status_code == 201
        assert created.json["kitId"] == kit and created.headers["ETag"] == '"1"'
        assert client.post(target, headers=auth, json=body).status_code == 200
        assert client.get(target, headers=auth).json["items"] == [created.json]
        assert client.get(f"{target}/{child_id}", headers=foreign).status_code == 404
    target = f"{base}/{kit}/stage"
    assert client.post(target, headers=auth, json=journal).status_code == 422
    detail = f"{target}/{child_id}"
    match = {**auth, "If-Match": '"1"'}
    assert client.patch(detail, headers=match, json={"kitId": kit}).status_code == 422
    edited = client.patch(detail, headers=match, json={"state": "SKIPPED"})
    assert edited.json["revision"] == 2
    assert client.delete(detail, headers=match).status_code == 409
    match["If-Match"] = '"2"'
    assert client.delete(detail, headers=match).status_code == 204
    assert client.post(target, headers=auth, json=stage).status_code == 409
    target = f"{base}/{kit}/session/{child_id}"
    match["If-Match"] = '"1"'
    assert (
        client.patch(
            target, headers=match, json={"endedAt": "2026-12-05T19:00:00Z"}
        ).status_code
        == 422
    )
    assert client.delete(f"{base}/{kit}", headers=match).status_code == 204
    assert client.get(target, headers=auth).status_code == 404


def test_expense_ledger_survives_kit_deletion(migrated_postgres):
    app = migrated_postgres
    with app.app_context(), db.session.begin():
        people = [
            User(email=f"ledger-{n}@example.invalid", password_hash="synthetic")
            for n in range(2)
        ]
        db.session.add_all(people)
        db.session.flush()
        owner, outsider = [
            {"Authorization": f"Bearer {issue_session(person.id).access_token}"}
            for person in people
        ]
        owner_id = people[0].id
    client = app.test_client()
    kit = "005577aa-2134-4356-8968-010101010101"
    expense_id = "bb5577aa-2134-4356-8968-010101010101"
    kits, expenses = "/api/v1/kits", "/api/v1/expenses"
    linked = {
        "id": expense_id,
        "kitId": kit,
        "category": "KIT",
        "amount": (1 << 63) - 1,
        "date": "2026-12-05",
    }
    original_kit = {"id": kit, "name": "Synthetic", "grade": "HG", "status": "BACKLOG"}
    assert client.post(kits, headers=owner, json=original_kit).status_code == 201
    assert client.post(expenses, headers=outsider, json=linked).status_code == 404
    general = {"id": kit, "category": "TOOL", "amount": 0, "date": "2026-12-05"}
    assert client.post(expenses, headers=owner, json=general).json["kitId"] is None
    for wrong in [{"amount": -1}, {"amount": 3.5}, {"date": "2026-02-30"}]:
        assert (
            client.post(expenses, headers=owner, json={**linked, **wrong}).status_code
            == 422
        )
    created = client.post(expenses, headers=owner, json=linked)
    assert created.status_code == 201
    assert created.json["amount"] == linked["amount"]
    assert client.post(expenses, headers=owner, json=linked).status_code == 200
    assert (
        client.post(expenses, headers=owner, json={**linked, "amount": 1}).status_code
        == 409
    )
    assert client.get(f"{expenses}/{expense_id}", headers=outsider).status_code == 404
    assert client.get(expenses, headers=outsider).json["items"] == []
    assert (
        client.delete(f"{kits}/{kit}", headers={**owner, "If-Match": '"1"'}).status_code
        == 204
    )
    page = client.get(expenses, headers=owner).json["items"]
    assert len(page) == 2
    retained = page[1]
    assert retained["kitId"] is None
    assert retained["revision"] == 2
    assert retained["amount"] == linked["amount"]
    assert client.post(expenses, headers=owner, json=linked).json == retained
    target = f"{expenses}/{expense_id}"
    assert (
        client.delete(target, headers={**owner, "If-Match": '"1"'}).status_code == 409
    )
    assert (
        client.patch(
            target, headers={**owner, "If-Match": '"2"'}, json={"note": "Updated"}
        ).status_code
        == 200
    )
    assert (
        client.delete(target, headers={**owner, "If-Match": '"3"'}).status_code == 204
    )
    assert client.get(target, headers=owner).status_code == 404
    with app.app_context(), db.session.begin():
        db.session.delete(db.session.get(User, owner_id))


def test_photo_api_upload_download_attachment_and_removal(migrated_postgres, tmp_path):
    from io import BytesIO

    from PIL import Image

    root = tmp_path / "private"
    root.mkdir(mode=0o700)
    app = create_app(
        {
            "DATABASE_URL": migrated_postgres.config["DATABASE_URL"],
            "PHOTO_ROOT": str(root),
        }
    )
    with app.app_context(), db.session.begin():
        users = [
            User(email=f"photo-{n}@example.invalid", password_hash="synthetic")
            for n in range(2)
        ]
        db.session.add_all(users)
        db.session.flush()
        first, second = [
            {"Authorization": f"Bearer {issue_session(user.id).access_token}"}
            for user in users
        ]
    client = app.test_client()
    kit = "005577aa-2134-4356-8968-010101010101"
    entry = "bb5577aa-2134-4356-8968-010101010101"
    photo = "aa5577aa-2134-4356-8968-010101010101"
    base = "/api/v1/kits"
    kit_details = {"id": kit, "name": "Synthetic", "grade": "HG", "status": "BUILDING"}
    assert client.post(base, headers=first, json=kit_details).status_code == 201
    log = f"{base}/{kit}/journal"
    payload = {
        "id": entry,
        "loggedAt": "2026-12-05T20:00:00Z",
        "body": "Trimmed gates.",
    }
    assert client.post(log, headers=first, json=payload).status_code == 201
    gallery = f"{base}/{kit}/photos"
    detail = f"{gallery}/{photo}"

    with BytesIO() as stream, Image.new("RGB", (512, 240), "blue") as synthetic:
        synthetic.save(stream, format="JPEG")
        image_bytes = stream.getvalue()

    def upload(headers, *, image=image_bytes):
        return client.post(
            gallery,
            headers=headers,
            data={
                "id": photo,
                "type": "WIP",
                "entryId": entry,
                "image": (BytesIO(image), "fixture.jpg", "image/jpeg"),
            },
        )

    assert upload(second).status_code == 404
    assert upload(first, image=b"plain text").status_code == 422
    assert not list(root.iterdir())
    added = upload(first)
    assert added.status_code == 201
    assert added.headers["ETag"] == '"1"'
    assert added.json["entryId"] == entry
    assert "objectKey" not in added.json
    assert len(list(root.iterdir())) == 2
    assert upload(first).status_code == 200
    assert len(list(root.iterdir())) == 2
    assert client.get(detail, headers=second).status_code == 404
    kit_detail = f"{base}/{kit}"
    match = {**first, "If-Match": '"1"'}
    assert (
        client.patch(
            kit_detail, headers=match, json={"coverPhotoId": entry}
        ).status_code
        == 404
    )
    assert (
        client.patch(
            kit_detail, headers=second, json={"coverPhotoId": photo}
        ).status_code
        == 404
    )
    assert (
        client.post(base, headers=first, json={**kit_details, "id": entry}).status_code
        == 201
    )
    wrong_kit = client.patch(
        f"{base}/{entry}", headers=match, json={"coverPhotoId": photo}
    )
    assert wrong_kit.status_code == 404
    covered = client.patch(kit_detail, headers=match, json={"coverPhotoId": photo})
    assert covered.status_code == 200
    assert covered.json["coverPhotoId"] == photo and covered.json["revision"] == 2
    for query, expected in [("", (512, 240)), ("?variant=thumbnail", (400, 188))]:
        with client.get(detail + query, headers=first) as downloaded:
            assert downloaded.headers["Cache-Control"] == "no-store"
            assert downloaded.mimetype == "image/jpeg"
            digest = b64encode(sha256(downloaded.data).digest()).decode("ascii")
            assert downloaded.headers["Content-Digest"] == f"sha-256=:{digest}:"
            with Image.open(BytesIO(downloaded.data)) as decoded:
                assert decoded.size == expected

    assert (
        client.delete(
            f"{log}/{entry}", headers={**first, "If-Match": '"1"'}
        ).status_code
        == 204
    )
    listed = client.get(gallery, headers=first).json["items"]
    assert listed[0]["entryId"] is None and listed[0]["revision"] == 2
    assert (
        client.delete(detail, headers={**first, "If-Match": '"1"'}).status_code == 409
    )
    assert (
        client.delete(detail, headers={**first, "If-Match": '"2"'}).status_code == 204
    )
    assert client.get(detail, headers=first).status_code == 404
    assert not list(root.iterdir())
    cleared = client.get(kit_detail, headers=first)
    assert cleared.json["coverPhotoId"] is None and cleared.json["revision"] == 3


def test_photo_reconciliation_keeps_active_files_and_removes_only_managed_orphans(
    migrated_postgres,
    tmp_path,
):
    from io import BytesIO

    from PIL import Image

    from app.storage.photos import normalize_photo

    root = tmp_path / "private-photo-reconcile"
    root.mkdir(mode=0o700)
    app = create_app(
        {
            "DATABASE_URL": migrated_postgres.config["DATABASE_URL"],
            "PHOTO_ROOT": str(root),
        }
    )
    store = app.extensions["local_photo_store"]
    with app.app_context(), db.session.begin():
        user = User(email="reconcile@example.invalid", password_hash="synthetic")
        db.session.add(user)
        db.session.flush()
        token = issue_session(user.id).access_token
    auth = {"Authorization": f"Bearer {token}"}
    client = app.test_client()
    base = "/api/v1/kits"
    kits = [
        "005577aa-2134-4356-8968-010101010101",
        "bb5577aa-2134-4356-8968-010101010101",
    ]
    photos = [
        "aa5577aa-2134-4356-8968-010101010101",
        "cc5577aa-2134-4356-8968-010101010101",
    ]
    with BytesIO() as stream, Image.new("RGB", (12, 10), "blue") as synthetic:
        synthetic.save(stream, format="JPEG")
        raw = stream.getvalue()
    for kit, photo in zip(kits, photos, strict=True):
        assert (
            client.post(
                base,
                headers=auth,
                json={"id": kit, "name": "Sample", "grade": "HG", "status": "BACKLOG"},
            ).status_code
            == 201
        )
        assert (
            client.post(
                f"{base}/{kit}/photos",
                headers=auth,
                data={
                    "id": photo,
                    "type": "BOX",
                    "image": (BytesIO(raw), "synthetic.jpg"),
                },
            ).status_code
            == 201
        )
    deleted = client.delete(f"{base}/{kits[1]}", headers={**auth, "If-Match": '"1"'})
    assert deleted.status_code == 204
    abandoned = store.write(normalize_photo(BytesIO(raw), "image/jpeg"))
    (root / ".photo-abcd1234").write_bytes(b"synthetic staging")
    other = root / "keep.txt"
    other.write_text("Keep unrelated files.")
    runner = app.test_cli_runner()
    preview = runner.invoke(args=["reconcile-photos"])
    assert preview.exit_code == 0, preview.output
    assert "Found 2 unreferenced photo set(s) and 1 staging file(s)" in preview.output
    assert abandoned in set(store.keys())
    applied = runner.invoke(args=["reconcile-photos", "--apply"])
    assert applied.exit_code == 0, applied.output
    assert "Removed 2 unreferenced photo set(s) and 1 staging file(s)" in applied.output
    assert other.exists()
    assert abandoned not in set(store.keys())
    assert not (root / ".photo-abcd1234").exists()
    assert len(set(store.keys())) == 1
    with client.get(f"{base}/{kits[0]}/photos/{photos[0]}", headers=auth) as reply:
        assert reply.status_code == 200
        assert reply.mimetype == "image/jpeg"


def test_change_feed_is_cursor_bound_and_captures_transactional_deletions(
    migrated_postgres,
):
    app = migrated_postgres
    with app.app_context(), db.session.begin():
        users = [
            User(email=f"feed-{n}@example.invalid", password_hash="synthetic")
            for n in range(2)
        ]
        db.session.add_all(users)
        db.session.flush()
        owner, outsider = [
            {"Authorization": f"Bearer {issue_session(user.id).access_token}"}
            for user in users
        ]
    client = app.test_client()
    feed = "/api/v1/sync/changes"
    base = "/api/v1/kits"
    kit = "005577aa-2134-4356-8968-010101010101"
    child = "bb5577aa-2134-4356-8968-010101010101"
    assert client.get(feed).status_code == 401
    assert client.get(feed, headers=owner).json == {
        "changes": [],
        "nextCursor": None,
        "hasMore": False,
    }
    created = client.post(
        base,
        headers=owner,
        json={"id": kit, "name": "Synthetic", "grade": "HG", "status": "BUILDING"},
    )
    assert created.status_code == 201
    stage = {"id": child, "template": "ARMOR", "position": 0, "state": "TODO"}
    assert (
        client.post(f"{base}/{kit}/stage", headers=owner, json=stage).status_code == 201
    )

    first = client.get(feed + "?limit=1", headers=owner).json
    assert first["hasMore"] is True
    assert first["changes"][0]["entity"] == "kit"
    assert first["changes"][0]["record"]["id"] == kit
    assert "ownerId" not in first["changes"][0]["record"]
    follow = feed + "?cursor=" + first["nextCursor"]
    second = client.get(follow, headers=owner).json
    assert second["hasMore"] is False
    assert second["changes"][0]["entity"] == "buildStage"
    assert second["changes"][0]["record"]["kitId"] == kit
    assert client.get(follow, headers=outsider).status_code == 422

    assert (
        client.patch(
            f"{base}/{kit}",
            headers={**owner, "If-Match": '"1"'},
            json={"status": "INVALID"},
        ).status_code
        == 422
    )
    caught_up = feed + "?cursor=" + second["nextCursor"]
    assert client.get(caught_up, headers=owner).json == {
        "changes": [],
        "nextCursor": second["nextCursor"],
        "hasMore": False,
    }
    assert (
        client.delete(f"{base}/{kit}", headers={**owner, "If-Match": '"1"'}).status_code
        == 204
    )
    deleted = client.get(caught_up, headers=owner).json["changes"]
    assert [event["entity"] for event in deleted] == ["buildStage", "kit"]
    assert [event["revision"] for event in deleted] == [2, 2]
    assert all(event["deletedAt"].endswith("Z") for event in deleted)
    assert all("record" not in event for event in deleted)


def test_change_feed_backfills_an_existing_kit_on_upgrade(migrated_postgres):
    app = migrated_postgres
    runner = app.test_cli_runner()
    step = runner.invoke(
        args=[
            "db",
            "downgrade",
            "0009_kit_photo_covers",
            "--directory",
            str(MIGRATIONS),
        ]
    )
    assert step.exit_code == 0, step.output
    with app.app_context(), db.session.begin():
        user = User(email="existing-kit@example.invalid", password_hash="synthetic")
        db.session.add(user)
        db.session.flush()
        token = issue_session(user.id).access_token
    headers = {"Authorization": f"Bearer {token}"}
    kit_id = "005577aa-2134-4356-8968-010101010101"
    client = app.test_client()
    created = client.post(
        "/api/v1/kits",
        headers=headers,
        json={"id": kit_id, "name": "Existing", "grade": "HG", "status": "BACKLOG"},
    )
    assert created.status_code == 201
    applied = runner.invoke(args=["db", "upgrade", "--directory", str(MIGRATIONS)])
    assert applied.exit_code == 0, applied.output
    page = client.get("/api/v1/sync/changes", headers=headers).json
    assert len(page["changes"]) == 1
    assert page["changes"][0]["record"]["id"] == kit_id
    assert page["changes"][0]["record"]["name"] == "Existing"
    assert page["changes"][0]["record"]["revision"] == 1


def test_sync_push_is_atomic_owner_scoped_and_idempotent(migrated_postgres):
    app = migrated_postgres
    with app.app_context(), db.session.begin():
        users = [
            User(email=f"sync-push-{n}@example.invalid", password_hash="synthetic")
            for n in range(2)
        ]
        db.session.add_all(users)
        db.session.flush()
        owner, outsider = [
            {"Authorization": f"Bearer {issue_session(user.id).access_token}"}
            for user in users
        ]
    client = app.test_client()
    push, feed = "/api/v1/sync/push", "/api/v1/sync/changes"
    kit_id, stage_id, journal_id, session_id, expense_id = [
        f"{n:08x}-8437-4a01-95e4-feedface1234" for n in range(1, 6)
    ]

    def operation(n, entity, record_id, action, **fields):
        return {
            "operationId": f"{n:08x}-8437-4a01-95e4-feedfaceaabb",
            "entity": entity,
            "recordId": record_id,
            "action": action,
            **fields,
        }

    kit = operation(
        1,
        "kit",
        kit_id,
        "create",
        values={
            "name": "Synthetic kit",
            "grade": "HG",
            "status": "BUILDING",
        },
    )
    stage = operation(
        2,
        "buildStage",
        stage_id,
        "create",
        parentKitId=kit_id,
        values={"template": "ARMOR", "state": "TODO", "position": 0},
    )
    journal = operation(
        3,
        "buildLogEntry",
        journal_id,
        "create",
        parentKitId=kit_id,
        values={"loggedAt": "2026-12-05T20:00:00Z", "body": "Fitted panels."},
    )
    session = operation(
        4,
        "buildSession",
        session_id,
        "create",
        parentKitId=kit_id,
        values={
            "startedAt": "2026-12-05T20:00:00Z",
            "endedAt": "2026-12-05T20:30:00Z",
            "durationMs": 1400000,
        },
    )
    expense = operation(
        5,
        "expense",
        expense_id,
        "create",
        values={
            "kitId": kit_id,
            "category": "TOOL",
            "amount": 190000,
            "date": "2026-12-05",
        },
    )

    def submit(*operations, headers=owner):
        return client.post(push, headers=headers, json={"operations": list(operations)})

    assert client.post(push, json={"operations": [kit]}).status_code == 401
    assert submit(kit, kit).status_code == 422
    assert client.get(feed, headers=owner).json["changes"] == []

    batch = [kit, stage, journal, session, expense]
    first = submit(*batch)
    assert first.status_code == 200
    assert first.headers["Cache-Control"] == "no-store"
    assert [result["outcome"] for result in first.json["results"]] == ["applied"] * 5
    assert [result["revision"] for result in first.json["results"]] == [1] * 5
    replay = submit(*batch)
    assert [result["outcome"] for result in replay.json["results"]] == ["replayed"] * 5
    all_changes = client.get(feed, headers=owner).json
    assert [event["entity"] for event in all_changes["changes"]] == [
        "kit",
        "buildStage",
        "buildLogEntry",
        "buildSession",
        "expense",
    ]
    assert (
        submit({**kit, "values": {**kit["values"], "name": "Altered"}}).status_code
        == 409
    )

    update = operation(
        6, "kit", kit_id, "update", expectedRevision=1, values={"status": "COMPLETED"}
    )
    stale = operation(
        7,
        "expense",
        expense_id,
        "update",
        expectedRevision=8,
        values={"amount": 200000},
    )
    assert submit(update, stale).status_code == 409
    assert (
        client.get(f"/api/v1/kits/{kit_id}", headers=owner).json["status"] == "BUILDING"
    )
    incremental = f"{feed}?cursor={all_changes['nextCursor']}"
    assert client.get(incremental, headers=owner).json["changes"] == []
    assert submit(update, headers=outsider).status_code == 404
    completed = submit(update)
    assert completed.json["results"][0]["outcome"] == "applied"
    assert completed.json["results"][0]["revision"] == 2
    assert submit(update).json["results"][0]["outcome"] == "replayed"

    delete = operation(8, "kit", kit_id, "delete", expectedRevision=2)
    assert submit(delete).json["results"][0]["revision"] == 3
    assert submit(delete).json["results"][0]["outcome"] == "replayed"
    assert client.get(f"/api/v1/kits/{kit_id}", headers=owner).status_code == 404
    retained = client.get(f"/api/v1/expenses/{expense_id}", headers=owner).json
    assert retained["revision"] == 2 and retained["kitId"] is None
