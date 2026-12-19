"""Actions avertly.trigger and avertly.end, including the broadcast sent to the Companion app."""

import asyncio
from pathlib import Path

import probatio
import pytest
from freezegun.api import FrozenDateTimeFactory
from homeassistant.core import HomeAssistant, ServiceCall
from homeassistant.exceptions import HomeAssistantError, ServiceValidationError
from homeassistant.helpers import device_registry as dr
from homeassistant.util import dt as dt_util
from homeassistant.util.yaml import load_yaml_dict
from pytest_homeassistant_custom_component.common import MockConfigEntry, async_capture_events, async_fire_time_changed

from custom_components import avertly
from custom_components.avertly.const import (
    DOMAIN,
    EVENT_ENDED,
    EVENT_TRIGGERED,
    MAX_TEXT_LENGTH,
    MAX_TITLE_LENGTH,
    EndWhen,
    Status,
)
from custom_components.avertly.crypto import Key
from custom_components.avertly.installations import Installation

from .conftest import NOTIFY_ACTION, add_alarm_type, received

SIREN = "siren.fire"


async def trigger(hass: HomeAssistant, **data) -> str:
    response = await hass.services.async_call(DOMAIN, "trigger", data, blocking=True, return_response=True)
    return response["alarm_id"]


async def test_ad_hoc_alarm(
    hass: HomeAssistant,
    avertly_entry: MockConfigEntry,
    installation: Installation,
    notify_calls: list[ServiceCall],
    key: Key,
) -> None:
    """Without an alarm type: own title and level, to all people; the event names devices and people for automations."""
    hass.states.async_set("person.julian", "home", {"user_id": installation.user_id})
    triggered = async_capture_events(hass, EVENT_TRIGGERED)
    alarm_id = await trigger(hass, title="Doorbell", text="Front door", level="alert", auto_end_after=600)

    message = received(notify_calls[0], key)
    assert message["type"] == "alarm"
    assert message["ts"] == message["data"]["started"]
    assert message["data"] | {"started": 0} == {
        "alarm_id": alarm_id,
        "alarm_type": "custom",
        "level": "alert",
        "title": "Doorbell",
        "text": "Front door",
        "started": 0,
        "auto_end_after": 600,
    }
    assert triggered[0].data == {
        "alarm_id": alarm_id,
        "alarm_type": "custom",
        "alarm_type_name": None,
        "entity_id": None,
        "level": "alert",
        "title": "Doorbell",
        "text": "Front door",
        "started": dt_util.utc_from_timestamp(message["data"]["started"]).isoformat(),
        "recipients": [installation.installation_id],
        "devices": [avertly_entry.runtime_data.installations.device_id(installation)],
        "people": ["person.julian"],
    }


def test_actions_leave_every_field_unset_in_the_editor() -> None:
    """The automation editor fills in a field's default, which would override the alarm type's setting."""
    actions = load_yaml_dict(str(Path(avertly.__file__).parent / "services.yaml"))

    def defaults(fields: dict) -> list[str]:
        found = []
        for name, field in fields.items():
            found += defaults(field["fields"]) if "fields" in field else ([name] if "default" in field else [])
        return found

    assert {action: defaults(a["fields"]) for action, a in actions.items()} == {"trigger": [], "end": []}


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_ad_hoc_alarm_needs_a_title(hass: HomeAssistant) -> None:
    with pytest.raises(ServiceValidationError) as err:
        await trigger(hass, text="No title")
    assert err.value.translation_key == "title_required"


@pytest.mark.usefixtures("installation")
async def test_alarm_type_with_overrides(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, notify_calls: list[ServiceCall], key: Key
) -> None:
    """The type's settings, with title and text changed in the call."""
    alarm_type_id = await add_alarm_type(hass, avertly_entry, name="Fire", text="Leave the house", auto_end_after=300)
    await trigger(hass, alarm_type=SIREN, title="Fire in the kitchen")

    data = received(notify_calls[0], key)["data"]
    assert (data["alarm_type"], data["level"], data["title"], data["text"], data["auto_end_after"]) == (
        alarm_type_id,
        "emergency",
        "Fire in the kitchen",
        "Leave the house",
        300,
    )


