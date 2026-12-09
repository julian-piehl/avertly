# Android app

Kotlin with Jetpack Compose. Package `de.rimuru.avertly`, minimum Android 8 (minSdk 26), compileSdk 37.2 (the Compose BOM requires 37.1+), targetSdk 37. One Gradle module, MVVM, packages `ui`, `domain` and `data`.

| Area                 | Choice                                                                                                      |
| -------------------- | ----------------------------------------------------------------------------------------------------------- |
| Dependency injection | Hilt                                                                                                        |
| Networking           | OkHttp + Retrofit, kotlinx.serialization                                                                    |
| Crypto               | AES-GCM via javax.crypto                                                                                    |
| Storage              | DataStore + Tink + Android Keystore                                                                         |
| Background work      | WorkManager                                                                                                 |
| UI                   | Compose with Material 3; a small back stack of its own for the few pages                                    |
| Tests                | JUnit, kotlinx-coroutines-test, Turbine, Robolectric, Compose UI tests, Hilt testing, MockWebServer         |
| Data models          | Written by hand after `spec/openapi.yaml`, checked against `spec/fixtures/examples.json`; API calls by hand |

- **Languages:** English and German, more later.
- **Dark mode** follows the system setting, without a manual switch; Android 12+ uses the system's dynamic colors.
- Behavior of levels, sound, vibration and login: see [architecture.md](architecture.md).

## Receiving and alarming

