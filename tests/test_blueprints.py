"""The blueprints in blueprints/, run as automations against the integration."""

import asyncio
import shutil
from datetime import timedelta
from pathlib import Path

import pytest
from freezegun.api import FrozenDateTimeFactory
from homeassistant.auth.models import User
from homeassistant.components import automation
from homeassistant.core import HomeAssistant, ServiceCall
from homeassistant.setup import async_setup_component
from homeassistant.util import dt as dt_util
from pytest_homeassistant_custom_component.common import (
    MockConfigEntry,
    async_capture_events,
    async_fire_time_changed,
    async_mock_service,
)

from custom_components.avertly.const import EVENT_TRIGGERED, Status
from custom_components.avertly.installations import Installation

from .conftest import add_alarm_type, pair

BLUEPRINTS = Path(__file__).parents[1] / "blueprints"


@pytest.fixture
def escalation(hass: HomeAssistant, tmp_path: Path) -> None:
    """The escalation blueprint where HA looks for it, in a config folder of this test's own."""
    hass.config.config_dir = str(tmp_path)
    folder = tmp_path / "blueprints/automation/avertly"
    folder.mkdir(parents=True)
    shutil.copy(BLUEPRINTS / "automation/escalation.yaml", folder)


@pytest.fixture(autouse=True)
def julian(hass: HomeAssistant, hass_admin_user: User) -> None:
    """The person of the first device, who gets the alarm type's alarms."""
    hass.states.async_set("person.julian", "home", {"user_id": hass_admin_user.id})


@pytest.fixture
async def sam(hass: HomeAssistant, avertly_entry: MockConfigEntry, hass_read_only_user: User) -> Installation:
    """A second person with a device of their own."""
    hass.states.async_set("person.sam", "home", {"user_id": hass_read_only_user.id})
    return await pair(hass, avertly_entry.runtime_data.installations, hass_read_only_user, "Sam's phone")


async def set_up_escalation(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> list[ServiceCall]:
    """Fire alarm to Julian, after 5 minutes to Sam, after 5 more the last actions, which are returned."""
    await add_alarm_type(hass, avertly_entry, name="Fire", all_devices=False, people=["person.julian"])
    last = async_mock_service(hass, "test", "last")
    assert await async_setup_component(
        hass,
        automation.DOMAIN,
        {
            automation.DOMAIN: {
                "use_blueprint": {
                    "path": "avertly/escalation.yaml",
                    "input": {
                        "when": [{"trigger": "event", "event_type": "smoke"}],
                        "alarm_type": "siren.fire",
                        "second_people": ["person.sam"],
                        "last_actions": [{"action": "test.last"}],
                    },
                }
            }
        },
    )
    return last


async def settle() -> None:
    """Let the automation run up to its next wait; waiting for HA to be done would wait for the automation."""
    for _ in range(50):
        await asyncio.sleep(0)


async def minutes_later(hass: HomeAssistant, freezer: FrozenDateTimeFactory, minutes: int) -> None:
    freezer.tick(timedelta(minutes=minutes))
    async_fire_time_changed(hass, dt_util.utcnow())
    await settle()


@pytest.mark.usefixtures("escalation", "notify_calls")
async def test_escalates_while_nobody_acknowledges(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    installation: Installation,
    sam: Installation,
    freezer: FrozenDateTimeFactory,
) -> None:
    last = await set_up_escalation(hass, avertly_entry)
    sent = async_capture_events(hass, EVENT_TRIGGERED)
    hass.bus.async_fire("smoke")
    await settle()
    assert [e.data["people"] for e in sent] == [["person.julian"]]
    await minutes_later(hass, freezer, 4)
    assert len(sent) == 1
    await minutes_later(hass, freezer, 1)
    assert [e.data["people"] for e in sent][1:] == [["person.sam"]]
    assert last == []
    await minutes_later(hass, freezer, 5)
    assert len(last) == 1


@pytest.mark.usefixtures("escalation", "notify_calls", "sam")
async def test_stops_once_someone_acknowledges(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, installation: Installation, freezer: FrozenDateTimeFactory
) -> None:
    last = await set_up_escalation(hass, avertly_entry)
    sent = async_capture_events(hass, EVENT_TRIGGERED)
    hass.bus.async_fire("smoke")
    await settle()
    avertly_entry.runtime_data.alarms.async_report(
        installation.user_id, installation.installation_id, sent[0].data["alarm_id"], Status.ACKNOWLEDGED, 0
    )
    await minutes_later(hass, freezer, 15)
    assert (len(sent), last) == (1, [])


@pytest.mark.usefixtures("escalation", "notify_calls", "sam")
async def test_other_alarms_of_the_type_stop_nothing(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, installation: Installation, freezer: FrozenDateTimeFactory
) -> None:
    """An older alarm of the same type acknowledged or ended is not this escalation's."""
    await set_up_escalation(hass, avertly_entry)
    sent = async_capture_events(hass, EVENT_TRIGGERED)
    await hass.services.async_call("avertly", "trigger", {"alarm_type": "siren.fire"}, blocking=True)
    older = sent[0].data["alarm_id"]
    hass.bus.async_fire("smoke")
    await settle()
    await minutes_later(hass, freezer, 3)

    avertly_entry.runtime_data.alarms.async_report(
        installation.user_id, installation.installation_id, older, Status.ACKNOWLEDGED, 0
    )
    await settle()
    # Still 5 minutes from the start, not from the other alarm's acknowledgement
    await minutes_later(hass, freezer, 2)

    assert [e.data["people"] for e in sent][2:] == [["person.sam"]]
