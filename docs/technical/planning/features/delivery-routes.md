# Delivery routes

Several independent ways for a push to reach a device, used at the same time, so one that works is enough.

## Goal

Today every push takes one path: HA, the Companion app's relay, Firebase, the Companion app, Avertly. If one part fails, the alarm and its fallback notification fail with it, and only the weekly silent test notices. An alarm that may save a life deserves a second, independent path.

- **A way is called a route,** since "channel" already means Android's notification channels.
- **The routes:** the Companion app as today, Web Push (through Google directly, or through a UnifiedPush distributor such as ntfy) and a WebSocket connection to HA.
- **Every route carries the same message,** sent in parallel; the app rings for the first copy and drops the others.
- **One standard for every push route:** envelope version 2 is [RFC 8291](https://www.rfc-editor.org/rfc/rfc8291), the encryption of Web Push, also through the Companion app, so a device has one key set. Version 1 stays for older apps until it is retired.
- **Built to grow:** each route is one adapter on each side, each envelope version one module, and the WebSocket's login carries a scheme, so a new route, version or credential is added without touching the rest.
- **Not part of this feature:** devices without the Companion app (people without an HA login, desktops) with a device key instead of the HA login, and live updates on the alarm screen. Both build on this feature and get pages of their own.

## What the user sees

Texts are drafts, checked against [the conventions](../../development/conventions.md#ui-texts) when built.

### In the app

**Settings › Alarm reliability** gets a section "How alarms reach this device", one row per route:

- **Companion app:** "Working", or its problem with the fix, as today. Always on, since pairing and the fallback notification need it.
- **Direct push:** "Through Google", "Through ntfy" (the distributor's name), "Off", "Turned off in Home Assistant" or "Not available on this device". Tapping it offers Google (if Play services are there), the installed distributors and Off; one at a time.
  - **Push server:** the app reads the distributor's server from the address it returns, so nobody chooses one. On a server HA doesn't accept, the row says "Your ntfy uses ntfy.sh. Home Assistant accepts ntfy.example.com. Change the default server in ntfy." With several accepted servers it lists them.
  - **Default:** "Through Google" on devices with Play services, set by the app in the background, also on devices paired before; otherwise Off.
- **Permanent connection:** "Never" (default), "On the home network" or "Always". Turning it on says that Android then shows a permanent notification, which can be hidden, and that it uses more battery. While the app is open it is always connected, without a setting.
- **The status card stays green** while alarms arrive through at least one route; a broken second route is a neutral row, not a problem ([honest](../../principles.md#native-honest-and-quiet)).
- **Notification channel** "Permanent connection", low importance, for the background connection only.

### In Home Assistant

- **Avertly › Configure › Delivery:** what the owner allows, for the whole instance:

  | Setting                                | Default | Effect                                                                            |
  | -------------------------------------- | ------- | --------------------------------------------------------------------------------- |
  | Direct push through Google             | allowed | off: HA offers it to no app, removes its registrations and sends nothing that way |
  | Direct push through UnifiedPush        | off     | on only together with the accepted push servers: https addresses, at least one    |
  | Permanent connection in the background | allowed | off: apps connect only while open                                                 |

  **Why:** the owner decides which third parties alarms pass through, not everyone with the app. A list, since a distributor like ntfy uses one server for every app: a friend's device in this HA brings the friend's server, which the owner can accept for that device's alarms. The Companion app has no switch, since pairing needs it.

- **Always on,** a config switch on each device, on by default. Off, for a tablet or phone that is switched off on purpose: no `not_reporting` issue. Everything else stays: failed self-test checks, the silent test (judged only after the device was in contact again, as today) and "Alarm not delivered", which escalation needs. Later desktops start with it off.
- **Repair issues per route:** a failed silent test of one route while another one works is a warning, `route_check_failed`, naming the route. `check_failed` (error) stays for "no route delivered".
- **Diagnostics** list each device's routes, its envelope version and the routes' states, never an endpoint or key.
- **Automations** don't change: "Alarm not delivered" still means that no route brought the alarm to the device.

## Design

### Routes

| Route       | Path                                                  | Depends on                                | Covers a failure of                       |
| ----------- | ----------------------------------------------------- | ----------------------------------------- | ----------------------------------------- |
| `companion` | HA → Companion relay → Firebase → Companion app → app | Companion app, its relay, Firebase        | (today's only route)                      |
| `web_push`  | HA → Firebase → app (provider `google`)               | Google Play services, Firebase            | the Companion app and its relay           |
|             | HA → push server → distributor → app (`unifiedpush`)  | the push server and the distributor's app | the Companion app, its relay and Firebase |
| `websocket` | HA → app                                              | a connection to HA                        | everything outside HA, also no Internet   |

- **All at once:** a push goes through every active route in parallel, never one after the other. **Why:** a dead route often shows only after a timeout, and an alarm must not wait for it.
- **Same message, same `id`:** HA creates a message once and sends it on every route; the app drops later copies as `replayed`, which exists already ([protocol](../../system/protocol.md#payload)). Only the silent test differs ([below](#silent-test-per-route)).
- **Shared after decryption:** replay, expiry and the [late and stale rules](../../system/protocol.md#late-and-stale-alarms), and the size limit of 1536 bytes, so an alarm reads the same on every route.
- **Pairing stays Companion only:** its code proves which Companion device the app runs on.
- **The fallback notification stays Companion only:** it is an HA notification, not an Avertly message ([reliability](../../system/reliability.md#fallback-notification)).
- **No server of ours** and no Firebase project: Web Push needs only a VAPID key pair that HA generates itself.

### Envelope version 2

The same payload, encrypted after RFC 8291 for the Companion app and Web Push alike. The WebSocket needs no envelope: it is authenticated and goes to HA only, like the HTTP API.

- **Keys:** the app generates a P-256 key pair and a 16-byte auth secret and registers the public key and the secret (`PUT /installations/{id}/keys`). The private key never leaves the device; HA holds nothing that can decrypt.
- **Per message,** HA creates a throwaway key pair, derives a shared secret with the app's public key (ECDH), mixes in the auth secret (HKDF) and, with a random salt, derives a key and nonce for this message alone; AES-128-GCM encrypts. The result is one RFC 8188 record: salt, throwaway public key, ciphertext.
- **One record for both routes:** Web Push sends it as the body (`Content-Encoding: aes128gcm`), the Companion app as the extra `p` in base64url, next to `v` = `2`. About 2.2 KB, as today.
- **Compared with version 1:** a leak of HA's storage or a backup can forge messages but read none, while version 1's shared key reads them all; a key per message instead of one key; a standard with libraries (`pywebpush` 2.5.0, the version HA's `html5` integration pins, and Tink's `apps-webpush`) and RFC test vectors instead of our own construction.
- **No key ID:** the app tries its current private key, then the previous one, which it keeps one more hour as today. If both fail, it checks whether to register new keys, at most once every 15 minutes, like an unknown `kid` today.
- **Renewal:** every 90 days or by _Renew key_, HA sends `key_rotation` as today; the app registers new keys. A device that lost its keys registers new ones the same way, with no handout from HA.
- **Android below 12** has no ECDH in the Keystore, so the private key is stored encrypted with Tink, like version 1's key today; from 12 it stays in the Keystore.

#### Versions only rise

- **Per installation, HA stores the envelope version,** and it only goes up. Sending picks the version from it alone, never from a request.
- **No way back:** for an installation on version 2, `POST …/key` and everything else that would create a version 1 key answers `409 envelope_v2`.
- **The app stores the version it reached** and rejects every version 1 envelope after the switch as `unsupported_version`, even if a version 1 key were left somewhere.
- **The switch:** the app registers its version 2 keys, HA confirms, both sides are on version 2; only then are the version 1 keys deleted, as cleanup, not as the protection.
- **Older apps** that don't know version 2 keep version 1 until it is retired.

#### Kept apart in the code

- **One module per version** on each side: `crypto/envelope/v1.py` and `v2.py`, in the app `envelope/V1` and `V2`. Each with its own fixtures (`spec/fixtures/envelope-v1.json`, `envelope-v2.json` with RFC 8291's example) and tests; building the payload stays apart from encrypting it.
- **One table per side** picks the version, the only code that knows them all.
- **Retiring a version,** a procedure in [releases](../../development/releases.md): announced under "⏳ Deprecated" in the changelog; in a later major version its module, fixtures, tests, table entry and spec section are deleted, and older apps get the existing incompatibility notice.
- **Post-quantum:** neither version resists a future quantum computer, which could break ECDH in recorded traffic. Web Push has no post-quantum standard yet, and an own scheme would break the rule to follow the RFCs; the biggest lever is hybrid key exchange in TLS to HA, which OpenSSL and Android bring. A version 3 can follow once a standard exists. Alarm contents are short-lived, which limits the risk of recording now and decrypting later.

### Protocol

- **`GET /installations/{id}`** gets an optional `routes`: what HA offers this installation, e.g. `{"web_push": {"vapid_key": "…", "google": true, "push_servers": ["https://ntfy.example.com"]}, "websocket": {"background": true}}`, and `envelope_versions` it supports. A route or provider left out is not offered; without the fields (an older integration) the app keeps the Companion app and version 1.
- **`PUT /installations/{id}/keys`** registers the version 2 keys: `p256dh` and `auth`.
- **`PUT /installations/{id}/routes/web_push`** registers or replaces the subscription: `provider` (`google` or `unifiedpush`) and `endpoint`; the keys are the installation's. `DELETE` removes it. Refused with `403 route_not_allowed` when the owner turned the provider off, or a UnifiedPush endpoint is on no accepted push server.
- **Unknown route types, versions, commands and event types are ignored** on both sides.
- **Compatible both ways:** an older app asks for neither and keeps the Companion app and version 1; a newer app with an older integration sees no `routes` and stays with them too.

#### WebSocket

Avertly's own endpoint, `/api/avertly/websocket`, in the message format of [HA's WebSocket API](https://developers.home-assistant.io/docs/api/websocket), so developers feel at home. **Why** not HA's own: it accepts HA logins only, and devices without an HA account will log in with a device key.

```json
← {"type": "auth_required"}
→ {"type": "auth", "access_token": "…"}
← {"type": "auth_ok"}
→ {"id": 1, "type": "subscribe_pushes", "installation_id": "…"}
← {"id": 1, "type": "result", "success": true}
← {"id": 1, "type": "event", "event": {"type": "alarm", "id": "…", "ts": 1765000000, "data": {…}}}
→ {"id": 2, "type": "ping"}
← {"id": 2, "type": "pong"}
```

- **`auth` carries a scheme:** `access_token` now; a device key later, which will replace the HA login in the app ([roadmap](../README.md#later)). `auth_invalid` as in HA.
- **Errors** as in HA: `{"id": …, "type": "result", "success": false, "error": {"code": "…", "message": "…"}}`.
- **Events carry the plain payload;** later commands (live updates' `subscribe_alarm`) fit beside `subscribe_pushes`.
- **The open connection is the registration;** nothing is stored.

### Integration

- **`Installation.routes`** holds each route's data and its silent test. `companion_device_id` moves into the `companion` route, the check fields (`check_id`, `check_sent`, `check_delay` and the rest) into each route; the envelope version and the version 2 keys sit on the installation.
- **Storage version 2** with a migration from version 1 and a test that upgrades version 1 data (`tests/fixtures/storage/1.0.json`, through `tests/test_storage.py`) ([principles](../../principles.md#an-alarm-may-save-a-life)).
- **`paired`** keeps meaning "has a Companion device": pairing still needs it in this feature.
- **One adapter per route type** in `routes/`, each with the same three functions: send a message, remove the route, and its health. A table from type to adapter is the only place that knows them all. **Why** an interface here: it is a real extension point, not a layer to save lines ([principles](../../principles.md#way-of-working)).
- **One place sends:** `Installations.async_send` encrypts once and sends to all active routes with `asyncio.gather`, failing only if every route failed; each failure goes into the device's history with its route.
- **One place authenticates:** a function answers which user and installation a request or WebSocket login belongs to, for both; a new credential scheme is added there only.
- **Revoked logins** close the WebSocket through `hass.auth.async_register_revoke_token_callback`, as HA's own WebSocket does.
- **Options** in the entry's options (`delivery` step of the options flow); turning a provider off or removing a push server removes the affected subscriptions at once.

#### Web Push

- **VAPID key pair** ([RFC 8292](https://www.rfc-editor.org/rfc/rfc8292)): generated once per HA instance, stored as a private file next to the installations. The `sub` claim is the project's URL, never the user's address.
- **Headers:** `Urgency: high`, and `TTL` 24 hours, matching the oldest message the app accepts.
- **Size:** UnifiedPush allows 3993 bytes of plaintext; the payload stays within its 1536.
- **`404` or `410`** means the subscription is gone: HA removes it, and the app registers again at its next self-test. `429` and `5xx` are retried briefly for alarms, without holding up other routes.

#### Silent test per route

The [weekly silent test](../../system/reliability.md#weekly-silent-test) sends one `check` per active route at the same time, each with its own `id` and `check_id`. **Why:** with a shared `id` a working route would hide a broken one. The app needs no change: it answers each `check_id` as today, and HA knows the route from it.

- **WebSocket:** tested only while connected; being disconnected is normal, not a failure.
- **A new Web Push subscription** counts as working once its first check was answered; the app's registration starts one.
- **Results:** delay and failure per route. `check_failed` and `check_slow` look at the best route; one failing route alone is `route_check_failed`.

### App

- **One entrance:** every route hands the payload to the same function, taken out of `PushReceiver`, which calls `PushHandler` and `AlarmController`: the Companion route and Web Push after the envelope's version table, the WebSocket as received. Replay and age checks stay exactly as they are.
- **One adapter per route type** with registering, receiving and its state for the settings row and the self-test.
- **The log names the route** of each push and of each `replayed` copy, for the bug report; endpoints never.
- **Self-test:** a new check `direct_push` fails when the chosen direct push can't work (distributor uninstalled, Play services gone, a push server HA doesn't accept). HA shows it as a warning while another route works.

#### Web Push

- **Libraries:** UnifiedPush's `connector` and `embedded-fcm-distributor` (3.1.0). The second registers with Play services using HA's VAPID key and has no Google or Firebase dependency, only Kotlin coroutines; no Firebase project ([docs](https://unifiedpush.org/kdoc/embedded_fcm_distributor/)).
- **The installation's keys:** the connector gets them through its `KeyManager` interface, so every route decrypts with the same version 2 keys; otherwise it passes the raw record and the app decrypts with Tink's `apps-webpush` ([open questions](#open-questions)).
- **One distributor at a time:** the connector saves one per app; its instances allow one registration per HA, for several HA instances later.
- **Never chosen silently:** the app saves the distributor the user picked, or Google by default, never the library's own choice.
- **A force-stopped Avertly** gets nothing this way until opened, unlike the Companion app's explicit broadcast; one more reason the Companion route stays.

#### WebSocket

- **App open:** connected while the app is in the foreground, without a setting.
- **In the background:** a foreground service, only by the setting and only if HA allows it; type decided by the prototype ([open questions](#open-questions)).
- **Addresses** follow the same rules as the API: the internal address only on the home network, fallback, the http rule ([login](../../system/login.md)).
- **On every connect** the app syncs active alarms (`GET /alarms?active=true`), since nothing is kept for a device that was not connected.
- **Pings** find a dead connection; reconnecting waits longer after each failure and starts over when the network changes.

### Security

Changes to [security.md](../../security.md), agreed with this page:

- **End to end on every route through a third party** with envelope version 2: Google, the Companion relay, the push server and the distributor see neither content nor type. The WebSocket goes to HA only.
- **Version 2 keys:** the private key stays on the device (Keystore from Android 12, Tink below), HA keeps the public key and the auth secret as a private file; the auth secret is never logged or shown.
- **No downgrade:** the envelope version only rises on both sides ([above](#versions-only-rise)), so a stolen login can't bring a device back to version 1.
- **New threat, requests to foreign addresses:** an endpoint is a URL the app gives HA, so an HA user could make HA send requests into the home network. Rules: https only, no redirects, a short timeout, nothing of the answer kept or logged but its status, one subscription per installation, at most one registration a minute and 10 a day per installation. Endpoints must be on Google's push host for `google` and on an accepted push server for `unifiedpush`, so HA sends only where the owner decided; a server may be at home.
- **An endpoint is a secret:** whoever knows it may try to send to it. It never appears in logs, diagnostics or bug reports, only its route type.
- **The http rule needs a second place:** plain http is stopped by an OkHttp network interceptor today, and OkHttp skips network interceptors for WebSockets (`RealCall`). The same policy is checked before connecting, with a test that proves it.
- **WebSocket logins** go through the same authentication as the HTTP API: only the app's client ID, only the user's own installation; a revoked login closes the connection.
- **Metadata:** Google or the push server sees when a push is sent and how large it is, as Firebase does today.

### Principles that change

- "Push goes through the Companion app's channel" becomes "through the Companion app and routes that need no server of ours".
- "The app has no permanent background service" gets "unless the user turns on the permanent connection".

### Tests

- **Integration:** all routes get the same `id`; one failing or hanging route holds up none; a push fails only if all fail; the storage migration; `410` removes a subscription; the endpoint rules and push servers; a provider turned off removes subscriptions; another user's installation and a foreign client ID are refused, on the WebSocket too; a revoked login closes it; a silent test per route and its issues; Always on off raises no `not_reporting`.
- **Envelope versions:** both versions against their fixtures on both sides; an installation on version 2 gets no version 1 key or message; the app rejects version 1 after the switch; the version never goes down, not even through a storage migration.
- **App:** the same push over two routes rings once; every route reaches the same decision (shared fixtures); plain http is refused for a WebSocket away from home; the distributor the user chose is the one saved.
- **Fixtures:** `envelope-v2.json`, the WebSocket messages and the new bodies in `spec/fixtures/examples.json`.
- **On real devices:** what the prototype measures, then the test alarm through each route alone.

### Docs that change

- **Technical:** [architecture](../../architecture.md), [principles](../../principles.md), [security](../../security.md), [protocol](../../system/protocol.md), [reliability](../../system/reliability.md), [login](../../system/login.md), [bug reports](../../system/bug-reports.md), [integration overview](../../integration/README.md), [data](../../integration/data.md), [entities](../../integration/entities.md), [receiving and alarming](../../app/alarming.md), [screens](../../app/screens.md), [releases](../../development/releases.md) (retiring a version).
- **User, a new setup page** "More ways to deliver alarms" beside [people and devices](../../../user/setup/people-and-devices.md):
  - for the owner: what each route adds and who sees what, the Delivery settings in HA, accepting a friend's push server;
  - Google: nothing to do, how to check it works;
  - ntfy step by step: install it, set its default server to one HA accepts, choose it in Avertly; for a self-hosted ntfy server the rule that lets UnifiedPush register (anonymous write to `up*` topics) and a link to ntfy's docs;
  - the permanent connection: its options, the notification and how to hide it, the battery cost.
- **User, changed pages:** [how alarms are delivered](../../../user/how-it-works/delivery.md), [privacy](../../../user/how-it-works/privacy.md), [reliability](../../../user/how-it-works/reliability.md), the app's settings in [setup](../../../user/start/app.md), [repairs](../../../user/reference/repairs.md) (`route_check_failed`, `direct_push`), [entities](../../../user/reference/entities.md) (Always on), [troubleshooting](../../../user/help/troubleshooting.md) (a route that fails, a push server HA doesn't accept) and the [FAQ](../../../user/help/faq.md).

## Rejected

- **Classic FCM with an own Firebase project:** an account, a project and credentials to set up, for no path Web Push through Google does not cover. Can be added as a route type if that fails.
- **An FCM relay of ours:** a server every user would depend on.
- **Avertly as a distributor for other apps:** it would need a permanent connection to a push server for everyone.
- **Envelope version 1 for the Companion app and RFC 8291 for Web Push:** two key sets per device for the same messages, two lifecycles to keep right.
- **Version 1 inside Web Push:** encrypted twice, where RFC 8291 is required anyway.
- **An own post-quantum scheme:** no standard to follow yet.
- **HA's own WebSocket API:** it accepts HA logins only; devices with a device key would need a second connection.
- **The encryption key as login:** one key for two purposes, so a leak gives both; with RFC 8291, HA holds the auth secret too, so it proves nothing about the device. A separate device key comes with its own page.
- **One required push server:** a friend's device brings the friend's server, since ntfy uses one server for every app.
- **One route after the other:** costs the time until the first is known to have failed.
- **Google and a distributor at the same time:** the connector saves one distributor per app; the Companion app and the WebSocket already add independent paths.
- **"While the screen is on"** for the permanent connection, as the Companion app offers: it doesn't help alarms, which matter most while the screen is off.
- **A switch in HA for the WebSocket while the app is open:** it goes only to HA itself, like the API.
- **Live updates in this feature:** a behavior of its own with its own tests; it follows on the same connection.
- **UnifiedPush on desktops:** it defines only Android and D-Bus; desktops will use the WebSocket.

## Open questions

Answered by the prototype or by measuring:

- [ ] **Does Web Push through Google ring at once in Doze,** overnight, on Samsung and Xiaomi? Other apps use it, but Google documents it for browsers only.
- [ ] **Which endpoint does the embedded distributor return,** and can the connector use the installation's keys through its `KeyManager`? Decides the allowed host for `google`, and whether the app decrypts with Tink's `apps-webpush` instead.
- [ ] **Which foreground service type** for the permanent connection: `specialUse` (reviewed on Play), `remoteMessaging` or `dataSync` (6 hours a day on Android 15)? Does it start at boot, and does Xiaomi keep it alive?
- [ ] **How much battery** does the permanent connection use over a day, on the home network and always?

## Steps

- [ ] **Prototype, not merged:** a test app and a script that sends Web Push through Google and holds a WebSocket. Measured on Samsung and Xiaomi: delay with the screen on, in Doze and overnight; whether the foreground service starts and rings; the service type at boot; battery; the connector's keys. Web Push goes on only if it is as reliable as the Companion app.
- [ ] **Spec:** envelope version 2, `routes`, the key and Web Push endpoints and the WebSocket messages, with fixtures.
- [ ] **Envelope version 2** on both sides through the Companion app: the version modules and tables, key registration, the version that only rises, the retiring procedure in the releases page.
- [ ] **Integration, routes:** `Installation.routes`, storage version 2 with its migration, the adapter table with the Companion app as the only route. Nothing changes for users.
- [ ] **App, one entrance** for all routes, called by `PushReceiver` only. Nothing changes for users.
- [ ] **Silent test per route,** `route_check_failed`, and the Always on switch.
- [ ] **Options in HA:** the Delivery step.
- [ ] **WebSocket while the app is open,** on both sides: the endpoint, the shared authentication, the http policy.
- [ ] **Permanent connection** as a setting, with its notification channel.
- [ ] **Integration, Web Push:** VAPID key, registration, sending, the push servers.
- [ ] **App, Web Push:** Google and distributors, the settings section, the `direct_push` check.
- [ ] **Docs:** move this page's content into the technical pages above, then delete it. The user docs come with each step users see, never at the end.

Afterwards, on pages of their own: live updates on the alarm screen, the device key with devices without the Companion app, and the desktop app.

## Sources

- RFCs: [8291](https://www.rfc-editor.org/rfc/rfc8291) (Web Push encryption), [8188](https://www.rfc-editor.org/rfc/rfc8188) (its record), [8292](https://www.rfc-editor.org/rfc/rfc8292) (VAPID)
- UnifiedPush: [Android specification](https://unifiedpush.org/developers/spec/android/), [connector](https://unifiedpush.org/kdoc/connector/), [embedded FCM distributor](https://unifiedpush.org/kdoc/embedded_fcm_distributor/) and its [build file](https://codeberg.org/UnifiedPush/android-embedded_fcm_distributor/raw/branch/main/embedded_fcm_distributor/build.gradle), [ntfy as distributor](https://unifiedpush.org/users/distributors/ntfy/)
- Web Push: [Chrome on FCM and VAPID](https://developer.chrome.com/blog/web-push-interop-wins)
- Android: [foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types), [their timeouts](https://developer.android.com/develop/background-work/services/fgs/timeout)
- Home Assistant: [`html5` integration](https://github.com/home-assistant/core/tree/dev/homeassistant/components/html5), [WebSocket API](https://developers.home-assistant.io/docs/api/websocket) and its [revoke callback](https://github.com/home-assistant/core/blob/dev/homeassistant/components/websocket_api/auth.py), the Companion app's [local push](https://companion.home-assistant.io/docs/notifications/notification-local)
