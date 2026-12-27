"""HTTP API: login pages, registration, key and pairing, see spec/openapi.yaml."""

import json
import sys
import time
import types
from datetime import timedelta
from http import HTTPStatus
from pathlib import Path

import pytest
from aiohttp import ClientResponse
from freezegun.api import FrozenDateTimeFactory
from homeassistant.auth.models import TOKEN_TYPE_LONG_LIVED_ACCESS_TOKEN, TOKEN_TYPE_NORMAL, User
from homeassistant.const import __version__ as HA_VERSION
from homeassistant.core import HomeAssistant, ServiceCall
from homeassistant.helpers import device_registry as dr
from homeassistant.helpers import issue_registry as ir
from pytest_homeassistant_custom_component.common import (
    MockConfigEntry,
    async_capture_events,
    async_fire_time_changed,
    async_mock_service,
)
from pytest_homeassistant_custom_component.typing import ClientSessionGenerator

from custom_components.avertly.const import (
    DOMAIN,
    EVENT_ENDED,
    EVENT_STATUS,
    KEY_HANDOUTS_HINT,
    KEY_HANDOUTS_PER_HOUR,
    KEY_MAX_AGE,
    MAX_UNPAIRED,
    MIN_APP_VERSION,
    PAIRING_COOLDOWN,
    PAIRING_MAX_ATTEMPTS,
    PAIRING_PUSHES_PER_HOUR,
    TEST_ALARM_COOLDOWN,
    UNPAIRED_TTL,
)
from custom_components.avertly.crypto import Key, b64decode, b64encode
from custom_components.avertly.installations import Installation, InstallationManager

from .conftest import (
    BASE,
    INTEGRATION_VERSION,
    NOTIFY_ACTION,
    Api,
    add_alarm_type,
    add_companion_device,
    app_client,
    as_client,
    received,
)

REGISTRATION = {
    "name": "Android name",
    "app_package": "de.rimuru.avertly",
    "app_version": "1.0.0",
    "device_model": "Google Pixel 9",
    "android_version": "16",
    "sdk_int": 36,
}


async def register(api: Api, **changes) -> dict:
    response = await api("post", "/installations", REGISTRATION | changes)
    assert response.status == HTTPStatus.CREATED
    return await response.json()


async def fetch_key(api: Api, installation_id: str) -> Key:
    """The app's first key: handed out, then confirmed."""
    path = f"/installations/{installation_id}/key"
    response = await api("post", path)
    assert response.status == HTTPStatus.CREATED
    body = await response.json()
    assert (await api("post", f"{path}/confirm", {"kid": body["kid"]})).status == HTTPStatus.NO_CONTENT
    return Key(body["kid"], b64decode(body["key"]))


async def pair(api: Api, installation_id: str, code: str) -> ClientResponse:
    return await api("post", f"/installations/{installation_id}/pairing/confirm", {"code": code})


async def error(response: ClientResponse) -> str:
    return (await response.json())["error"]


async def test_client_page(hass_client_no_auth: ClientSessionGenerator, avertly_entry) -> None:
    response = await (await hass_client_no_auth()).get(f"{BASE}/client")
    assert response.status == HTTPStatus.OK
    assert '<link rel="redirect_uri" href="auth-callback">' in await response.text()


async def test_auth_callback_forwards_to_app(hass_client_no_auth: ClientSessionGenerator, avertly_entry) -> None:
    client = await hass_client_no_auth()
    response = await client.get(f"{BASE}/auth-callback?code=abc&state=xyz", allow_redirects=False)
    assert response.status == HTTPStatus.FOUND
    assert response.headers["Location"] == "de.rimuru.avertly:/auth-callback?code=abc&state=xyz"


async def test_auth_callback_forwards_the_query_as_sent(
    hass_client_no_auth: ClientSessionGenerator, avertly_entry
) -> None:
    client = await hass_client_no_auth()
    response = await client.get(f"{BASE}/auth-callback?code=a%26b%20c&state=xyz", allow_redirects=False)
    assert response.status == HTTPStatus.FOUND
    assert response.headers["Location"] == "de.rimuru.avertly:/auth-callback?code=a%26b%20c&state=xyz"


async def test_dev_auth_callback_forwards_to_dev_app(
    hass_client_no_auth: ClientSessionGenerator, avertly_entry
) -> None:
    client = await hass_client_no_auth()
    response = await client.get(f"{BASE}/auth-callback/dev?code=abc&state=xyz", allow_redirects=False)
    assert response.status == HTTPStatus.FOUND
    assert response.headers["Location"] == "de.rimuru.avertly.dev:/auth-callback?code=abc&state=xyz"


