"""The dev Home Assistant's API, signed in like the app."""

import argparse
import base64
import contextlib
import hashlib
import json
import secrets
import urllib.error
import urllib.parse
import urllib.request
from collections.abc import Iterator

from .common import DevError, add, setting

# The login of the instances dev/dev.py ha-reset sets up; local only, nothing about them is secret
DEV_USER = "admin"
DEV_PASSWORD = "admin"


# Another instance than the dev HA's, while `instance` is active
_instance_url: str | None = None


def ha_url() -> str:
    return _instance_url or setting("AVERTLY_HA_URL", "http://localhost:8123").rstrip("/")


@contextlib.contextmanager
def instance(url: str) -> Iterator[None]:
    """Points the requests at another Home Assistant, e.g. the throwaway one for screenshots."""
    global _instance_url
    _instance_url = url
    try:
        yield
    finally:
        _instance_url = None


def ha_request(
    method: str,
    path: str,
    data: dict | None = None,
    *,
    token: str | None = None,
    anonymous: bool = False,
    form: dict | None = None,
) -> tuple[int, object]:
    """A request to the Home Assistant `ha_url` names, with `token`; returns the status and the parsed body.
    HA's login endpoints are called `anonymous`, `form` sends form data.
    """
    url = ha_url()
    if form is not None:
        body, headers = urllib.parse.urlencode(form).encode(), {"Content-Type": "application/x-www-form-urlencoded"}
    else:
        body, headers = None if data is None else json.dumps(data).encode(), {"Content-Type": "application/json"}
    if not anonymous:
        headers["Authorization"] = f"Bearer {token}"
    request = urllib.request.Request(f"{url}{path}", method=method, data=body, headers=headers)
    try:
        with urllib.request.urlopen(request, timeout=30) as reply:
            status, raw = reply.status, reply.read()
    except urllib.error.HTTPError as err:
        status, raw = err.code, err.read()
    except urllib.error.URLError as err:
        raise DevError(f"Home Assistant not reachable at {url}: {err.reason}") from None
    try:
        return status, json.loads(raw) if raw else None
    except ValueError:
        return status, raw.decode(errors="replace")


@contextlib.contextmanager
def app_login() -> Iterator[str]:
    """An access token issued like the app's, since the Avertly API answers only those: HA's login flow
    with the app's client ID and PKCE, user and password from `dev/.env` or the dev login. Revoked afterwards, so no
    login is left behind in HA.
    """
    client_id, redirect_uri = f"{ha_url()}/api/avertly/client", f"{ha_url()}/api/avertly/auth-callback"
    verifier = secrets.token_urlsafe(32)
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b"=").decode()
    status, flow = ha_request(
        "POST",
        "/auth/login_flow",
        {
            "client_id": client_id,
            "handler": ["homeassistant", None],
            "redirect_uri": redirect_uri,
            "code_challenge": challenge,
            "code_challenge_method": "S256",
        },
        anonymous=True,
    )
    if status >= 400 or not isinstance(flow, dict):
        raise DevError(f"Login failed: HTTP {status}")
    status, step = ha_request(
        "POST",
        f"/auth/login_flow/{flow['flow_id']}",
        {
            "client_id": client_id,
            "username": setting("AVERTLY_HA_USER", DEV_USER),
            "password": setting("AVERTLY_HA_PASSWORD", DEV_PASSWORD),
        },
        anonymous=True,
    )
    if not isinstance(step, dict) or step.get("type") != "create_entry":
        # No details: the reply may echo the input
        raise DevError("Login failed: wrong user or password, or the user needs a second factor")
    status, tokens = ha_request(
        "POST",
        "/auth/token",
        anonymous=True,
        form={
            "grant_type": "authorization_code",
            "code": step["result"],
            "client_id": client_id,
            "code_verifier": verifier,
        },
    )
    if status >= 400 or not isinstance(tokens, dict):
        raise DevError(f"Login failed: HTTP {status}")
    try:
        yield tokens["access_token"]
    finally:
        ha_request("POST", "/auth/revoke", anonymous=True, form={"token": tokens["refresh_token"]})


def call_action(action: str, data: dict, *, response: bool = False) -> dict | None:
    path = f"/api/services/avertly/{action}{'?return_response' if response else ''}"
    with app_login() as token:
        status, body = ha_request("POST", path, data, token=token)
    if status >= 400:
        raise DevError(f"avertly.{action} failed: HTTP {status} {body}")
    return body.get("service_response") if response and isinstance(body, dict) else None


# Keys and one-time codes never reach the terminal (docs/technical/security.md)
SECRET_FIELDS = {"key", "code"}


def redacted(value: object) -> object:
    if isinstance(value, dict):
        return {k: "<redacted>" if k in SECRET_FIELDS else redacted(v) for k, v in value.items()}
    if isinstance(value, list):
        return [redacted(v) for v in value]
    return value


def cmd_api(args: argparse.Namespace) -> None:
    """Calls the integration API signed in like the app; secrets in the reply are redacted."""
    data = json.loads(args.body) if args.body else None
    with app_login() as token:
        status, body = ha_request(args.method.upper(), f"/api/avertly/{args.path.lstrip('/')}", data, token=token)
    print(f"HTTP {status}")
    if body is not None:
        print(json.dumps(redacted(body), indent=2, ensure_ascii=False))


def look(args: argparse.Namespace) -> dict[str, str]:
    """Icon and color for an alarm, as far as given; the integration and the app check them."""
    return {k: v for k, v in (("icon", args.icon), ("color", args.color)) if v}


def add_look(parser: argparse.ArgumentParser) -> None:
    parser.add_argument("--icon", help="Material Design Icon, e.g. mdi:fire")
    parser.add_argument("--color", help="HA theme color name, e.g. deep-orange or black")


def cmd_trigger(args: argparse.Namespace) -> None:
    data = {"title": args.title, "level": args.level}
    if args.text:
        data["text"] = args.text
    if args.auto_end:
        data["auto_end_after"] = args.auto_end
    data |= look(args)
    response = call_action("trigger", data, response=True) or {}
    print(response.get("alarm_id"))


def cmd_end(args: argparse.Namespace) -> None:
    call_action("end", {"alarm_id": args.alarm_id} if args.alarm_id else {"all_alarms": True})


def register(commands: argparse._SubParsersAction) -> None:
    api = add(
        commands,
        "api",
        cmd_api,
        "call the integration API like the app, e.g. `api get installations/<id>`",
        uses_env=True,
    )
    api.add_argument("method", choices=["get", "post", "delete"])
    api.add_argument("path", help="below /api/avertly/, e.g. installations or installations/<id>/pairing")
    api.add_argument("body", nargs="?", help="JSON request body")
    trigger = add(
        commands, "trigger", cmd_trigger, "trigger an alarm through Home Assistant; prints the alarm ID", uses_env=True
    )
    trigger.add_argument("title", nargs="?", default="Test alarm")
    trigger.add_argument("--text")
    # HA's action schema checks it, so the levels live in one place
    trigger.add_argument("--level", default="emergency", help="alarm level (default: emergency)")
    trigger.add_argument("--auto-end", type=int, metavar="SECONDS")
    add_look(trigger)
    add(commands, "end", cmd_end, "end an alarm, or all active alarms", uses_env=True).add_argument(
        "alarm_id", nargs="?"
    )
