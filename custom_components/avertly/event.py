"""Alarm events for dashboards: per alarm type, and for every alarm on the integration's own device."""

from typing import Any

from homeassistant.components.event import EventEntity
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers.device_registry import DeviceInfo
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback

from .alarm_types import alarm_types
from .alarms import ALARM_EVENT_TYPES, SIGNAL_ALARM_EVENT, Alarm
from .devices import alarm_type_device_info, async_version, service_device_info
from .runtime import AvertlyConfigEntry


async def async_setup_entry(
    hass: HomeAssistant, entry: AvertlyConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    version = await async_version(hass)
    async_add_entities([AlarmEvent(f"{entry.entry_id}_alarm", service_device_info(entry, version), None)])
    for alarm_type in alarm_types(entry):
        async_add_entities(
            [
                AlarmEvent(
                    f"{alarm_type.alarm_type_id}_alarm",
                    alarm_type_device_info(alarm_type, version),
                    alarm_type.alarm_type_id,
                )
            ],
            config_subentry_id=alarm_type.alarm_type_id,
        )


class AlarmEvent(EventEntity):
    """Triggered, acknowledged (once per person) and ended; the state is when it last happened."""

    _attr_has_entity_name = True
    _attr_translation_key = "alarm"
    _attr_event_types = ALARM_EVENT_TYPES
    _attr_should_poll = False

    def __init__(self, unique_id: str, device_info: DeviceInfo, alarm_type_id: str | None) -> None:
        self._attr_unique_id = unique_id
        self._attr_device_info = device_info
        # None: every alarm, also those without alarm type
        self._alarm_type_id = alarm_type_id

    async def async_added_to_hass(self) -> None:
        @callback
        def happened(event_type: str, alarm: Alarm, attributes: dict[str, Any]) -> None:
            if self._alarm_type_id not in (None, alarm.content.alarm_type):
                return
            self._trigger_event(event_type, attributes)
            self.async_write_ha_state()

        self.async_on_remove(async_dispatcher_connect(self.hass, SIGNAL_ALARM_EVENT, happened))
