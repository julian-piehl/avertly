"""Actions `avertly.trigger` and `avertly.end`, see docs/technical/integration.md#actions."""

import time

import probatio
from homeassistant.components.siren import DOMAIN as SIREN_DOMAIN
from homeassistant.core import HomeAssistant, ServiceCall, ServiceResponse, SupportsResponse, callback
from homeassistant.exceptions import ServiceValidationError
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers import entity_registry as er

from .alarm_types import AlarmType, alarm_type, async_trigger_type
from .alarms import WAIT_ACKNOWLEDGED, WAIT_ENDED, Recipients
from .const import (
    ATTR_ALARM_ID,
    ATTR_ALARM_TYPE,
    ATTR_ALL_PEOPLE,
    ATTR_AUTO_END_AFTER,
    ATTR_LEVEL,
    ATTR_PEOPLE,
    ATTR_PHONES,
    ATTR_TEXT,
    ATTR_TIMEOUT,
    ATTR_TITLE,
    ATTR_WAIT_FOR,
    CUSTOM_ALARM_TYPE,
    DOMAIN,
    SERVICE_END,
    SERVICE_TRIGGER,
    EndReason,
    Level,
)
from .messages import AlarmContent, new_id
from .runtime import AvertlyConfigEntry

MAX_TIMEOUT = 24 * 60 * 60

TRIGGER_SCHEMA = probatio.Schema(
    {
        probatio.Optional(ATTR_ALARM_TYPE): cv.entity_id,
        probatio.Optional(ATTR_TITLE): probatio.All(cv.string, probatio.Length(min=1)),
        probatio.Optional(ATTR_TEXT): cv.string,
        probatio.Optional(ATTR_LEVEL): probatio.Coerce(Level),
        probatio.Optional(ATTR_ALL_PEOPLE): cv.boolean,
        probatio.Optional(ATTR_PEOPLE): cv.entity_ids,
        probatio.Optional(ATTR_PHONES): probatio.All(cv.ensure_list, [cv.string]),
        probatio.Optional(ATTR_AUTO_END_AFTER): probatio.All(probatio.Coerce(int), probatio.Range(min=1)),
        probatio.Optional(ATTR_WAIT_FOR): probatio.In([WAIT_ACKNOWLEDGED, WAIT_ENDED]),
        probatio.Optional(ATTR_TIMEOUT): probatio.All(probatio.Coerce(int), probatio.Range(min=1, max=MAX_TIMEOUT)),
    }
)
END_SCHEMA = probatio.Schema({probatio.Optional(ATTR_ALARM_ID): cv.string})


@callback
def async_setup_services(hass: HomeAssistant) -> None:
    """Register the actions."""
    hass.services.async_register(
        DOMAIN, SERVICE_TRIGGER, _async_trigger, schema=TRIGGER_SCHEMA, supports_response=SupportsResponse.OPTIONAL
    )
    hass.services.async_register(DOMAIN, SERVICE_END, _async_end, schema=END_SCHEMA)


def _entry(hass: HomeAssistant) -> AvertlyConfigEntry:
    entries: list[AvertlyConfigEntry] = hass.config_entries.async_loaded_entries(DOMAIN)
    if not entries:
        raise ServiceValidationError(translation_domain=DOMAIN, translation_key="not_loaded")
    return entries[0]


def _alarm_type(hass: HomeAssistant, entry: AvertlyConfigEntry, entity_id: str) -> AlarmType:
    """The alarm type behind one of Avertly's sirens."""
    registered = er.async_get(hass).async_get(entity_id)
    found = (
        alarm_type(entry, registered.config_subentry_id)
        if registered is not None
        and registered.platform == DOMAIN
        and registered.domain == SIREN_DOMAIN
        and registered.config_subentry_id
        else None
    )
    if found is None:
        raise ServiceValidationError(
            translation_domain=DOMAIN,
            translation_key="unknown_alarm_type",
            translation_placeholders={"entity": entity_id},
        )
    return found


def _recipients(data: dict) -> Recipients | None:
    """Recipients given in the call, or None to use the default."""
    if not any(key in data for key in (ATTR_ALL_PEOPLE, ATTR_PEOPLE, ATTR_PHONES)):
        return None
    return Recipients(
        all_people=data.get(ATTR_ALL_PEOPLE, False),
        people=tuple(data.get(ATTR_PEOPLE, ())),
        phones=tuple(data.get(ATTR_PHONES, ())),
    )


async def _async_trigger(call: ServiceCall) -> ServiceResponse:
    entry = _entry(call.hass)
    runtime = entry.runtime_data
    data = call.data
    if ATTR_WAIT_FOR in data and ATTR_TIMEOUT not in data:
        # Without a limit a forgotten alarm would block the automation forever
        raise ServiceValidationError(translation_domain=DOMAIN, translation_key="timeout_required")
    alarm_id = await _async_send(call.hass, entry, data)
    if ATTR_WAIT_FOR not in data:
        return {ATTR_ALARM_ID: alarm_id}
    alarms = runtime.alarms
    alarm = alarms.get(alarm_id)
    result = await alarms.async_wait(alarm, data[ATTR_WAIT_FOR], data[ATTR_TIMEOUT])
    return {
        ATTR_ALARM_ID: alarm_id,
        "result": result,
        "acknowledged_by": alarms.acknowledged_by(alarm),
        "end_reason": alarm.end_reason,
    }


async def _async_send(hass: HomeAssistant, entry: AvertlyConfigEntry, data: dict) -> str:
    """Trigger an alarm type with overrides, or an ad-hoc alarm; returns the alarm ID."""
    runtime = entry.runtime_data
    recipients = _recipients(data)
    if ATTR_ALARM_TYPE in data:
        if ATTR_LEVEL in data:
            raise ServiceValidationError(translation_domain=DOMAIN, translation_key="level_with_alarm_type")
        return await async_trigger_type(
            runtime.alarms,
            _alarm_type(hass, entry, data[ATTR_ALARM_TYPE]),
            title=data.get(ATTR_TITLE),
            text=data.get(ATTR_TEXT),
            recipients=recipients,
            auto_end_after=data.get(ATTR_AUTO_END_AFTER),
        )
    if ATTR_TITLE not in data:
        raise ServiceValidationError(translation_domain=DOMAIN, translation_key="title_required")
    started = int(time.time())
    content = AlarmContent(
        alarm_id=new_id(),
        alarm_type=CUSTOM_ALARM_TYPE,
        level=data.get(ATTR_LEVEL, Level.EMERGENCY),
        title=data[ATTR_TITLE],
        text=data.get(ATTR_TEXT),
        started=started,
        auto_end_after=data.get(ATTR_AUTO_END_AFTER),
    )
    targets = runtime.alarms.resolve(recipients or Recipients(all_people=True))
    alarm = await runtime.alarms.async_trigger(content, targets, alarm_type_name=None, can_end=True)
    return alarm.alarm_id


async def _async_end(call: ServiceCall) -> None:
    alarms = _entry(call.hass).runtime_data.alarms
    if ATTR_ALARM_ID in call.data:
        alarm = alarms.get(call.data[ATTR_ALARM_ID])
        if alarm is None:
            raise ServiceValidationError(translation_domain=DOMAIN, translation_key="unknown_alarm")
        targets = [alarm]
    else:
        targets = alarms.active
    for alarm in targets:
        await alarms.async_end(alarm, EndReason.ACTION)
