from logging.config import fileConfig

from alembic import context
from flask import current_app

config = context.config
fileConfig(config.config_file_name)
migration = current_app.extensions["migrate"]
engine = migration.db.engine
options = {"target_metadata": migration.db.metadata, **migration.configure_args}


def migrate() -> None:
    with context.begin_transaction():
        context.run_migrations()


if context.is_offline_mode():
    context.configure(dialect_name=engine.dialect.name, literal_binds=True, **options)
    migrate()
else:
    with engine.connect() as connection:
        context.configure(connection=connection, **options)
        migrate()
