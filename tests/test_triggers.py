"""Avertly triggers in automations: alarm types as target, people and reasons."""

import probatio
import pytest
from homeassistant.components import automation
from homeassistant.core import HomeAssistant, ServiceCall
from homeassistant.helpers import entity_registry as er
from homeassistant.helpers import label_registry as lr
from homeassistant.setup import async_setup_component
from pytest_homeassistant_custom_component.common import MockConfigEntry, async_mock_service

from custom_components.avertly.const import DOMAIN, Status
from custom_components.avertly.installations import Installation
from custom_components.avertly.trigger import AlarmTriggered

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
async def test_alarm_types_as_target(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    """Only the targeted types; alarms without type never."""
    await add_alarm_type(hass, avertly_entry, name="Fire")
    await add_alarm_type(hass, avertly_entry, name="Doorbell")
    calls = await automation_with(hass, {"trigger": "avertly.alarm_triggered", "target": {"entity_id": "siren.fire"}})
    fire = await trigger(hass, entity_id="siren.fire")
    await trigger(hass, entity_id="siren.doorbell")
    await trigger(hass, title="Without type")
    assert [(c.data["alarm_id"], c.data["entity_id"]) for c in calls] == [(fire, "siren.fire")]


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_labels_and_devices(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, entity_registry: er.EntityRegistry
) -> None:
    """A label picks the types carrying it; a device stands for its siren."""
    await add_alarm_type(hass, avertly_entry, name="Fire")
    await add_alarm_type(hass, avertly_entry, name="Doorbell")
    label = lr.async_get(hass).async_create("Critical")
    entity_registry.async_update_entity("siren.fire", labels={label.label_id})
    doorbell = entity_registry.async_get("siren.doorbell").device_id
    calls = await automation_with(
        hass,
        {"trigger": "avertly.alarm_triggered", "target": {"label_id": label.label_id}},
        {"trigger": "avertly.alarm_triggered", "target": {"device_id": doorbell}},
    )
    await trigger(hass, entity_id="siren.fire")
    await trigger(hass, entity_id="siren.doorbell")
    assert [(c.data["id"], c.data["entity_id"]) for c in calls] == [(0, "siren.fire"), (1, "siren.doorbell")]


async def test_target_is_required(hass: HomeAssistant) -> None:
    """Like HA's own triggers, so the editor never shows a missing target as valid."""
    with pytest.raises(probatio.Invalid):
        await AlarmTriggered.async_validate_config(hass, {"options": {}})


async def test_acknowledged_by_person(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, installation: Installation, notify_calls: list[ServiceCall]
) -> None:
    await add_alarm_type(hass, avertly_entry, name="Fire")
    hass.states.async_set("person.julian", "home", {"user_id": installation.user_id})
    fire = {"trigger": "avertly.alarm_acknowledged", "target": {"entity_id": "siren.fire"}}
    calls = await automation_with(
        hass, fire | {"options": {"people": ["person.julian"]}}, fire | {"options": {"people": ["person.anna"]}}
    )
    alarm_id = await trigger(hass, entity_id="siren.fire")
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
        {"trigger": "avertly.alarm_ended", "target": {"entity_id": "siren.fire"}, "options": {"reason": ["siren"]}},
    )
    await trigger(hass, entity_id="siren.fire")
    await hass.services.async_call(DOMAIN, "end", {"all_alarms": True}, blocking=True)
    await trigger(hass, entity_id="siren.fire")
    await hass.services.async_call("siren", "turn_off", {"entity_id": "siren.fire"}, blocking=True)
    await hass.async_block_till_done()
    assert len(calls) == 1
