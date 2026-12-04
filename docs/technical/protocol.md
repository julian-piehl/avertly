# Protocol

App and integration talk over two channels:

- **Push** (integration → app): broadcast intents through the HA Companion app. Always encrypted.
- **HTTP API** (app → integration): authenticated with HA tokens. Specified in [`spec/openapi.yaml`](../../spec/openapi.yaml), which is written first; Kotlin models are generated from it, API calls are written by hand.

## Envelope

Every broadcast carries the same three intent extras:

```text
v:1:String,kid:<key id>:String,p:<payload>:String
```

| Extra | Meaning                                          |
| ----- | ------------------------------------------------ |
| `v`   | Envelope version                                 |
| `kid` | Key ID: random (about 8 bytes), never sequential |
| `p`   | Base64url of nonce + ciphertext + tag            |

- Encryption is AES-GCM (AEAD). `v` and `kid` are bound to the ciphertext as additional authenticated data.
- There is a single broadcast type. The message type lives inside the encrypted payload.

## Payload

JSON with `type`, `id`, `ts`, `data`.

- Size budget: about 2 KB, because FCM limits messages to 4096 bytes.
- Replay protection: known message IDs and timestamps that are too old are rejected.

## Messages

| Direction                | Messages                                                                                              |
| ------------------------ | ----------------------------------------------------------------------------------------------------- |
| Integration → app (push) | Alarm, Ended, Key rotation, Pairing (one-time code); later Update (e.g. "Julian acknowledged")        |
| App → integration (API)  | Register, Confirm pairing, Fetch key, Report status (delivered, displayed, acknowledged), Sync alarms |

## Keys

- Keys are exchanged only through the authenticated API, never through push.
- **Prototype exception:** without login there is no API yet. The integration shows the key as text during setup and the user pastes it into the app. This is removed with version 1.

Key rotation:

1. A button in HA creates a new key.
2. The integration immediately sends a Key rotation message, still encrypted with the old key.
3. The app fetches the new key through the API. As a safeguard it also detects the rotation from an unknown `kid`.
4. The old key stays valid until the new one is confirmed.

## Shared test vectors

`spec/fixtures/` contains test vectors (key, plaintext, finished envelope). The Python and Kotlin crypto modules are both tested against them, so both sides stay compatible.

## Debugging

Debugging must be possible without weakening security. Diagnostics show keys only redacted.

## Versioning

App and integration share one version (see [development.md](development.md)). Protocol changes are listed in their own changelog section; optional additions must stay backward compatible.
