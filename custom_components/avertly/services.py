"""Actions `avertly.trigger` and `avertly.end`."""

import asyncio
import time

import probatio
from homeassistant.core import HomeAssistant, ServiceCall, ServiceResponse, SupportsResponse, callback
from homeassistant.exceptions import HomeAssistantError, ServiceValidationError
from homeassistant.helpers import config_validation as cv
from homeassistant.util.hass_dict import HassKey

from .const import (
    ATTR_ALARM_ID,
    ATTR_AUTO_END_AFTER,
    ATTR_LEVEL,
    ATTR_TEXT,
    ATTR_TITLE,
    DOMAIN,
    PROTOTYPE_ALARM_TYPE,
    PROTOTYPE_LEVELS,
    SERVICE_END,
    SERVICE_TRIGGER,
    Level,
)
from .messages import AlarmContent, PushMessage, alarm_message, ended_message, new_id

# Alarm IDs sent and not yet ended; in memory only in the prototype
ACTIVE_ALARMS: HassKey[set[str]] = HassKey(f"{DOMAIN}_active_alarms")

TRIGGER_SCHEMA = probatio.Schema(
    {
        probatio.Required(ATTR_TITLE): probatio.All(cv.string, probatio.Length(min=1)),
        probatio.Optional(ATTR_TEXT): cv.string,
        probatio.Optional(ATTR_LEVEL, default=Level.EMERGENCY): probatio.All(
            probatio.Coerce(Level), probatio.In(PROTOTYPE_LEVELS)
        ),
        probatio.Optional(ATTR_AUTO_END_AFTER): probatio.All(probatio.Coerce(int), probatio.Range(min=1)),
    }
)
END_SCHEMA = probatio.Schema({probatio.Optional(ATTR_ALARM_ID): cv.string})


@callback
def async_setup_services(hass: HomeAssistant) -> None:
    """Register the actions."""
    hass.data[ACTIVE_ALARMS] = set()
    hass.services.async_register(
        DOMAIN, SERVICE_TRIGGER, _async_trigger, schema=TRIGGER_SCHEMA, supports_response=SupportsResponse.OPTIONAL
    )
    hass.services.async_register(DOMAIN, SERVICE_END, _async_end, schema=END_SCHEMA)


async def _async_send_to_all(hass: HomeAssistant, message: PushMessage) -> None:
    """Every paired installation receives it, until recipients arrive in phase 4."""
    entries = hass.config_entries.async_loaded_entries(DOMAIN)
    manager = entries[0].runtime_data if entries else None
    targets = [i for i in manager.installations if i.paired] if manager else []
    if not targets:
        raise ServiceValidationError(translation_domain=DOMAIN, translation_key="no_targets")
    results = await asyncio.gather(*(manager.async_send(i, message) for i in targets), return_exceptions=True)
    if errors := [r for r in results if isinstance(r, Exception)]:
        if isinstance(errors[0], HomeAssistantError):
            raise errors[0]
        raise HomeAssistantError(str(errors[0])) from errors[0]


async def _async_trigger(call: ServiceCall) -> ServiceResponse:
    started = int(time.time())
    content = AlarmContent(
        alarm_id=new_id(),
        alarm_type=PROTOTYPE_ALARM_TYPE,
        level=call.data[ATTR_LEVEL],
        title=call.data[ATTR_TITLE],
        text=call.data.get(ATTR_TEXT),
        started=started,
        auto_end_after=call.data.get(ATTR_AUTO_END_AFTER),
    )
    await _async_send_to_all(call.hass, alarm_message(content, ts=started))
    call.hass.data[ACTIVE_ALARMS].add(content.alarm_id)
    return {ATTR_ALARM_ID: content.alarm_id}


async def _async_end(call: ServiceCall) -> None:
    active = call.hass.data[ACTIVE_ALARMS]
    alarm_ids = [call.data[ATTR_ALARM_ID]] if ATTR_ALARM_ID in call.data else sorted(active)
    for alarm_id in alarm_ids:
        await _async_send_to_all(call.hass, ended_message(alarm_id))
        active.discard(alarm_id)
