"""Every text in English and German, with the same placeholders."""

import json
import re
from pathlib import Path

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
