"""Every text in English and German, with the same placeholders."""

import json
import re
from pathlib import Path

from custom_components.avertly.const import SELF_TEST_CHECKS

TRANSLATIONS = Path(__file__).parent.parent / "custom_components" / "avertly" / "translations"


def flatten(data: dict, prefix: str = "") -> dict[str, str]:
    texts = {}
    for key, value in data.items():
        if isinstance(value, dict):
            texts |= flatten(value, f"{prefix}{key}.")
        else:
            texts[f"{prefix}{key}"] = value
    return texts


def test_english_and_german_match() -> None:
    en, de = (flatten(json.loads((TRANSLATIONS / f"{lang}.json").read_text())) for lang in ("en", "de"))
    assert sorted(en.keys() - de.keys()) == [], "missing in German"
    assert sorted(de.keys() - en.keys()) == [], "only in German"
    placeholders = re.compile(r"\{(\w+)\}")
    differ = [k for k in en if set(placeholders.findall(en[k])) != set(placeholders.findall(de[k]))]
    assert differ == [], "placeholders differ"


def test_every_self_test_check_has_its_own_issue_text() -> None:
    issues = json.loads((TRANSLATIONS / "en.json").read_text())["issues"]
    assert [check for check in SELF_TEST_CHECKS if check not in issues] == []
