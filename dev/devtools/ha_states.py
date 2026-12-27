"""Known states of the dev Home Assistant: fresh, with a demo setup, or saved and restored by name."""

import argparse
import re
import subprocess
import sys
import time
from pathlib import Path

from .common import COMPOSE, ROOT, DevError, add, run
from .ha import DEV_PASSWORD, DEV_USER, ha_request, ha_url
from .stack import HA_CONFIG, prepare_ha_config

STATES = ROOT / "dev/ha-states"
# Saved before every reset with the time in its name, so a reset never overwrites an earlier one
BEFORE_RESET = "before-reset"
# What a state leaves out: the integration is mounted from the working copy, logs and the lock are HA's own
NOT_SAVED = ("./custom_components/avertly", "./home-assistant.log*", "./.ha_run.lock")
START_TIMEOUT = 180

DEMO_PACKAGE = """\
# Written by dev/dev.py ha-reset --demo: a second person and switches that stand in for sensors
person:
  - name: Sam
    id: sam

input_boolean:
  smoke_kitchen:
    name: Smoke detector kitchen
    icon: mdi:smoke-detector-variant
  water_basement:
    name: Water sensor basement
    icon: mdi:water-alert
  back_door:
    name: Back door
    icon: mdi:door
  doorbell:
    name: Doorbell
    icon: mdi:doorbell
"""

DEMO_ALARM_TYPES = [
    {
        "name": "Smoke",
        "level": "emergency",
        "title": "Smoke detected",
        "recipients": {"all_devices": True},
        "look": {"icon": "mdi:fire", "color": "red"},
        "ringing": {},
        "ending": {"end_when_acknowledged": "never", "can_end": True},
    },
    {
        "name": "Water leak",
        "level": "emergency",
        "title": "Water leak",
        "recipients": {"all_devices": True},
        "look": {"icon": "mdi:water-alert", "color": "blue"},
        "ringing": {},
        "ending": {"end_when_acknowledged": "never", "can_end": True},
    },
    {
        "name": "Cat",
        "level": "emergency",
        "title": "Cat needs attention",
        "recipients": {"all_devices": True},
        "look": {"icon": "mdi:cat", "color": "purple"},
        "ringing": {},
        "ending": {"end_when_acknowledged": "first", "can_end": True},
    },
    {
        "name": "Burglary",
        "level": "alert",
        "title": "Door opened",
        "recipients": {"all_devices": True},
        "look": {"icon": "mdi:shield-alert", "color": "deep-orange"},
        "ringing": {},
        "ending": {"end_when_acknowledged": "never", "can_end": True},
    },
    {
        "name": "Doorbell",
        "level": "info",
        "title": "Someone is at the door",
        "recipients": {"all_devices": True},
        "look": {"icon": "mdi:doorbell", "color": "green"},
        "ringing": {},
        "ending": {"end_when_acknowledged": "first", "can_end": True},
    },
]

DEMO_AUTOMATION = {
    "id": "demo_smoke",
    "alias": "Smoke alarm",
    "description": "Written by dev/dev.py ha-reset --demo",
    "triggers": [{"trigger": "state", "entity_id": "input_boolean.smoke_kitchen", "to": "on"}],
    "actions": [
        {
            "action": "avertly.trigger",
            "data": {"alarm_type": "siren.smoke", "title": "{{ trigger.to_state.name }} went off"},
        }
    ],
}


def compose_output(*args: str, stdin: Path | None = None, stdout: Path | None = None) -> str:
    """A docker compose command whose input or output is a file, e.g. an archive; else returns its output."""
    print("$", " ".join(["docker", "compose", *args]), file=sys.stderr)
    with (
        open(stdin, "rb") if stdin else open("/dev/null", "rb") as source,
        open(stdout, "wb") if stdout else open("/dev/null", "wb") as target,
    ):
        result = subprocess.run(
            [*COMPOSE, *args],
            stdin=source,
            stdout=target if stdout else subprocess.PIPE,
            cwd=ROOT,
            check=False,
        )
    if result.returncode:
        raise DevError(f"docker compose {args[0]} failed")
    return "" if stdout else result.stdout.decode()


