"""Run Android JVM contract tests against a disposable loopback Flask backend."""

import os
import subprocess
import sys
from datetime import UTC, datetime, timedelta
from pathlib import Path
from tempfile import TemporaryDirectory
from threading import Thread

from flask import Flask, abort, request
from sqlalchemy import update
from sqlalchemy.engine import make_url
from werkzeug.serving import make_server

from app import create_app
from app.auth.sessions import authenticated_user_id, token_digest
from app.models import AuthSession, db

BACKEND = Path(__file__).resolve().parents[1]
DEFAULT_COMMAND = [
    "bash",
    "./gradlew",
    "--no-daemon",
    ":app:testDebugUnitTest",
    "--rerun",
    "--tests",
    "*CloudBackendContractTest",
]


def install_recovery_fixture(app: Flask) -> None:
    """Control only the test session on the disposable loopback server."""
    unavailable = set()

    def credential() -> str:
        return request.headers.get("Authorization", "").removeprefix("Bearer ")

    @app.before_request
    def simulate_outage() -> None:
        if request.path == "/api/v1/sync/push":
            if token_digest(credential()) in unavailable:
                abort(503)

    @app.post("/__fixture/auth/<event>")
    def session_event(event: str) -> tuple[str, int]:
        token = credential()
        owner = authenticated_user_id(token)
        digest = token_digest(token)
        if owner is None or digest is None:
            abort(401)
        if event == "expire":
            db.session.execute(
                update(AuthSession)
                .where(
                    AuthSession.user_id == owner, AuthSession.access_digest == digest
                )
                .values(access_expires_at=datetime.now(UTC) - timedelta(seconds=1))
            )
            db.session.commit()
        elif event == "unavailable":
            unavailable.add(digest)
        elif event == "available":
            unavailable.discard(digest)
        else:
            abort(404)
        return "", 204


def main() -> int:
    raw_url = os.environ.get("NUBMARK_TEST_DATABASE_URL")
    if not raw_url:
        raise SystemExit("Use tests/run-with-postgres.sh for a disposable database.")
    url = make_url(raw_url)
    socket = url.query.get("host")
    if (
        url.host
        or url.password
        or not url.database
        or not url.database.startswith("nubmark_test_")
        or not isinstance(socket, str)
        or not Path(socket).is_absolute()
    ):
        raise SystemExit("Use a disposable nubmark_test_ database on a local socket.")

    with TemporaryDirectory(prefix="nubmark-contract-") as photo_root:
        app = create_app({"DATABASE_URL": url, "PHOTO_ROOT": photo_root})
        migration = app.test_cli_runner().invoke(
            args=["db", "upgrade", "--directory", str(BACKEND / "migrations")]
        )
        if migration.exit_code:
            raise SystemExit(migration.output)
        if os.environ.get("NUBMARK_ANDROID_RECOVERY_FIXTURE") == "1":
            install_recovery_fixture(app)
        with make_server("127.0.0.1", 0, app, threaded=True) as server:
            thread = Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                env = {
                    **os.environ,
                    "NUBMARK_TEST_BACKEND_URL": f"http://127.0.0.1:{server.server_port}/",
                }
                return subprocess.run(
                    sys.argv[1:] or DEFAULT_COMMAND,
                    cwd=BACKEND.parent,
                    env=env,
                    check=False,
                ).returncode
            finally:
                server.shutdown()
                thread.join()


if __name__ == "__main__":
    raise SystemExit(main())
