"""Shared fixtures conform to spec/openapi.yaml."""

import importlib.util
import json
import re
from pathlib import Path

import pytest
import yaml
from jsonschema import Draft202012Validator
from referencing import Registry
from referencing.jsonschema import DRAFT202012

from custom_components.avertly.const import AlarmColor, BuiltInSound

ROOT = Path(__file__).parents[1]
SPEC = yaml.safe_load((ROOT / "spec/openapi.yaml").read_text(encoding="utf-8"))
REGISTRY = Registry().with_resource("spec", DRAFT202012.create_resource(SPEC))
SCHEMA_REF = "#/components/schemas/"


def load(name: str) -> list[dict]:
    data = json.loads((ROOT / "spec/fixtures" / name).read_text(encoding="utf-8"))
    return data["vectors" if "vectors" in data else "examples"]


VALID_VECTORS = [v for v in load("envelope.json") if v["expect"] == "ok"]
EXAMPLES = load("examples.json")


def validator(name: str) -> Draft202012Validator:
    return Draft202012Validator({"$ref": f"spec{SCHEMA_REF}{name}"}, registry=REGISTRY)


def body_schemas() -> set[str]:
    """Schemas used as request or response bodies, plus the push messages."""
    names = {"PushEnvelope"} | {
        ref["$ref"].removeprefix(SCHEMA_REF) for ref in SPEC["components"]["schemas"]["PushPayload"]["oneOf"]
    }
    responses = SPEC["components"]["responses"]
    for path in SPEC["paths"].values():
        for operation in path.values():
            if not isinstance(operation, dict):
                continue
            bodies = [operation.get("requestBody", {}), *operation.get("responses", {}).values()]
            for body in bodies:
                if "$ref" in body:
                    body = responses[body["$ref"].rsplit("/", 1)[1]]
                for media in body.get("content", {}).values():
                    ref = media["schema"].get("$ref", "")
                    if ref.startswith(SCHEMA_REF):
                        names.add(ref.removeprefix(SCHEMA_REF))
    return names


@pytest.mark.parametrize("vector", VALID_VECTORS, ids=lambda v: v["name"])
def test_vectors_match_spec(vector: dict) -> None:
    validator("PushEnvelope").validate(vector["envelope"])
    validator("PushPayload").validate(json.loads(vector["plaintext"]))


@pytest.mark.parametrize("example", EXAMPLES, ids=lambda e: e["name"])
def test_examples_match_spec(example: dict) -> None:
    validator(example["schema"]).validate(example["value"])


def test_every_body_has_an_example() -> None:
    assert body_schemas() - {e["schema"] for e in EXAMPLES} == set()


def test_alarm_colors_agree() -> None:
    """Every color the spec names is offered by the integration and has a palette in the app."""
    spec = SPEC["components"]["schemas"]["AlarmColor"]["enum"]
    app = re.findall(
        r'^\s+"([a-z-]+)" to$',
        (ROOT / "android/app/src/main/kotlin/de/rimuru/avertly/ui/common/AlarmColors.kt").read_text(encoding="utf-8"),
        re.MULTILINE,
    )
    assert [*AlarmColor] == spec
    assert app == spec


def test_built_in_sounds_agree() -> None:
    """The integration offers and the app knows exactly the sounds the spec names, in the same order."""
    spec = SPEC["components"]["schemas"]["BuiltInSound"]["enum"]
    app = re.findall(
        r'^\s+[A-Z_]+\("([a-z_]+)"\),$',
        (ROOT / "android/app/src/main/kotlin/de/rimuru/avertly/domain/alarm/AlarmSound.kt").read_text(encoding="utf-8"),
        re.MULTILINE,
    )
    assert [*BuiltInSound] == spec
    assert app == spec


def test_envelope_vectors_match_their_generator() -> None:
    """spec/fixtures/envelope.json is what generate.py writes, so a hand edit or a stale file can't slip in."""
    spec = importlib.util.spec_from_file_location("generate", ROOT / "spec/fixtures/generate.py")
    generate = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(generate)
    assert json.loads((ROOT / "spec/fixtures/envelope.json").read_text(encoding="utf-8")) == generate.build()
