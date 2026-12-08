"""Reconcile the dedicated local photo store with committed metadata."""

from itertools import batched

import click
from flask import current_app
from flask.cli import with_appcontext
from sqlalchemy import select, text

from app.models import CloudKitPhoto, db

PHOTO_LOCK_SQL = "hashtext('nubmark:local-photo-storage')"


def lock_photo_upload() -> None:
    db.session.execute(text(f"SELECT pg_advisory_xact_lock_shared({PHOTO_LOCK_SQL})"))


@click.command("reconcile-photos")
@click.option(
    "--apply", is_flag=True, help="Remove local files without active references."
)
@with_appcontext
def reconcile_photos(apply: bool) -> None:
    store = current_app.extensions.get("local_photo_store")
    if store is None or "sqlalchemy" not in current_app.extensions:
        raise click.ClickException(
            "Configure PostgreSQL and a dedicated local photo directory."
        )

    total = 0
    with db.session.begin():
        # A writer holds a shared lock from before staging until its commit or rollback.
        db.session.execute(text(f"SELECT pg_advisory_xact_lock({PHOTO_LOCK_SQL})"))
        for keys in batched(store.keys(), 250):
            active = set(
                db.session.scalars(
                    select(CloudKitPhoto.object_key).where(
                        CloudKitPhoto.object_key.in_(keys),
                        CloudKitPhoto.deleted_at.is_(None),
                    )
                )
            )
            for key in set(keys) - active:
                total += 1
                if apply:
                    store.delete(key)
        staging = store.abandoned_staging_files()
        if apply:
            for file in staging:
                file.unlink(missing_ok=True)
    action = "Removed" if apply else "Found"
    click.echo(
        f"{action} {total} unreferenced photo set(s) and "
        f"{len(staging)} staging file(s)."
    )
