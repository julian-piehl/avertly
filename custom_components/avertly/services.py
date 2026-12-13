"""Actions `avertly.trigger` and `avertly.end`, see docs/technical/integration.md#actions."""

import copy
import time
from pathlib import Path
from typing import Any

import probatio
from homeassistant.core import Context, HomeAssistant, ServiceCall, ServiceResponse, SupportsResponse, callback
from homeassistant.exceptions import ServiceValidationError
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers.service import async_set_service_schema, verify_domain_control
from homeassistant.helpers.target import TargetSelection
from homeassistant.util.hass_dict import HassKey
from homeassistant.util.yaml import load_yaml_dict

from .alarm_types import AlarmType, alarm_types_of_target, async_trigger_type
from .alarms import WAIT_ACKNOWLEDGED, WAIT_ENDED, Alarm, Recipients
from .const import (
    ATTR_ALARM_ID,
    ATTR_ALL_PEOPLE,
    ATTR_AUTO_END_AFTER,
    ATTR_CAN_END,
    ATTR_COLOR,
    ATTR_END_WHEN_ACKNOWLEDGED,
    ATTR_ICON,
    ATTR_LEVEL,
    ATTR_PEOPLE,
    ATTR_PHONES,
    ATTR_RING_FOR,
    ATTR_SOUND,
    ATTR_TEXT,
    ATTR_TIMEOUT,
    ATTR_TITLE,
    ATTR_WAIT_FOR,
    CUSTOM_ALARM_TYPE,
    DOMAIN,
    ICON_PATTERN,
    MAX_RING_FOR,
    MAX_TEXT_LENGTH,
    MAX_TITLE_LENGTH,
    OWN_SOUND_PATTERN,
    OWN_SOUND_PREFIX,
    SERVICE_END,
    SERVICE_TRIGGER,
    AlarmColor,
    BuiltInSound,
    EndReason,
    EndWhen,
    Level,
)
from .messages import AlarmContent, new_id
from .permissions import async_check_may_end
from .runtime import AvertlyConfigEntry, loaded_entry
from .sounds import Sound, sound, sound_options

MAX_TIMEOUT = 24 * 60 * 60
ATTR_ALL_ALARMS = "all_alarms"

# The target (entity, device, area, floor, label) selects alarm types through their sirens
TRIGGER_SCHEMA = probatio.Schema(
    {
        **cv.ENTITY_SERVICE_FIELDS,
        probatio.Optional(ATTR_TITLE): probatio.All(cv.string, probatio.Length(min=1, max=MAX_TITLE_LENGTH)),
        probatio.Optional(ATTR_TEXT): probatio.All(cv.string, probatio.Length(max=MAX_TEXT_LENGTH)),
        probatio.Optional(ATTR_LEVEL): probatio.Coerce(Level),
        probatio.Optional(ATTR_ICON): probatio.All(cv.string, probatio.Match(ICON_PATTERN)),
        probatio.Optional(ATTR_COLOR): probatio.Coerce(AlarmColor),
        probatio.Optional(ATTR_SOUND): probatio.Any(probatio.Coerce(BuiltInSound), probatio.Match(OWN_SOUND_PATTERN)),
        probatio.Optional(ATTR_RING_FOR): probatio.All(probatio.Coerce(int), probatio.Range(min=0, max=MAX_RING_FOR)),
        probatio.Optional(ATTR_ALL_PEOPLE): cv.boolean,
        probatio.Optional(ATTR_PEOPLE): cv.entity_ids,
        probatio.Optional(ATTR_PHONES): probatio.All(cv.ensure_list, [cv.string]),
        probatio.Optional(ATTR_AUTO_END_AFTER): probatio.All(probatio.Coerce(int), probatio.Range(min=1)),
        probatio.Optional(ATTR_END_WHEN_ACKNOWLEDGED): probatio.Coerce(EndWhen),
        probatio.Optional(ATTR_CAN_END): cv.boolean,
        probatio.Optional(ATTR_WAIT_FOR): probatio.In([WAIT_ACKNOWLEDGED, WAIT_ENDED]),
        probatio.Optional(ATTR_TIMEOUT): probatio.All(probatio.Coerce(int), probatio.Range(min=1, max=MAX_TIMEOUT)),
    }
)
END_SCHEMA = probatio.Schema(
    {
        **cv.ENTITY_SERVICE_FIELDS,
        probatio.Optional(ATTR_ALARM_ID): cv.string,
        probatio.Optional(ATTR_ALL_ALARMS, default=False): cv.boolean,
    }
)


@callback
def async_setup_services(hass: HomeAssistant) -> None:
    """Register the actions."""
    # Like HA's own integrations: whoever may control Avertly's entities, so not read-only users
    hass.services.async_register(
        DOMAIN,
        SERVICE_TRIGGER,
        verify_domain_control(DOMAIN)(_async_trigger),
        schema=TRIGGER_SCHEMA,
        supports_response=SupportsResponse.OPTIONAL,
    )
    hass.services.async_register(DOMAIN, SERVICE_END, verify_domain_control(DOMAIN)(_async_end), schema=END_SCHEMA)


DATA_DESCRIPTION: HassKey[dict[str, Any]] = HassKey(f"{DOMAIN}_trigger_description")


async def async_update_trigger_description(hass: HomeAssistant, own: list[Sound]) -> None:
    """services.yaml can only list the built-in sounds; the UI also offers the own ones, by name."""
    if DATA_DESCRIPTION not in hass.data:
        path = Path(__file__).parent / "services.yaml"
        hass.data[DATA_DESCRIPTION] = (await hass.async_add_executor_job(load_yaml_dict, str(path)))[SERVICE_TRIGGER]
    description = copy.deepcopy(hass.data[DATA_DESCRIPTION])
    description["fields"]["ringing"]["fields"][ATTR_SOUND]["selector"]["select"]["options"] = sound_options(own)
    async_set_service_schema(hass, DOMAIN, SERVICE_TRIGGER, description)


