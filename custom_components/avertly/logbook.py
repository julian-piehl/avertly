"""Logbook entries for triggered, reported and ended alarms, in HA's language."""

from collections.abc import Callable
from typing import Any

from homeassistant.components.logbook import (
    LOGBOOK_ENTRY_CONTEXT_ID,
    LOGBOOK_ENTRY_ENTITY_ID,
    LOGBOOK_ENTRY_MESSAGE,
    LOGBOOK_ENTRY_NAME,
    LazyEventPartialState,
)
from homeassistant.core import HomeAssistant, callback
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers.translation import async_get_cached_translations, async_load_integrations

from .const import DOMAIN, EVENT_ENDED, EVENT_STATUS, EVENT_TRIGGERED

CATEGORY = "logbook"


@callback
def async_describe_events(
    hass: HomeAssistant,
    async_describe_event: Callable[[str, str, Callable[[LazyEventPartialState], dict[str, Any]]], None],
) -> None:
    """Describe Avertly's events; the siren's state changes show them as their cause."""

    def text(key: str, **placeholders: str) -> str:
        strings = async_get_cached_translations(hass, hass.config.language, CATEGORY, DOMAIN)
        if not strings:
            # E.g. after HA's language changed: English until the new one is loaded
            hass.async_create_task(async_load_integrations(hass, {DOMAIN}), eager_start=False)
            strings = async_get_cached_translations(hass, "en", CATEGORY, DOMAIN)
        template = strings.get(f"component.{DOMAIN}.{CATEGORY}.{key}", key)
        return template.format(**placeholders)

    def phone(data: dict[str, Any]) -> str:
        device = dr.async_get(hass).async_get(data.get("device_id") or "")
        return (device and (device.name_by_user or device.name)) or data.get("installation_id", "?")

    def who(data: dict[str, Any]) -> str:
        """The person, or the phone of an installation without a person."""
        if (person := data.get("person")) and (state := hass.states.get(person)):
            return state.name
        return phone(data)

    def entry(event: LazyEventPartialState, message: str) -> dict[str, Any]:
        return {
            LOGBOOK_ENTRY_NAME: event.data.get("title"),
            LOGBOOK_ENTRY_MESSAGE: message,
            LOGBOOK_ENTRY_ENTITY_ID: event.data.get("entity_id"),
            LOGBOOK_ENTRY_CONTEXT_ID: event.context_id,
        }

    @callback
    def triggered(event: LazyEventPartialState) -> dict[str, Any]:
        return entry(event, text("triggered"))

    @callback
    def status(event: LazyEventPartialState) -> dict[str, Any]:
        data = event.data
        return entry(event, text(str(data.get("status")), phone=phone(data), who=who(data)))

    @callback
    def ended(event: LazyEventPartialState) -> dict[str, Any]:
        data = event.data
        return entry(event, text(f"ended_{data.get('reason')}", who=who(data)))

    async_describe_event(DOMAIN, EVENT_TRIGGERED, triggered)
    async_describe_event(DOMAIN, EVENT_STATUS, status)
    async_describe_event(DOMAIN, EVENT_ENDED, ended)
