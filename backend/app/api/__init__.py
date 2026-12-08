from flask import Blueprint, abort

from app.readiness import database_is_ready

api = Blueprint("api", __name__)


@api.get("/health")
def health() -> dict[str, str]:
    """Liveness only; database readiness is not checked."""
    return {"status": "ok"}


@api.get("/ready")
def ready() -> dict[str, str]:
    if not database_is_ready():
        abort(503)
    return {"status": "ok"}
