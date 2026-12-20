"""Conditions for the automation editor, see docs/technical/integration/automations.md#triggers-and-conditions."""

from collections.abc import Callable
from typing import Any, ClassVar, Unpack, override

import probatio
from homeassistant.core import CALLBACK_TYPE, HomeAssistant
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers.condition import Condition, ConditionCheckParams, ConditionConfig
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.typing import ConfigType

from .alarm_types import alarm_types_options_schema
from .alarms import SIGNAL_ALARMS_CHANGED, Alarm, person_of_user
from .const import ATTR_ALARM_TYPES, ATTR_PEOPLE, Status
from .runtime import loaded_entry


class AlarmCondition(Condition):
    """True while an active alarm of the chosen alarm types matches; without alarm types any alarm."""

    _schema: ClassVar[probatio.Schema] = alarm_types_options_schema({})

    @override
    @classmethod
    async def async_validate_config(cls, hass: HomeAssistant, config: ConfigType) -> ConfigType:
        return cls._schema(config)

    def __init__(self, hass: HomeAssistant, config: ConditionConfig) -> None:
        super().__init__(hass, config)
        self._options: dict[str, Any] = config.options or {}

    def _matches(self, alarm: Alarm) -> bool:
        return True

    @override
    def _async_check(self, **kwargs: Unpack[ConditionCheckParams]) -> bool:
        if (entry := loaded_entry(self._hass)) is None:
            return False
        alarms = entry.runtime_data.alarms
        types = self._options[ATTR_ALARM_TYPES]
        return any((not types or alarms.siren_of(a) in types) and self._matches(a) for a in alarms.active)

    @property
    @override
    def needs_polling(self) -> bool:
        return False

    @override
    async def _async_track_changes(self, action: Callable[[], None]) -> CALLBACK_TYPE:
        return async_dispatcher_connect(self._hass, SIGNAL_ALARMS_CHANGED, lambda _context: action())


class AlarmAcknowledged(AlarmCondition):
    """An active alarm was acknowledged, by anyone or by one of the chosen people."""

    _schema = alarm_types_options_schema({probatio.Optional(ATTR_PEOPLE, default=list): cv.entity_ids})

    def _matches(self, alarm: Alarm) -> bool:
        entry = loaded_entry(self._hass)
        assert entry is not None
        people = self._options[ATTR_PEOPLE]
        for installation_id, progress in alarm.progress.items():
            if Status.ACKNOWLEDGED not in progress:
                continue
            if not people:
                return True
            installation = entry.runtime_data.installations.get(installation_id)
            person = person_of_user(self._hass, installation.user_id) if installation else None
            if person and person.entity_id in people:
                return True
        return False


CONDITIONS: dict[str, type[Condition]] = {
    "alarm_active": AlarmCondition,
    "alarm_acknowledged": AlarmAcknowledged,
}


async def async_get_conditions(hass: HomeAssistant) -> dict[str, type[Condition]]:
    return CONDITIONS
