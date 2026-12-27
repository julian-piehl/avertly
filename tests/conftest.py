"""Shared fixtures."""

import json
import shutil
from collections.abc import Awaitable, Callable, Iterator
from datetime import timedelta
from pathlib import Path
from typing import Any

import pytest
from aiohttp import ClientResponse
from aiohttp.test_utils import TestClient
from homeassistant.auth.models import User
from homeassistant.config_entries import SOURCE_USER
from homeassistant.core import Context, HomeAssistant, ServiceCall
from homeassistant.data_entry_flow import FlowResultType
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers.storage import STORAGE_DIR
from homeassistant.util import slugify
from pytest_homeassistant_custom_component.common import MockConfigEntry, async_mock_service
from pytest_homeassistant_custom_component.typing import ClientSessionGenerator

from custom_components.avertly.config_flow import SECTIONS
from custom_components.avertly.const import (
    APP_PACKAGE,
    APP_PUSH_ACTION,
    APP_RECEIVER,
    COMPANION_DEVICE_NAME,
    COMPANION_DOMAIN,
    COMPANION_USER_ID,
    DOMAIN,
    STORAGE_FOLDER,
    SUBENTRY_ALARM_TYPE,
)
from custom_components.avertly.crypto import Key, decrypt
from custom_components.avertly.installations import Installation, InstallationManager

# The integration's version as released, which HA reads from its manifest
INTEGRATION_VERSION = json.loads(
    (Path(__file__).parent.parent / "custom_components/avertly/manifest.json").read_text()
)["version"]
DEVICE_NAME = "Pixel 9"
NOTIFY_ACTION = "mobile_app_pixel_9"


@pytest.fixture(autouse=True)
def clean_storage_folder(hass: HomeAssistant) -> Iterator[None]:
    """Own sounds are real files in HA's shared test config; each test starts without the last one's."""
    yield
    shutil.rmtree(Path(hass.config.path(STORAGE_DIR, STORAGE_FOLDER)), ignore_errors=True)


@pytest.fixture(autouse=True)
def auto_enable_custom_integrations(enable_custom_integrations: None) -> None:
    """Load integrations from custom_components in every test."""


def add_companion_device(hass: HomeAssistant, user: User, name: str, device_id: str) -> dr.DeviceEntry:
    """A device registered by the Companion app, without loading mobile_app."""
    entry = MockConfigEntry(domain=COMPANION_DOMAIN, data={COMPANION_DEVICE_NAME: name, COMPANION_USER_ID: user.id})
    entry.add_to_hass(hass)
    return dr.async_get(hass).async_get_or_create(
        config_entry_id=entry.entry_id, identifiers={(COMPANION_DOMAIN, device_id)}, name=name
    )


@pytest.fixture
def companion_device(hass: HomeAssistant, hass_admin_user: User) -> dr.DeviceEntry:
    """The admin's device; API tests sign in as the admin."""
    return add_companion_device(hass, hass_admin_user, DEVICE_NAME, "device-1")


@pytest.fixture
def notify_calls(hass: HomeAssistant) -> list[ServiceCall]:
    """The Companion notify action of the device."""
    return async_mock_service(hass, "notify", NOTIFY_ACTION)


@pytest.fixture
def key(installation: Installation) -> Key:
    """The installation's key, to decrypt what the device receives."""
    return installation.key


@pytest.fixture
async def avertly_entry(hass: HomeAssistant) -> MockConfigEntry:
    entry = MockConfigEntry(domain=DOMAIN, version=2, title="Avertly")
    entry.add_to_hass(hass)
    assert await hass.config_entries.async_setup(entry.entry_id)
    await hass.async_block_till_done()
    return entry


@pytest.fixture
def manager(avertly_entry: MockConfigEntry) -> InstallationManager:
    return avertly_entry.runtime_data.installations


@pytest.fixture
async def installation(
    hass: HomeAssistant,
    manager: InstallationManager,
    hass_admin_user: User,
    companion_device: dr.DeviceEntry,
    notify_calls: list[ServiceCall],
) -> Installation:
    """The device's installation, registered and paired like the app does it."""
    installation = register(manager, hass_admin_user.id, DEVICE_NAME, "Pixel 9")
    await manager.async_request_pairing(hass_admin_user.id, installation.installation_id)
    code = received(notify_calls.pop(), installation.key)["data"]["code"]
    manager.async_confirm_pairing(hass_admin_user.id, installation.installation_id, code)
    await hass.async_block_till_done()
    return installation