@pytest.mark.parametrize(
    ("client_id", "token_type"),
    [
        (None, TOKEN_TYPE_LONG_LIVED_ACCESS_TOKEN),
        ("http://homeassistant.local:8123/", TOKEN_TYPE_NORMAL),
        ("https://example.com/api/avertly/client/extra", TOKEN_TYPE_NORMAL),
    ],
    ids=["long_lived", "browser", "other_path"],
)
async def test_only_the_app_login(
    hass: HomeAssistant,
    hass_client: ClientSessionGenerator,
    hass_admin_user: User,
    avertly_entry,
    client_id: str | None,
    token_type: str,
) -> None:
    """Other tokens of the same user, e.g. a browser session or long-lived token, get no access."""
    refresh_token = await hass.auth.async_create_refresh_token(
        hass_admin_user,
        client_id=client_id,
        client_name="test" if client_id is None else None,
        token_type=token_type,
    )
    client = await hass_client(access_token=hass.auth.async_create_access_token(refresh_token))
    response = await client.post(f"{BASE}/installations", json=REGISTRATION)
    assert (response.status, await error(response)) == (HTTPStatus.FORBIDDEN, "wrong_client")


async def test_api_needs_auth(hass_client_no_auth: ClientSessionGenerator, avertly_entry) -> None:
    response = await (await hass_client_no_auth()).post(f"{BASE}/installations", json=REGISTRATION)
    assert response.status == HTTPStatus.UNAUTHORIZED


async def test_setup_and_pairing(
    hass: HomeAssistant,
    companion_device: dr.DeviceEntry,
    hass_admin_user: User,
    api: Api,
    avertly_entry,
    notify_calls: list[ServiceCall],
    device_registry: dr.DeviceRegistry,
) -> None:
    """Register, fetch the key, request and confirm the code: the typical flow from the spec."""
    created = await register(api)
    installation_id = created["installation_id"]
    assert created == {
        "installation_id": installation_id,
        "name": "Android name",
        "paired": False,
        "user_name": hass_admin_user.name,
        "integration_version": INTEGRATION_VERSION,
        "min_app_version": MIN_APP_VERSION,
        "ha_version": HA_VERSION,
    }
    # A device shows up in HA only once paired
    assert device_registry.async_get_device_by_identifier((DOMAIN, installation_id), avertly_entry.entry_id) is None

    key = await fetch_key(api, installation_id)
    response = await api("post", f"/installations/{installation_id}/pairing")
    assert response.status == HTTPStatus.ACCEPTED
    message = received(notify_calls[0], key)
    assert message["type"] == "pairing"

    response = await pair(api, installation_id, message["data"]["code"])
    assert response.status == HTTPStatus.OK
    paired = await response.json()
    assert paired["paired"] is True
    # Once linked, the device in HA is named after the Companion device, and the API says so
    assert paired["companion_device_name"] == paired["name"] == companion_device.name
    # In its own subentry, a section of the integration page named like the device
    device = device_registry.async_get_device_by_identifier((DOMAIN, installation_id), avertly_entry.entry_id)
    subentry = avertly_entry.subentries[device.config_subentry_id]
    assert (subentry.subentry_type, subentry.title, subentry.unique_id) == (
        "device",
        companion_device.name,
        installation_id,
    )
    assert (await (await api("get", f"/installations/{installation_id}")).json())["paired"] is True

    # Codes are single-use, and a paired installation gets none
    assert await error(await pair(api, installation_id, message["data"]["code"])) == "invalid_code"
    response = await api("post", f"/installations/{installation_id}/pairing")
    assert (response.status, await error(response)) == (HTTPStatus.CONFLICT, "already_paired")


async def test_the_users_picture(
    hass: HomeAssistant, hass_admin_user: User, api: Api, installation: Installation
) -> None:
    """Read from the person on every request, so a new one shows up at once; only HA's own paths."""
    path = f"/installations/{installation.installation_id}"
    assert "user_picture" not in await (await api("get", path)).json()

    hass.states.async_set(
        "person.admin", "home", {"user_id": hass_admin_user.id, "entity_picture": "/api/image/serve/abc/512x512"}
    )
    assert (await (await api("get", path)).json())["user_picture"] == "/api/image/serve/abc/512x512"

    # The app sends its token along when loading it
    hass.states.async_set(
        "person.admin", "home", {"user_id": hass_admin_user.id, "entity_picture": "https://example.com/a.png"}
    )
    assert "user_picture" not in await (await api("get", path)).json()


async def test_code_per_companion_device(
    hass: HomeAssistant,
    api: Api,
    hass_admin_user: User,
    companion_device: dr.DeviceEntry,
    manager: InstallationManager,
) -> None:
    """Every device of the user gets its own code; the confirmed one is linked."""
    tablet = add_companion_device(hass, hass_admin_user, "Tablet", "tablet-1")
    pixel_calls = async_mock_service(hass, "notify", "mobile_app_pixel_9")
    tablet_calls = async_mock_service(hass, "notify", "mobile_app_tablet")
    installation_id = (await register(api))["installation_id"]
    key = await fetch_key(api, installation_id)
    await api("post", f"/installations/{installation_id}/pairing")

    tablet_code = received(tablet_calls[0], key)["data"]["code"]
    assert tablet_code != received(pixel_calls[0], key)["data"]["code"]
    await pair(api, installation_id, tablet_code)
    assert manager.get(installation_id).companion_device_id == tablet.id


