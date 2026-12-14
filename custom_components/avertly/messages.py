"""Push messages, written after spec/openapi.yaml and checked against spec/fixtures/examples.json."""

import json
import secrets
import time
from dataclasses import asdict, dataclass, field, replace
from typing import Any

from .const import RINGING_LEVELS, AlarmColor, Level
from .crypto import MAX_PLAINTEXT, b64encode

ID_SIZE = 16
ELLIPSIS = "…"


def new_id() -> str:
    """Random 16-byte ID, base64url."""
    return b64encode(secrets.token_bytes(ID_SIZE))


def _without_none(data: dict[str, Any]) -> dict[str, Any]:
    return {k: v for k, v in data.items() if v is not None}


@dataclass(frozen=True, slots=True, kw_only=True)
class AlarmContent:
    """Data of an `alarm` message."""

    alarm_id: str
    alarm_type: str
    level: Level
    title: str
    started: int
    text: str | None = None
    auto_end_after: int | None = None
    icon: str | None = None
    color: AlarmColor | None = None
    sound: str | None = None
    ring_for: int | None = None

    def __post_init__(self) -> None:
        # Only ringing levels choose a sound and ring time; info rings once through its channel
        if self.level not in RINGING_LEVELS:
            object.__setattr__(self, "sound", None)
            object.__setattr__(self, "ring_for", None)

    def as_dict(self) -> dict[str, Any]:
        return _without_none(asdict(self))


@dataclass(frozen=True, slots=True, kw_only=True)
class PushMessage:
    """Decrypted push payload."""

    type: str
    data: dict[str, Any]
    id: str = field(default_factory=new_id)
    ts: int = field(default_factory=lambda: int(time.time()))

    def as_dict(self) -> dict[str, Any]:
        return {"type": self.type, "id": self.id, "ts": self.ts, "data": self.data}

    def encode(self) -> bytes:
        """Compact UTF-8 JSON."""
        return json.dumps(self.as_dict(), ensure_ascii=False, separators=(",", ":")).encode()


def alarm_message(content: AlarmContent, **header: Any) -> PushMessage:
    """Alarm message; `text` is shortened to the longest prefix that fits the size limit."""

    def build(text: str | None) -> PushMessage:
        return PushMessage(type="alarm", data=replace(content, text=text).as_dict(), **header)

    def fits(message: PushMessage) -> bool:
        return len(message.encode()) <= MAX_PLAINTEXT

    if fits(message := build(content.text)):
        return message
    text = content.text or ""
    if not text or not fits(build(ELLIPSIS)):
        raise ValueError("alarm does not fit even without text")
    # Binary search over characters: JSON escaping makes byte counts unpredictable
    low, high = 0, len(text) - 1
    while low < high:
        middle = (low + high + 1) // 2
        if fits(build(text[:middle] + ELLIPSIS)):
            low = middle
        else:
            high = middle - 1
    return build(text[:low] + ELLIPSIS)


def ended_message(alarm_id: str, **header: Any) -> PushMessage:
    return PushMessage(type="ended", data={"alarm_id": alarm_id}, **header)


def acknowledged_message(alarm_id: str, device: str, **header: Any) -> PushMessage:
    return PushMessage(type="acknowledged", data={"alarm_id": alarm_id, "device": device}, **header)


def key_rotation_message(**header: Any) -> PushMessage:
    """Asks the app for a new key; carries nothing, the app gets the key through the API."""
    return PushMessage(type="key_rotation", data={}, **header)


def sounds_changed_message(**header: Any) -> PushMessage:
    """Own sounds changed; carries nothing, the app gets the list through the API."""
    return PushMessage(type="sounds_changed", data={}, **header)


def check_message(check_id: str, **header: Any) -> PushMessage:
    """The silent end-to-end test; the app answers with its self-test report carrying `check_id`."""
    return PushMessage(type="check", data={"check_id": check_id}, **header)


def pairing_message(code: str, **header: Any) -> PushMessage:
    return PushMessage(type="pairing", data={"code": code}, **header)
