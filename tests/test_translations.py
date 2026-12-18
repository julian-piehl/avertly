"""Every text in every language, with the same placeholders."""

import json
import re
from pathlib import Path

import pytest

from custom_components.avertly.const import SELF_TEST_CHECKS

TRANSLATIONS = Path(__file__).parent.parent / "custom_components" / "avertly" / "translations"
LANGUAGES = sorted(p.stem for p in TRANSLATIONS.glob("*.json") if p.stem != "en")


def load(language: str) -> dict:
    return json.loads((TRANSLATIONS / f"{language}.json").read_text(encoding="utf-8"))


def flatten(data: dict, prefix: str = "") -> dict[str, str]:
    texts = {}
    for key, value in data.items():
        if isinstance(value, dict):
            texts |= flatten(value, f"{prefix}{key}.")
        else:
            texts[f"{prefix}{key}"] = value
    return texts


@pytest.mark.parametrize("language", LANGUAGES)
def test_every_language_matches_english(language: str) -> None:
    en, other = (flatten(load(lang)) for lang in ("en", language))
    assert sorted(en.keys() - other.keys()) == [], f"missing in {language}"
    assert sorted(other.keys() - en.keys()) == [], f"only in {language}"
    placeholders = re.compile(r"\{(\w+)\}")
    differ = [k for k in en if set(placeholders.findall(en[k])) != set(placeholders.findall(other[k]))]
    assert differ == [], "placeholders differ"


@pytest.mark.parametrize("language", ["en", *LANGUAGES])
def test_changing_an_alarm_type_shows_the_same_form_as_adding_it(language: str) -> None:
    """HA needs every text per step and has no references for custom integrations, so the two copy each other."""
    steps = load(language)["config_subentries"]["alarm_type"]["step"]
    add, change = steps["user"], steps["reconfigure"]
    assert {k: v for k, v in add.items() if k not in ("title", "description")} == {
        k: v for k, v in change.items() if k != "title"
    }


def test_every_self_test_check_has_its_own_issue_text() -> None:
    issues = load("en")["issues"]
    assert [check for check in SELF_TEST_CHECKS if check not in issues] == []
