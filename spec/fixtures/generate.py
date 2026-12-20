"""Generate spec/fixtures/envelope.json.

Run once with `uv run python spec/fixtures/generate.py`; the output is committed. Deliberately independent of
the integration's crypto module. Keys and nonces are derived from fixed labels and must never be used for real.
"""

import base64
import hashlib
import json
from pathlib import Path

from cryptography.hazmat.primitives.ciphers.aead import AESGCM

VERSION = "1"
OUTPUT = Path(__file__).with_name("envelope.json")
MAX_PLAINTEXT = 1536


def b64(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def derive(label: str, size: int) -> bytes:
    return hashlib.sha256(label.encode()).digest()[:size]


def aad(version: str, kid: str) -> bytes:
    return f"avertly:{version}:{kid}".encode()


def seal(key: bytes, nonce: bytes, version: str, kid: str, plaintext: str) -> str:
    return b64(nonce + AESGCM(key).encrypt(nonce, plaintext.encode(), aad(version, kid)))


def payload(type_: str, label: str, data: dict) -> str:
    return json.dumps(
        {"type": type_, "id": b64(derive(f"id {label}", 16)), "ts": 1765000000, "data": data},
        ensure_ascii=False,
        separators=(",", ":"),
    )


KEY_A = derive("key a", 32)
KEY_B = derive("key b", 32)
KID_A = b64(derive("kid a", 8))
KID_B = b64(derive("kid b", 8))
ALARM_ID = b64(derive("alarm 1", 16))

ALARM = payload(
    "alarm",
    "alarm",
    {
        "alarm_id": ALARM_ID,
        "alarm_type": "01JDX0Z6H4T1Q8K3M5N7P9R2S4",
        "level": "emergency",
        "title": "Fire alarm",
        "text": "Smoke detected in the kitchen",
        "started": 1765000000,
    },
)
ENDED = payload("ended", "ended", {"alarm_id": ALARM_ID})
UNICODE = payload(
    "alarm",
    "unicode",
    {
        "alarm_id": ALARM_ID,
        "alarm_type": "doorbell",
        "level": "alert",
        "title": "Türklingel 🔔",
        "text": "Jemand steht vor der Tür – „Paket“",  # noqa: RUF001
        "started": 1765000000,
    },
)


def max_size() -> str:
    base = payload(
        "alarm",
        "max",
        {"alarm_id": ALARM_ID, "alarm_type": "x", "level": "info", "title": "Max", "text": "", "started": 1765000000},
    )
    # 4-byte characters reach the size limit within the text's 500 characters
    free = MAX_PLAINTEXT - len(base.encode())
    return base.replace('"text":""', '"text":"' + "🔥" * (free // 4) + "x" * (free % 4) + '"')


def ok(name: str, description: str, plaintext: str) -> dict:
    nonce = derive(f"nonce {name}", 12)
    p = seal(KEY_A, nonce, VERSION, KID_A, plaintext)
    return {
        "name": name,
        "description": description,
        "keys": [{"kid": KID_A, "key": b64(KEY_A)}],
        "envelope": {"v": VERSION, "kid": KID_A, "p": p},
        "expect": "ok",
        "nonce": b64(nonce),
        "plaintext": plaintext,
        "intent_extras": f"v:{VERSION}:String,kid:{KID_A}:String,p:{p}:String",
    }


def error(name: str, description: str, expect: str, envelope: dict, keys: list | None = None) -> dict:
    return {
        "name": name,
        "description": description,
        "keys": keys if keys is not None else [{"kid": KID_A, "key": b64(KEY_A)}],
        "envelope": envelope,
        "expect": expect,
    }


def build() -> dict:
    valid = [
        ok("alarm", "Alarm message as sent by the prototype", ALARM),
        ok("ended", "Ended message", ENDED),
        ok("unicode", "Non-ASCII text in title and body", UNICODE),
        ok("max_size", f"Plaintext of exactly {MAX_PLAINTEXT} bytes", max_size()),
    ]
    good_p = valid[0]["envelope"]["p"]
    raw = base64.urlsafe_b64decode(good_p + "=" * (-len(good_p) % 4))
    tampered = b64(raw[:-1] + bytes([raw[-1] ^ 0x01]))
    bound_to_a = seal(KEY_A, derive("nonce aad", 12), VERSION, KID_A, ALARM)

    errors = [
        error("version_2", "Unknown envelope version", "unsupported_version", {"v": "2", "kid": KID_A, "p": good_p}),
        error("version_missing", "Missing v", "unsupported_version", {"kid": KID_A, "p": good_p}),
        error("kid_missing", "Missing kid", "malformed", {"v": VERSION, "p": good_p}),
        error("kid_length", "kid of 10 characters", "malformed", {"v": VERSION, "kid": KID_A[:10], "p": good_p}),
        error("p_missing", "Missing p", "malformed", {"v": VERSION, "kid": KID_A}),
        error("p_padding", "p with base64 padding", "malformed", {"v": VERSION, "kid": KID_A, "p": good_p + "=="}),
        error(
            "p_alphabet",
            "p in standard instead of url-safe alphabet",
            "malformed",
            {"v": VERSION, "kid": KID_A, "p": good_p.replace("-", "+").replace("_", "/") + "+/"},
        ),
        error(
            "p_short",
            "p shorter than nonce and tag",
            "malformed",
            {"v": VERSION, "kid": KID_A, "p": b64(derive("short", 27))},
        ),
        error("unknown_kid", "kid not in the key ring", "unknown_kid", {"v": VERSION, "kid": KID_B, "p": good_p}),
        error("tampered", "Last tag byte flipped", "auth_failed", {"v": VERSION, "kid": KID_A, "p": tampered}),
        error(
            "wrong_key",
            "kid maps to a different key",
            "auth_failed",
            {"v": VERSION, "kid": KID_A, "p": good_p},
            keys=[{"kid": KID_A, "key": b64(KEY_B)}],
        ),
        error(
            "aad_mismatch",
            "Encrypted for kid A, sent as kid B with the same key",
            "auth_failed",
            {"v": VERSION, "kid": KID_B, "p": bound_to_a},
            keys=[{"kid": KID_A, "key": b64(KEY_A)}, {"kid": KID_B, "key": b64(KEY_A)}],
        ),
    ]
    return {
        "description": "Envelope test vectors, see docs/technical/system/protocol.md. Generated by generate.py.",
        "vectors": valid + errors,
    }


if __name__ == "__main__":
    OUTPUT.write_text(json.dumps(build(), ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
