"""Alarms: recipients, storage across restarts, auto end and cleanup."""

import time
from datetime import timedelta

import pytest
from freezegun.api import FrozenDateTimeFactory
from homeassistant.auth.models import User
from homeassistant.core import HomeAssistant, ServiceCall
from homeassistant.helpers import device_registry as dr
from pytest_homeassistant_custom_component.common import (
    MockConfigEntry,
    async_capture_events,
    async_fire_time_changed,
    async_mock_service,
)

from custom_components.avertly.alarms import AlarmManager, Recipients
from custom_components.avertly.const import (
    ALARM_RETENTION,
    CUSTOM_ALARM_TYPE,
    DOMAIN,
    EVENT_ENDED,
    EVENT_STATUS,
    MAX_STORED_ALARMS,
    EndReason,
    EndWhen,
    Level,
    Status,
)
from custom_components.avertly.crypto import Key
from custom_components.avertly.installations import Installation, InstallationManager
from custom_components.avertly.messages import AlarmContent, new_id

from .conftest import pair, received


@pytest.fixture
def alarms(avertly_entry: MockConfigEntry) -> AlarmManager:
    return avertly_entry.runtime_data.alarms


def content(**changes) -> AlarmContent:
    return AlarmContent(
        alarm_id=new_id(),
        alarm_type=CUSTOM_ALARM_TYPE,
        level=Level.EMERGENCY,
        title="Fire",
        started=int(time.time()),
        **changes,
    )


async def test_recipients(
    hass: HomeAssistant,
    alarms: AlarmManager,
    manager: InstallationManager,
    installation: Installation,
    hass_admin_user: User,
    hass_read_only_user: User,
    device_registry: dr.DeviceRegistry,
) -> None:
    """People stand for their paired devices; devices add to them; nobody twice, unpaired never."""
    other = await pair(hass, manager, hass_read_only_user, "Tablet")
    manager.async_register(hass_admin_user.id, "Unpaired", "1.0.0", "x", "16", 36)
    hass.states.async_set("person.admin", "home", {"user_id": hass_admin_user.id})
    other_device = device_registry.async_get_device_by_identifier(
        (DOMAIN, other.installation_id), manager.entry.entry_id
    )

    def ids(recipients: Recipients) -> set[str]:
        return {i.installation_id for i in alarms.resolve(recipients)}

    assert ids(Recipients(all_devices=True)) == {installation.installation_id, other.installation_id}
    assert ids(Recipients(people=("person.admin",))) == {installation.installation_id}
    assert ids(Recipients(people=("person.admin",), devices=(other_device.id,))) == {
        installation.installation_id,
        other.installation_id,
    }
    assert ids(Recipients(people=("person.unknown",))) == set()


@pytest.mark.usefixtures("notify_calls")
async def test_alarms_survive_a_restart(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, installation: Installation, freezer: FrozenDateTimeFactory
) -> None:
    """Active alarms and their auto end come back after a reload."""
    alarm = await avertly_entry.runtime_data.alarms.async_trigger(
        content(auto_end_after=60), [installation], alarm_type_name=None, can_end=True
    )
    assert await hass.config_entries.async_reload(avertly_entry.entry_id)
    await hass.async_block_till_done()
    restored = avertly_entry.runtime_data.alarms.get(alarm.alarm_id)
    assert restored.active
    assert restored.to_store() == alarm.to_store()

    ended = async_capture_events(hass, EVENT_ENDED)
    freezer.tick(timedelta(seconds=61))
    async_fire_time_changed(hass)
    await hass.async_block_till_done()
    assert (ended[0].data["alarm_id"], ended[0].data["reason"]) == (alarm.alarm_id, "auto_end")
    assert not restored.active


