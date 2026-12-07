"""Triggers for the automation editor, see docs/technical/integration.md#automations."""

from typing import Any, ClassVar, override

import probatio
from homeassistant.const import CONF_OPTIONS, CONF_TARGET
from homeassistant.core import CALLBACK_TYPE, Event, HomeAssistant, callback
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers.target import TargetSelection, async_extract_referenced_entity_ids
from homeassistant.helpers.trigger import Trigger, TriggerActionRunner, TriggerConfig, TriggerNotTriggeredReporter
from homeassistant.helpers.typing import ConfigType

from .const import ATTR_PEOPLE, CUSTOM_ALARM_TYPE, EVENT_ENDED, EVENT_STATUS, EVENT_TRIGGERED, EndReason, Status

ATTR_INCLUDE_AD_HOC = "include_ad_hoc"
ATTR_STATUS = "status"
ATTR_REASON = "reason"

INCLUDE_AD_HOC = {probatio.Required(ATTR_INCLUDE_AD_HOC, default=False): cv.boolean}
PEOPLE = {probatio.Optional(ATTR_PEOPLE, default=list): cv.entity_ids}


def _options_schema(options: dict[probatio.Marker, Any]) -> probatio.Schema:
    return probatio.Schema(
        {
            probatio.Optional(CONF_TARGET): cv.TARGET_FIELDS,
            probatio.Required(CONF_OPTIONS, default=dict): {**INCLUDE_AD_HOC, **options},
        }
    )


class AlarmTrigger(Trigger):
    """Fires on one of Avertly's events for the chosen alarm types; the event's data become trigger variables."""

    _event: ClassVar[str]
    _schema: ClassVar[probatio.Schema] = _options_schema({})
    _description: ClassVar[str]

    @override
    @classmethod
    async def async_validate_config(cls, hass: HomeAssistant, config: ConfigType) -> ConfigType:
        return cls._schema(config)

    def __init__(self, hass: HomeAssistant, config: TriggerConfig) -> None:
        super().__init__(hass, config)
        self._target = TargetSelection(config.target or {})
        self._options: dict[str, Any] = config.options or {}

    def _matches_type(self, data: dict[str, Any]) -> bool:
        entity_id = data.get("entity_id")
        if entity_id is None:
            # Ad-hoc alarms have no siren; test alarms never trigger automations
            return data["alarm_type"] == CUSTOM_ALARM_TYPE and self._options[ATTR_INCLUDE_AD_HOC]
        if not self._target.has_any_target:
            return True
        # Resolved on every event, so changed areas and labels count at once
        selected = async_extract_referenced_entity_ids(self._hass, self._target)
        return entity_id in selected.referenced | selected.indirectly_referenced

    def _matches(self, data: dict[str, Any]) -> bool:
        return True

    @override
    async def async_attach_runner(
        self, run_action: TriggerActionRunner, did_not_trigger: TriggerNotTriggeredReporter | None = None
    ) -> CALLBACK_TYPE:
        @callback
        def handle(event: Event) -> None:
            data = dict(event.data)
            if self._matches_type(data) and self._matches(data):
                run_action(data, self._description.format(**data), event.context)

        return self._hass.bus.async_listen(self._event, handle)


class AlarmTriggered(AlarmTrigger):
    _event = EVENT_TRIGGERED
    _description = "Avertly alarm {title} triggered"


class _PersonTrigger(AlarmTrigger):
    def _matches(self, data: dict[str, Any]) -> bool:
        people = self._options[ATTR_PEOPLE]
        return not people or data.get("person") in people


class AlarmAcknowledged(_PersonTrigger):
    _event = EVENT_STATUS
    _schema = _options_schema(PEOPLE)
    _description = "Avertly alarm {title} acknowledged"

    def _matches(self, data: dict[str, Any]) -> bool:
        return data["status"] == Status.ACKNOWLEDGED and super()._matches(data)


class AlarmStatus(_PersonTrigger):
    _event = EVENT_STATUS
    _schema = _options_schema(
        {
            **PEOPLE,
            probatio.Required(ATTR_STATUS, default=[Status.DELIVERED, Status.DISPLAYED]): [
                probatio.In([Status.DELIVERED, Status.DISPLAYED])
            ],
        }
    )
    _description = "Avertly alarm {title} {status}"

    def _matches(self, data: dict[str, Any]) -> bool:
        return data["status"] in self._options[ATTR_STATUS] and super()._matches(data)


class AlarmEnded(AlarmTrigger):
    _event = EVENT_ENDED
    _schema = _options_schema({probatio.Required(ATTR_REASON, default=list(EndReason)): [probatio.Coerce(EndReason)]})
    _description = "Avertly alarm {title} ended"

    def _matches(self, data: dict[str, Any]) -> bool:
        return data["reason"] in self._options[ATTR_REASON]


TRIGGERS: dict[str, type[Trigger]] = {
    "alarm_triggered": AlarmTriggered,
    "alarm_acknowledged": AlarmAcknowledged,
    "alarm_status": AlarmStatus,
    "alarm_ended": AlarmEnded,
}


async def async_get_triggers(hass: HomeAssistant) -> dict[str, type[Trigger]]:
    return TRIGGERS