@pytest.mark.usefixtures("installation")
async def test_alarm_type_level_can_change(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, notify_calls: list[ServiceCall], key: Key
) -> None:
    """E.g. the doorbell only as a notification at night; it stays an alarm of its type."""
    alarm_type_id = await add_alarm_type(hass, avertly_entry)
    await trigger(hass, alarm_type=SIREN, level="info")
    data = received(notify_calls[0], key)["data"]
    assert (data["alarm_type"], data["level"]) == (alarm_type_id, "info")


@pytest.mark.usefixtures("installation")
async def test_look_can_change(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, notify_calls: list[ServiceCall], key: Key
) -> None:
    """Icon and color of the call replace the type's for this alarm."""
    await add_alarm_type(hass, avertly_entry, icon="mdi:fire", color="red")
    await trigger(hass, alarm_type=SIREN, icon="mdi:fire-alert", color="black")
    data = received(notify_calls[0], key)["data"]
    assert (data["icon"], data["color"]) == ("mdi:fire-alert", "black")


@pytest.mark.usefixtures("installation")
async def test_ad_hoc_alarm_with_look(hass: HomeAssistant, notify_calls: list[ServiceCall], key: Key) -> None:
    await trigger(hass, title="Find my tablet", icon="mdi:tablet", color="black")
    data = received(notify_calls[0], key)["data"]
    assert (data["icon"], data["color"]) == ("mdi:tablet", "black")


@pytest.mark.usefixtures("installation", "notify_calls")
@pytest.mark.parametrize(
    ("look", "field"), [({"icon": "hass:fire"}, "icon"), ({"icon": "fire"}, "icon"), ({"color": "white"}, "color")]
)
async def test_look_must_be_known(hass: HomeAssistant, look: dict[str, str], field: str) -> None:
    """Only icons and colors the app can show."""
    with pytest.raises(probatio.Invalid) as err:
        await trigger(hass, title="Fire", **look)
    assert err.value.path == [field]


@pytest.mark.usefixtures("installation")
async def test_sound_can_change(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, notify_calls: list[ServiceCall], key: Key
) -> None:
    await add_alarm_type(hass, avertly_entry, sound="glass", ring_for=30)
    await trigger(hass, alarm_type=SIREN, sound="falling_tone", ring_for=0)
    data = received(notify_calls[0], key)["data"]
    assert (data["sound"], data["ring_for"]) == ("falling_tone", 0)


@pytest.mark.usefixtures("installation")
async def test_info_rings_without_sound(hass: HomeAssistant, notify_calls: list[ServiceCall], key: Key) -> None:
    """Info rings once through its notification channel; a sound in the call is dropped, not sent."""
    await trigger(hass, title="Mail", level="info", sound="glass", ring_for=10)
    data = received(notify_calls[0], key)["data"]
    assert "sound" not in data
    assert "ring_for" not in data


