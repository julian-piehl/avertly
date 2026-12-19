"""Diagnostics for bug reports, safe to share: no secrets, nothing about who or what alarmed.

Keys are left out entirely; key and installation IDs stay, to match the app's bug report. Alarm
titles and texts and the people are redacted, since diagnostics often end up in public issues; the
times stay, so the owner can find an alarm in their own logbook. The history per device and the
integration's errors name alarms by ID only (history.py).
"""

from __future__ import annotations

from dataclasses import asdict
from typing import Any

from homeassistant.components.diagnostics import async_redact_data
from homeassistant.core import HomeAssistant
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers.device_registry import DeviceEntry

from .alarm_types import AlarmType
from .alarms import Alarm
from .const import DOMAIN
from .devices import display_name
from .installations import Installation, InstallationManager
from .runtime import AvertlyConfigEntry

TO_REDACT = {"title", "text", "ended_by", "user_id", "people"}


async def async_get_config_entry_diagnostics(hass: HomeAssistant, entry: AvertlyConfigEntry) -> dict[str, Any]:
    data = entry.runtime_data
    return async_redact_data(
        {
            "alarm_types": [_alarm_type(t) for t in data.alarm_types],
            "devices": [_device(data.installations, i) for i in data.installations.installations],
            "counts": asdict(data.alarms.counts),
            "alarms": [_alarm(a) for a in data.alarms.all],
            "errors": [
                e.entry.as_dict() | {"installation_id": e.installation_id} for e in data.installations.history.errors
            ],
        },
        TO_REDACT,
    )


async def async_get_device_diagnostics(
    hass: HomeAssistant, entry: AvertlyConfigEntry, device: DeviceEntry
) -> dict[str, Any]:
    """A device with its alarms; the service devices get everything."""
    data = entry.runtime_data
    for domain, identifier in device.identifiers:
        if domain == DOMAIN and (installation := data.installations.get(identifier)):
            return async_redact_data(
                {
                    "device": _device(data.installations, installation),
                    "alarms": [_alarm(a) for a in data.alarms.all if identifier in a.progress],
                    "history": [e.as_dict() for e in data.installations.history.of(identifier)],
                },
                TO_REDACT,
            )
    return await async_get_config_entry_diagnostics(hass, entry)


def _alarm_type(alarm_type: AlarmType) -> dict[str, Any]:
    recipients = alarm_type.recipients
    return {
        "alarm_type_id": alarm_type.alarm_type_id,
        "name": alarm_type.name,
        "level": alarm_type.level,
        "title": alarm_type.title,
        "text": alarm_type.text,
        "recipients": {
            "all_devices": recipients.all_devices,
            "people": len(recipients.people),
            "devices": len(recipients.devices),
        },
        "auto_end_after": alarm_type.auto_end_after,
        "can_end": alarm_type.can_end,
        "end_when_acknowledged": alarm_type.end_when_acknowledged,
    }


def _device(manager: InstallationManager, installation: Installation) -> dict[str, Any]:
    # The device's name as HA shows it, so none before pairing; the name the app registered with comes
    # from Android's settings and often contains the owner's name, so it is left out
    device_id = manager.device_id(installation)
    device = dr.async_get(manager.hass).async_get(device_id) if device_id else None
    return {
        "installation_id": installation.installation_id,
        "user_id": installation.user_id,
        "name": display_name(device) if device else None,
        "app_package": installation.app_package,
        "app_version": installation.app_version,
        "device_model": installation.device_model,
        "android_version": installation.android_version,
        "sdk_int": installation.sdk_int,
        "paired": installation.paired,
        "follow_acknowledgements": installation.follow_acknowledgements,
        "created": installation.created,
        "last_seen": installation.last_seen,
        "failed_checks": installation.failed_checks,
        "kid": installation.key.kid if installation.key else None,
        "key_created": installation.key_created,
        "pending_kid": installation.pending_key.kid if installation.pending_key else None,
        "renew_key": installation.renew_key,
        "key_handouts": installation.key_handouts,
        "next_check": installation.next_check,
        "last_check": installation.last_check,
        "check_delay": installation.check_delay,
        "slow_checks": installation.slow_checks,
        "check_failed": installation.check_failed,
        "history": [e.as_dict() for e in manager.history.of(installation.installation_id)],
    }


def _alarm(alarm: Alarm) -> dict[str, Any]:
    content = alarm.content
    return {
        "alarm_id": alarm.alarm_id,
        "alarm_type": content.alarm_type,
        "test": alarm.is_test,
        "level": content.level,
        "title": content.title,
        "text": content.text,
        "started": content.started,
        "auto_end_after": content.auto_end_after,
        "can_end": alarm.can_end,
        "end_when_acknowledged": alarm.end_when_acknowledged,
        # Installation ID → status → when it was first reported
        "progress": {i: {s.value: ts for s, ts in p.items()} for i, p in alarm.progress.items()},
        "ended": alarm.ended,
        "end_reason": alarm.end_reason,
        "ended_by": alarm.ended_by,
    }
