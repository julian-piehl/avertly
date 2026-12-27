"""Diagnostics: useful for bug reports, safe to share."""

import json

import pytest
from homeassistant.auth.models import User
from homeassistant.components.diagnostics import REDACTED
from homeassistant.core import HomeAssistant
from homeassistant.helpers import device_registry as dr
from homeassistant.setup import async_setup_component
from pytest_homeassistant_custom_component.common import MockConfigEntry
from pytest_homeassistant_custom_component.components.diagnostics import (
    get_diagnostics_for_config_entry,
    get_diagnostics_for_device,
)
from pytest_homeassistant_custom_component.typing import ClientSessionGenerator

from custom_components.avertly.const import DOMAIN
from custom_components.avertly.crypto import b64encode
from custom_components.avertly.installations import Installation

from .conftest import add_alarm_type, register


@pytest.mark.usefixtures("notify_calls")
async def test_diagnostics_are_safe_to_share(
    hass: HomeAssistant,
    hass_client: ClientSessionGenerator,
    avertly_entry: MockConfigEntry,
    installation: Installation,
    device_registry: dr.DeviceRegistry,
) -> None:
    assert await async_setup_component(hass, "diagnostics", {})
    # From Android's settings, often with the owner's name; HA's device is called "Pixel 9"
    installation.name = "Pixel 9 of Julian"
    await hass.services.async_call(
        DOMAIN, "trigger", {"title": "Burglary at the back door", "text": "Window open"}, blocking=True
    )
    avertly_entry.runtime_data.installations.async_new_key(installation.user_id, installation.installation_id)
    device = device_registry.async_get_device_by_identifier(
        (DOMAIN, installation.installation_id), avertly_entry.entry_id
    )

    for diagnostics in (
        await get_diagnostics_for_config_entry(hass, hass_client, avertly_entry),
        await get_diagnostics_for_device(hass, hass_client, avertly_entry, device),
    ):
        dumped = json.dumps(diagnostics)
        for secret in (installation.key.secret, installation.pending_key.secret):
            assert b64encode(secret) not in dumped
        for private in ("Burglary", "Window open", installation.user_id, "Pixel 9 of Julian"):
            assert private not in dumped
        device = diagnostics["devices"][0] if "devices" in diagnostics else diagnostics["device"]
        # IDs stay, to match the app's debug screen
        assert device["name"] == "Pixel 9"
        assert (device["kid"], device["pending_kid"]) == (installation.key.kid, installation.pending_key.kid)
        assert diagnostics["alarms"][0]["title"] == REDACTED


async def test_an_unpaired_device_has_no_name(
    hass: HomeAssistant, hass_client: ClientSessionGenerator, avertly_entry: MockConfigEntry, hass_admin_user: User
) -> None:
    """Before pairing, HA has only the name from Android's settings, which often contains the owner's name."""
    assert await async_setup_component(hass, "diagnostics", {})
    register(avertly_entry.runtime_data.installations, hass_admin_user.id, "Pixel 9 of Julian", "Pixel 9")
    diagnostics = await get_diagnostics_for_config_entry(hass, hass_client, avertly_entry)
    assert diagnostics["devices"][0]["name"] is None
    assert "Pixel 9 of Julian" not in json.dumps(diagnostics)


async def test_alarm_types_tell_how_many_recipients_not_who(
    hass: HomeAssistant, hass_client: ClientSessionGenerator, avertly_entry: MockConfigEntry
) -> None:
    assert await async_setup_component(hass, "diagnostics", {})
    hass.states.async_set("person.anna", "home", {"friendly_name": "Anna"})
    await add_alarm_type(hass, avertly_entry, all_devices=False, people=["person.anna"])
    diagnostics = await get_diagnostics_for_config_entry(hass, hass_client, avertly_entry)
    assert diagnostics["alarm_types"][0]["recipients"] == {"all_devices": False, "people": 1, "devices": 0}
    assert "anna" not in json.dumps(diagnostics).lower()
