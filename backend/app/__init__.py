from collections.abc import Mapping
from pathlib import Path
from typing import Any
from uuid import uuid4

from flask import Flask, Response, g
from flask_migrate import Migrate
from sqlalchemy.engine import make_url
from sqlalchemy.exc import ArgumentError

from app.api import api
from app.auth.routes import auth
from app.errors import register_error_handlers
from app.expenses.routes import expenses
from app.kits.build_routes import build_records
from app.kits.photo_routes import kit_photos
from app.kits.routes import kits
from app.models import db
from app.storage.photos import LocalPhotoStore
from app.storage.reconcile import reconcile_photos
from app.sync.routes import sync

migrate = Migrate(render_as_batch=False)


def create_app(test_config: Mapping[str, Any] | None = None) -> Flask:
    app = Flask(__name__, static_folder=None)
    app.config.from_mapping(MAX_CONTENT_LENGTH=1024 * 1024)
    app.config.from_prefixed_env(prefix="NUBMARK")
    if test_config is not None:
        app.config.update(test_config)

    if database_url := app.config.get("DATABASE_URL"):
        try:
            url = make_url(database_url)
        except ArgumentError:
            raise ValueError(
                "NUBMARK_DATABASE_URL is not a valid database URL."
            ) from None
        if url.drivername == "postgresql":
            url = url.set(drivername="postgresql+psycopg")
        if url.drivername != "postgresql+psycopg":
            raise ValueError("NUBMARK_DATABASE_URL must use PostgreSQL with psycopg.")
        app.config["SQLALCHEMY_DATABASE_URI"] = url
        app.config.setdefault(
            "SQLALCHEMY_ENGINE_OPTIONS",
            {"connect_args": {"connect_timeout": 3}, "hide_parameters": True},
        )
        db.init_app(app)
        migrate.init_app(app, db)

    if photo_root := app.config.get("PHOTO_ROOT"):
        app.extensions["local_photo_store"] = LocalPhotoStore(Path(photo_root))

    @app.before_request
    def assign_request_id() -> None:
        g.request_id = str(uuid4())

    @app.after_request
    def include_request_id(response: Response) -> Response:
        response.headers["X-Request-ID"] = g.request_id
        return response

    register_error_handlers(app)
    app.register_blueprint(api, url_prefix="/api/v1")
    app.register_blueprint(auth, url_prefix="/api/v1/auth")
    app.register_blueprint(kits, url_prefix="/api/v1/kits")
    app.register_blueprint(build_records, url_prefix="/api/v1/kits")
    app.register_blueprint(expenses, url_prefix="/api/v1/expenses")
    app.register_blueprint(kit_photos, url_prefix="/api/v1/kits")
    app.cli.add_command(reconcile_photos)
    app.register_blueprint(sync, url_prefix="/api/v1/sync")
    return app
