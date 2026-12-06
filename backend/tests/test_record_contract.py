from datetime import date, datetime
from pathlib import Path

import pytest
import yaml
from jsonschema import Draft202012Validator, FormatChecker

from app import create_app

DOCUMENT = yaml.safe_load(
    (Path(__file__).resolve().parents[2] / "docs" / "openapi.yaml").read_text()
)
SCHEMAS = DOCUMENT["components"]["schemas"]
CHECKER = FormatChecker()
KIT_ID = "71b360c0-9a93-4bc1-9163-2267c0d80d92"
RECORD_ID = "dd482add-638e-4017-9586-ead89c2b2cca"
NOW = "2026-12-06T10:00:00Z"
METADATA = {"id": RECORD_ID, "revision": 1, "createdAt": NOW, "updatedAt": NOW}
RECORDS = {
    "KitRecord": {
        "id": KIT_ID,
        "name": "Sample model",
        "grade": "HG",
        "status": "BACKLOG",
    },
    "BuildStageRecord": {
        "kitId": KIT_ID,
        "template": "ARMOR",
        "position": 2,
        "state": "SKIPPED",
    },
    "BuildLogEntryRecord": {"kitId": KIT_ID, "loggedAt": NOW, "body": "Fitted panels."},
    "BuildSessionRecord": {
        "kitId": KIT_ID,
        "startedAt": NOW,
        "endedAt": "2026-12-06T10:22:00Z",
        "durationMs": 1295000,
    },
    "ExpenseRecord": {
        "kitId": None,
        "category": "TOOL",
        "amount": 150000,
        "date": "2026-12-06",
    },
    "KitPhotoRecord": {"kitId": KIT_ID, "type": "WIP", "entryId": None},
}


@CHECKER.checks("date-time", raises=ValueError)
def date_time(value):
    return isinstance(value, str) and datetime.fromisoformat(value).tzinfo is not None


@CHECKER.checks("date", raises=ValueError)
def date_string(value):
    return isinstance(value, str) and date.fromisoformat(value).isoformat() == value


def validator(name):
    return Draft202012Validator(
        {"$ref": f"#/components/schemas/{name}", "components": DOCUMENT["components"]},
        format_checker=CHECKER,
    )


def test_draft_components_are_valid_without_advertising_unimplemented_routes():
    assert set(DOCUMENT["paths"]) == {
        rule.rule.replace("<kit_id>", "{kit_id}")
        .replace("<any(stage, journal, session):kind>", "{kind}")
        .replace("<record_id>", "{record_id}")
        .replace("<expense_id>", "{expense_id}")
        .replace("<photo_id>", "{photo_id}")
        for rule in create_app().url_map.iter_rules()
    }
    for schema in SCHEMAS.values():
        Draft202012Validator.check_schema(schema)


@pytest.mark.parametrize(("name", "fields"), RECORDS.items())
def test_record_accepts_the_documented_android_fields(name, fields):
    validator(name).validate({**METADATA, **fields})


@pytest.mark.parametrize(
    ("name", "change"),
    [
        ("KitRecord", {"id": KIT_ID.upper()}),
        ("KitRecord", {"id": "1-2-3-4-5"}),
        ("KitRecord", {"name": "  "}),
        ("KitRecord", {"ownerId": RECORD_ID}),
        ("KitRecord", {"pricePaid": 150000}),
        ("KitRecord", {"revision": 0}),
        ("KitRecord", {"revision": 1 << 63}),
        ("KitRecord", {"updatedAt": "2026-12-06T10:00:00+01:00"}),
        ("KitRecord", {"updatedAt": "2026-02-30T10:00:00Z"}),
        ("BuildStageRecord", {"position": -1}),
        ("BuildStageRecord", {"state": "FINISHED"}),
        ("BuildLogEntryRecord", {"body": ""}),
        ("BuildSessionRecord", {"durationMs": -1}),
        ("ExpenseRecord", {"amount": 150000.5}),
        ("ExpenseRecord", {"amount": 1 << 63}),
        ("ExpenseRecord", {"date": NOW}),
        ("KitPhotoRecord", {"relativePath": "kit-photos/image.jpg"}),
        ("KitPhotoRecord", {"objectKey": "private/example.jpg"}),
    ],
)
def test_record_rejects_incompatible_payloads(name, change):
    assert not validator(name).is_valid({**METADATA, **RECORDS[name], **change})


def test_tombstone_keeps_only_identity_revision_and_deletion_time():
    tombstone = {"entity": "kit", "id": KIT_ID, "revision": 2, "deletedAt": NOW}
    schema = validator("SyncTombstone")
    schema.validate(tombstone)
    assert not schema.is_valid({**tombstone, "ownerId": RECORD_ID})
    assert not schema.is_valid({**tombstone, "entity": "user"})


