"""Pushes straight to the app over adb, bypassing Home Assistant and the Companion app."""

import argparse
import json
import subprocess
import sys
import time

from .android import PUSH_ACTION, RECEIVER, adb
from .common import COMPOSE, ROOT, DevError, add, setting
from .ha import add_look, look

PUSH_KINDS = {
    "alarm": "emergency alarm, rings",
    "cat": "emergency alarm, by the cat's standards: rings",
    "info": "info alarm, normal notification",
    "delayed": "alarm sent 10 minutes ago, rings and shows the delay",
    "old": "alarm sent 2 hours ago, only a notification",
    "ended": "ends the alarm of the last `push alarm`",
    "after-ended": "ended, then the same alarm: stays silent",
    "replay": "the same alarm twice: the second is ignored",
    "future": "timestamp 10 minutes ahead: ignored",
    "tampered": "modified ciphertext: ignored (auth_failed)",
    "wrong-key": "right key ID, wrong key: ignored (auth_failed)",
    "check": "silent test: shows nothing, the app reports its self-test (HA ignores the unknown check ID)",
}
LAST_ALARM_FILE = ROOT / "dev/.last-alarm-id"


def stored_key(installation_id: str) -> tuple[str, str]:
    """Key ID and key of the installation from the dev HA's storage, read inside the container: the file is root's."""
    from custom_components.avertly.const import STORAGE_FOLDER

    reply = subprocess.run(
        [*COMPOSE, "exec", "-T", "homeassistant", "cat", f"/config/.storage/{STORAGE_FOLDER}/installations"],
        capture_output=True,
        text=True,
        check=False,
    )
    if reply.returncode:
        raise DevError("the dev HA's storage is not readable; is the dev stack up (`dev/dev.py up`)?")
    for stored in json.loads(reply.stdout)["data"]["installations"]:
        if stored["installation_id"] == installation_id and stored.get("kid"):
            return stored["kid"], stored["key"]
    raise DevError(f"installation {installation_id} has no key in the dev HA; pair the app first")


def cmd_push(args: argparse.Namespace) -> None:
    sys.path.insert(0, str(ROOT))
    from custom_components.avertly.const import Level
    from custom_components.avertly.crypto import Key, b64decode, b64encode, encrypt
    from custom_components.avertly.messages import (
        AlarmContent,
        PushMessage,
        alarm_message,
        check_message,
        ended_message,
        new_id,
    )

    # The API hands each key out once, to the app; the dev HA's storage has the one pushes use. Only kept in memory.
    installation = args.installation or setting("AVERTLY_INSTALLATION")
    kid, secret = stored_key(installation)
    key = Key(kid, b64decode(secret))
    now = int(time.time())
    kind = args.kind

    def alarm(level: Level = Level.EMERGENCY, age: int = 0, alarm_id: str | None = None) -> PushMessage:
        ts = now - age
        cat = kind == "cat"
        content = AlarmContent(
            alarm_id=alarm_id or new_id(),
            alarm_type="dev",
            level=level,
            title=args.title or ("Cat needs attention" if cat else f"Test: {kind}"),
            text="Food bowl only half full" if cat else PUSH_KINDS[kind],
            started=ts,
            **({"icon": "mdi:cat", "color": "purple"} if cat else {}) | look(args),
        )
        return alarm_message(content, ts=ts)

    def send(message: PushMessage, *, with_key: Key = key, tamper: bool = False) -> None:
        envelope = encrypt(with_key, message.encode())
        p = envelope.p
        if tamper:
            # A flipped bit in the last byte, the tag's; changing a character could change only the
            # unused bits of the last one
            raw = bytearray(b64decode(p))
            raw[-1] ^= 1
            p = b64encode(bytes(raw))
        extras = ["--es", "v", envelope.v, "--es", "kid", envelope.kid, "--es", "p", p]
        adb("shell", "am", "broadcast", "-a", PUSH_ACTION, "-n", RECEIVER, *extras)

    match kind:
        case "alarm":
            message = alarm()
            LAST_ALARM_FILE.write_text(message.data["alarm_id"], encoding="utf-8")
            send(message)
        case "cat":
            send(alarm())
        case "info":
            send(alarm(Level.INFO))
        case "delayed":
            send(alarm(age=10 * 60))
        case "old":
            send(alarm(age=2 * 60 * 60))
        case "ended":
            if not LAST_ALARM_FILE.exists():
                raise DevError("no alarm to end; run `dev/dev.py push alarm` first")
            send(ended_message(LAST_ALARM_FILE.read_text(encoding="utf-8")))
        case "after-ended":
            alarm_id = new_id()
            send(ended_message(alarm_id))
            send(alarm(alarm_id=alarm_id))
        case "replay":
            message = alarm()
            send(message)
            send(message)
        case "future":
            send(alarm(age=-10 * 60))
        case "tampered":
            send(alarm(), tamper=True)
        case "wrong-key":
            # Same kid, different secret: the app finds the key but the tag check fails
            send(alarm(), with_key=Key(key.kid, Key.generate().secret))
        case "check":
            send(check_message(new_id()))
    print("Check the result with `dev/dev.py logs`", file=sys.stderr)


def register(commands: argparse._SubParsersAction) -> None:
    push = add(
        commands, "push", cmd_push, "send a push straight to the app over adb, without Home Assistant", uses_device=True
    )
    push.formatter_class = argparse.RawDescriptionHelpFormatter
    push.epilog = "kinds:\n" + "\n".join(f"  {k:<12} {v}" for k, v in PUSH_KINDS.items())
    push.add_argument("kind", choices=PUSH_KINDS, metavar="kind", help="what to send, see below")
    push.add_argument("--title")
    add_look(push)
    push.add_argument(
        "--installation",
        help="installation ID from the app's bug report, under About, Report a problem (default: AVERTLY_INSTALLATION)",
    )
