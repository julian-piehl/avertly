"""Triggers for the automation editor, see docs/technical/integration.md#automations."""

from typing import Any, ClassVar, override

import probatio
from homeassistant.core import CALLBACK_TYPE, Event, HomeAssistant, callback
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers.trigger import Trigger, TriggerActionRunner, TriggerConfig, TriggerNotTriggeredReporter
from homeassistant.helpers.typing import ConfigType

from .alarm_types import alarm_types_options_schema
from .const import (
    ATTR_ALARM_TYPES,
    ATTR_PEOPLE,
    EVENT_ENDED,
    EVENT_NOT_DELIVERED,
    EVENT_STATUS,
    EVENT_TRIGGERED,
    EndReason,
    Status,
)

ATTR_STATUS = "status"
ATTR_REASON = "reason"

# Acknowledgements have their own trigger
STATUSES = [Status.DELIVERED, Status.DISPLAYED]

PEOPLE = {probatio.Optional(ATTR_PEOPLE, default=list): cv.entity_ids}


class AlarmTrigger(Trigger):
    """Fires on one of Avertly's events for the chosen alarm types; the event's data become trigger variables."""

    _event: ClassVar[str]
    _schema: ClassVar[probatio.Schema] = alarm_types_options_schema({})
    _description: ClassVar[str]

    @override
    @classmethod
    async def async_validate_config(cls, hass: HomeAssistant, config: ConfigType) -> ConfigType:
        return cls._schema(config)

    def __init__(self, hass: HomeAssistant, config: TriggerConfig) -> None:
        super().__init__(hass, config)
        self._options: dict[str, Any] = config.options or {}

    def _matches_type(self, data: dict[str, Any]) -> bool:
        types = self._options[ATTR_ALARM_TYPES]
        return not types or data.get("entity_id") in types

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
    _schema = alarm_types_options_schema(PEOPLE)
    _description = "Avertly alarm {title} acknowledged"

    def _matches(self, data: dict[str, Any]) -> bool:
        return data["status"] == Status.ACKNOWLEDGED and super()._matches(data)


class AlarmStatus(_PersonTrigger):
    _event = EVENT_STATUS
    _schema = alarm_types_options_schema(
        {**PEOPLE, probatio.Optional(ATTR_STATUS, default=list): [probatio.In(STATUSES)]}
    )
    _description = "Avertly alarm {title} {status}"

    def _matches(self, data: dict[str, Any]) -> bool:
        return data["status"] in (self._options[ATTR_STATUS] or STATUSES) and super()._matches(data)


class AlarmNotDelivered(_PersonTrigger):
    _event = EVENT_NOT_DELIVERED
    _schema = alarm_types_options_schema(PEOPLE)
    _description = "Avertly alarm {title} not delivered"


class AlarmEnded(AlarmTrigger):
    _event = EVENT_ENDED
    _schema = alarm_types_options_schema({probatio.Optional(ATTR_REASON, default=list): [probatio.Coerce(EndReason)]})
    _description = "Avertly alarm {title} ended"

    def _matches(self, data: dict[str, Any]) -> bool:
        reasons = self._options[ATTR_REASON]
        return not reasons or data["reason"] in reasons


TRIGGERS: dict[str, type[Trigger]] = {
    "alarm_triggered": AlarmTriggered,
    "alarm_acknowledged": AlarmAcknowledged,
    "alarm_status": AlarmStatus,
    "alarm_ended": AlarmEnded,
    "alarm_not_delivered": AlarmNotDelivered,
}


async def async_get_triggers(hass: HomeAssistant) -> dict[str, type[Trigger]]:
    return TRIGGERS