def in_ha_image(*command: str, stdin: Path | None = None, stdout: Path | None = None) -> None:
    """A command in a one-off container of HA's image: its config files belong to root."""
    compose_output(
        "run",
        "--rm",
        "-T",
        "--no-deps",
        "--entrypoint",
        command[0],
        "homeassistant",
        *command[1:],
        stdin=stdin,
        stdout=stdout,
    )


def ha_running() -> bool:
    return bool(compose_output("ps", "--status", "running", "--quiet", "homeassistant").strip())


def has_state() -> bool:
    """Whether HA ever ran on the config, which a reset would lose."""
    return (HA_CONFIG / ".storage").exists()


def state_file(name: str) -> Path:
    if not re.fullmatch(r"[a-z0-9][a-z0-9-]*", name):
        raise DevError("a state name has lowercase letters, digits and hyphens, e.g. my-devices")
    return STATES / f"{name}.tar.gz"


def save(name: str, *, restart: bool = True) -> Path:
    """Saves the config with HA stopped, so its database is consistent; `restart` starts it again if it ran."""
    path = state_file(name)
    STATES.mkdir(exist_ok=True)
    was_running = ha_running()
    if was_running:
        run([*COMPOSE, "stop", "homeassistant"])
    # Written beside it and renamed when complete: a failing tar leaves a state saved before as it was
    partial = path.with_name(f".{path.name}.partial")
    try:
        excludes = [f"--exclude={pattern}" for pattern in NOT_SAVED]
        in_ha_image("tar", "-czf", "-", "-C", "/config", *excludes, ".", stdout=partial)
        partial.replace(path)
    finally:
        partial.unlink(missing_ok=True)
        if was_running and restart:
            run([*COMPOSE, "start", "homeassistant"])
    print(f"Saved as {name} ({path.relative_to(ROOT)})")
    return path


def wipe() -> None:
    """Empties the config but for configuration.yaml and the mounted integration."""
    run([*COMPOSE, "stop", "homeassistant"])
    in_ha_image(
        "sh",
        "-c",
        "find /config -mindepth 1 -maxdepth 1 ! -name configuration.yaml ! -name custom_components -exec rm -rf {} +"
        " && find /config/custom_components -mindepth 1 -maxdepth 1 ! -name avertly -exec rm -rf {} +",
    )


def start_and_wait(*, onboarded: bool) -> None:
    """Starts HA and waits until it answers."""
    prepare_ha_config()
    # A new container: Docker Desktop loses the integration's mount when its folder is copied anew in between
    run([*COMPOSE, "up", "-d", "--force-recreate", "homeassistant"])
    try:
        wait_for_ha(onboarded=onboarded)
    except DevError as err:
        raise DevError(f"{err}; see `dev/dev.py ha-logs`") from None


def wait_for_ha(*, onboarded: bool) -> None:
    """Waits until HA answers: an onboarded one at its API, a new one at onboarding, which only exists until it is
    done.
    """
    print("Waiting for Home Assistant to start …", file=sys.stderr)
    deadline = time.monotonic() + START_TIMEOUT
    while time.monotonic() < deadline:
        try:
            status, _ = ha_request("GET", "/api/" if onboarded else "/api/onboarding", anonymous=True)
            # Without a login the API answers 401 once HA runs
            if status == (401 if onboarded else 200):
                return
        # Unreachable, or it drops connections while starting
        except DevError, OSError:
            pass
        time.sleep(2)
    raise DevError(f"Home Assistant did not start within {START_TIMEOUT} s")


def onboard() -> str:
    """HA's onboarding through its API, as the browser does it; returns an access token of the admin."""
    # The frontend's client ID, as onboarding in the browser uses it
    client_id = f"{ha_url()}/"
    status, reply = ha_request(
        "POST",
        "/api/onboarding/users",
        {"name": "Alex", "username": DEV_USER, "password": DEV_PASSWORD, "client_id": client_id, "language": "en"},
        anonymous=True,
    )
    if status != 200 or not isinstance(reply, dict):
        raise DevError(f"onboarding failed: HTTP {status} {reply}")
    status, tokens = ha_request(
        "POST",
        "/auth/token",
        anonymous=True,
        form={"grant_type": "authorization_code", "code": reply["auth_code"], "client_id": client_id},
    )
    if status != 200 or not isinstance(tokens, dict):
        raise DevError(f"onboarding failed: HTTP {status}")
    token = tokens["access_token"]
    for step, data in (
        ("core_config", None),
        ("analytics", None),
        ("integration", {"client_id": client_id, "redirect_uri": f"{client_id}?auth_callback=1"}),
    ):
        status, reply = ha_request("POST", f"/api/onboarding/{step}", data, token=token)
        if status != 200:
            raise DevError(f"onboarding step {step} failed: HTTP {status} {reply}")
    return token


