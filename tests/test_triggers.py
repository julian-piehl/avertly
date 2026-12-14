"""Avertly triggers in automations: alarm types, people, statuses and reasons."""

import pytest
from homeassistant.components import automation
from homeassistant.core import HomeAssistant, ServiceCall
from homeassistant.setup import async_setup_component
from pytest_homeassistant_custom_component.common import MockConfigEntry, async_mock_service

from custom_components.avertly.const import DOMAIN, Status
from custom_components.avertly.installations import Installation

from .conftest import add_alarm_type, received


async def automation_with(hass: HomeAssistant, *triggers: dict) -> list[ServiceCall]:
    """One automation with these triggers, numbered as trigger IDs, that records the trigger variables."""
    calls = async_mock_service(hass, "test", "automation")
    assert await async_setup_component(
        hass,
        automation.DOMAIN,
        {
            automation.DOMAIN: {
                "triggers": [t | {"id": str(i)} for i, t in enumerate(triggers)],
                "actions": {
                    "action": "test.automation",
                    "data": {
                        "id": "{{ trigger.id }}",
                        "alarm_id": "{{ trigger.alarm_id }}",
                        "entity_id": "{{ trigger.entity_id }}",
                        "person": "{{ trigger.person }}",
                    },
                },
            }
        },
    )
    return calls


async def trigger(hass: HomeAssistant, **data) -> str:
    response = await hass.services.async_call(DOMAIN, "trigger", data, blocking=True, return_response=True)
    await hass.async_block_till_done()
    return response["alarm_id"]


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_alarm_types(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """Only the chosen types; without alarm types every alarm, also those without type."""
    await add_alarm_type(hass, avertly_entry, name="Fire")
    await add_alarm_type(hass, avertly_entry, name="Doorbell")
    calls = await automation_with(
        hass,
        {"trigger": "avertly.alarm_triggered", "options": {"alarm_types": ["siren.fire"]}},
        {"trigger": "avertly.alarm_triggered"},
    )
    fire = await trigger(hass, alarm_type="siren.fire")
    doorbell = await trigger(hass, alarm_type="siren.doorbell")
    without = await trigger(hass, title="Without type")
    assert [(c.data["id"], c.data["alarm_id"]) for c in calls] == [
        (0, fire),
        (1, fire),
        (1, doorbell),
        (1, without),
    ]


async def test_acknowledged_by_person(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, installation: Installation, notify_calls: list[ServiceCall]
) -> None:
    await add_alarm_type(hass, avertly_entry, name="Fire")
    hass.states.async_set("person.julian", "home", {"user_id": installation.user_id})
    calls = await automation_with(
        hass,
        {"trigger": "avertly.alarm_acknowledged", "options": {"people": ["person.julian"]}},
        {"trigger": "avertly.alarm_acknowledged", "options": {"people": ["person.anna"]}},
    )
    alarm_id = await trigger(hass, alarm_type="siren.fire")
    assert received(notify_calls[0], installation.key)["data"]["alarm_id"] == alarm_id
    alarms = avertly_entry.runtime_data.alarms
    alarms.async_report(installation.user_id, installation.installation_id, alarm_id, Status.DISPLAYED, 0)
    await hass.async_block_till_done()
    assert calls == []
    alarms.async_report(installation.user_id, installation.installation_id, alarm_id, Status.ACKNOWLEDGED, 0)
    await hass.async_block_till_done()
    assert [(c.data["id"], c.data["alarm_id"], c.data["person"]) for c in calls] == [(0, alarm_id, "person.julian")]


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_ended_by_reason(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    await add_alarm_type(hass, avertly_entry, name="Fire")
    calls = await automation_with(
        hass,
        {"trigger": "avertly.alarm_ended", "options": {"reason": ["siren"]}},
        {"trigger": "avertly.alarm_ended"},
    )
    await trigger(hass, alarm_type="siren.fire")
    await hass.services.async_call(DOMAIN, "end", {"all_alarms": True}, blocking=True)
    await trigger(hass, alarm_type="siren.fire")
    await hass.services.async_call("siren", "turn_off", {"entity_id": "siren.fire"}, blocking=True)
    await hass.async_block_till_done()
    # Without reasons every end counts
    assert [c.data["id"] for c in calls] == [1, 0, 1]


async def test_status(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, installation: Installation, notify_calls: list[ServiceCall]
) -> None:
    """Without statuses both delivered and displayed count; acknowledgements have their own trigger."""
    calls = await automation_with(
        hass,
        {"trigger": "avertly.alarm_status", "options": {"status": ["displayed"]}},
        {"trigger": "avertly.alarm_status"},
    )
    alarm_id = await trigger(hass, title="Fire")
    alarms = avertly_entry.runtime_data.alarms
    for status in (Status.DELIVERED, Status.DISPLAYED, Status.ACKNOWLEDGED):
        alarms.async_report(installation.user_id, installation.installation_id, alarm_id, status, 0)
    await hass.async_block_till_done()
    assert [c.data["id"] for c in calls] == [1, 0, 1]
