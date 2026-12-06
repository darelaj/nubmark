from alembic.runtime.migration import MigrationContext
from alembic.script import ScriptDirectory
from alembic.util import CommandError
from flask import current_app
from sqlalchemy import text
from sqlalchemy.exc import SQLAlchemyError

from app.models import db


def database_is_ready() -> bool:
    migration = current_app.extensions.get("migrate")
    if migration is None:
        return False

    try:
        scripts = ScriptDirectory.from_config(migration.migrate.get_config())
        expected = set(scripts.get_heads())
        with db.engine.begin() as connection:
            connection.execute(text("SET LOCAL statement_timeout = 3000"))
            actual = set(MigrationContext.configure(connection).get_current_heads())
    except (CommandError, SQLAlchemyError):
        return False

    return bool(expected) and actual == expected
