"""Installation devices, test button, persistence and cleanup."""

from datetime import timedelta

import pytest
from freezegun.api import FrozenDateTimeFactory
from homeassistant.auth.models import User
from homeassistant.config_entries import ConfigEntryState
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


async def test_phone_shows_up_once_paired(hass: HomeAssistant, manager: InstallationManager) -> None:
    """An app that registered but did not pair yet is no phone in HA: no subentry, device or entities."""
    installation = manager.async_register("user", "Pixel 9", "1.0.0", "Google Pixel 9", "16", 36)
    await hass.async_block_till_done()
    assert (installation.paired, installation.subentry_id, hass.states.get(BUTTON)) == (False, None, None)


async def test_deleting_the_subentry_removes_the_installation(
    hass: HomeAssistant,
    hass_ws_client: WebSocketGenerator,
    avertly_entry: MockConfigEntry,
    installation: Installation,
    device_registry: dr.DeviceRegistry,
    entity_registry: er.EntityRegistry,
) -> None:
    """A phone is deleted through its subentry, which takes device and key along; the device alone cannot go."""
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
    assert not (await client.receive_json())["success"]
    await client.send_json_auto_id(
        {
            "type": "config_entries/subentries/delete",
            "entry_id": avertly_entry.entry_id,
            "subentry_id": installation.subentry_id,
        }
    )
    assert (await client.receive_json())["success"]
    await hass.async_block_till_done()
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
    installation: Installation,
    companion_device: dr.DeviceEntry,
    device_registry: dr.DeviceRegistry,
) -> None:
    """Name, manufacturer and model come from the Companion device; a name set by the user wins.

    The subentry, a section of the integration page, is named like the device.
    """
    device_registry.async_update_device(companion_device.id, manufacturer="Samsung", model="SM-S938B")
    await hass.async_block_till_done()

    def device() -> dr.DeviceEntry:
        return device_registry.async_get_device_by_identifier(
            (DOMAIN, installation.installation_id), avertly_entry.entry_id
        )

    def title() -> str:
        return avertly_entry.subentries[installation.subentry_id].title

    assert (device().name, device().manufacturer, device().model, title()) == (
        "Pixel 9",
        "Samsung",
        "SM-S938B",
        "Pixel 9",
    )
    assert (device().sw_version, device().hw_version, device().serial_number) == (
        "1.0.0",
        "Android 16",
        installation.installation_id,
    )
    assert device().via_device_id == companion_device.id

    device_registry.async_update_device(companion_device.id, name_by_user="Julian's phone")
    await hass.async_block_till_done()
    assert (device().name, title()) == ("Julian's phone", "Julian's phone")

    device_registry.async_update_device(device().id, name_by_user="Alarm phone")
    device_registry.async_update_device(companion_device.id, name_by_user="Renamed again")
    await hass.async_block_till_done()
    assert (device().name, device().name_by_user, title()) == ("Renamed again", "Alarm phone", "Alarm phone")


async def test_phones_of_earlier_versions_move_into_subentries(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    installation: Installation,
    device_registry: dr.DeviceRegistry,
    entity_registry: er.EntityRegistry,
) -> None:
    """Earlier versions kept phones without subentry; loading moves the device and its entities into one."""
    old_subentry = installation.subentry_id
    device = device_registry.async_get_device_by_identifier(
        (DOMAIN, installation.installation_id), avertly_entry.entry_id
    )
    # The state before: device and entities directly on the entry, no subentry
    await hass.config_entries.async_unload(avertly_entry.entry_id)
    device_registry.async_update_device(device.id, new_config_subentry_id=None)
    for entity in er.async_entries_for_device(entity_registry, device.id):
        entity_registry.async_update_entity(entity.entity_id, config_subentry_id=None)
    # Device and entities no longer belong to it, so removing it leaves them alone
    hass.config_entries.async_remove_subentry(avertly_entry, old_subentry)

    assert await hass.config_entries.async_setup(avertly_entry.entry_id)
    await hass.async_block_till_done()
    (moved,) = avertly_entry.runtime_data.installations.installations
    assert avertly_entry.subentries[moved.subentry_id].unique_id == installation.installation_id
    assert device_registry.async_get(device.id).config_subentry_id == moved.subentry_id
    assert {e.config_subentry_id for e in er.async_entries_for_device(entity_registry, device.id)} == {
        moved.subentry_id
    }
    assert hass.states.get(BUTTON) is not None