def finish_flow(token: str, base: str, start: dict, data: dict) -> dict:
    """Starts a config or subentry flow and submits its one form."""
    status, flow = ha_request("POST", base, start, token=token)
    if status != 200 or not isinstance(flow, dict) or flow.get("type") != "form":
        raise DevError(f"{base} did not show a form: HTTP {status} {flow}")
    status, result = ha_request("POST", f"{base}/{flow['flow_id']}", data, token=token)
    if status != 200 or not isinstance(result, dict) or result.get("type") != "create_entry":
        raise DevError(f"{base} did not finish: HTTP {status} {result}")
    return result


def set_up_demo(token: str) -> None:
    entry = finish_flow(token, "/api/config/config_entries/flow", {"handler": "avertly"}, {})
    entry_id = entry["result"]["entry_id"]
    print("Avertly set up", file=sys.stderr)
    for alarm_type in DEMO_ALARM_TYPES:
        finish_flow(
            token,
            "/api/config/config_entries/subentries/flow",
            {"handler": [entry_id, "alarm_type"]},
            alarm_type,
        )
        print(f"Alarm type {alarm_type['name']} added", file=sys.stderr)
    automation = {k: v for k, v in DEMO_AUTOMATION.items() if k != "id"}
    status, reply = ha_request(
        "POST", f"/api/config/automation/config/{DEMO_AUTOMATION['id']}", automation, token=token
    )
    if status != 200:
        raise DevError(f"adding the automation failed: HTTP {status} {reply}")
    print(f"Automation {DEMO_AUTOMATION['alias']} added", file=sys.stderr)


def cmd_ha_reset(args: argparse.Namespace) -> None:
    saved = f"{BEFORE_RESET}-{time.strftime('%Y%m%d-%H%M%S')}" if has_state() else None
    if saved:
        save(saved, restart=False)
    wipe()
    if args.demo:
        (HA_CONFIG / "packages").mkdir(exist_ok=True)
        (HA_CONFIG / "packages/demo.yaml").write_text(DEMO_PACKAGE, encoding="utf-8")
    start_and_wait(onboarded=False)
    token = onboard()
    if args.demo:
        set_up_demo(token)
    print(f"Ready: {ha_url()}, user {DEV_USER}, password {DEV_PASSWORD}")
    if saved:
        print(f"The instance before is saved as {saved}: `dev/dev.py ha-restore {saved}`")


def cmd_ha_save(args: argparse.Namespace) -> None:
    if not has_state():
        raise DevError("Home Assistant has no state yet to save")
    save(args.name)


def cmd_ha_restore(args: argparse.Namespace) -> None:
    path = state_file(args.name)
    if not path.exists():
        saved = sorted(p.name.removesuffix(".tar.gz") for p in STATES.glob("*.tar.gz"))
        raise DevError(f"no state {args.name}; saved: {', '.join(saved) or 'none'}")
    wipe()
    in_ha_image("tar", "-xzf", "-", "-C", "/config", stdin=path)
    start_and_wait(onboarded=True)
    print(f"Restored {args.name}: {ha_url()}")


def register(commands: argparse._SubParsersAction) -> None:
    reset = add(
        commands,
        "ha-reset",
        cmd_ha_reset,
        f"start Home Assistant afresh, onboarded ({DEV_USER}/{DEV_PASSWORD}); saves the instance before as "
        f"{BEFORE_RESET}-<time>",
        uses_env=True,
    )
    kind = reset.add_mutually_exclusive_group(required=True)
    kind.add_argument("--empty", action="store_true", help="Avertly not set up")
    kind.add_argument(
        "--demo", action="store_true", help="Avertly set up with alarm types, people, switches and an automation"
    )
    add(commands, "ha-save", cmd_ha_save, "save the Home Assistant instance under a name").add_argument(
        "name", help="e.g. my-devices"
    )
    add(
        commands, "ha-restore", cmd_ha_restore, "bring a saved Home Assistant instance back", uses_env=True
    ).add_argument("name")