- **Receiver:** `de.rimuru.avertly.push.PushReceiver`, exported, action `de.rimuru.avertly.action.PUSH`. It decrypts, applies the payload checks and stale-alarm rules from [protocol.md](protocol.md), then starts the alarm. Anyone may send to it; only valid envelopes have an effect.
- **Full screen:** a notification with a full-screen intent opens the alarm activity above the lock screen and turns the screen on. Since Android 14 this needs the full-screen intent permission (`canUseFullScreenIntent`), which the user can revoke; setup links to its settings page.
- **Screen off:** while the phone is in use, Android shows the alarm only as a banner. Like an incoming call, it becomes the full-screen alarm once the screen turns off: the service posts the alarm again as a new notification, because Android evaluates full-screen intents only for new notifications, not for updates.
- **Sound and vibration:** a foreground service of type `mediaPlayback` plays; `emergency` on the alarm stream (`USAGE_ALARM`), so silent mode does not mute it, `alert` on the ring stream (see [Alarms](#alarms)). Volume ramps up over about 10 seconds; vibration runs from the start. A sound that cannot be played, e.g. a deleted ringtone, is replaced by the first system alarm sound; without any, vibration and the alarm screen remain. Starting it from the background relies on the battery optimization exemption.
- **Without notification permission:** Android still lets the service ring but hides its notification, so neither the full-screen intent nor the stop action exist. Opening the app while an alarm rings shows the alarm screen with its stop button; the test alarm opens it directly the same way. Setup lists the permission as missing.
- **Fallback:** if the service cannot start, a notification on a channel with a looping alarm sound takes over.
- **Stopped state:** Android delivers no broadcasts to an app that was never opened or was force-stopped. Setup opens the app anyway; after a force stop, alarms stay silent until the app is opened again. The app cannot notice this itself, but HA does: the phone stops reporting (see [Self-test](#self-test)).
- **Companion app:** alarms come through it, so it is a requirement: setup shows a step with a Play Store link right after the welcome screen while it is missing, and the status card shows it as a problem with the same link if it is uninstalled later.
- **Manufacturer restrictions:** Xiaomi needs Autostart enabled, Samsung must not put the app to sleep. Setup points to both.

## Key rotation

As in [protocol.md](protocol.md#keys): a `key_rotation` push, or an envelope with an unknown `kid`, starts a key check right away (WorkManager, needs network; a waiting check absorbs further ones, since the push receiver is exported). Every self-test checks too, so a lost push is caught at app start or within a day. The check fetches the keys, stores a pending one first and then confirms it, so HA switches only once this phone can decrypt with the new key. The old key stays for decrypting only until HA confirmed the switch and one more hour, then it is gone. A check that stores a key new to the phone then syncs the active alarms, so the alarm behind an unknown `kid` still rings; made-up key IDs never get past the key check.

## Self-test

Checks what the alarm path needs, the same as setup and the status card show:

| Check                  | Fails when                                                                                              |
| ---------------------- | ------------------------------------------------------------------------------------------------------- |
| `notifications`        | Notifications are off for the app                                                                       |
| `alarm_channels`       | An alarm channel (alarm, alert, fallback) is off or below high importance, or the fallback has no sound |
| `full_screen_intent`   | Full-screen intents are not allowed (Android 14+)                                                       |
| `battery_optimization` | The app is not exempt from battery optimization                                                         |
| `companion_app`        | The Companion app is not installed                                                                      |

- **When:** on every app start and return to the app (e.g. from the settings), once a day through WorkManager, and at once when Android announces notifications or a channel turned off (`APP_BLOCK_STATE_CHANGED`, `NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED`, sent only to the affected app) or the Companion app removed (`PACKAGE_FULLY_REMOVED`, one of the implicit broadcasts manifest receivers still get). Confirmed on the Samsung: a channel turned off reaches the receiver at once, with the notification and the HA repair issue. Full-screen permission and battery exemption have no broadcast; app start and the daily run cover them.
- **On the phone:** while a check fails, a notification "Avertly can't ring reliably" lists the problems and opens the app, whose status card has the fix buttons. It goes away once all pass and does not alert again for the same problems. During setup the setup screen shows them instead. Without notification permission Android hides it; then only HA warns.
- **To HA:** a paired installation reports every run with app and Android version (`POST …/self-test`). The daily report also keeps the refresh token in use, so it never expires.

## Alarms

- **Active alarms** are kept in a store saved to disk, encrypted like the history, so they survive the app process being killed: push content, details from the API, local status and the ring time used. Storage never stands between a push and the ringing: a failed save keeps the alarm in memory (the sync with HA fills the gap after a restart), a damaged store file starts empty (HA hands out key, alarms and login again), and a failing background task is logged by type only instead of taking the process, and a ringing alarm, down.
- **Ringing:** one foreground service plays for the most important alarm; a new alarm never restarts the sound. `emergency` plays on the alarm stream at full volume, through silent mode and Do Not Disturb. `alert` plays on the ring stream, so ringer volume, vibrate, silent and Do Not Disturb apply as set. After the maximum ring time the alarm stays on screen and in its notification, silent. A player that fails is replaced by a new one; the service logs start, stop and failures (never contents).
- **Pocket protection:** while the alarm screen is shown, the proximity sensor turns the screen off when covered (pocket, bag), like during a phone call (`PROXIMITY_SCREEN_OFF_WAKE_LOCK`), so nothing can be touched; taken out, it turns on again. The power button turns it on even while covered, and Android then ignores the sensor until it changes (`PowerManagerService.interceptPowerKeyDownInternal`), so a faulty sensor cannot keep the screen dark. Acknowledge and acknowledge all are sliders that must be dragged almost across, against touches while taking the phone out; screen readers get them as plain buttons. Ending for everyone asks for confirmation. Volume buttons do nothing while an alarm on the screen rings, so a press in a pocket cannot turn it down; with the screen off by the power button they reach the system as usual.
- **Acknowledge** stops the ringing on this phone, reports it and takes the alarm off the alarm screen, which closes once no unacknowledged alarm is left. The alarm stays as an ongoing silent notification ("acknowledged by you") until it ends; tapping it opens the alarm again, so it can still be ended for everyone and shows who else acknowledged. The phone's own test alarm ends when acknowledged, since nobody else takes part. An `acknowledged` push (the user acknowledged on another phone, which this one follows) stops it the same way without a report, and the alarm shows "acknowledged by you on <phone>"; the sync applies it too if the push got lost.
- **End for everyone** is offered only if the alarm type allows it, and asks for confirmation.
- **Notifications:** one per alarm, grouped under a summary ("2 active alarms") once there are several, sorted like the alarm screen. Each shows the level by icon and color and a running time since the alarm started; the title is the alarm's name for people, so the alarm type name only appears in the history details; the ringing one is the service's notification, colorized by Android. Buttons: acknowledge, and end for everyone, which opens the alarm screen with the confirmation. When an alarm ends, its notification turns into a short silent note (who ended it, automatically or in Home Assistant) that disappears after 10 minutes; ending it on this phone needs no note.
- **Swiping away:** since Android 14 users can dismiss even ongoing notifications while the phone is unlocked, and there is no allowed way to prevent it. An unacknowledged alarm's notification is posted again right away; acknowledging must stay a deliberate tap, because HA and automations treat it as "someone is on it". An acknowledged alarm's notification stays gone. Live Updates (Android 16) are not used: Google rules them out for alerts and for activities started by others.
- **Details** (type name, who acknowledged, whether the app may end it) are fetched after the push; without them the alarm stays a simple alarm. While the alarm screen is visible they are refreshed every 15 seconds, never in the background.
- **Home screen** is about alarms: the status card, the active alarms while there are any (live running time; a tap opens the alarm screen, also for an acknowledged one), and the last three alarms with "show all" for the history. The test alarm is a button in the status card, which it proves: it asks HA to send a test alarm to this phone and waits up to 30 seconds for it to arrive, so the whole way (HA, Companion app, push, app) is tested. "Test with locked phone", behind the arrow of the split test button, asks HA to send it 5 seconds later (`delay`) and counts down, so the phone can be locked to see the real full-screen alarm; HA waits rather than the app, which Android may pause once locked. If HA cannot be reached or nothing arrives, it says so and offers the local test, which rings this phone only and stays under Alarm reliability for sound and screen without a network. The setup's last step uses the same test; below it, "Open Home Assistant" with an arrow that says it leaves the app. **HA not reachable:** the status card stays "Ready for alarms" with a neutral row (info icon), since the phone cannot tell whether only its own way to HA is broken (alarms still arrive by push) or HA itself is down. Without internet on the phone (Android's validated default network) the row says so instead: alarms arrive once it is back online. Only after 48 hours without any answer from HA (like HA's "not reporting" limit) does it become a problem. The app checks with HA on every return to the app and every network change (another network, mobile data to Wi-Fi, internet back), a new check replacing one still running. It keeps HA's last answer about the installation (phone and user name, Companion device, pairing state; no secrets), so names stay visible offline; "Not linked" appears only when HA answers so, and a check that cannot run shows as "couldn't check" instead of failed. Settings (connection, reliability, account, about) are behind the gear icon in the top bar, since they are only needed for setup or when something is wrong. Back returns to the page something was opened from.
- **History:** ended alarms are kept on the phone for 7 days, at most 100, like in HA, with the times only the phone knows (arrived, shown, acknowledged by you). Opening the history completes it from HA (`GET /alarms?active=false`): who acknowledged, when and how it ended, and alarms sent to this phone that never arrived. Without HA it shows what the phone knows.
- **Status reports and ending** go through WorkManager with a network constraint and retries: delivered when the push arrives, displayed when the alarm screen opens, acknowledged on the button.
- **Sync** of the active alarms on app start (waiting for the network if needed) and after a delayed alarm: alarms ended in HA stop, missed ones follow the stale-alarm rules.

## Prototype

- Setup screen with a pasted key, permission checklist and local test alarm; the pasted key was replaced by sign-in and pairing in phase 3.
- Levels `emergency` (full screen, sound, vibration) and `info` (normal notification). An `alert` is treated as `emergency` until phase 4.
- Acknowledge and end act locally only.
- One alarm rings at a time; a new alarm replaces the ringing one.
- `emergency` raises the alarm stream to its maximum while ringing and restores the previous volume afterwards; the ramp avoids a shock.
- Already uses Hilt and DataStore with Tink and the Android Keystore for the key, so version 1 builds on it.

## Tests

- Rules in [principles.md](principles.md#tests); no fixed coverage percentage.
- **Plain JVM tests** for logic without Android: crypto, push decisions, policies, login.
- **App tests** (`testing/AppTest`) run the real app on Robolectric, built by Hilt with test modules that replace only the Android Keystore, the clock, the stores and the network. Behind the API sits `FakeHa`, the integration in memory, which also sends the pushes. Tests act like Android and HA (push, notification tap, lost connection, time) and check what the user and HA get; work queued in WorkManager runs as it would on the phone.
- CI runs lint and the JVM unit tests. Emulator tests on the oldest and the newest supported Android version are planned.
- Crypto is tested against the shared vectors in `spec/fixtures/`.
