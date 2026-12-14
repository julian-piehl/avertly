"""Alarm types: templates stored as config subentries, see docs/technical/integration.md#alarm-types."""

import time
from dataclasses import dataclass
from typing import Any

import probatio
from homeassistant.components.siren import DOMAIN as SIREN_DOMAIN
from homeassistant.config_entries import ConfigEntry, ConfigSubentry
from homeassistant.const import CONF_OPTIONS
from homeassistant.core import Context, HomeAssistant
from homeassistant.helpers import config_validation as cv
from homeassistant.helpers import entity_registry as er

from .alarms import AlarmManager, Recipients
from .const import (
    ATTR_ALARM_TYPES,
    ATTR_AUTO_END_AFTER,
    ATTR_CAN_END,
    ATTR_COLOR,
    ATTR_END_WHEN_ACKNOWLEDGED,
    ATTR_ICON,
    ATTR_LEVEL,
    ATTR_RING_FOR,
    ATTR_SOUND,
    ATTR_TEXT,
    ATTR_TITLE,
    DOMAIN,
    SUBENTRY_ALARM_TYPE,
    AlarmColor,
    EndWhen,
    Level,
)
from .messages import AlarmContent, new_id


@dataclass(frozen=True, slots=True, kw_only=True)
class AlarmType:
    alarm_type_id: str
    name: str
    level: Level
    title: str
    text: str | None
    icon: str | None
    color: AlarmColor | None
    sound: str | None
    ring_for: int | None
    recipients: Recipients
    auto_end_after: int | None
    can_end: bool
    end_when_acknowledged: EndWhen

    @classmethod
    def from_subentry(cls, subentry: ConfigSubentry) -> AlarmType:
        data: dict[str, Any] = dict(subentry.data)
        return cls(
            alarm_type_id=subentry.subentry_id,
            name=subentry.title,
            level=Level(data[ATTR_LEVEL]),
            title=data.get(ATTR_TITLE) or subentry.title,
            text=data.get(ATTR_TEXT),
            icon=data.get(ATTR_ICON),
            color=AlarmColor(data[ATTR_COLOR]) if ATTR_COLOR in data else None,
            sound=data.get(ATTR_SOUND),
            ring_for=data.get(ATTR_RING_FOR),
            recipients=Recipients.from_data(data),
            auto_end_after=data.get(ATTR_AUTO_END_AFTER),
            can_end=data[ATTR_CAN_END],
            end_when_acknowledged=EndWhen(data[ATTR_END_WHEN_ACKNOWLEDGED]),
        )


def alarm_types(entry: ConfigEntry) -> list[AlarmType]:
    return [AlarmType.from_subentry(s) for s in entry.get_subentries_of_type(SUBENTRY_ALARM_TYPE)]


def alarm_type(entry: ConfigEntry, alarm_type_id: str) -> AlarmType | None:
    subentry = entry.subentries.get(alarm_type_id)
    if subentry is None or subentry.subentry_type != SUBENTRY_ALARM_TYPE:
        return None
    return AlarmType.from_subentry(subentry)


def alarm_types_options_schema(options: dict[probatio.Marker, Any]) -> probatio.Schema:
    """Options of triggers and conditions, with the alarm types (their sirens) to filter by; none means every alarm.

    A field, not a target, like KNX's triggers: HA's editor flags an empty target as an error, and
    "every alarm" also covers alarms without type.
    """
    return probatio.Schema(
        {
            probatio.Required(CONF_OPTIONS, default=dict): {
                probatio.Optional(ATTR_ALARM_TYPES, default=list): cv.entity_ids,
                **options,
            }
        }
    )


def alarm_types_of_sirens(hass: HomeAssistant, entry: ConfigEntry, entity_ids: list[str]) -> list[AlarmType] | None:
    """The alarm types behind these sirens, or None if one of them is no Avertly alarm type."""
    registry = er.async_get(hass)
    found: dict[str, AlarmType] = {}
    for entity_id in entity_ids:
        entity = registry.async_get(entity_id)
        if (
            entity is None
            or entity.platform != DOMAIN
            or entity.domain != SIREN_DOMAIN
            or not entity.config_subentry_id
            or (found_type := alarm_type(entry, entity.config_subentry_id)) is None
        ):
            return None
        found[found_type.alarm_type_id] = found_type
    return list(found.values())


async def async_trigger_type(
    alarms: AlarmManager,
    alarm_type: AlarmType,
    *,
    level: Level | None = None,
    title: str | None = None,
    text: str | None = None,
    icon: str | None = None,
    color: AlarmColor | None = None,
    sound: str | None = None,
    ring_for: int | None = None,
    recipients: Recipients | None = None,
    auto_end_after: int | None = None,
    end_when_acknowledged: EndWhen | None = None,
    can_end: bool | None = None,
    context: Context | None = None,
) -> str:
    """Trigger the type as configured, with what the call overrides."""
    started = int(time.time())
    content = AlarmContent(
        alarm_id=new_id(),
        alarm_type=alarm_type.alarm_type_id,
        level=level or alarm_type.level,
        title=title or alarm_type.title,
        text=text if text is not None else alarm_type.text,
        started=started,
        auto_end_after=auto_end_after if auto_end_after is not None else alarm_type.auto_end_after,
        icon=icon or alarm_type.icon,
        color=color or alarm_type.color,
        sound=sound or alarm_type.sound,
        ring_for=ring_for if ring_for is not None else alarm_type.ring_for,
    )
    targets = alarms.resolve(recipients if recipients is not None else alarm_type.recipients)
    alarm = await alarms.async_trigger(
        content,
        targets,
        alarm_type_name=alarm_type.name,
        can_end=can_end if can_end is not None else alarm_type.can_end,
        end_when_acknowledged=end_when_acknowledged or alarm_type.end_when_acknowledged,
        context=context,
    )
    return alarm.alarm_id
