"""Push envelope encryption, see docs/technical/protocol.md."""

import base64
import re
import secrets
from collections.abc import Mapping
from dataclasses import dataclass, field
from enum import StrEnum

from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

from .const import KEY_EXPORT_PREFIX

ENVELOPE_VERSION = "1"
KEY_SIZE = 32
KID_SIZE = 8
NONCE_SIZE = 12
TAG_SIZE = 16
MAX_PLAINTEXT = 1536

_BASE64URL = re.compile(r"[A-Za-z0-9_-]*")


class ErrorCode(StrEnum):
    """Decryption failures, checked in this order."""

    UNSUPPORTED_VERSION = "unsupported_version"
    MALFORMED = "malformed"
    UNKNOWN_KID = "unknown_kid"
    AUTH_FAILED = "auth_failed"


class EnvelopeError(Exception):
    """An envelope could not be decrypted."""

    def __init__(self, code: ErrorCode) -> None:
        super().__init__(code.value)
        self.code = code


def b64encode(data: bytes) -> str:
    """Encode as base64url without padding."""
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def b64decode(text: str) -> bytes:
    """Decode strict base64url without padding."""
    if not _BASE64URL.fullmatch(text) or len(text) % 4 == 1:
        raise ValueError("not base64url without padding")
    return base64.urlsafe_b64decode(text + "=" * (-len(text) % 4))


@dataclass(frozen=True, slots=True)
class Key:
    """An installation key."""

    kid: str
    secret: bytes = field(repr=False)

    @classmethod
    def generate(cls) -> Key:
        """Create a random key with a random ID."""
        return cls(b64encode(secrets.token_bytes(KID_SIZE)), secrets.token_bytes(KEY_SIZE))

    def export(self) -> str:
        """Paste format for the prototype app: `avk1.<kid>.<key>`."""
        return f"{KEY_EXPORT_PREFIX}.{self.kid}.{b64encode(self.secret)}"


@dataclass(frozen=True, slots=True)
class Envelope:
    """Intent extras of a broadcast."""

    v: str
    kid: str
    p: str

    @property
    def intent_extras(self) -> str:
        """Extras in the Companion app's `name:value:type` format."""
        return f"v:{self.v}:String,kid:{self.kid}:String,p:{self.p}:String"


def _aad(version: str, kid: str) -> bytes:
    return f"avertly:{version}:{kid}".encode()


def encrypt(key: Key, plaintext: bytes, *, nonce: bytes | None = None) -> Envelope:
    """Encrypt a payload; `nonce` is only for test vectors."""
    if len(plaintext) > MAX_PLAINTEXT:
        raise ValueError(f"plaintext exceeds {MAX_PLAINTEXT} bytes")
    nonce = nonce if nonce is not None else secrets.token_bytes(NONCE_SIZE)
    if len(nonce) != NONCE_SIZE:
        raise ValueError(f"nonce must be {NONCE_SIZE} bytes")
    sealed = AESGCM(key.secret).encrypt(nonce, plaintext, _aad(ENVELOPE_VERSION, key.kid))
    return Envelope(ENVELOPE_VERSION, key.kid, b64encode(nonce + sealed))


def decrypt(extras: Mapping[str, str], keys: Mapping[str, bytes]) -> bytes:
    """Decrypt intent extras with a key ring of kid to secret."""
    version = extras.get("v")
    if version != ENVELOPE_VERSION:
        raise EnvelopeError(ErrorCode.UNSUPPORTED_VERSION)
    kid = extras.get("kid")
    p = extras.get("p")
    try:
        if kid is None or p is None or len(b64decode(kid)) != KID_SIZE:
            raise ValueError
        raw = b64decode(p)
    except ValueError:
        raise EnvelopeError(ErrorCode.MALFORMED) from None
    if len(raw) < NONCE_SIZE + TAG_SIZE:
        raise EnvelopeError(ErrorCode.MALFORMED)
    secret = keys.get(kid)
    if secret is None:
        raise EnvelopeError(ErrorCode.UNKNOWN_KID)
    try:
        return AESGCM(secret).decrypt(raw[:NONCE_SIZE], raw[NONCE_SIZE:], _aad(version, kid))
    except InvalidTag:
        raise EnvelopeError(ErrorCode.AUTH_FAILED) from None
