"""Who may trigger and end alarms and change a device's settings through HA (docs/technical/security.md)."""

import pytest
from freezegun.api import FrozenDateTimeFactory
from homeassistant.auth.const import GROUP_ID_USER
from homeassistant.auth.models import User
from homeassistant.core import Context, HomeAssistant
from homeassistant.exceptions import HomeAssistantError, ServiceValidationError, Unauthorized
from pytest_homeassistant_custom_component.common import MockConfigEntry

from custom_components.avertly.const import DOMAIN
from custom_components.avertly.installations import Installation
from custom_components.avertly.permissions import TRIGGER_LIMIT, TRIGGER_WINDOW

from .conftest import SIREN, add_alarm_type, trigger

RENEW_KEY = "button.pixel_9_renew_key"
FOLLOW = "switch.pixel_9_sync_acknowledgements"


@pytest.fixture
async def household_user(hass: HomeAssistant) -> User:
    """A normal HA user: no administrator, not read-only."""
    return await hass.auth.async_create_user("Housemate", group_ids=[GROUP_ID_USER])


def by(user: User) -> Context:
    return Context(user_id=user.id)


async def end(hass: HomeAssistant, alarm_id: str, context: Context | None = None) -> None:
    await hass.services.async_call(DOMAIN, "end", {"alarm_id": alarm_id}, blocking=True, context=context)


def active(entry: MockConfigEntry, alarm_id: str) -> bool:
    return entry.runtime_data.alarms.get(alarm_id).active


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_read_only_users_cannot_trigger_or_end(hass: HomeAssistant, hass_read_only_user: User) -> None:
    alarm_id = await trigger(hass, title="Fire")
    with pytest.raises(Unauthorized):
        await trigger(hass, by(hass_read_only_user), title="Fire")
    with pytest.raises(Unauthorized):
        await end(hass, alarm_id, by(hass_read_only_user))


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_who_may_end_an_alarm_not_for_everyone(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, household_user: User, hass_admin_user: User
) -> None:
    """The alarm type decides for users; administrators and automations may always."""
    protected = await trigger(hass, title="Fire", can_end=False)
    with pytest.raises(ServiceValidationError) as err:
        await end(hass, protected, by(household_user))
    assert err.value.translation_key == "may_not_end"
    assert active(avertly_entry, protected)
    await end(hass, protected, by(hass_admin_user))
    assert not active(avertly_entry, protected)

    by_automation = await trigger(hass, title="Fire", can_end=False)
    await end(hass, by_automation)
    assert not active(avertly_entry, by_automation)


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_users_may_end_what_anyone_may_end(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, household_user: User
) -> None:
    alarm_id = await trigger(hass, title="Fire")
    await end(hass, alarm_id, by(household_user))
    assert not active(avertly_entry, alarm_id)


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_ending_several_ends_all_or_none(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, household_user: User
) -> None:
    """One alarm the user may not end keeps all others active too, so no half-done ending is left."""
    free = await trigger(hass, title="Doorbell")
    protected = await trigger(hass, title="Fire", can_end=False)

    with pytest.raises(ServiceValidationError):
        await hass.services.async_call(DOMAIN, "end", {"all_alarms": True}, blocking=True, context=by(household_user))

    assert active(avertly_entry, free)
    assert active(avertly_entry, protected)


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_the_siren_ends_by_the_same_rule(
    hass: HomeAssistant, avertly_entry: MockConfigEntry, household_user: User
) -> None:
    await add_alarm_type(hass, avertly_entry, name="Fire", can_end=False)
    await hass.services.async_call("siren", "turn_on", {"entity_id": SIREN}, blocking=True)
    with pytest.raises(ServiceValidationError):
        await hass.services.async_call(
            "siren", "turn_off", {"entity_id": SIREN}, blocking=True, context=by(household_user)
        )
    assert hass.states.get(SIREN).state == "on"


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_floods_are_limited_for_users(
    hass: HomeAssistant, household_user: User, hass_admin_user: User, freezer: FrozenDateTimeFactory
) -> None:
    for _ in range(TRIGGER_LIMIT):
        await trigger(hass, by(household_user), title="Fire")
    with pytest.raises(HomeAssistantError) as err:
        await trigger(hass, by(household_user), title="Fire")
    assert err.value.translation_key == "too_many_alarms"
    # Administrators and automations are not limited, and the window moves on
    await trigger(hass, by(hass_admin_user), title="Fire")
    await trigger(hass, title="Fire")
    freezer.tick(TRIGGER_WINDOW + 1)
    await trigger(hass, by(household_user), title="Fire")


async def test_a_device_s_settings_are_its_user_s(
    hass: HomeAssistant, installation: Installation, household_user: User, hass_admin_user: User
) -> None:
    """Another user may neither renew the device's key nor stop it following acknowledgements."""
    for domain, service, entity_id in (("button", "press", RENEW_KEY), ("switch", "turn_off", FOLLOW)):
        with pytest.raises(ServiceValidationError) as err:
            await hass.services.async_call(
                domain, service, {"entity_id": entity_id}, blocking=True, context=by(household_user)
            )
        assert err.value.translation_key == "not_your_device"
    await hass.services.async_call(
        "switch", "turn_off", {"entity_id": FOLLOW}, blocking=True, context=by(hass_admin_user)
    )
    assert hass.states.get(FOLLOW).state == "off"
    assert installation.user_id == hass_admin_user.id