@pytest.mark.usefixtures("companion_device", "notify_calls")
async def test_wrong_codes_invalidate_the_code(api: Api, notify_calls: list[ServiceCall]) -> None:
    installation_id = (await register(api))["installation_id"]
    key = await fetch_key(api, installation_id)
    await api("post", f"/installations/{installation_id}/pairing")
    code = received(notify_calls[0], key)["data"]["code"]

    for _ in range(PAIRING_MAX_ATTEMPTS):
        response = await pair(api, installation_id, "A" * 22)
        assert (response.status, await error(response)) == (HTTPStatus.BAD_REQUEST, "invalid_code")
    assert await error(await pair(api, installation_id, code)) == "invalid_code"


@pytest.mark.usefixtures("companion_device")
async def test_code_expires(api: Api, notify_calls: list[ServiceCall], freezer: FrozenDateTimeFactory) -> None:
    installation_id = (await register(api))["installation_id"]
    key = await fetch_key(api, installation_id)
    await api("post", f"/installations/{installation_id}/pairing")
    freezer.tick(timedelta(minutes=10, seconds=1))
    assert await error(await pair(api, installation_id, received(notify_calls[0], key)["data"]["code"])) == (
        "invalid_code"
    )


@pytest.mark.usefixtures("companion_device", "notify_calls")
async def test_pairing_limits(api: Api, freezer: FrozenDateTimeFactory) -> None:
    """One code per installation every 30 seconds, 10 pairing pushes per user and hour."""
    first = (await register(api))["installation_id"]
    await fetch_key(api, first)
    assert (await api("post", f"/installations/{first}/pairing")).status == HTTPStatus.ACCEPTED
    response = await api("post", f"/installations/{first}/pairing")
    assert (response.status, await error(response)) == (HTTPStatus.TOO_MANY_REQUESTS, "rate_limited")
    assert int(response.headers["Retry-After"]) == PAIRING_COOLDOWN

    for _ in range(PAIRING_PUSHES_PER_HOUR - 1):
        freezer.tick(PAIRING_COOLDOWN)
        assert (await api("post", f"/installations/{first}/pairing")).status == HTTPStatus.ACCEPTED
    freezer.tick(PAIRING_COOLDOWN)
    response = await api("post", f"/installations/{first}/pairing")
    assert response.status == HTTPStatus.TOO_MANY_REQUESTS

    freezer.tick(timedelta(hours=1))
    assert (await api("post", f"/installations/{first}/pairing")).status == HTTPStatus.ACCEPTED


async def test_pairing_needs_a_confirmed_key(api: Api) -> None:
    """The code goes out encrypted, so the device must hold a key HA uses."""
    installation_id = (await register(api))["installation_id"]
    await api("post", f"/installations/{installation_id}/key")
    response = await api("post", f"/installations/{installation_id}/pairing")
    assert (response.status, await error(response)) == (HTTPStatus.CONFLICT, "no_key")


async def test_pairing_without_companion_device(api: Api) -> None:
    installation_id = (await register(api))["installation_id"]
    await fetch_key(api, installation_id)
    response = await api("post", f"/installations/{installation_id}/pairing")
    assert (response.status, await error(response)) == (HTTPStatus.CONFLICT, "no_companion_device")


async def test_unpaired_installations_are_limited(
    hass: HomeAssistant, api: Api, manager: InstallationManager, freezer: FrozenDateTimeFactory
) -> None:
    """A further registration drops the oldest unpaired one; after 24 hours all of them go."""
    ids = []
    for _ in range(MAX_UNPAIRED + 1):
        ids.append((await register(api))["installation_id"])
        freezer.tick(1)
    assert [i.installation_id for i in manager.installations] == ids[1:]
    assert (await api("get", f"/installations/{ids[0]}")).status == HTTPStatus.NOT_FOUND

    freezer.tick(UNPAIRED_TTL)
    manager.async_remove_expired()
    assert manager.installations == []


async def paired_installation(api: Api, notify_calls: list[ServiceCall]) -> str:
    installation_id = (await register(api))["installation_id"]
    key = await fetch_key(api, installation_id)
    await api("post", f"/installations/{installation_id}/pairing")
    await pair(api, installation_id, received(notify_calls[-1], key)["data"]["code"])
    return installation_id


