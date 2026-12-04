"""Envelope crypto against the shared vectors in spec/fixtures/."""

import json
from pathlib import Path

import pytest

from custom_components.avertly.crypto import (
    KEY_SIZE,
    KID_SIZE,
    MAX_PLAINTEXT,
    EnvelopeError,
    Key,
    b64decode,
    decrypt,
    encrypt,
)

VECTORS = json.loads((Path(__file__).parents[1] / "spec/fixtures/envelope.json").read_text(encoding="utf-8"))["vectors"]
VALID = [v for v in VECTORS if v["expect"] == "ok"]


def key_ring(vector: dict) -> dict[str, bytes]:
    return {k["kid"]: b64decode(k["key"]) for k in vector["keys"]}


@pytest.mark.parametrize("vector", VECTORS, ids=lambda v: v["name"])
def test_decrypt(vector: dict) -> None:
    """Every vector decrypts to its plaintext or fails with its code."""
    if vector["expect"] == "ok":
        assert decrypt(vector["envelope"], key_ring(vector)) == vector["plaintext"].encode()
    else:
        with pytest.raises(EnvelopeError) as err:
            decrypt(vector["envelope"], key_ring(vector))
        assert err.value.code == vector["expect"]


@pytest.mark.parametrize("vector", VALID, ids=lambda v: v["name"])
def test_encrypt(vector: dict) -> None:
    """Encrypting with the fixed nonce reproduces the envelope exactly."""
    kid = vector["envelope"]["kid"]
    key = Key(kid, key_ring(vector)[kid])
    envelope = encrypt(key, vector["plaintext"].encode(), nonce=b64decode(vector["nonce"]))
    assert envelope.p == vector["envelope"]["p"]
    assert envelope.intent_extras == vector["intent_extras"]


def test_plaintext_limit() -> None:
    with pytest.raises(ValueError):
        encrypt(Key.generate(), b"x" * (MAX_PLAINTEXT + 1))


def test_generated_key() -> None:
    key = Key.generate()
    assert len(b64decode(key.kid)) == KID_SIZE
    assert len(key.secret) == KEY_SIZE
    assert key.secret.hex() not in repr(key)


def test_random_nonce() -> None:
    key = Key.generate()
    assert encrypt(key, b"{}").p != encrypt(key, b"{}").p
