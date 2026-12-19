"""Entities for dashboards: the integration's own device, alarm events and counters, last contact."""

import pytest
from freezegun.api import FrozenDateTimeFactory
from homeassistant.auth.models import User
from homeassistant.const import STATE_UNKNOWN
from homeassistant.core import Context, HomeAssistant
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers import entity_registry as er
from homeassistant.util import dt as dt_util
from pytest_homeassistant_custom_component.common import MockConfigEntry, async_capture_events

from custom_components.avertly import async_remove_config_entry_device
from custom_components.avertly.const import DOMAIN, EVENT_TRIGGERED, KEY_MAX_AGE, Status
from custom_components.avertly.installations import Installation, InstallationManager
from custom_components.avertly.sensor import LastContactSensor, LastKeyRenewalSensor, NextKeyRenewalSensor

from .conftest import add_alarm_type

ACTIVE = "sensor.avertly_active_alarms"
ALARMS = "sensor.avertly_alarms"
UNACKNOWLEDGED = "sensor.avertly_unacknowledged_alarms"
EVENT = "event.avertly_alarm"
FIRE_EVENT = "event.fire_alarm"
FIRE_ALARMS = "sensor.fire_alarms"


async def trigger(hass: HomeAssistant, **data) -> str:
    response = await hass.services.async_call(DOMAIN, "trigger", data, blocking=True, return_response=True)
    return response["alarm_id"]


async def end(hass: HomeAssistant, alarm_id: str) -> None:
    await hass.services.async_call(DOMAIN, "end", {"alarm_id": alarm_id}, blocking=True)


def value(hass: HomeAssistant, entity_id: str) -> str:
    return hass.states.get(entity_id).state