@pytest.mark.usefixtures("installation", "notify_calls")
@pytest.mark.parametrize(
    ("ringing", "field"),
    [({"sound": "gong"}, "sound"), ({"ring_for": -1}, "ring_for"), ({"ring_for": 1801}, "ring_for")],
)
async def test_sound_must_be_known(hass: HomeAssistant, ringing: dict, field: str) -> None:
    """Only sounds the app has, and no ring time beyond 30 minutes."""
    with pytest.raises(probatio.Invalid) as err:
        await trigger(hass, title="Fire", **ringing)
    assert err.value.path == [field]


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_ending_can_change(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """Ending on acknowledgement and from the app are behavior of this one alarm, not of the type."""
    await add_alarm_type(hass, avertly_entry, end_when_acknowledged="never", can_end=True)
    alarm = avertly_entry.runtime_data.alarms.get(
        await trigger(hass, alarm_type=SIREN, end_when_acknowledged="first", can_end=False)
    )
    assert (alarm.end_when_acknowledged, alarm.can_end) == (EndWhen.FIRST, False)


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_ad_hoc_alarm_ending(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """Without alarm type: endable from the app, not on acknowledgement, unless the call says so."""
    alarms = avertly_entry.runtime_data.alarms
    default = alarms.get(await trigger(hass, title="Doorbell"))
    changed = alarms.get(await trigger(hass, title="Doorbell", end_when_acknowledged="all", can_end=False))
    assert (default.end_when_acknowledged, default.can_end) == (EndWhen.NEVER, True)
    assert (changed.end_when_acknowledged, changed.can_end) == (EndWhen.ALL, False)


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_alarm_type_must_be_one_of_avertly(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """Another siren is an error, not an alarm without type; triggering takes exactly one type."""
    with pytest.raises(ServiceValidationError) as err:
        await trigger(hass, alarm_type="siren.kitchen", title="Fire")
    assert err.value.translation_key == "no_alarm_type"
    await add_alarm_type(hass, avertly_entry, name="Fire")
    await add_alarm_type(hass, avertly_entry, name="Doorbell")
    with pytest.raises(probatio.Invalid):
        await trigger(hass, alarm_type=[SIREN, "siren.doorbell"])


@pytest.mark.usefixtures("installation")
async def test_end(hass: HomeAssistant, notify_calls: list[ServiceCall], key: Key) -> None:
    ended = async_capture_events(hass, EVENT_ENDED)
    first = await trigger(hass, title="One")
    second = await trigger(hass, title="Two")

    await hass.services.async_call(DOMAIN, "end", {"alarm_id": first}, blocking=True)
    assert received(notify_calls[2], key)["data"] == {"alarm_id": first}
    assert (ended[0].data["alarm_id"], ended[0].data["reason"]) == (first, "action")

    await hass.services.async_call(DOMAIN, "end", {"all_alarms": True}, blocking=True)
    assert [received(c, key)["data"]["alarm_id"] for c in notify_calls[3:]] == [second]

    # Nothing active any more, and an ended alarm stays ended
    await hass.services.async_call(DOMAIN, "end", {"all_alarms": True}, blocking=True)
    await hass.services.async_call(DOMAIN, "end", {"alarm_id": first}, blocking=True)
    assert len(notify_calls) == 4


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_end_by_alarm_type(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """Only the chosen alarm types end; other alarms keep ringing."""
    await add_alarm_type(hass, avertly_entry, name="Fire")
    fire = await trigger(hass, alarm_type=SIREN)
    other = await trigger(hass, title="Doorbell")
    await hass.services.async_call(DOMAIN, "end", {"alarm_types": [SIREN]}, blocking=True)
    alarms = avertly_entry.runtime_data.alarms
    assert (alarms.get(fire).active, alarms.get(other).active) == (False, True)


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_end_needs_a_choice(hass: HomeAssistant) -> None:
    """Ending everything is never the default."""
    alarm_id = await trigger(hass, title="Fire")
    with pytest.raises(ServiceValidationError) as err:
        await hass.services.async_call(DOMAIN, "end", {}, blocking=True)
    assert err.value.translation_key == "nothing_to_end"
    assert (await hass.services.async_call(DOMAIN, "end", {"alarm_id": alarm_id}, blocking=True)) is None


@pytest.mark.usefixtures("installation")
async def test_end_unknown_alarm(hass: HomeAssistant) -> None:
    with pytest.raises(ServiceValidationError) as err:
        await hass.services.async_call(DOMAIN, "end", {"alarm_id": "unknown"}, blocking=True)
    assert err.value.translation_key == "unknown_alarm"


@pytest.mark.usefixtures("installation")
@pytest.mark.parametrize("field", ["title", "text"])
async def test_title_and_text_are_limited(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, notify_calls: list[ServiceCall], field: str
) -> None:
    """They are stored with the alarm; the push shortens a long text by itself."""
    limit = {"title": MAX_TITLE_LENGTH, "text": MAX_TEXT_LENGTH}[field]
    with pytest.raises(probatio.Invalid):
        await trigger(hass, **{"title": "Fire", field: "x" * (limit + 1)})
    assert not notify_calls
    assert not avertly_entry.runtime_data.alarms.all


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_all_people_or_a_selection(hass: HomeAssistant) -> None:
    with pytest.raises(ServiceValidationError) as err:
        await trigger(hass, title="Fire", all_devices=True, people=["person.anna"])
    assert err.value.translation_key == "all_devices_or_selection"


@pytest.mark.usefixtures("avertly_entry")
async def test_no_device(hass: HomeAssistant) -> None:
    with pytest.raises(ServiceValidationError) as err:
        await trigger(hass, title="Fire")
    assert err.value.translation_key == "no_recipients"


@pytest.mark.usefixtures("installation")
async def test_companion_action_missing(hass: HomeAssistant, companion_device: dr.DeviceEntry) -> None:
    """Without the Companion notify action the alarm reaches nobody."""
    hass.services.async_remove("notify", NOTIFY_ACTION)
    with pytest.raises(HomeAssistantError) as err:
        await trigger(hass, title="Fire")
    assert err.value.translation_key == "target_unavailable"
    assert err.value.translation_placeholders == {"device": companion_device.name}


async def until_waiting(entry: MockConfigEntry) -> None:
    """Let the action run until it waits for the alarm."""
    for _ in range(100):
        if entry.runtime_data.alarms._waiters:
            return
        await asyncio.sleep(0)
    raise AssertionError("The action does not wait")


async def test_wait_for_acknowledgement(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, installation: Installation, notify_calls: list[ServiceCall]
) -> None:
    """The action returns once the first person acknowledges, with who it was."""
    # Untracked, so waiting for HA to settle does not wait for the action itself
    call = asyncio.ensure_future(
        hass.services.async_call(
            DOMAIN,
            "trigger",
            {"title": "Fire", "wait_for": "acknowledged", "timeout": 60},
            blocking=True,
            return_response=True,
        )
    )
    await until_waiting(avertly_entry)
    assert not call.done()
    alarm_id = received(notify_calls[0], installation.key)["data"]["alarm_id"]
    avertly_entry.runtime_data.alarms.async_report(
        installation.user_id, installation.installation_id, alarm_id, Status.ACKNOWLEDGED, 0
    )
    response = await call
    assert (response["alarm_id"], response["result"], response["end_reason"]) == (alarm_id, "acknowledged", None)


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_wait_times_out(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, freezer: FrozenDateTimeFactory
) -> None:
    # Untracked, so waiting for HA to settle does not wait for the action itself
    call = asyncio.ensure_future(
        hass.services.async_call(
            DOMAIN,
            "trigger",
            {"title": "Fire", "wait_for": "ended", "timeout": 60},
            blocking=True,
            return_response=True,
        )
    )
    await until_waiting(avertly_entry)
    freezer.tick(61)
    async_fire_time_changed(hass)
    assert (await call)["result"] == "timeout"


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_unloading_ends_a_waiting_action(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """An automation waiting for the alarm gets an error instead of waiting forever."""
    call = asyncio.ensure_future(
        hass.services.async_call(
            DOMAIN,
            "trigger",
            {"title": "Fire", "wait_for": "ended", "timeout": 600},
            blocking=True,
            return_response=True,
        )
    )
    await until_waiting(avertly_entry)
    assert await hass.config_entries.async_unload(avertly_entry.entry_id)
    with pytest.raises(HomeAssistantError) as err:
        await call
    assert err.value.translation_key == "not_loaded"


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_wait_needs_a_timeout(hass: HomeAssistant) -> None:
    with pytest.raises(ServiceValidationError) as err:
        await trigger(hass, title="Fire", wait_for="ended")
    assert err.value.translation_key == "timeout_required"
