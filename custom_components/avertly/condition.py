"""Conditions for the automation editor, see docs/technical/integration.md#automations."""

from collections.abc import Callable
from typing import Any, ClassVar, Unpack, override

import probatio
from homeassistant.const import CONF_OPTIONS, CONF_TARGET
from homeassistant.core import CALLBACK_TYPE, HomeAssistant
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers.condition import Condition, ConditionCheckParams, ConditionConfig
from homeassistant.helpers.dispatcher import async_dispatcher_connect
from homeassistant.helpers.target import TargetSelection
from homeassistant.helpers.typing import ConfigType

from .alarm_types import alarm_types_of_target
from .alarms import SIGNAL_ALARMS_CHANGED, Alarm, person_of_user
from .const import ATTR_PEOPLE, CUSTOM_ALARM_TYPE, Status
from .runtime import loaded_entry
from .trigger import ATTR_INCLUDE_AD_HOC

INCLUDE_AD_HOC = {probatio.Required(ATTR_INCLUDE_AD_HOC, default=False): cv.boolean}


def _options_schema(options: dict[probatio.Marker, Any]) -> probatio.Schema:
    return probatio.Schema(
        {
            probatio.Optional(CONF_TARGET): cv.TARGET_FIELDS,
            probatio.Required(CONF_OPTIONS, default=dict): {**INCLUDE_AD_HOC, **options},
        }
    )


class AlarmCondition(Condition):
    """True while an active alarm of the chosen alarm types matches; no target means every type."""

    _schema: ClassVar[probatio.Schema] = _options_schema({})

    @override
    @classmethod
    async def async_validate_config(cls, hass: HomeAssistant, config: ConfigType) -> ConfigType:
        return cls._schema(config)

    def __init__(self, hass: HomeAssistant, config: ConditionConfig) -> None:
        super().__init__(hass, config)
        self._target: dict[str, Any] = config.target or {}
        self._options: dict[str, Any] = config.options or {}

    def _matches(self, alarm: Alarm) -> bool:
        return True

    @override
    def _async_check(self, **kwargs: Unpack[ConditionCheckParams]) -> bool:
        if (entry := loaded_entry(self._hass)) is None:
            return False
        # Resolved on every check, so changed areas and labels count at once
        type_ids = (
            {t.alarm_type_id for t in alarm_types_of_target(self._hass, entry, self._target)}
            if TargetSelection(self._target).has_any_target
            else None
        )

        def selected(alarm: Alarm) -> bool:
            alarm_type = alarm.content.alarm_type
            if alarm_type == CUSTOM_ALARM_TYPE:
                return self._options[ATTR_INCLUDE_AD_HOC]
            if type_ids is None:
                # Every alarm type, but never test alarms
                return entry.subentries.get(alarm_type) is not None
            return alarm_type in type_ids

        return any(selected(a) and self._matches(a) for a in entry.runtime_data.alarms.active)

    @property
    @override
    def needs_polling(self) -> bool:
        return False

    @override
    async def _async_track_changes(self, action: Callable[[], None]) -> CALLBACK_TYPE:
        return async_dispatcher_connect(self._hass, SIGNAL_ALARMS_CHANGED, action)


class AlarmAcknowledged(AlarmCondition):
    """An active alarm was acknowledged, by anyone or by one of the chosen people."""

    _schema = _options_schema({probatio.Optional(ATTR_PEOPLE, default=list): cv.entity_ids})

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
            if person and person[0] in people:
                return True
        return False


CONDITIONS: dict[str, type[Condition]] = {
    "alarm_active": AlarmCondition,
    "alarm_acknowledged": AlarmAcknowledged,
}


async def async_get_conditions(hass: HomeAssistant) -> dict[str, type[Condition]]:
    return CONDITIONS
