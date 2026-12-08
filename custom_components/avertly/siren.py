"""A siren per alarm type: on triggers the type, off ends its alarms, the state shows an active alarm."""

from typing import Any

from homeassistant.components.siren import ATTR_DURATION, SirenEntity, SirenEntityFeature
from homeassistant.core import Context, HomeAssistant, callback
from homeassistant.helpers.device_registry import DeviceEntryType, DeviceInfo
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback
from homeassistant.loader import async_get_integration
from homeassistant.util import dt as dt_util

from .alarm_types import AlarmType, alarm_types, async_trigger_type
from .alarms import SIGNAL_ALARMS_CHANGED, AlarmManager, siren_unique_id
from .const import DOMAIN, EndReason
from .runtime import AvertlyConfigEntry

MANUFACTURER = "Avertly"


async def async_setup_entry(
    hass: HomeAssistant, entry: AvertlyConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    version = str((await async_get_integration(hass, DOMAIN)).version)
    for alarm_type in alarm_types(entry):
        async_add_entities(
            [AlarmTypeSiren(entry.runtime_data.alarms, alarm_type, version)],
            config_subentry_id=alarm_type.alarm_type_id,
        )


class AlarmTypeSiren(SirenEntity):
    """The alarm type's switch: on while one of its alarms is active."""

    _attr_has_entity_name = True
    _attr_name = None
    # Only for the attribute names; the entity takes the device's name
    _attr_translation_key = "alarm_type"
    _attr_supported_features = SirenEntityFeature.TURN_ON | SirenEntityFeature.TURN_OFF | SirenEntityFeature.DURATION

    def __init__(self, alarms: AlarmManager, alarm_type: AlarmType, version: str) -> None:
        self._alarms = alarms
        self._type = alarm_type
        self._attr_unique_id = siren_unique_id(alarm_type.alarm_type_id)
        # A service device, clearly apart from the phones, which carry the real phone's details
        self._attr_device_info = DeviceInfo(
            identifiers={(DOMAIN, alarm_type.alarm_type_id)},
            name=alarm_type.name,
            manufacturer=MANUFACTURER,
            model="Alarm type",
            sw_version=version,
            # The ID that events carry as alarm_type, to copy for automations
            serial_number=alarm_type.alarm_type_id,
            entry_type=DeviceEntryType.SERVICE,
        )

    async def async_added_to_hass(self) -> None:
        self.async_on_remove(async_dispatcher_connect(self.hass, SIGNAL_ALARMS_CHANGED, self._async_alarms_changed))

    @callback
    def _async_alarms_changed(self, context: Context | None) -> None:
        # The logbook shows what caused the change, e.g. an automation or a person in the app
        if context is not None:
            self.async_set_context(context)
        self.async_write_ha_state()

    @property
    def is_on(self) -> bool:
        return bool(self._alarms.active_of_type(self._type.alarm_type_id))

    @property
    def extra_state_attributes(self) -> dict[str, Any] | None:
        """The newest active alarm of the type, for dashboards and templates."""
        active = sorted(self._alarms.active_of_type(self._type.alarm_type_id), key=lambda a: a.content.started)
        if not active:
            return None
        alarm = active[-1]
        return {
            "alarm_id": alarm.alarm_id,
            "title": alarm.content.title,
            "text": alarm.content.text,
            "level": alarm.content.level,
            "started": dt_util.utc_from_timestamp(alarm.content.started),
            "acknowledged_by": self._alarms.acknowledged_by(alarm),
            "active_alarms": len(active),
        }

    async def async_turn_on(self, **kwargs: Any) -> None:
        duration = kwargs.get(ATTR_DURATION)
        await async_trigger_type(
            self._alarms, self._type, auto_end_after=int(duration) if duration else None, context=self._context
        )

    async def async_turn_off(self, **kwargs: Any) -> None:
        for alarm in self._alarms.active_of_type(self._type.alarm_type_id):
            await self._alarms.async_end(alarm, EndReason.SIREN, context=self._context)
