"""Stored data of every release stays readable: an update must never lose alarms or paired devices.

tests/fixtures/storage/ holds the data as each release stored it, never edited afterwards. A change to the stored data
raises the store's version and migrates the older data; these tests then read the old fixtures through the migration
(docs/technical/principles.md#an-alarm-may-save-a-life).
"""

import json
from dataclasses import asdict
from pathlib import Path

import pytest

from custom_components.avertly.alarms import Alarm, Counts
from custom_components.avertly.installations import Installation

FIXTURES = sorted((Path(__file__).parent / "fixtures/storage").glob("*.json"))


@pytest.mark.parametrize("fixture", FIXTURES, ids=lambda path: path.stem)
def test_stored_alarms_are_read_unchanged(fixture: Path) -> None:
    stored = json.loads(fixture.read_text(encoding="utf-8"))["avertly/alarms"]
    assert [Alarm.from_store(a).to_store() for a in stored["alarms"]] == stored["alarms"]
    assert asdict(Counts(**stored["counts"])) == stored["counts"]


@pytest.mark.parametrize("fixture", FIXTURES, ids=lambda path: path.stem)
def test_stored_devices_are_read_unchanged(fixture: Path) -> None:
    stored = json.loads(fixture.read_text(encoding="utf-8"))["avertly/installations"]
    assert [Installation.from_store(i).to_store() for i in stored["installations"]] == stored["installations"]
