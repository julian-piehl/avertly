"""Actions `avertly.trigger` and `avertly.end`, see docs/technical/integration.md#actions."""

import time

import probatio
from homeassistant.components.siren import DOMAIN as SIREN_DOMAIN
from homeassistant.core import HomeAssistant, ServiceCall, ServiceResponse, SupportsResponse, callback
from homeassistant.exceptions import ServiceValidationError
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers import entity_registry as er

from .alarm_types import AlarmType, alarm_type, async_trigger_type
from .alarms import Recipients
from .const import (
    ATTR_ALARM_ID,
    ATTR_ALARM_TYPE,
    ATTR_ALL_PEOPLE,
    ATTR_AUTO_END_AFTER,
    ATTR_LEVEL,
    ATTR_PEOPLE,
    ATTR_PHONES,
    ATTR_TEXT,
    ATTR_TITLE,
    CUSTOM_ALARM_TYPE,
    DOMAIN,
    SERVICE_END,
    SERVICE_TRIGGER,
    EndReason,
    Level,
)
from .messages import AlarmContent, new_id
from .runtime import AvertlyConfigEntry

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
    recipients = _recipients(data)
    if ATTR_ALARM_TYPE in data:
        if ATTR_LEVEL in data:
            raise ServiceValidationError(translation_domain=DOMAIN, translation_key="level_with_alarm_type")
        alarm_id = await async_trigger_type(
            runtime.alarms,
            _alarm_type(call.hass, entry, data[ATTR_ALARM_TYPE]),
            title=data.get(ATTR_TITLE),
            text=data.get(ATTR_TEXT),
            recipients=recipients,
            auto_end_after=data.get(ATTR_AUTO_END_AFTER),
        )
        return {ATTR_ALARM_ID: alarm_id}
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
    return {ATTR_ALARM_ID: alarm.alarm_id}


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