async def test_cleanup(
    hass: HomeAssistant,
    alarms: AlarmManager,
    installation: Installation,
    notify_calls: list[ServiceCall],
    freezer: FrozenDateTimeFactory,
) -> None:
    """Ended alarms go after the retention time or beyond the limit; active ones stay."""
    old = await alarms.async_trigger(content(), [installation], alarm_type_name=None, can_end=True)
    await alarms.async_end(old, EndReason.ACTION)
    active = await alarms.async_trigger(content(), [installation], alarm_type_name=None, can_end=True)
    freezer.tick(timedelta(seconds=ALARM_RETENTION + 1))
    alarms.async_cleanup()
    assert alarms.get(old.alarm_id) is None
    assert alarms.get(active.alarm_id) is not None

    for _ in range(MAX_STORED_ALARMS + 5):
        alarm = await alarms.async_trigger(content(), [installation], alarm_type_name=None, can_end=True)
        await alarms.async_end(alarm, EndReason.ACTION)
    assert len(alarms.for_installation(installation.user_id, installation.installation_id)) == MAX_STORED_ALARMS
    assert alarms.get(active.alarm_id) is not None


async def test_unreachable_device_does_not_stop_the_alarm(
    hass: HomeAssistant,
    alarms: AlarmManager,
    manager: InstallationManager,
    installation: Installation,
    hass_read_only_user: User,
    notify_calls: list[ServiceCall],
) -> None:
    """Devices that cannot be reached are left out; the others ring."""
    other = await pair(hass, manager, hass_read_only_user, "Tablet")
    hass.services.async_remove("notify", "mobile_app_tablet")
    alarm = await alarms.async_trigger(content(), [installation, other], alarm_type_name=None, can_end=True)
    assert list(alarm.progress) == [installation.installation_id]
    assert len(notify_calls) == 1


async def test_a_failing_device_does_not_keep_the_others_ringing(
    hass: HomeAssistant,
    alarms: AlarmManager,
    manager: InstallationManager,
    installation: Installation,
    hass_read_only_user: User,
    notify_calls: list[ServiceCall],
    key: Key,
) -> None:
    """The end reaches every device, also when sending to one fails unexpectedly."""
    other = await pair(hass, manager, hass_read_only_user, "Tablet")
    alarm = await alarms.async_trigger(content(), [other, installation], alarm_type_name=None, can_end=True)

    async def broken(_: ServiceCall) -> None:
        raise RuntimeError("broken notify action")

    hass.services.async_register("notify", "mobile_app_tablet", broken)
    await alarms.async_end(alarm, EndReason.ACTION)
    assert received(notify_calls[-1], key)["type"] == "ended"


@pytest.mark.usefixtures("notify_calls")
async def test_acknowledged_by_names_each_person_once(
    hass: HomeAssistant,
    alarms: AlarmManager,
    manager: InstallationManager,
    installation: Installation,
    hass_admin_user: User,
) -> None:
    """A person acknowledging on two devices is listed once."""
    hass.states.async_set("person.julian", "home", {"user_id": hass_admin_user.id, "friendly_name": "Julian"})
    tablet = await pair(hass, manager, hass_admin_user, "Tablet")
    alarm = await alarms.async_trigger(content(), [installation, tablet], alarm_type_name=None, can_end=True)
    for device in (installation, tablet):
        alarms.async_report(hass_admin_user.id, device.installation_id, alarm.alarm_id, Status.ACKNOWLEDGED, 0)
    assert alarms.acknowledged_by(alarm) == ["Julian"]


@pytest.mark.usefixtures("notify_calls")
async def test_acknowledged_after_the_end(
    hass: HomeAssistant,
    alarms: AlarmManager,
    manager: InstallationManager,
    installation: Installation,
    hass_admin_user: User,
) -> None:
    """A device that was offline acknowledges late: it counts, but the others already know it is over."""
    tablet = await pair(hass, manager, hass_admin_user, "Tablet")
    tablet_calls = async_mock_service(hass, "notify", "mobile_app_tablet")
    alarm = await alarms.async_trigger(content(), [installation, tablet], alarm_type_name=None, can_end=True)
    await alarms.async_end(alarm, EndReason.ACTION)
    tablet_calls.clear()
    events = async_capture_events(hass, EVENT_STATUS)

    alarms.async_report(hass_admin_user.id, installation.installation_id, alarm.alarm_id, Status.ACKNOWLEDGED, 0)
    await hass.async_block_till_done()

    assert tablet_calls == []
    assert [e.data["status"] for e in events] == ["delivered", "displayed", "acknowledged"]


