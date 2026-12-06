import os
from pathlib import Path
from uuid import UUID

import pytest
from sqlalchemy import inspect, text
from sqlalchemy.engine import make_url
from sqlalchemy.exc import IntegrityError

from app import create_app
from app.models import User, db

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


def test_postgres_migrations_and_user_constraints():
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

    app = create_app({"DATABASE_URL": url})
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
            == "0001_users"
        )
        db.session.rollback()
        migration("downgrade", "base")
