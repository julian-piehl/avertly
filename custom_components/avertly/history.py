"""What happened with each device lately, for bug reports (docs/technical/security.md#bug-reports).

Kept in memory and small: the last entries per device and the last integration errors, gone with a restart.
Entries name alarms by ID and type only, never titles, texts, people or device names.
"""

from __future__ import annotations

import logging
import time
import traceback
from collections import deque
from dataclasses import dataclass
from pathlib import Path
from types import TracebackType
from typing import Any

from homeassistant.exceptions import HomeAssistantError

# About 20 KB per device; HA's own error list keeps 50
PER_DEVICE = 200
ERRORS = 50
# Innermost frames of an error's traceback
FRAMES = 8

# The device a log record concerns: `_LOGGER.warning(..., extra={INSTALLATION: installation_id})`
INSTALLATION = "avertly_installation"
_PACKAGE = __name__.rpartition(".")[0]
_FOLDER = str(Path(__file__).parent)


@dataclass(frozen=True, slots=True)
class Entry:
    ts: int
    kind: str
    # Not `text`, which diagnostics redact as an alarm's text
    detail: str

    def as_dict(self) -> dict[str, Any]:
        return {"ts": self.ts, "kind": self.kind, "detail": self.detail}


@dataclass(frozen=True, slots=True)
class Error:
    """A warning or error the integration logged; `installation_id` when it concerns one device."""

    entry: Entry
    installation_id: str | None


class History:
    def __init__(self) -> None:
        self._devices: dict[str, deque[Entry]] = {}
        self._errors: deque[Error] = deque(maxlen=ERRORS)

    def add(self, installation_id: str, kind: str, detail: str) -> None:
        self._devices.setdefault(installation_id, deque(maxlen=PER_DEVICE)).append(
            Entry(int(time.time()), kind, detail)
        )

    def add_error(self, entry: Entry, installation_id: str | None) -> None:
        self._errors.append(Error(entry, installation_id))

    def of(self, installation_id: str) -> list[Entry]:
        """The device's entries and the errors that concern it, oldest first."""
        errors = [e.entry for e in self._errors if e.installation_id == installation_id]
        return sorted([*self._devices.get(installation_id, ()), *errors], key=lambda e: e.ts)

    @property
    def errors(self) -> list[Error]:
        return list(self._errors)

    def forget(self, installation_id: str) -> None:
        self._devices.pop(installation_id, None)
        self._errors = deque((e for e in self._errors if e.installation_id != installation_id), maxlen=ERRORS)


def describe(err: BaseException) -> str:
    """Type and translation key, without the message, which may name devices or people."""
    key = err.translation_key if isinstance(err, HomeAssistantError) else None
    return f"{type(err).__name__}({key})" if key else type(err).__name__


def _frames(tb: TracebackType | None) -> str:
    frames = traceback.extract_tb(tb)[-FRAMES:]
    return " ← ".join(f"{Path(f.filename).name}:{f.lineno} {f.name}" for f in reversed(frames))


def _ours(record: logging.LogRecord) -> bool:
    if record.name == _PACKAGE or record.name.startswith(f"{_PACKAGE}."):
        return True
    # An error nothing caught, logged by HA, e.g. in a task of ours
    tb = record.exc_info[2] if record.exc_info else None
    return any(f.filename.startswith(_FOLDER) for f in traceback.extract_tb(tb))


class ErrorCollector(logging.Handler):
    """Warnings and errors of the integration, also those HA logs for it, with message templates instead of
    their values: a value may be a device's or person's name."""

    def __init__(self, history: History) -> None:
        super().__init__(logging.WARNING)
        self.history = history

    def emit(self, record: logging.LogRecord) -> None:
        try:
            if not _ours(record):
                return
            args = record.args if isinstance(record.args, tuple) else ()
            values = tuple(describe(a) if isinstance(a, BaseException) else "…" for a in args)
            try:
                text = str(record.msg) % values if values else str(record.msg)
            except TypeError, ValueError:
                text = str(record.msg)
            if record.exc_info and record.exc_info[1] is not None:
                text += f" | {describe(record.exc_info[1])} at {_frames(record.exc_info[2])}"
            entry = Entry(int(record.created), record.levelname.lower(), text)
            self.history.add_error(entry, getattr(record, INSTALLATION, None))
        except Exception:
            self.handleError(record)


def async_collect_errors(history: History) -> ErrorCollector:
    """Starts collecting; the handler stays on the root logger until removed."""
    collector = ErrorCollector(history)
    logging.getLogger().addHandler(collector)
    return collector