@pytest.mark.usefixtures("notify_calls")
async def test_events_say_who_acknowledged_and_how_long_it_lasted(
    hass: HomeAssistant,
    alarms: AlarmManager,
    manager: InstallationManager,
    installation: Installation,
    hass_admin_user: User,
    hass_read_only_user: User,
    freezer: FrozenDateTimeFactory,
) -> None:
    """Acknowledged people as person entities, each once; a device without person is left out."""
    hass.states.async_set("person.julian", "home", {"user_id": hass_admin_user.id})
    tablet = await pair(hass, manager, hass_admin_user, "Tablet")
    guest = await pair(hass, manager, hass_read_only_user, "Guest")
    statuses = async_capture_events(hass, EVENT_STATUS)
    ended = async_capture_events(hass, EVENT_ENDED)
    alarm = await alarms.async_trigger(content(), [installation, tablet, guest], alarm_type_name=None, can_end=True)
    for device in (installation, tablet, guest):
        alarms.async_report(device.user_id, device.installation_id, alarm.alarm_id, Status.ACKNOWLEDGED, 0)
    assert statuses[-1].data["acknowledged_people"] == ["person.julian"]

    freezer.tick(timedelta(seconds=75))
    await alarms.async_end(alarm, EndReason.ACTION)
    assert (ended[0].data["acknowledged_people"], ended[0].data["duration"]) == (["person.julian"], 75)


@pytest.mark.parametrize(("end_when", "ended_after"), [(EndWhen.NEVER, None), (EndWhen.FIRST, 1), (EndWhen.ALL, 2)])
@pytest.mark.usefixtures("notify_calls")
async def test_ends_on_acknowledgement(
    hass: HomeAssistant,
    alarms: AlarmManager,
    manager: InstallationManager,
    installation: Installation,
    hass_read_only_user: User,
    end_when: EndWhen,
    ended_after: int | None,
) -> None:
    """Never, on the first or once every recipient acknowledged, as the alarm type says."""
    tablet = await pair(hass, manager, hass_read_only_user, "Tablet")
    alarm = await alarms.async_trigger(
        content(), [installation, tablet], alarm_type_name=None, can_end=True, end_when_acknowledged=end_when
    )
    for count, device in enumerate((installation, tablet), 1):
        alarms.async_report(device.user_id, device.installation_id, alarm.alarm_id, Status.ACKNOWLEDGED, 0)
        await hass.async_block_till_done()
        assert alarm.active == (ended_after is None or count < ended_after)
    if ended_after:
        assert alarm.end_reason == EndReason.ACKNOWLEDGED


@pytest.mark.parametrize("follow", [True, False])
@pytest.mark.usefixtures("notify_calls")
async def test_acknowledging_stops_own_devices(
    hass: HomeAssistant,
    alarms: AlarmManager,
    manager: InstallationManager,
    installation: Installation,
    hass_admin_user: User,
    follow: bool,
) -> None:
    """The user's other devices stop unless switched off, e.g. a tablet several people use."""
    hass.states.async_set("person.julian", "home", {"user_id": hass_admin_user.id, "friendly_name": "Julian"})
    tablet = await pair(hass, manager, hass_admin_user, "Tablet")
    manager.async_set_follow_acknowledgements(tablet.installation_id, follow)
    tablet_calls = async_mock_service(hass, "notify", "mobile_app_tablet")
    alarm = await alarms.async_trigger(content(), [installation, tablet], alarm_type_name=None, can_end=True)
    tablet_calls.clear()

    alarms.async_report(hass_admin_user.id, installation.installation_id, alarm.alarm_id, Status.ACKNOWLEDGED, 0)
    await hass.async_block_till_done()

    device = manager.device_name(installation)
    pushes = [received(call, tablet.key) for call in tablet_calls]
    assert pushes == ([{**pushes[0], "data": {"alarm_id": alarm.alarm_id, "device": device}}] if follow else [])
    if follow:
        assert pushes[0]["type"] == "acknowledged"
    assert alarms.acknowledged_elsewhere(alarm, tablet.installation_id) == follow
    # The user's own devices are named on the tablet, not as a person who acknowledged
    assert (
        alarms.acknowledged_by(alarm, tablet.installation_id),
        alarms.acknowledged_on(alarm, tablet.installation_id),
    ) == (
        [],
        [device],
    )
    assert alarms.acknowledged_by(alarm) == ["Julian"]