async def test_service_device(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """Apart from the devices: a service device without test button, which cannot be deleted on its own."""
    device = dr.async_get(hass).async_get_device_by_identifier((DOMAIN, avertly_entry.entry_id), avertly_entry.entry_id)
    assert (device.name, device.model, device.entry_type) == ("Avertly", "Integration", dr.DeviceEntryType.SERVICE)
    domains = {e.domain for e in er.async_entries_for_device(er.async_get(hass), device.id)}
    assert domains == {"event", "sensor"}
    assert not await async_remove_config_entry_device(hass, avertly_entry, device)


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_alarm_entities(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, installation: Installation, hass_admin_user: User
) -> None:
    """Counters, the active list and the events follow triggering, acknowledging and ending."""
    hass.states.async_set("person.julian", "home", {"user_id": hass_admin_user.id, "friendly_name": "Julian"})
    alarm_type_id = await add_alarm_type(hass, avertly_entry, name="Fire")
    alarms = avertly_entry.runtime_data.alarms

    fire = await trigger(hass, alarm_type="siren.fire")
    await hass.async_block_till_done()
    assert (value(hass, ACTIVE), value(hass, ALARMS), value(hass, FIRE_ALARMS)) == ("1", "1", "1")
    [listed] = hass.states.get(ACTIVE).attributes["alarms"]
    assert {k: listed[k] for k in ("alarm_id", "title", "alarm_type", "entity_id", "devices", "devices_reached")} == {
        "alarm_id": fire,
        "title": "Fire",
        "alarm_type": alarm_type_id,
        "entity_id": "siren.fire",
        "devices": 1,
        "devices_reached": 0,
    }
    for entity_id in (EVENT, FIRE_EVENT):
        assert hass.states.get(entity_id).attributes["event_type"] == "triggered"

    alarms.async_report(hass_admin_user.id, installation.installation_id, fire, Status.ACKNOWLEDGED, 0)
    await hass.async_block_till_done()
    attributes = hass.states.get(FIRE_EVENT).attributes
    assert (attributes["event_type"], attributes["acknowledged_by"]) == ("acknowledged", "Julian")
    await end(hass, fire)

    # Without alarm type: only on the integration's device; ended unacknowledged
    door = await trigger(hass, title="Door")
    await end(hass, door)
    await hass.async_block_till_done()
    assert (value(hass, ACTIVE), value(hass, ALARMS), value(hass, UNACKNOWLEDGED), value(hass, FIRE_ALARMS)) == (
        "0",
        "2",
        "1",
        "1",
    )
    attributes = hass.states.get(EVENT).attributes
    assert (attributes["event_type"], attributes["title"], attributes["reason"]) == ("ended", "Door", "action")
    assert hass.states.get(FIRE_EVENT).attributes["event_type"] == "ended"


@pytest.mark.usefixtures("notify_calls")
async def test_ended_by_a_person_is_no_unacknowledged_alarm(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, installation: Installation, hass_admin_user: User
) -> None:
    """Ending is a reaction too: in the app or by a user in HA; automations and the auto end are not."""
    alarms = avertly_entry.runtime_data.alarms
    in_app = await trigger(hass, title="Door")
    await alarms.async_end_from_app(hass_admin_user.id, installation.installation_id, in_app)
    in_ha = await trigger(hass, title="Door")
    await hass.services.async_call(
        DOMAIN, "end", {"alarm_id": in_ha}, blocking=True, context=Context(user_id=hass_admin_user.id)
    )
    automated = await trigger(hass, title="Door")
    await end(hass, automated)
    await hass.async_block_till_done()
    assert value(hass, UNACKNOWLEDGED) == "1"


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_counts_survive_a_restart(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    await trigger(hass, title="Door")
    assert await hass.config_entries.async_reload(avertly_entry.entry_id)
    await hass.async_block_till_done()
    assert value(hass, ALARMS) == "1"


@pytest.mark.usefixtures("notify_calls")
async def test_test_alarms_are_no_alarms_of_the_house(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, installation: Installation
) -> None:
    """A device's test shows in neither entities nor the events automations are built on."""
    fired = async_capture_events(hass, EVENT_TRIGGERED)
    await avertly_entry.runtime_data.alarms.async_send_test(installation, "Test", None)
    await hass.async_block_till_done()
    assert (value(hass, ACTIVE), value(hass, ALARMS), value(hass, EVENT)) == ("0", "0", STATE_UNKNOWN)
    assert fired == []


@pytest.mark.usefixtures("installation")
async def test_rarely_needed_device_sensors_are_disabled_by_default(entity_registry: er.EntityRegistry) -> None:
    for entity_id in (
        "sensor.pixel_9_last_contact",
        "sensor.pixel_9_last_key_renewal",
        "sensor.pixel_9_next_key_renewal",
        "sensor.pixel_9_next_silent_test",
    ):
        assert entity_registry.async_get(entity_id).disabled_by is er.RegistryEntryDisabler.INTEGRATION


@pytest.fixture
def key_renewal_enabled(monkeypatch: pytest.MonkeyPatch) -> None:
    """Disabled by default; before the device is paired, so their entities are created enabled."""
    monkeypatch.setattr(LastKeyRenewalSensor, "_attr_entity_registry_enabled_default", True)
    monkeypatch.setattr(NextKeyRenewalSensor, "_attr_entity_registry_enabled_default", True)


async def test_key_renewal(
    key_renewal_enabled: None,
    hass: HomeAssistant,
    manager: InstallationManager,
    hass_admin_user: User,
    installation: Installation,
    freezer: FrozenDateTimeFactory,
) -> None:
    """Last: when the current key became current; next: 90 days later. Both move with a confirmed renewal."""

    def shown(which: str) -> float:
        return dt_util.parse_datetime(value(hass, f"sensor.pixel_9_{which}_key_renewal")).timestamp()

    assert (shown("last"), shown("next")) == (installation.key_created, installation.key_created + KEY_MAX_AGE)
    first = shown("last")
    freezer.tick(60)
    key = manager.async_new_key(hass_admin_user.id, installation.installation_id)
    manager.async_confirm_key(hass_admin_user.id, installation.installation_id, key.kid)
    await hass.async_block_till_done()
    assert (shown("last"), shown("next")) == (first + 60, first + 60 + KEY_MAX_AGE)


@pytest.fixture
def last_contact_enabled(monkeypatch: pytest.MonkeyPatch) -> None:
    """Disabled by default; before the device is paired, so its entity is created enabled."""
    monkeypatch.setattr(LastContactSensor, "_attr_entity_registry_enabled_default", True)


async def test_last_contact(
    last_contact_enabled: None,
    hass: HomeAssistant,
    manager: InstallationManager,
    installation: Installation,
    hass_admin_user: User,
    freezer: FrozenDateTimeFactory,
) -> None:
    """Every request of the app counts, nobody else asks for the installation; a burst is one contact."""

    def contact(at: str) -> None:
        freezer.move_to(at)
        manager.get_for_user(hass_admin_user.id, installation.installation_id)

    contact("2026-12-08 12:00:00+00:00")
    await hass.async_block_till_done()
    assert value(hass, "sensor.pixel_9_last_contact") == "2026-12-08T12:00:00+00:00"

    contact("2026-12-08 12:00:59+00:00")
    await hass.async_block_till_done()
    assert value(hass, "sensor.pixel_9_last_contact") == "2026-12-08T12:00:00+00:00"

    contact("2026-12-08 12:01:00+00:00")
    await hass.async_block_till_done()
    assert value(hass, "sensor.pixel_9_last_contact") == "2026-12-08T12:01:00+00:00"
