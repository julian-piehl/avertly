"""Avertly conditions in automations: active and acknowledged alarms of the chosen alarm types."""

import pytest
from homeassistant.core import HomeAssistant
from homeassistant.helpers import condition
from pytest_homeassistant_custom_component.common import MockConfigEntry

from custom_components.avertly.const import DOMAIN, Status
from custom_components.avertly.installations import Installation

from .conftest import add_alarm_type


async def check(hass: HomeAssistant, config: dict) -> bool:
    validated = await condition.async_validate_condition_config(hass, config)
    return (await condition.async_from_config(hass, validated))(hass)


async def trigger(hass: HomeAssistant, **data) -> str:
    response = await hass.services.async_call(DOMAIN, "trigger", data, blocking=True, return_response=True)
    return response["alarm_id"]


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_alarm_active(hass: HomeAssistant, avertly_entry: MockConfigEntry) -> None:
    await add_alarm_type(hass, avertly_entry, name="Fire")
    await add_alarm_type(hass, avertly_entry, name="Doorbell")
    fire = {"condition": "avertly.alarm_active", "target": {"entity_id": "siren.fire"}}
    any_type = {"condition": "avertly.alarm_active"}
    ad_hoc = {"condition": "avertly.alarm_active", "options": {"include_ad_hoc": True}}

    await trigger(hass, title="Ad hoc")
    assert (await check(hass, fire), await check(hass, any_type), await check(hass, ad_hoc)) == (False, False, True)
    await trigger(hass, entity_id="siren.doorbell")
    assert (await check(hass, fire), await check(hass, any_type)) == (False, True)
    await trigger(hass, entity_id="siren.fire")
    assert await check(hass, fire)


async def test_alarm_acknowledged(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, installation: Installation, notify_calls
) -> None:
    await add_alarm_type(hass, avertly_entry, name="Fire")
    hass.states.async_set("person.julian", "home", {"user_id": installation.user_id})
    anyone = {"condition": "avertly.alarm_acknowledged", "target": {"entity_id": "siren.fire"}}
    julian = anyone | {"options": {"people": ["person.julian"]}}
    anna = anyone | {"options": {"people": ["person.anna"]}}

    alarm_id = await trigger(hass, entity_id="siren.fire")
    assert not await check(hass, anyone)
    avertly_entry.runtime_data.alarms.async_report(
        installation.user_id, installation.installation_id, alarm_id, Status.ACKNOWLEDGED, 0
    )
    assert (await check(hass, anyone), await check(hass, julian), await check(hass, anna)) == (True, True, False)
