"""The docs stay true to the code: the reference lists everything under its UI name, and links into the docs resolve."""

import json
import re
import subprocess
from pathlib import Path

import pytest
import yaml

from custom_components.avertly.const import DOMAIN, EVENT_ENDED, EVENT_NOT_DELIVERED, EVENT_STATUS, EVENT_TRIGGERED

ROOT = Path(__file__).parent.parent
INTEGRATION = ROOT / "custom_components" / DOMAIN
REFERENCE = ROOT / "docs" / "user" / "reference"
EN = json.loads((INTEGRATION / "translations" / "en.json").read_text(encoding="utf-8"))
# The device a repair issue's title starts with, which the page leaves out
DEVICE = re.compile(r"^\{device\}:? ")


def shown(text: str) -> str:
    """A text as the pages show it: placeholders as "…", messages up to their first colon or sentence end."""
    text = re.sub(r"\{\w+\}", "…", DEVICE.sub("", text))
    return re.split(r": |(?<=\.) ", text)[0]


def page(name: str) -> str:
    return (REFERENCE / name).read_text(encoding="utf-8")


def missing(text: str, expected: list[str]) -> list[str]:
    return [item for item in expected if item not in text]


def keys(file: str) -> list[str]:
    """The top-level keys of a YAML file, without the anchors HA's files define under keys starting with a dot."""
    return [key for key in yaml.safe_load((INTEGRATION / file).read_text(encoding="utf-8")) if not key.startswith(".")]


def test_actions_page_lists_every_action_and_field() -> None:
    expected = [f"`{DOMAIN}.{action}`" for action in keys("services.yaml")]
    for action in EN["services"].values():
        expected += [f"**{field['name']}**<br>`{key}`" for key, field in action["fields"].items()]
    assert missing(page("actions.md"), expected) == []


def test_reference_explains_every_error_message() -> None:
    text = page("actions.md") + page("entities.md")
    assert missing(text, [shown(error["message"]) for error in EN["exceptions"].values()]) == []


@pytest.mark.parametrize("kind", ["triggers", "conditions"])
def test_triggers_page_lists_every_trigger_and_condition(kind: str) -> None:
    text = page("triggers.md")
    expected = []
    for key, item in EN[kind].items():
        expected.append(f"**{item['name']}**<br>`{DOMAIN}.{key}`")
        expected += [f"(`{field}`)" for field in item.get("fields", {})]
    assert sorted(EN[kind]) == sorted(keys(f"{kind}.yaml"))
    assert missing(text, expected) == []


def test_triggers_page_lists_every_event() -> None:
    events = [EVENT_TRIGGERED, EVENT_STATUS, EVENT_ENDED, EVENT_NOT_DELIVERED]
    assert missing(page("triggers.md"), [f"`{event}`" for event in events]) == []


def test_entities_page_lists_every_entity() -> None:
    names = [entity["name"] for platform in EN["entity"].values() for entity in platform.values() if "name" in entity]
    # The siren is named after its alarm type, so the page calls it by its domain
    assert missing(page("entities.md"), [f"**{name}**" for name in [*names, "Siren"]]) == []


def test_repairs_page_lists_every_repair_issue() -> None:
    # An unknown check's issue is named after the check, so its row shows no key
    expected = [
        shown(issue["title"]) + ("" if key == "unknown_check" else f"<br>`{key}`")
        for key, issue in EN["issues"].items()
    ]
    assert missing(page("repairs.md"), expected) == []


def test_user_docs_name_only_actions_triggers_and_events_that_exist() -> None:
    known = {f"{DOMAIN}.{key}" for file in ("services.yaml", "triggers.yaml", "conditions.yaml") for key in keys(file)}
    known |= {EVENT_TRIGGERED, EVENT_STATUS, EVENT_ENDED, EVENT_NOT_DELIVERED}
    names = re.compile(rf"\b{DOMAIN}[._]alarm_[a-z_]+")
    unknown = {
        f"{path.relative_to(ROOT)}: {name}"
        for path in (ROOT / "docs" / "user").rglob("*.md")
        for name in names.findall(path.read_text(encoding="utf-8"))
        if name not in known
    }
    assert sorted(unknown) == []


def headings(page: Path) -> set[str]:
    """The anchors of a page's headings, as GitHub and the site make them."""
    anchors, fence = set(), False
    for line in page.read_text(encoding="utf-8").splitlines():
        if line.startswith("```"):
            fence = not fence
        elif not fence and (match := re.match(r"^#{1,6} (.+)$", line)):
            text = re.sub(r"[^\w\- ]", "", re.sub(r"[`*_]", "", match[1].strip().lower()))
            anchors.add(text.replace(" ", "-"))
    return anchors


def test_links_into_the_docs_from_code_and_files_resolve() -> None:
    """Code comments, tests, the spec and other files name docs pages as `docs/<path>.md#anchor`."""
    files = subprocess.run(["git", "ls-files"], cwd=ROOT, capture_output=True, text=True, check=True).stdout.split()
    link = re.compile(r"\bdocs/((?:technical|user)/[\w/.-]+?\.md)(?:#([\w-]+))?")
    broken = []
    for name in files:
        path = ROOT / name
        if (
            name.startswith("docs/")
            or not path.is_file()
            or path.suffix
            not in {".py", ".kt", ".kts", ".yaml", ".json", ".md", ".mjs", ".ts", ".astro", ".xml", ".toml"}
        ):
            continue
        for match in link.finditer(path.read_text(encoding="utf-8")):
            page = ROOT / "docs" / match[1]
            if not page.is_file() or (match[2] and match[2] not in headings(page)):
                broken.append(f"{name}: {match[0]}")
    assert broken == []