def test_auth_path_items_map_to_the_planned_operations():
    path_items = DOCUMENT["components"]["pathItems"]
    assert path_items["AuthMe"]["get"]["operationId"] == "getCurrentAccount"
    assert {
        item["post"]["operationId"] for item in path_items.values() if "post" in item
    } == {
        "register",
        "login",
        "refresh",
        "logout",
    }
    assert path_items["AuthMe"]["get"]["security"] == [{"AuthAccessToken": []}]
    assert "content" not in path_items["AuthLogout"]["post"]["responses"]["204"]


@pytest.mark.parametrize(
    ("name", "valid", "invalid"),
    [
        (
            "AuthRegistration",
            {"email": "fixture@example.invalid", "password": "x" * 15},
            {"password": "x" * 14},
        ),
        (
            "AuthLogin",
            {"email": "fixture@example.invalid", "password": "x"},
            {"password": "x" * 129},
        ),
        (
            "AuthRefreshCredential",
            {"refreshToken": "A" * 43},
            {"refreshToken": "A" * 42 + "="},
        ),
        (
            "AuthAccount",
            {"id": RECORD_ID, "email": "fixture@example.invalid", "createdAt": NOW},
            {"passwordHash": "x"},
        ),
        (
            "AuthTokenPair",
            {
                "tokenType": "Bearer",
                "accessToken": "A" * 43,
                "expiresIn": 900,
                "refreshToken": "B" * 43,
            },
            {"expiresIn": 901},
        ),
    ],
)
def test_auth_payloads(name, valid, invalid):
    schema = validator(name)
    schema.validate(valid)
    assert not schema.is_valid({**valid, **invalid})
    assert not schema.is_valid({**valid, "userId": RECORD_ID})


def test_kit_mutation_contract_rejects_server_and_attachment_fields():
    new = {"id": KIT_ID, **RECORDS["KitRecord"]}
    validator("KitCreate").validate(new)
    validator("KitPatch").validate({"targetPrice": 120000, "notes": None})
    for key, value in {
        "ownerId": RECORD_ID,
        "revision": 1,
        "coverPhotoId": RECORD_ID,
    }.items():
        assert not validator("KitCreate").is_valid({**new, key: value})
        if key != "coverPhotoId":
            assert not validator("KitPatch").is_valid({key: value})
    validator("KitPatch").validate({"coverPhotoId": RECORD_ID})
    assert not validator("KitPatch").is_valid({})


def test_build_record_contract_requires_kind_specific_fields_and_path_owned_parent():
    create = validator("BuildRecordCreate")
    patch = validator("BuildRecordPatch")
    create.validate(
        {"id": RECORD_ID, "template": "FRAME", "position": 1, "state": "TODO"}
    )
    assert not create.is_valid({"id": RECORD_ID, "kitId": KIT_ID, "position": 1})
    patch.validate({"state": "SKIPPED"})
    assert not patch.is_valid({"revision": 2})


def test_sync_change_contract_matches_topic_and_excludes_private_fields():
    feed = validator("SyncChange")
    kit = {**METADATA, **RECORDS["KitRecord"]}
    feed.validate({"entity": "kit", "record": kit})
    feed.validate({"entity": "kit", "id": KIT_ID, "revision": 2, "deletedAt": NOW})
    assert not feed.is_valid({"entity": "expense", "record": kit})
    assert not feed.is_valid({"entity": "kit", "record": {**kit, "ownerId": RECORD_ID}})


def test_draft_sync_push_contract_checks_owner_scope_actions_and_versions():
    request = validator("DraftSyncPushRequest")
    operation = {
        "operationId": RECORD_ID,
        "entity": "kit",
        "recordId": KIT_ID,
        "action": "create",
        "values": {"name": "Model", "grade": "HG", "status": "BACKLOG"},
    }
    request.validate({"operations": [operation]})
    for change in [
        {"ownerId": RECORD_ID},
        {"parentKitId": KIT_ID},
        {"expectedRevision": 1},
        {"values": {"revision": 1, "name": "Model"}},
    ]:
        assert not request.is_valid({"operations": [{**operation, **change}]})
    assert not request.is_valid({"operations": [operation] * 51})
    stage = {
        **operation,
        "entity": "buildStage",
        "parentKitId": KIT_ID,
        "values": {"template": "ARMOR", "state": "TODO", "position": 1},
    }
    request.validate({"operations": [stage]})
    assert not request.is_valid({"operations": [{**stage, "parentKitId": None}]})
    assert not request.is_valid(
        {"operations": [{**stage, "values": {"name": "Missing fields"}}]}
    )
    update = {
        **stage,
        "action": "update",
        "expectedRevision": 2,
        "values": {"state": "DONE"},
    }
    request.validate({"operations": [update]})
    assert not request.is_valid({"operations": [{**update, "expectedRevision": 0}]})
    delete = {key: value for key, value in update.items() if key != "values"}
    request.validate({"operations": [{**delete, "action": "delete"}]})
