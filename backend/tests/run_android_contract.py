"""Run Android JVM contract tests against a disposable loopback Flask backend."""

import os
import subprocess
import sys
from pathlib import Path
from tempfile import TemporaryDirectory
from threading import Thread

from sqlalchemy.engine import make_url
from werkzeug.serving import make_server

from app import create_app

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