@pytest.mark.usefixtures("companion_device")
async def test_reinstall_replaces_the_installation(
    hass: HomeAssistant,
    hass_client: ClientSessionGenerator,
    hass_admin_user: User,
    api: Api,
    notify_calls: list[ServiceCall],
    manager,
) -> None:
    """The old installation's login is revoked; a reinstall signs in anew."""
    old = await paired_installation(api, notify_calls)
    reinstalled = as_client(await app_client(hass, hass_client, hass_admin_user))
    new = await paired_installation(reinstalled, notify_calls)
    assert [i.installation_id for i in manager.installations] == [new]
    assert (await reinstalled("get", f"/installations/{old}/key")).status == HTTPStatus.NOT_FOUND
    assert (await api("get", f"/installations/{new}")).status == HTTPStatus.UNAUTHORIZED
    assert (await reinstalled("get", f"/installations/{new}")).status == HTTPStatus.OK


@pytest.mark.usefixtures("companion_device")
async def test_registering_again_keeps_the_login(api: Api, notify_calls: list[ServiceCall], manager) -> None:
    """An app that lost its installation pairs again with the same login, which must survive the replacement."""
    await paired_installation(api, notify_calls)
    new = await paired_installation(api, notify_calls)
    assert (await api("get", f"/installations/{new}")).status == HTTPStatus.OK


@pytest.mark.usefixtures("companion_device")
async def test_removing_the_device_in_ha_signs_the_app_out(
    hass: HomeAssistant,
    hass_client: ClientSessionGenerator,
    hass_admin_user: User,
    api: Api,
    notify_calls: list[ServiceCall],
    manager: InstallationManager,
    avertly_entry,
) -> None:
    """Else a stolen device would sign in and pair again by itself. The login it uses last is the one revoked."""
    installation_id = await paired_installation(api, notify_calls)
    signed_in_again = as_client(await app_client(hass, hass_client, hass_admin_user))
    assert (await signed_in_again("get", f"/installations/{installation_id}")).status == HTTPStatus.OK
    other_device = as_client(await app_client(hass, hass_client, hass_admin_user))
    await register(other_device)

    hass.config_entries.async_remove_subentry(avertly_entry, manager.get(installation_id).subentry_id)
    await hass.async_block_till_done()

    assert (await signed_in_again("post", "/installations", REGISTRATION)).status == HTTPStatus.UNAUTHORIZED
    assert (await other_device("post", "/installations", REGISTRATION)).status == HTTPStatus.CREATED


class FakeCloud(types.ModuleType):
    """HA's cloud integration as far as Avertly uses it; the real one needs heavy requirements."""

    class CloudNotAvailable(Exception):
        pass

    def __init__(self) -> None:
        super().__init__("homeassistant.components.cloud")
        self.subscription = True
        self.remote_url: str | None = "https://abc.ui.nabu.casa"

    def async_active_subscription(self, hass: HomeAssistant) -> bool:
        return self.subscription

    def async_remote_ui_url(self, hass: HomeAssistant) -> str:
        if self.remote_url is None:
            raise self.CloudNotAvailable
        return self.remote_url


