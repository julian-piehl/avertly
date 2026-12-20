# Protocol

App and integration talk over two channels:

- **Push** (integration → app): broadcast intents through the HA Companion app. Always encrypted.
- **HTTP API** (app → integration): authenticated with HA tokens. Specified in [`spec/openapi.yaml`](../../../spec/openapi.yaml), which is written first. Models and API calls are written by hand on both sides and checked against the spec through [shared fixtures](#shared-fixtures).

## Broadcast

The integration calls the Companion app's notify action for the target device:

```yaml
action: notify.mobile_app_<device>
data:
  message: command_broadcast_intent
  data:
    intent_package_name: de.rimuru.avertly # the installation's app_package
    intent_class_name: de.rimuru.avertly.push.PushReceiver
    intent_action: de.rimuru.avertly.action.PUSH
    intent_extras: "v:1:String,kid:<kid>:String,p:<payload>:String"
    priority: high
    ttl: 0
```

- `intent_extras` is a comma-separated list of `name:value:type`. Every extra is typed `String` explicitly; untyped numbers would arrive as integers.
- All values are base64url, which contains none of the delimiters `,`, `:` and `;`, so no URL encoding is needed.
- The explicit class name keeps the broadcast clear of Android's restrictions on implicit broadcasts, and of the stopped state ([../app/alarming.md](../app/alarming.md#receiving)).
- **Delivery:** `priority: high` wakes the device from Doze. `ttl` is how long Firebase keeps a message for a device that is offline. The Companion push relay skips a `ttl` of 0, so alarms get Firebase's default of four weeks and still arrive after a device was offline; the [rules for late alarms](#late-and-stale-alarms) decide whether they ring. Any other value goes to the Firebase Admin SDK in milliseconds; the `check` sets 24 hours. Over the Companion app's persistent connection (local push) HA bypasses Firebase and `ttl` plays no part.

## Envelope

| Extra | Meaning                                                      |
| ----- | ------------------------------------------------------------ |
| `v`   | Envelope version, currently `1`                              |
| `kid` | Key ID: 8 random bytes, base64url without padding (11 chars) |
| `p`   | Base64url without padding of `nonce ‖ ciphertext ‖ tag`      |

- Encryption is AES-256-GCM with a 12-byte random nonce and a 16-byte tag.
- Additional authenticated data is the UTF-8 string `avertly:<v>:<kid>`; the prefix separates it from any other use of the key.
- There is a single broadcast type. The message type lives inside the encrypted payload.

Decryption fails with exactly one of these codes, also used by the test vectors. Checks run in this order; the first failing one wins:

| Code                  | Meaning                                                                                   |
| --------------------- | ----------------------------------------------------------------------------------------- |
| `unsupported_version` | `v` is missing or not a known envelope version                                            |
| `malformed`           | `kid` or `p` missing or not base64url of the right length, `p` shorter than nonce and tag |
| `unknown_kid`         | No key with this ID is known                                                              |
| `auth_failed`         | Tag check failed: wrong key, AAD or tampering                                             |

## Payload

UTF-8 JSON:

```json
{ "type": "alarm", "id": "3q2-7wAAAAAAAAAAAAAAAA", "ts": 1765000000, "data": {} }
```

| Field  | Meaning                                               |
| ------ | ----------------------------------------------------- |
| `type` | Message type, see [Messages](#messages)               |
| `id`   | 16 random bytes, base64url without padding (22 chars) |
| `ts`   | Creation time in Unix seconds                         |
| `data` | Type-specific content                                 |

- **Size:** the plaintext is at most 1536 bytes, so `p` stays at about 2.1 KB and the FCM message below 4096 bytes. The integration shortens `text` to fit, never `title`.
- **Unknown types** are ignored, so new message types stay backward compatible.

Checks after decryption, failing with:

| Code       | Rule                                                                        |
| ---------- | --------------------------------------------------------------------------- |
| `replayed` | The `id` was seen before; seen IDs are kept for 24 hours and 10 minutes     |
| `expired`  | `ts` is more than 5 minutes in the future or more than 24 hours in the past |

Seen IDs outlive the oldest accepted message, so a replayed message is always either remembered or too old. Messages younger than that follow the rules below; the sync on app start brings back alarms still active.

### Late and stale alarms

- **Maximum age:** an `alarm` older than 1 hour is not rung; it is shown as a normal notification only. `ended` is always accepted.
- **Delayed:** an `alarm` between 30 seconds and 1 hour old rings and shows the delay. Normal pushes arrive within seconds; with an alarm, even a short delay is worth knowing.
- **Already ended:** the app remembers ended `alarm_id`s for at least the maximum age. An `alarm` arriving after its `ended` (push order is not guaranteed) stays silent.
- **Sync after a late alarm:** an `alarm` 30 seconds or more late rings at once and makes the app sync the active alarms; one that ended meanwhile stops then. Ringing never waits for the network.

## Messages

Push (integration → app):

| `type`           | `data`                                                                                                                                                                                                                                                          | From      |
| ---------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | --------- |
| `alarm`          | `alarm_id`, `alarm_type`, `level`, `title`, optional `text`, `started`, optional `auto_end_after` (seconds), optional `icon` and `color` ([alarm look](alarms.md#look)), optional `sound` and `ring_for` (seconds, `0` for one pass; [alarm sounds](sounds.md)) | Prototype |
| `ended`          | `alarm_id`                                                                                                                                                                                                                                                      | Prototype |
| `key_rotation`   | `kid` of the new key                                                                                                                                                                                                                                            | Version 1 |
| `pairing`        | `code`: one-time code to confirm through the API                                                                                                                                                                                                                | Version 1 |
| `sounds_changed` | nothing: own sounds changed in HA, the app syncs them through the API                                                                                                                                                                                           | Version 1 |
| `acknowledged`   | `alarm_id`, `device`: the user acknowledged on that other device; only to devices that follow it                                                                                                                                                                | Version 1 |
| `check`          | `check_id`: silent end-to-end test, [weekly](reliability.md#weekly-silent-test), kept 24 hours (`ttl`); the app shows nothing and answers with its self-test report carrying the `check_id` and `check_age`                                                     |
| `update`         | e.g. "Julian acknowledged"                                                                                                                                                                                                                                      | Later     |

An `alarm` carries everything needed to ring without the API. Details are fetched afterwards.

API (app → integration), base path `/api/avertly`:

| Endpoint                                   | Purpose                                                                               |
| ------------------------------------------ | ------------------------------------------------------------------------------------- |
| `GET /client`                              | Client ID page for the OAuth login, unauthenticated                                   |
| `GET /auth-callback`                       | OAuth redirect target, forwards to the app; unauthenticated                           |
| `GET /auth-callback/dev`                   | The same for the development build `de.rimuru.avertly.dev`; unauthenticated           |
| `POST /installations`                      | Register the app installation                                                         |
| `GET /installations/{id}`                  | Fetch the installation; 404 once it was removed                                       |
| `DELETE /installations/{id}`               | Remove the installation with its key (signing out)                                    |
| `POST /installations/{id}/pairing`         | Send a new pairing code to the user's Companion devices                               |
| `POST /installations/{id}/pairing/confirm` | Confirm the pairing code; links the Companion device                                  |
| `GET /installations/{id}/key`              | Current key, and the pending one during a rotation                                    |
| `POST /installations/{id}/key/confirm`     | Confirm the new key                                                                   |
| `POST /installations/{id}/self-test`       | Report the self-test result with app and Android version; answered with HA's versions |
| `POST /installations/{id}/test`            | Test alarm to this installation through the normal path                               |
| `GET /installations/{id}/report`           | HA's side of the app's bug report: this installation's recent history                 |
| `POST /installations/{id}/crash`           | The app crashed: a repair issue for the admin, and an entry in the history            |
| `GET /alarms`                              | Sync alarms (`?active=true`)                                                          |
| `GET /alarms/{alarm_id}`                   | Alarm details                                                                         |
| `POST /alarms/{alarm_id}/status`           | Report delivered, displayed or acknowledged                                           |
| `POST /alarms/{alarm_id}/end`              | End for everyone; allowed unless the alarm type forbids it                            |
| `GET /sounds`                              | Own sounds with size and SHA-256, to load them in advance                             |
| `GET /sounds/{sound_id}`                   | Download an own sound (Ogg Opus, at most 2 MiB)                                       |

- An installation belongs to the HA user whose token registered it; through that user's person it can be addressed as a recipient.
- **Only the app:** every endpoint except the two login pages answers `403 wrong_client` to tokens not issued through the app's login ([../security.md](../security.md#api-integration)).
- **Relay quota:** the Companion push relay allows 500 notifications per device and day, but notification commands such as `command_broadcast_intent` neither count nor are blocked once the quota is used up (the relay's fixed list of exempt messages, `functions/android.js` in `home-assistant/mobile-apps-fcm-push`); local push over the Companion app's persistent connection does not count either. So Avertly's pushes cost no quota, and alarms still arrive when other notifications used it up. The exemption is a hand-maintained list; see the open checks in [../planning/README.md](../planning/README.md).
- **Limits:** pushes the API can cause are limited so that a client cannot flood the user's devices:
  - `POST …/pairing` only for unpaired installations (`409 already_paired`), at most one code per installation every 30 seconds and 10 pairing pushes per user and hour (`429 rate_limited` with `Retry-After`).
  - `POST …/test` only for paired installations (`409 not_paired`), at most one every 10 seconds per installation, counted from the sending; an optional `delay` of at most 60 seconds.
  - At most 3 unpaired installations per user; a 4th registration removes the oldest unpaired one. Unpaired installations are removed after 24 hours.
- **Sounds:** `sound` is a built-in name (`falling_tone`, `glass`, `marimba`, `device_alarm`, `device_ringtone`) or `own:<id>` of a sound from `GET /sounds`. The app loads own sounds when it syncs, never at alarm time; an alarm whose sound is unknown or not loaded plays the level's.
- Errors share one body: `{"error": "<code>", "message": "…"}`.
- Push messages have no endpoint; the spec defines them under `components/schemas`.

## Keys

- **One key per installation.** Rotation and revocation work per device, and a leaked key affects only that device.
- Keys are exchanged only through the authenticated API, never through push.

- **Handed out once.** `POST /installations/{id}/key` creates a new key and returns it; no key ever leaves HA a second time, as with the secret of HA's own mobile_app registration. A device that lost its key (reinstall, a Keystore key gone after a system update) or whose response got lost simply asks for a new one. The state (`GET …/key`: current key ID and whether HA asks for a new key) contains no key material.

Getting and renewing keys:

1. After registration the app asks for its first key and confirms it with `POST /installations/{id}/key/confirm`; only then can HA send it pushes, the pairing code included.
2. HA asks for a new key when the _Renew key_ button of a device is pressed, or by itself when the current key is 90 days old: it marks the renewal in the key state and sends a Key rotation message, encrypted with the current key. The message carries nothing, so someone holding the current key learns only that a renewal was asked for.
3. The app then asks for a new key, stores it and confirms it. If the push was lost, the app sees the request at its next key check (app start, daily self-test). A response that got lost costs only another request; HA replaces the unconfirmed key and never sends it again.
4. Until confirmed, pushes use the current key. On confirmation the integration switches to the new key, deletes the old one and clears the renewal request.
5. The app keeps the old key for decrypting only: until HA confirmed the switch, since HA encrypts with it until then, and one more hour, since a push sent just before the switch may arrive late and alarms older than an hour do not ring anyway.
6. A push with an unknown `kid` starts the key check. The app asks for a new key only if HA's current `kid` is not the one it holds, and syncs the active alarms after confirming it, so an alarm encrypted with a key the device missed still rings, while envelopes with made-up key IDs from other apps cost at most one check per 15 minutes.
7. **A stolen login** can get a key too, but the device notices: HA's current `kid` is no longer its own, so at the next push or check it asks for a new key itself and the stolen one stops working. The login alone already reads alarms through the API; the key adds no access, and revoking the login in HA ends both.

## Shared fixtures

`spec/fixtures/` keeps both sides compatible with the spec and with each other:

| File            | Content                                                                               | Checked by                                                                                                                             |
| --------------- | ------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------- |
| `envelope.json` | Test vectors: key ring, envelope, expected result; for valid ones nonce and plaintext | Both crypto modules: decrypt to exactly the plaintext or error code, encrypt with the fixed nonce to exactly `p`                       |
| `examples.json` | At least one example per API body and push message                                    | Python: every example validates against the spec, every body has one. Kotlin: every example parses strictly and re-encodes identically |

- `envelope.json` is produced once by `generate.py` with fixed nonces; it does not use either crypto module.
- Models are hand-written instead of generated: OpenAPI generators cannot express the push message union cleanly, and one mechanism for all models is simpler. The chain spec ↔ examples ↔ models catches drift on both sides.
- Production parsing ignores unknown fields so optional additions stay compatible; the tests parse strictly.

## Debugging

Debugging must be possible without weakening security: HA's diagnostics leave keys out, the app's bug report shows only key IDs ([../integration/data.md](../integration/data.md#diagnostics), [../security.md](../security.md#bug-reports)). A bug report holds both sides: the app adds HA's history of its own installation (`GET …/report`), so one file shows what HA sent and what the app made of it ([../security.md](../security.md#bug-reports)).

## Versioning

App and integration share one version and stay compatible in both directions: the protocol only grows, and unknown fields, message types and values are tolerated. Rules, the tolerated values and what happens when it breaks anyway: [../development/releases.md](../development/releases.md). Protocol changes are listed in their own changelog section.

## Key rotation in the app

As in [protocol.md](#keys): a `key_rotation` push, or an envelope with an unknown `kid`, starts a key check right away (WorkManager, needs network; a waiting check absorbs further ones, since the push receiver is exported). An unknown `kid` starts at most one every 15 minutes, as any app on the device, or any HA user through the Companion app, can send such envelopes; a `key_rotation` push decrypts, so it is not limited. Every self-test checks too, so a lost push is caught at app start or within a day. The check reads HA's key state, which holds no key material. Only if HA asks for a new key, or uses one this device does not hold, does the app ask for a new key: stored first, then confirmed, so HA switches only once this device can decrypt with it. A lost answer is no problem: the retry finds HA already on the stored key, or asks for another one. The old key stays for decrypting only until HA confirmed the switch and one more hour, then it is gone. If HA used a key this device did not hold, the active alarms are synced after the switch, so the alarm behind an unknown `kid` still rings; made-up key IDs cost only the state check. Setup gets the first key the same way, before pairing.