def _error(key: str) -> ServiceValidationError:
    return ServiceValidationError(translation_domain=DOMAIN, translation_key=key)


def _entry(hass: HomeAssistant) -> AvertlyConfigEntry:
    if (entry := loaded_entry(hass)) is None:
        raise _error("not_loaded")
    return entry


def _targeted_types(hass: HomeAssistant, entry: AvertlyConfigEntry, data: dict[str, Any]) -> list[AlarmType] | None:
    """The alarm types the call targets, or None without a target."""
    if not TargetSelection(data).has_any_target:
        return None
    if not (types := alarm_types_of_target(hass, entry, data)):
        raise _error("no_alarm_type")
    return types


def _recipients(data: dict) -> Recipients | None:
    """Recipients given in the call, or None to use the default."""
    if not any(key in data for key in (ATTR_ALL_PEOPLE, ATTR_PEOPLE, ATTR_PHONES)):
        return None
    return Recipients.from_data(data)


async def _async_trigger(call: ServiceCall) -> ServiceResponse:
    entry = _entry(call.hass)
    data = call.data
    if ATTR_WAIT_FOR in data and ATTR_TIMEOUT not in data:
        # Without a limit a forgotten alarm would block the automation forever
        raise _error("timeout_required")
    if (value := data.get(ATTR_SOUND, "")).startswith(OWN_SOUND_PREFIX) and not sound(
        entry, value.removeprefix(OWN_SOUND_PREFIX)
    ):
        raise _error("unknown_sound")
    alarm_id = await _async_send(call.hass, entry, data, call.context)
    if ATTR_WAIT_FOR not in data:
        return {ATTR_ALARM_ID: alarm_id}
    alarms = entry.runtime_data.alarms
    alarm = alarms.get(alarm_id)
    result = await alarms.async_wait(alarm, data[ATTR_WAIT_FOR], data[ATTR_TIMEOUT])
    return {
        ATTR_ALARM_ID: alarm_id,
        "result": result,
        "acknowledged_by": alarms.acknowledged_by(alarm),
        "end_reason": alarm.end_reason,
    }


async def _async_send(hass: HomeAssistant, entry: AvertlyConfigEntry, data: dict, context: Context) -> str:
    """Trigger an alarm type with overrides, or an alarm without alarm type; returns the alarm ID."""
    alarms = entry.runtime_data.alarms
    recipients = _recipients(data)
    if (types := _targeted_types(hass, entry, data)) is not None:
        if len(types) > 1:
            raise _error("one_alarm_type")
        return await async_trigger_type(
            alarms,
            types[0],
            level=data.get(ATTR_LEVEL),
            title=data.get(ATTR_TITLE),
            text=data.get(ATTR_TEXT),
            icon=data.get(ATTR_ICON),
            color=data.get(ATTR_COLOR),
            sound=data.get(ATTR_SOUND),
            ring_for=data.get(ATTR_RING_FOR),
            recipients=recipients,
            auto_end_after=data.get(ATTR_AUTO_END_AFTER),
            end_when_acknowledged=data.get(ATTR_END_WHEN_ACKNOWLEDGED),
            can_end=data.get(ATTR_CAN_END),
            context=context,
        )
    if ATTR_TITLE not in data:
        raise _error("title_required")
    content = AlarmContent(
        alarm_id=new_id(),
        alarm_type=CUSTOM_ALARM_TYPE,
        level=data.get(ATTR_LEVEL, Level.EMERGENCY),
        title=data[ATTR_TITLE],
        text=data.get(ATTR_TEXT),
        started=int(time.time()),
        auto_end_after=data.get(ATTR_AUTO_END_AFTER),
        icon=data.get(ATTR_ICON),
        color=data.get(ATTR_COLOR),
        sound=data.get(ATTR_SOUND),
        ring_for=data.get(ATTR_RING_FOR),
    )
    targets = alarms.resolve(recipients or Recipients(all_people=True))
    alarm = await alarms.async_trigger(
        content,
        targets,
        alarm_type_name=None,
        can_end=data.get(ATTR_CAN_END, True),
        end_when_acknowledged=data.get(ATTR_END_WHEN_ACKNOWLEDGED, EndWhen.NEVER),
        context=context,
    )
    return alarm.alarm_id


async def _async_end(call: ServiceCall) -> None:
    """End what the call names explicitly; nothing ends by default."""
    entry = _entry(call.hass)
    alarms = entry.runtime_data.alarms
    data = call.data
    selected: dict[str, Alarm] = {}
    if data[ATTR_ALL_ALARMS]:
        selected |= {a.alarm_id: a for a in alarms.active}
    if ATTR_ALARM_ID in data:
        if (alarm := alarms.get(data[ATTR_ALARM_ID])) is None:
            raise _error("unknown_alarm")
        selected[alarm.alarm_id] = alarm
    if (types := _targeted_types(call.hass, entry, data)) is not None:
        for alarm_type in types:
            selected |= {a.alarm_id: a for a in alarms.active_of_type(alarm_type.alarm_type_id)}
    elif not data[ATTR_ALL_ALARMS] and ATTR_ALARM_ID not in data:
        raise _error("nothing_to_end")
    await async_check_may_end(call.hass, [(a.content.title, a.can_end) for a in selected.values()], call.context)
    for alarm in selected.values():
        await alarms.async_end(alarm, EndReason.ACTION, context=call.context)