async def test_home_assistant_link_only_when_usable(
    hass: HomeAssistant,
    api: Api,
    installation: Installation,
    hass_admin_user: User,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """Same conditions as HA's mobile app: loaded, subscribed, remote on, user not local only."""
    cloud = FakeCloud()
    monkeypatch.setitem(sys.modules, "homeassistant.components.cloud", cloud)

    async def link() -> str | None:
        response = await api("get", f"/installations/{installation.installation_id}")
        return (await response.json()).get("remote_ui_url")

    assert await link() is None
    hass.config.components.add("cloud")
    assert await link() == "https://abc.ui.nabu.casa"
    cloud.remote_url = None
    assert await link() is None
    cloud.remote_url = "https://abc.ui.nabu.casa"
    cloud.subscription = False
    assert await link() is None
    cloud.subscription = True
    # HA refuses local-only users over the cloud, so they never get the address
    hass_admin_user.local_only = True
    assert await link() is None


EXAMPLES = {
    e["schema"]: e["value"]
    for e in json.loads((Path(__file__).parents[1] / "spec/fixtures/examples.json").read_text(encoding="utf-8"))[
        "examples"
    ]
}
# Every request that names an installation: (method, path, body by spec schema); {i} is the installation, {a} an alarm
NAMING_AN_INSTALLATION = [
    ("get", "/installations/{i}", None),
    ("delete", "/installations/{i}", None),
    ("get", "/installations/{i}/key", None),
    ("post", "/installations/{i}/key", None),
    ("post", "/installations/{i}/key/confirm", "KeyConfirmation"),
    ("post", "/installations/{i}/pairing", None),
    ("post", "/installations/{i}/pairing/confirm", "PairingConfirmation"),
    ("post", "/installations/{i}/self-test", "SelfTestReport"),
    ("get", "/installations/{i}/report", None),
    ("post", "/installations/{i}/crash", "CrashReport"),
    ("post", "/installations/{i}/test", "TestAlarmRequest"),
    ("get", "/alarms?installation_id={i}", None),
    ("get", "/alarms/{a}?installation_id={i}", None),
    ("post", "/alarms/{a}/status", "StatusReport"),
    ("post", "/alarms/{a}/end", "EndRequest"),
    ("get", "/sounds?installation_id={i}", None),
    ("get", "/sounds/AAAAAAAAAAAAAAAAAAAAAA?installation_id={i}", None),
]


@pytest.mark.parametrize(("method", "path", "schema"), NAMING_AN_INSTALLATION, ids=lambda v: str(v))
async def test_another_users_installation_does_not_exist_for_them(
    hass: HomeAssistant,
    hass_client: ClientSessionGenerator,
    hass_read_only_user: User,
    installation: Installation,
    alarm_id: str,
    manager: InstallationManager,
    method: str,
    path: str,
    schema: str | None,
) -> None:
    """Another user's app gets 404 for every request on a device that isn't theirs, as if it didn't exist."""
    other = await app_client(hass, hass_client, hass_read_only_user)
    body = dict(EXAMPLES[schema]) if schema else None
    if body and "installation_id" in body:
        body["installation_id"] = installation.installation_id

    response = await other.request(method, BASE + path.format(i=installation.installation_id, a=alarm_id), json=body)

    assert (response.status, await error(response)) == (HTTPStatus.NOT_FOUND, "not_found")
    assert manager.get(installation.installation_id) is installation


async def test_signing_out_removes_the_device(
    hass: HomeAssistant, api: Api, installation: Installation, manager: InstallationManager, avertly_entry
) -> None:
    device_id = manager.device_id(installation)
    subentry_id = installation.subentry_id

    response = await api("delete", f"/installations/{installation.installation_id}")

    assert response.status == HTTPStatus.NO_CONTENT
    assert manager.get(installation.installation_id) is None
    assert subentry_id not in avertly_entry.subentries
    assert dr.async_get(hass).async_get(device_id) is None


async def test_dev_app_gets_its_pushes(
    hass: HomeAssistant,
    companion_device: dr.DeviceEntry,
    api: Api,
    avertly_entry,
    notify_calls: list[ServiceCall],
    device_registry: dr.DeviceRegistry,
) -> None:
    """The development build installs next to the app, so pushes must reach its own package."""
    installation_id = (await register(api, app_package="de.rimuru.avertly.dev"))["installation_id"]
    key = await fetch_key(api, installation_id)
    assert (await api("post", f"/installations/{installation_id}/pairing")).status == HTTPStatus.ACCEPTED

    message = received(notify_calls[0], key, "de.rimuru.avertly.dev")

    assert (await pair(api, installation_id, message["data"]["code"])).status == HTTPStatus.OK
    device = device_registry.async_get_device_by_identifier((DOMAIN, installation_id), avertly_entry.entry_id)
    assert device.sw_version == "1.0.0 (Avertly Dev)"


@pytest.mark.parametrize(
    "body",
    [
        {},
        REGISTRATION | {"sdk_int": 25},
        REGISTRATION | {"name": ""},
        REGISTRATION | {"name": "x" * 65},
        REGISTRATION | {"device_model": "x" * 65},
        REGISTRATION | {"app_version": "x" * 33},
        # Pushes may only go to the app or its development build
        REGISTRATION | {"app_package": "com.example.other"},
        {k: v for k, v in REGISTRATION.items() if k != "app_package"},
    ],
)
async def test_invalid_registration(api: Api, body: dict) -> None:
    response = await api("post", "/installations", body)
    assert (response.status, await error(response)) == (HTTPStatus.BAD_REQUEST, "invalid_request")


@pytest.mark.parametrize("data", [b"\xff\xfe{}", b"{not json"], ids=["not_utf8", "not_json"])
async def test_unreadable_body(
    hass: HomeAssistant, hass_client: ClientSessionGenerator, hass_admin_user: User, avertly_entry, data: bytes
) -> None:
    client = await app_client(hass, hass_client, hass_admin_user)
    response = await client.post(f"{BASE}/installations", data=data, headers={"Content-Type": "application/json"})
    assert (response.status, await error(response)) == (HTTPStatus.BAD_REQUEST, "invalid_request")


async def test_unknown_fields_are_dropped(api: Api, manager: InstallationManager) -> None:
    """A newer app may send fields this version doesn't know: they are left out, not refused or stored."""
    installation_id = (await register(api, routes=["web_push"]))["installation_id"]

    assert "routes" not in manager.get(installation_id).to_store()
    status = {"installation_id": installation_id, "status": "delivered", "ts": 1, "route": "web_push"}
    # Not found, rather than refused as invalid: the body was read
    assert (await api("post", "/alarms/unknown/status", status)).status == HTTPStatus.NOT_FOUND


async def test_not_set_up(
    hass: HomeAssistant, hass_client: ClientSessionGenerator, hass_admin_user: User, avertly_entry
) -> None:
    await hass.config_entries.async_unload(avertly_entry.entry_id)
    response = await (await app_client(hass, hass_client, hass_admin_user)).post(
        f"{BASE}/installations", json=REGISTRATION
    )
    assert (response.status, await error(response)) == (HTTPStatus.SERVICE_UNAVAILABLE, "not_ready")


async def test_alarm_sync_and_details(api: Api, installation: Installation, alarm_id: str) -> None:
    query = f"installation_id={installation.installation_id}"
    alarms = (await (await api("get", f"/alarms?{query}&active=true")).json())["alarms"]
    assert [a["alarm_id"] for a in alarms] == [alarm_id]
    details = await (await api("get", f"/alarms/{alarm_id}?{query}")).json()
    assert details | {"started": 0} == {
        "alarm_id": alarm_id,
        "alarm_type": "custom",
        "level": "emergency",
        "title": "Fire",
        "started": 0,
        "ended": None,
        "can_end": True,
        "acknowledged": False,
        "acknowledged_by": [],
        "acknowledged_on": [],
        "acknowledged_elsewhere": False,
    }
    # The installation is required, and an unknown one sees nothing
    assert (await api("get", f"/alarms/{alarm_id}")).status == HTTPStatus.BAD_REQUEST
    assert (await api("get", f"/alarms/{alarm_id}?installation_id=other")).status == HTTPStatus.NOT_FOUND


async def test_status_reports(
    hass: HomeAssistant,
    api: Api,
    avertly_entry: MockConfigEntry,
    installation: Installation,
    alarm_id: str,
    hass_admin_user: User,
) -> None:
    """Each status is stored and announced once; acknowledging implies the earlier ones."""
    events = async_capture_events(hass, EVENT_STATUS)
    report = {"installation_id": installation.installation_id, "status": "acknowledged", "ts": 0}
    assert (await api("post", f"/alarms/{alarm_id}/status", report)).status == HTTPStatus.NO_CONTENT
    await api("post", f"/alarms/{alarm_id}/status", report | {"status": "delivered"})
    assert [e.data["status"] for e in events] == ["delivered", "displayed", "acknowledged"]
    assert {k: events[0].data[k] for k in ("device_id", "user_id", "person")} == {
        "device_id": avertly_entry.runtime_data.installations.device_id(installation),
        "user_id": hass_admin_user.id,
        "person": "person.julian",
    }
    # Automations name devices and people; installation IDs are the app's
    assert "installation_id" not in events[0].data
    # A status from a newer app is accepted and ignored, so the app does not retry it forever
    newer = report | {"status": "heard"}
    assert (await api("post", f"/alarms/{alarm_id}/status", newer)).status == HTTPStatus.NO_CONTENT
    assert len(events) == 3
    details = await (await api("get", f"/alarms/{alarm_id}?installation_id={installation.installation_id}")).json()
    # The asking device's own user is not listed among the others
    assert (details["acknowledged"], details["acknowledged_by"]) == (True, [])


async def test_end_from_the_app(
    hass: HomeAssistant, api: Api, installation: Installation, alarm_id: str, notify_calls: list[ServiceCall]
) -> None:
    ended = async_capture_events(hass, EVENT_ENDED)
    body = {"installation_id": installation.installation_id}
    assert (await api("post", f"/alarms/{alarm_id}/end", body)).status == HTTPStatus.NO_CONTENT
    assert (ended[0].data["reason"], ended[0].data["person"]) == ("app", "person.julian")
    details = await (await api("get", f"/alarms/{alarm_id}?installation_id={installation.installation_id}")).json()
    assert (details["end_reason"], details["ended_by"]) == ("app", "Julian")
    assert details["ended"] is not None
    # Ending again changes nothing
    assert (await api("post", f"/alarms/{alarm_id}/end", body)).status == HTTPStatus.NO_CONTENT
    assert len(ended) == 1


@pytest.mark.usefixtures("installation", "notify_calls")
async def test_alarm_type_may_forbid_ending(
    hass: HomeAssistant, api: Api, avertly_entry, installation: Installation
) -> None:
    await add_alarm_type(hass, avertly_entry, name="Fire", can_end=False)
    response = await hass.services.async_call(
        DOMAIN, "trigger", {"alarm_type": "siren.fire"}, blocking=True, return_response=True
    )
    body = {"installation_id": installation.installation_id}
    response = await api("post", f"/alarms/{response['alarm_id']}/end", body)
    assert (response.status, await error(response)) == (HTTPStatus.FORBIDDEN, "forbidden")


async def test_test_alarm_from_the_app(
    hass: HomeAssistant,
    api: Api,
    installation: Installation,
    notify_calls: list[ServiceCall],
    key: Key,
    freezer: FrozenDateTimeFactory,
) -> None:
    """Rings this device through HA in the app's language, ends on acknowledgement, at most every 10 s."""
    path = f"/installations/{installation.installation_id}/test"
    response = await api("post", path, {"title": "Probealarm", "text": "Läuft"})
    assert response.status == HTTPStatus.ACCEPTED
    alarm_id = (await response.json())["alarm_id"]
    data = received(notify_calls[0], key)["data"]
    assert (data["alarm_id"], data["alarm_type"], data["title"]) == (alarm_id, "test", "Probealarm")

    response = await api("post", path, {"title": "Probealarm"})
    assert (response.status, await error(response)) == (HTTPStatus.TOO_MANY_REQUESTS, "rate_limited")
    assert (await api("post", path, {"title": ""})).status == HTTPStatus.BAD_REQUEST
    freezer.tick(TEST_ALARM_COOLDOWN)
    assert (await api("post", path, {"title": "Probealarm"})).status == HTTPStatus.ACCEPTED

    report = {"installation_id": installation.installation_id, "status": "acknowledged", "ts": 0}
    await api("post", f"/alarms/{alarm_id}/status", report)
    await hass.async_block_till_done()
    details = await (await api("get", f"/alarms/{alarm_id}?installation_id={installation.installation_id}")).json()
    assert details["end_reason"] == "acknowledged"


async def test_self_test_report(
    api: Api, installation: Installation, avertly_entry, device_registry: dr.DeviceRegistry
) -> None:
    """Stored as failed checks; app and Android version update the installation's device in HA."""
    report = {
        "ts": 1765000000,
        "app_version": "1.1.0",
        "android_version": "17",
        "sdk_int": 37,
        "checks": [{"name": "notifications", "ok": True}, {"name": "battery_optimization", "ok": False}],
    }
    response = await api("post", f"/installations/{installation.installation_id}/self-test", report)
    # The answer tells the app of updates and incompatibilities
    assert await response.json() == {
        "integration_version": INTEGRATION_VERSION,
        "min_app_version": MIN_APP_VERSION,
        "ha_version": HA_VERSION,
    }
    assert installation.failed_checks == ["battery_optimization"]
    device = device_registry.async_get_device_by_identifier(
        (DOMAIN, installation.installation_id), avertly_entry.entry_id
    )
    assert (device.sw_version, device.hw_version) == ("1.1.0", "Android 17")

    report["checks"] = [{"name": "Not a name", "ok": False}]
    response = await api("post", f"/installations/{installation.installation_id}/self-test", report)
    assert response.status == HTTPStatus.BAD_REQUEST


async def test_self_test_report_answers_the_silent_test(
    api: Api, installation: Installation, freezer: FrozenDateTimeFactory
) -> None:
    """The check ID must look like one; a wrong one is no error, it just passes nothing. The age gives the delay."""
    installation.check_id = "QEFCQ0RFRkdISUpLTE1OTw"
    installation.check_sent = int(time.time()) - 10
    report = {"ts": 1765000000, "app_version": "1.0.0", "android_version": "16", "sdk_int": 36, "checks": []}
    path = f"/installations/{installation.installation_id}/self-test"
    assert (await api("post", path, report | {"check_id": "äöü"})).status == HTTPStatus.BAD_REQUEST
    assert (await api("post", path, report | {"check_id": "AAECAwQFBgcICQoLDA0ODw"})).status == HTTPStatus.OK
    assert installation.last_check is None
    answer = report | {"check_id": "QEFCQ0RFRkdISUpLTE1OTw"}
    assert (await api("post", path, answer | {"check_age": -1})).status == HTTPStatus.BAD_REQUEST
    assert (await api("post", path, answer | {"check_age": 4})).status == HTTPStatus.OK
    assert (installation.check_id, installation.last_check is not None, installation.check_delay) == (None, True, 6)


async def test_delayed_test_alarm(
    hass: HomeAssistant,
    api: Api,
    installation: Installation,
    notify_calls: list[ServiceCall],
    key: Key,
    freezer: FrozenDateTimeFactory,
) -> None:
    """Sent by HA after the delay, so the device can be locked first; the ID is known at once."""
    path = f"/installations/{installation.installation_id}/test"
    response = await api("post", path, {"title": "Probealarm", "delay": 5})
    alarm_id = (await response.json())["alarm_id"]
    assert notify_calls == []
    freezer.tick(5)
    async_fire_time_changed(hass)
    await hass.async_block_till_done()
    assert received(notify_calls[0], key)["data"]["alarm_id"] == alarm_id
    # The cooldown counts from the sending
    freezer.tick(TEST_ALARM_COOLDOWN - 1)
    assert (await api("post", path, {"title": "Probealarm"})).status == HTTPStatus.TOO_MANY_REQUESTS
    assert (await api("post", path, {"title": "Probealarm", "delay": 61})).status == HTTPStatus.BAD_REQUEST


async def renew_key(hass: HomeAssistant) -> None:
    await hass.services.async_call("button", "press", {"entity_id": "button.pixel_9_renew_key"}, blocking=True)


async def key_state(api: Api, installation: Installation) -> dict:
    return await (await api("get", f"/installations/{installation.installation_id}/key")).json()


async def test_key_renewal(
    hass: HomeAssistant, api: Api, installation: Installation, notify_calls: list[ServiceCall]
) -> None:
    """The push only asks for a new key; pushes keep the current one until the app confirms the new one."""
    old = installation.key
    path = f"/installations/{installation.installation_id}/key"
    await renew_key(hass)
    assert received(notify_calls.pop(), old) | {"ts": 0, "id": ""} == {
        "type": "key_rotation",
        "ts": 0,
        "id": "",
        "data": {},
    }
    assert await key_state(api, installation) == {"kid": old.kid, "renew": True}

    response = await api("post", path)
    assert response.status == HTTPStatus.CREATED
    new = await response.json()
    assert installation.key is old

    response = await api("post", f"{path}/confirm", {"kid": "A" * 11})
    assert (response.status, await error(response)) == (HTTPStatus.BAD_REQUEST, "unknown_kid")
    for _ in range(2):  # A retry after a lost response does no harm
        assert (await api("post", f"{path}/confirm", {"kid": new["kid"]})).status == HTTPStatus.NO_CONTENT
    assert (installation.key.kid, b64encode(installation.key.secret)) == (new["kid"], new["key"])
    assert await key_state(api, installation) == {"kid": new["kid"], "renew": False}


async def test_a_key_is_handed_out_only_once(api: Api, installation: Installation) -> None:
    """A lost answer costs a new key; the unconfirmed one is gone, and the state never holds key material."""
    path = f"/installations/{installation.installation_id}/key"
    lost = await (await api("post", path)).json()
    again = await (await api("post", path)).json()
    assert again["kid"] != lost["kid"]
    assert (await api("post", f"{path}/confirm", {"kid": lost["kid"]})).status == HTTPStatus.BAD_REQUEST
    assert (await api("post", f"{path}/confirm", {"kid": again["kid"]})).status == HTTPStatus.NO_CONTENT
    assert set(await key_state(api, installation)) == {"kid", "renew"}


async def test_a_new_installation_asks_for_its_first_key(api: Api) -> None:
    installation_id = (await register(api))["installation_id"]
    state = await (await api("get", f"/installations/{installation_id}/key")).json()
    assert state == {"kid": None, "renew": True}


async def test_new_keys_are_limited(api: Api, installation: Installation, freezer: FrozenDateTimeFactory) -> None:
    path = f"/installations/{installation.installation_id}/key"
    # The fixture's pairing already took one
    for _ in range(KEY_HANDOUTS_PER_HOUR - 1):
        assert (await api("post", path)).status == HTTPStatus.CREATED
    response = await api("post", path)
    assert (response.status, await error(response)) == (HTTPStatus.TOO_MANY_REQUESTS, "rate_limited")
    assert 0 < int(response.headers["Retry-After"]) <= 3600
    freezer.tick(timedelta(hours=1))
    assert (await api("post", path)).status == HTTPStatus.CREATED


async def test_unusually_many_new_keys_raise_a_hint(
    hass: HomeAssistant, api: Api, installation: Installation, freezer: FrozenDateTimeFactory
) -> None:
    """Someone else may use the login; the hint goes once a day passed without as many."""
    issue = f"{installation.installation_id}_key_renewals"
    path = f"/installations/{installation.installation_id}/key"
    for _ in range(KEY_HANDOUTS_HINT - 1):
        await api("post", path)
    assert ir.async_get(hass).async_get_issue(DOMAIN, issue) is None
    await api("post", path)
    found = ir.async_get(hass).async_get_issue(DOMAIN, issue)
    assert (found.severity, found.translation_placeholders["device"]) == (ir.IssueSeverity.WARNING, "Pixel 9")
    # Alarms still work: readiness is about ringing
    assert hass.states.get("binary_sensor.pixel_9_alarm_readiness").attributes["problems"] == []

    freezer.tick(timedelta(days=1, hours=1))
    async_fire_time_changed(hass)
    await hass.async_block_till_done()
    assert ir.async_get(hass).async_get_issue(DOMAIN, issue) is None


async def test_lost_key_renewal_push(hass: HomeAssistant, api: Api, installation: Installation) -> None:
    """A renewal whose push cannot be sent is no error: the app sees it at its next key check."""
    old = installation.key
    hass.services.async_remove("notify", NOTIFY_ACTION)
    await renew_key(hass)
    assert installation.key is old
    assert (await key_state(api, installation))["renew"]


@pytest.mark.usefixtures("notify_calls")
async def test_keys_renew_by_themselves(
    hass: HomeAssistant, installation: Installation, freezer: FrozenDateTimeFactory
) -> None:
    old = installation.key
    freezer.tick(timedelta(seconds=KEY_MAX_AGE - 3600))
    async_fire_time_changed(hass)
    await hass.async_block_till_done()
    assert not installation.renew_key
    freezer.tick(timedelta(hours=2))
    async_fire_time_changed(hass)
    await hass.async_block_till_done()
    assert installation.renew_key
    assert installation.key is old
