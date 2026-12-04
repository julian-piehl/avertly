"""Push messages against spec/fixtures/examples.json and the size limit."""

import json
from pathlib import Path

import pytest

from custom_components.avertly.crypto import MAX_PLAINTEXT
from custom_components.avertly.messages import AlarmContent, alarm_message, ended_message

EXAMPLES = {
    e["schema"]: e["value"]
    for e in json.loads((Path(__file__).parents[1] / "spec/fixtures/examples.json").read_text(encoding="utf-8"))[
        "examples"
    ]
}


def test_alarm_matches_example() -> None:
    example = EXAMPLES["AlarmMessage"]
    message = alarm_message(AlarmContent(**example["data"]), id=example["id"], ts=example["ts"])
    assert message.as_dict() == example


def test_ended_matches_example() -> None:
    example = EXAMPLES["EndedMessage"]
    assert ended_message(example["data"]["alarm_id"], id=example["id"], ts=example["ts"]).as_dict() == example


def content(text: str | None, title: str = "Fire alarm") -> AlarmContent:
    return AlarmContent(alarm_id="A" * 22, alarm_type="prototype", level="emergency", title=title, started=0, text=text)


@pytest.mark.parametrize(
    "unit", ["x", '"', "\\", "\n", "ü", "🔔"], ids=["ascii", "quote", "backslash", "newline", "umlaut", "emoji"]
)
def test_long_text_is_shortened(unit: str) -> None:
    message = alarm_message(content(unit * 2000))
    size = len(message.encode())
    assert MAX_PLAINTEXT - 8 <= size <= MAX_PLAINTEXT  # longest prefix that fits
    assert message.data["text"].endswith("…")
    assert message.data["title"] == "Fire alarm"


def test_short_text_untouched() -> None:
    assert alarm_message(content("Kitchen")).data["text"] == "Kitchen"


def test_title_too_long() -> None:
    with pytest.raises(ValueError):
        alarm_message(content(None, title="x" * MAX_PLAINTEXT))
