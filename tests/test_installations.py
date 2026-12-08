"""Installation devices, test button, persistence and cleanup."""

from datetime import timedelta

import pytest
from freezegun.api import FrozenDateTimeFactory
from homeassistant.auth.models import User
from homeassistant.config_entries import ConfigEntryState
from homeassistant.const import STATE_UNAVAILABLE
from homeassistant.core import HomeAssistant, ServiceCall
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers import entity_registry as er
from homeassistant.setup import async_setup_component
from pytest_homeassistant_custom_component.common import MockConfigEntry, async_fire_time_changed
from pytest_homeassistant_custom_component.typing import WebSocketGenerator

from custom_components.avertly.const import DOMAIN, UNPAIRED_TTL
from custom_components.avertly.crypto import Key
from custom_components.avertly.installations import Installation, InstallationManager

from .conftest import received

BUTTON = "button.pixel_9_test_alarm"
PERSON = "sensor.pixel_9_person"


async def test_test_button(
    hass: HomeAssistant, installation: Installation, notify_calls: list[ServiceCall], key: Key
) -> None:
    await hass.services.async_call("button", "press", {"entity_id": BUTTON}, blocking=True)
    message = received(notify_calls[0], key)
    assert (message["type"], message["data"]["alarm_type"], message["data"]["level"]) == ("alarm", "test", "emergency")


@pytest.mark.usefixtures("installation")
async def test_person_sensor(hass: HomeAssistant, hass_admin_user: User) -> None:
    """The HA user's name until a person is linked, then the person, also after renaming."""
    assert hass.states.get(PERSON).state == hass_admin_user.name
    hass.states.async_set("person.julian", "home", {"user_id": hass_admin_user.id, "friendly_name": "Julian"})
    await hass.async_block_till_done()
    assert (hass.states.get(PERSON).state, hass.states.get(PERSON).attributes["person"]) == ("Julian", "person.julian")
    hass.states.async_set("person.julian", "home", {"user_id": hass_admin_user.id, "friendly_name": "Jules"})
    await hass.async_block_till_done()
    assert hass.states.get(PERSON).state == "Jules"


async def test_button_unavailable_until_paired(hass: HomeAssistant, manager: InstallationManager) -> None:
    installation = manager.async_register("user", "Pixel 9", "1.0.0", "Google Pixel 9", "16", 36)
    await hass.async_block_till_done()
    assert hass.states.get(BUTTON).state == STATE_UNAVAILABLE
    assert installation.paired is False


async def test_deleting_the_device_removes_the_installation(
    hass: HomeAssistant,
    hass_ws_client: WebSocketGenerator,
    avertly_entry: MockConfigEntry,
    installation: Installation,
    device_registry: dr.DeviceRegistry,
    entity_registry: er.EntityRegistry,
) -> None:
    """What the delete button on the device page does."""
    assert await async_setup_component(hass, "config", {})
    device = device_registry.async_get_device_by_identifier(
        (DOMAIN, installation.installation_id), avertly_entry.entry_id
    )
    client = await hass_ws_client(hass)
    await client.send_json_auto_id(
        {
            "type": "config/device_registry/remove_config_entry",
            "config_entry_id": avertly_entry.entry_id,
            "device_id": device.id,
        }
    )
    assert (await client.receive_json())["success"]
    assert avertly_entry.runtime_data.installations.installations == []
    assert device_registry.async_get(device.id) is None
    assert entity_registry.async_get(BUTTON) is None


async def test_installations_survive_a_restart(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, installation: Installation
) -> None:
    assert await hass.config_entries.async_reload(avertly_entry.entry_id)
    await hass.async_block_till_done()
    (restored,) = avertly_entry.runtime_data.installations.installations
    assert restored == installation


async def test_hourly_cleanup(
    hass: HomeAssistant, manager: InstallationManager, freezer: FrozenDateTimeFactory
) -> None:
    manager.async_register("user", "Pixel 9", "1.0.0", "Google Pixel 9", "16", 36)
    freezer.tick(timedelta(seconds=UNPAIRED_TTL + 3600))
    async_fire_time_changed(hass)
    await hass.async_block_till_done()
    assert manager.installations == []


async def test_prototype_entry_is_not_migrated(hass: HomeAssistant) -> None:
    entry = MockConfigEntry(domain=DOMAIN, version=1, data={"device_id": "x", "kid": "y", "key": "z"})
    entry.add_to_hass(hass)
    await hass.config_entries.async_setup(entry.entry_id)
    assert entry.state is ConfigEntryState.MIGRATION_ERROR


@pytest.mark.usefixtures("installation")
async def test_unload(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    assert await hass.config_entries.async_unload(avertly_entry.entry_id)


async def test_device_follows_the_companion_device(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    manager: InstallationManager,
    companion_device: dr.DeviceEntry,
    device_registry: dr.DeviceRegistry,
) -> None:
    """Name, manufacturer and model come from the Companion device; a name set by the user wins."""
    device_registry.async_update_device(companion_device.id, manufacturer="Samsung", model="SM-S938B")
    installation = manager.async_register("user", "Galaxy S25 Ultra", "1.0.0", "samsung SM-S938B", "16", 36)

    def device() -> dr.DeviceEntry:
        return device_registry.async_get_device_by_identifier(
            (DOMAIN, installation.installation_id), avertly_entry.entry_id
        )

    assert (device().name, device().model, device().via_device_id) == ("Galaxy S25 Ultra", "samsung SM-S938B", None)
    manager._async_link(installation, companion_device.id)
    manager._async_update_device(installation)
    assert (device().name, device().manufacturer, device().model) == ("Pixel 9", "Samsung", "SM-S938B")
    assert (device().sw_version, device().hw_version, device().serial_number) == (
        "1.0.0",
        "Android 16",
        installation.installation_id,
    )
    assert device().via_device_id == companion_device.id

    device_registry.async_update_device(companion_device.id, name_by_user="Julian's phone")
    await hass.async_block_till_done()
    assert device().name == "Julian's phone"

    device_registry.async_update_device(device().id, name_by_user="Alarm phone")
    device_registry.async_update_device(companion_device.id, name_by_user="Renamed again")
    await hass.async_block_till_done()
    assert (device().name, device().name_by_user) == ("Renamed again", "Alarm phone")
