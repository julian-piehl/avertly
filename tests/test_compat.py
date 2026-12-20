"""The integration still reads what older apps send: the protocol examples kept per version in spec/fixtures/compat/.

See docs/technical/development/releases.md#compatible-in-both-directions; dev/release.py keeps and removes the copies.
"""

import json
from pathlib import Path

import pytest

from custom_components.avertly.api import (
    END_SCHEMA,
    KEY_CONFIRM_SCHEMA,
    PAIRING_CONFIRMATION_SCHEMA,
    REGISTRATION_SCHEMA,
    SELF_TEST_SCHEMA,
    STATUS_SCHEMA,
    TEST_ALARM_SCHEMA,
)

COMPAT = Path(__file__).parents[1] / "spec/fixtures/compat"
# The bodies the app sends, by spec schema
SCHEMAS = {
    "InstallationRegistration": REGISTRATION_SCHEMA,
    "PairingConfirmation": PAIRING_CONFIRMATION_SCHEMA,
    "KeyConfirmation": KEY_CONFIRM_SCHEMA,
    "SelfTestReport": SELF_TEST_SCHEMA,
    "StatusReport": STATUS_SCHEMA,
    "TestAlarmRequest": TEST_ALARM_SCHEMA,
    "EndRequest": END_SCHEMA,
}
OLD_REQUESTS = [
    pytest.param(example, id=f"{path.parent.name}-{example['name']}")
    for path in sorted(COMPAT.glob("*/examples.json"))
    for example in json.loads(path.read_text(encoding="utf-8"))["examples"]
    if example["schema"] in SCHEMAS
]


@pytest.mark.parametrize("example", OLD_REQUESTS)
def test_old_requests_are_read(example: dict) -> None:
    SCHEMAS[example["schema"]](example["value"])
