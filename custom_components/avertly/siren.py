"""A siren per alarm type: on triggers the type, off ends its alarms, the state shows an active alarm."""

from typing import Any

from homeassistant.components.siren import ATTR_DURATION, ATTR_TONE, SirenEntity, SirenEntityFeature
from homeassistant.core import Context, HomeAssistant, callback
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.entity_platform import AddConfigEntryEntitiesCallback
from homeassistant.util import dt as dt_util

from .alarm_types import AlarmType, alarm_types, async_trigger_type
from .alarms import SIGNAL_ALARMS_CHANGED, AlarmManager, siren_unique_id
from .const import RINGING_LEVELS, EndReason
from .devices import alarm_type_device_info, async_version
from .permissions import async_check_may_end
from .runtime import AvertlyConfigEntry
from .sounds import Sound, sound_choices


async def async_setup_entry(
    hass: HomeAssistant, entry: AvertlyConfigEntry, async_add_entities: AddConfigEntryEntitiesCallback
) -> None:
    version = await async_version(hass)
    for alarm_type in alarm_types(entry):
        async_add_entities(
            [AlarmTypeSiren(entry.runtime_data.alarms, alarm_type, entry.runtime_data.sounds, version)],
            config_subentry_id=alarm_type.alarm_type_id,
        )


class AlarmTypeSiren(SirenEntity):
    """The alarm type's switch: on while one of its alarms is active."""

    _attr_has_entity_name = True
    _attr_name = None
    # Only for the attribute names; the entity takes the device's name
    _attr_translation_key = "alarm_type"
    _attr_supported_features = SirenEntityFeature.TURN_ON | SirenEntityFeature.TURN_OFF | SirenEntityFeature.DURATION

    def __init__(self, alarms: AlarmManager, alarm_type: AlarmType, sounds: list[Sound], version: str) -> None:
        self._alarms = alarms
        self._type = alarm_type
        self._attr_unique_id = siren_unique_id(alarm_type.alarm_type_id)
        self._attr_device_info = alarm_type_device_info(alarm_type, version)
        # The type's own icon; without one, icons.json's
        self._attr_icon = alarm_type.icon
        if alarm_type.level in RINGING_LEVELS:
            self._attr_supported_features |= SirenEntityFeature.TONES
            # HA cannot translate tones, so they carry English and the user's names
            self._attr_available_tones = sound_choices(sounds)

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
            "color": alarm.content.color,
            "started": dt_util.utc_from_timestamp(alarm.content.started),
            "acknowledged_by": self._alarms.acknowledged_by(alarm),
            "active_alarms": len(active),
        }

    async def async_turn_on(self, **kwargs: Any) -> None:
        duration = kwargs.get(ATTR_DURATION)
        await async_trigger_type(
            self._alarms,
            self._type,
            auto_end_after=int(duration) if duration else None,
            sound=kwargs.get(ATTR_TONE),
            context=self._context,
        )

    async def async_turn_off(self, **kwargs: Any) -> None:
        active = self._alarms.active_of_type(self._type.alarm_type_id)
        await async_check_may_end(self.hass, [(a.content.title, a.can_end) for a in active], self._context)
        for alarm in active:
            await self._alarms.async_end(alarm, EndReason.SIREN, context=self._context)
