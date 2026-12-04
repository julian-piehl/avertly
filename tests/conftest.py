"""Shared fixtures."""

import pytest
from homeassistant.core import HomeAssistant, ServiceCall
from homeassistant.helpers import device_registry as dr
from pytest_homeassistant_custom_component.common import MockConfigEntry, async_mock_service

from custom_components.avertly.const import (
    COMPANION_DEVICE_NAME,
    COMPANION_DOMAIN,
    CONF_DEVICE_ID,
    CONF_KEY,
    CONF_KID,
    DOMAIN,
)
from custom_components.avertly.crypto import Key, b64encode

DEVICE_NAME = "Pixel 9"
NOTIFY_ACTION = "mobile_app_pixel_9"


@pytest.fixture(autouse=True)
def auto_enable_custom_integrations(enable_custom_integrations: None) -> None:
    """Load integrations from custom_components in every test."""


@pytest.fixture
def companion_device(hass: HomeAssistant) -> dr.DeviceEntry:
    """A phone registered by the Companion app, without loading mobile_app."""
    entry = MockConfigEntry(domain=COMPANION_DOMAIN, data={COMPANION_DEVICE_NAME: DEVICE_NAME})
    entry.add_to_hass(hass)
    return dr.async_get(hass).async_get_or_create(
        config_entry_id=entry.entry_id, identifiers={(COMPANION_DOMAIN, "phone-1")}, name=DEVICE_NAME
    )


@pytest.fixture
def notify_calls(hass: HomeAssistant) -> list[ServiceCall]:
    """The Companion notify action of the phone."""
    return async_mock_service(hass, "notify", NOTIFY_ACTION)


@pytest.fixture
def key() -> Key:
    return Key.generate()


@pytest.fixture
async def avertly_entry(hass: HomeAssistant, companion_device: dr.DeviceEntry, key: Key) -> MockConfigEntry:
    """Avertly set up for the phone."""
    entry = MockConfigEntry(
        domain=DOMAIN,
        unique_id=companion_device.id,
        data={CONF_DEVICE_ID: companion_device.id, CONF_KID: key.kid, CONF_KEY: b64encode(key.secret)},
    )
    entry.add_to_hass(hass)
    assert await hass.config_entries.async_setup(entry.entry_id)
    await hass.async_block_till_done()
    return entry