async def pair(hass: HomeAssistant, manager: InstallationManager, user: User, name: str) -> Installation:
    """Another device of the user, registered and paired like the app does it."""
    add_companion_device(hass, user, name, f"{name}-id")
    calls = async_mock_service(hass, "notify", slugify(f"mobile_app_{name}"))
    installation = register(manager, user.id, name, name)
    await manager.async_request_pairing(user.id, installation.installation_id)
    manager.async_confirm_pairing(
        user.id, installation.installation_id, received(calls[0], installation.key)["data"]["code"]
    )
    await hass.async_block_till_done()
    return installation


def register(manager: InstallationManager, user_id: str, name: str, model: str) -> Installation:
    """Registers like the app and confirms the first key it gets."""
    installation = manager.async_register(user_id, name, "1.0.0", model, "16", 36)
    key = manager.async_new_key(user_id, installation.installation_id)
    manager.async_confirm_key(user_id, installation.installation_id, key.kid)
    return installation


def received(call: ServiceCall, key: Key, package: str = APP_PACKAGE) -> dict:
    """Decrypt what the Companion app would broadcast to the app in `package`."""
    data = call.data["data"]
    assert call.data["message"] == "command_broadcast_intent"
    assert (data["intent_package_name"], data["intent_class_name"], data["intent_action"]) == (
        package,
        APP_RECEIVER,
        APP_PUSH_ACTION,
    )
    extras = {}
    for extra in data["intent_extras"].split(","):
        name, value, type_ = extra.split(":")
        assert type_ == "String"
        extras[name] = value
    return json.loads(decrypt(extras, {key.kid: key.secret}))


# The siren of the alarm type "Fire", which tests add with add_alarm_type
SIREN = "siren.fire"


async def trigger(hass: HomeAssistant, context: Context | None = None, **data: Any) -> str:
    """Triggers an alarm through the action; returns its ID once everything it started is done."""
    response = await hass.services.async_call(
        DOMAIN, "trigger", data, blocking=True, return_response=True, context=context
    )
    await hass.async_block_till_done()
    return response["alarm_id"]


def alarm_type_form(data: dict) -> dict:
    """Flat alarm type data as the form sends it, grouped into its sections."""
    form = {k: v for k, v in data.items() if not any(k in keys for keys in SECTIONS.values())}
    for name, keys in SECTIONS.items():
        form[name] = {k: data[k] for k in keys if k in data}
    return form


async def add_alarm_type(hass: HomeAssistant, entry: MockConfigEntry, **data) -> str:
    """Create an alarm type through its subentry flow, as in the UI; returns the subentry ID."""
    result = await hass.config_entries.subentries.async_init(
        (entry.entry_id, SUBENTRY_ALARM_TYPE), context={"source": SOURCE_USER}
    )
    defaults = {"name": "Fire", "level": "emergency", "all_devices": True, "can_end": True}
    result = await hass.config_entries.subentries.async_configure(result["flow_id"], alarm_type_form(defaults | data))
    assert result["type"] is FlowResultType.CREATE_ENTRY
    await hass.async_block_till_done()
    return next(iter(s.subentry_id for s in entry.subentries.values() if s.title == (defaults | data)["name"]))


BASE = "/api/avertly"
# The app's client ID on the address it signed in through
APP_CLIENT_ID = "http://homeassistant.local:8123/api/avertly/client"


type Api = Callable[..., Awaitable[ClientResponse]]


async def app_client(hass: HomeAssistant, hass_client: ClientSessionGenerator, user: User) -> TestClient:
    """A client signed in through the app's login."""
    refresh_token = await hass.auth.async_create_refresh_token(
        user, client_id=APP_CLIENT_ID, access_token_expiration=timedelta(days=1)
    )
    return await hass_client(access_token=hass.auth.async_create_access_token(refresh_token))


@pytest.fixture
async def api(hass: HomeAssistant, hass_client: ClientSessionGenerator, hass_admin_user: User, avertly_entry) -> Api:
    """Requests as the admin, who owns the Companion device, signed in through the app's login.

    The access token lasts a day, so frozen time can pass an hour.
    """
    return as_client(await app_client(hass, hass_client, hass_admin_user))


def as_client(client: TestClient) -> Api:
    async def request(method: str, path: str, json: dict | None = None) -> ClientResponse:
        return await client.request(method, f"{BASE}{path}", json=json)

    return request


@pytest.fixture
async def alarm_id(hass: HomeAssistant, installation: Installation, hass_admin_user: User) -> str:
    """An active alarm for the admin's device; the admin's person is called Julian."""
    hass.states.async_set("person.julian", "home", {"user_id": hass_admin_user.id, "friendly_name": "Julian"})
    response = await hass.services.async_call(DOMAIN, "trigger", {"title": "Fire"}, blocking=True, return_response=True)
    return response["alarm_id"]
