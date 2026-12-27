# Reliability

What keeps an alarm from staying silent: layers that check each other, from the app's self-test to the weekly silent test, and how every problem reaches Home Assistant before an alarm depends on it. The user's view is [What makes alarms reliable](../../user/how-it-works/reliability.md).

## The layers

1. **In the app:** if the foreground service that rings cannot start, a notification channel with a looping sound takes over ([app/alarming.md](../app/alarming.md#ringing)).
2. **Self-test:** the app checks what ringing needs from Android at every start and once a day, and reports the result to HA.
3. **Health in HA:** repair issues and an _Alarm readiness_ sensor per device, also for what the app cannot report itself, such as a device that stopped reporting.
4. **Fallback notification:** per alarm, for a device that has not reported delivered within a minute; automations hear of it too.
5. **Weekly silent test:** a test through the real path that nobody notices.
6. **Test alarm:** a button per device in HA and in the app, through the normal path, for what the silent test cannot cover: sound and full screen.

## Self-test

Checks what the alarm path needs, the same as setup and the app's status card show:

| Check                  | Fails when                                                                                                                                     |
| ---------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------- |
| `notifications`        | notifications are off for the app                                                                                                              |
| `alarm_channels`       | an alarm channel (alarm, alert, both fallbacks) is off or below high importance, or a fallback has no sound                                    |
| `alarm_sound`          | Do Not Disturb mutes alarms right now: Total silence, or a mode without the alarms exception                                                   |
| `full_screen_intent`   | full-screen intents are not allowed (Android 14+)                                                                                              |
| `battery_optimization` | the app is not exempt from battery optimization                                                                                                |
| `local_network`        | an address is local and Android 17+ keeps the app from the local network ([login](login.md#local-network-access))                              |
| `companion_app`        | the Companion app is not installed                                                                                                             |
| `companion_running`    | the Companion app is force-stopped (`FLAG_STOPPED`)                                                                                            |
| `companion_battery`    | the Companion app is not exempt from battery optimization                                                                                      |
| `play_services`        | the Companion app's Play Store version is installed and Google Play services are missing or not exempt from battery optimization               |
| `sounds`               | an own sound HA listed is not loaded yet; the daily run syncs them first                                                                       |
| `keystore`             | Tink could not use the Android Keystore and keeps its keyset unwrapped                                                                         |
| `compatible`           | app and integration versions do not work together ([releases](../development/releases.md)); only reported to HA, as the app has its own notice |

- **When:** on every app start and return to the app (e.g. from the settings), once a day through WorkManager, and at once when Android announces that notifications or a channel were turned off (`APP_BLOCK_STATE_CHANGED`, `NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED`, sent only to the affected app) or that the Companion app was removed (`PACKAGE_FULLY_REMOVED`, one of the implicit broadcasts manifest receivers still get). Seen on the Samsung: a channel turned off reaches the receiver at once, with the notification and the repair issue. The full-screen permission, the battery exemption and Do Not Disturb send no broadcast to a closed app; app start and the daily run cover them.
- **On the device:** while a check fails, a notification "Avertly can't ring reliably" lists the problems and opens the app, whose status card has the fix buttons. It goes away once all pass, and does not alert again for the same problems. During setup the setup screen shows them instead. Without notification permission Android hides it; then only HA warns.
- **To HA:** a paired installation reports every run with its app and Android version (`POST …/self-test`). The daily report also keeps the refresh token in use, so it never expires. HA answers with its versions, from which the app learns of updates and incompatibilities ([releases](../development/releases.md#how-the-app-learns-of-versions)).

## Health in Home Assistant

Whether a device can ring, from its self-test, its last contact and the weekly silent test. The user's list of issues is the [Repair issues](../../user/reference/repairs.md) reference.

- **Repair issues**, one per device and problem, so each explains its own fix on the device; not fixable in HA. Severity error for: each failed check (a check name the integration does not know gets a generic text), `not_reporting` when the app made no request for 48 hours, and `check_failed` from the silent test.
- **Severity warning**, since alarms still ring: `check_slow` from the silent test, `key_renewals` when a device got more than 3 new keys within a day (it points to the user's logins under Profile › Security), and `app_crashed`.
- **Not reporting** catches what the app cannot report: force-stopped, uninstalled, device off, login expired. **Why** 48 hours: the app reports daily, but Android may delay that by hours.
- **App crashes** the app reports (`POST …/crash`) raise `app_crashed`, which asks the admin to send the bug report from the app on that device. It is not stored, so it goes away when HA restarts or the admin ignores it; the device's removal takes it along. Crashes within a minute of the last do not count again, so a crash loop raises it once.
- **Going away:** an issue goes away with the next report or request that no longer shows the problem, and with the device. An hourly check updates what time alone changes: a device that stopped reporting, a silent test left unanswered, a day of new keys that passed. Issues name the device and follow renames.
- **Alarm readiness**, a binary sensor of class problem per device: on while the device has any problem but `key_renewals` and `app_crashed`, with them as attribute `problems`; unknown until the first report.

## Fallback notification

For a device where Avertly itself failed: stopped, killed, its key lost.

- **When:** 60 seconds after an `emergency` or `alert` alarm was sent, every device that has not reported delivered gets one notification through its Companion app, on the alarm stream (`priority: high`, `channel: alarm_stream`, `tag: avertly_<alarm_id>`, `clickAction: app://<package>`).
- **What it says:** a generic text in HA's language, "Avertly: possibly an alarm" and "Tap to open Avertly.", like a messenger's "You may have new messages". **Why:** Companion notifications pass Firebase unencrypted, so they carry no alarm content; the tag's alarm ID is random and says nothing.
- **Opening it** opens Avertly, which syncs on every start and rings a missed alarm younger than an hour. Firebase keeps the notification just that hour (`ttl`; 0 would mean the relay's four weeks, see [protocol](protocol.md#broadcast)).
- **Cleared** (`clear_notification`, same tag) once the device reports delivered or a later status, or the alarm ends.
- **Once, never repeated:** a repeat would travel the same path and only use up the Companion app's daily notification quota. The check is stored with the alarm: one due during a restart of HA runs right after it, one done before never again.
- **Limit:** it shares the alarm's path (Firebase, Companion app), so it does not help a device that is offline. Passing the alarm on to other people is up to automations.
- **For automations:** at the same moment the integration fires `avertly_alarm_not_delivered` per device and writes it to the logbook ("not delivered to Pixel 9 within a minute"). The trigger "Alarm not delivered" builds on it, "Alarm not acknowledged" sits next to it ([automations](../integration/automations.md#triggers-and-conditions)), and the blueprint `blueprints/automation/escalation.yaml` passes an alarm on when nobody acknowledges it.
- **Test alarms get none:** they check exactly this path and must show its failure.

## Weekly silent test

- **What:** the integration sends the encrypted message `check` through the normal path. The app shows and plays nothing, runs its self-test and answers with the result, the `check_id` and `check_age`: the seconds it held the check, by the clock since boot, left out after a restart, which resets that clock.
- **When:** once a week per device, at a random time of day, night included; the first on a random day of the week after pairing, so devices paired together don't test together. Stored, so a restart neither skips nor repeats one; the hourly round sends those due. While a test fails or is slow, it repeats daily until it passes.
- **Kept 24 hours** (`ttl`) for a device that is offline, not the four weeks alarms are kept ([protocol](protocol.md#broadcast)); after that without any contact, a new one is sent.
- **Why weekly, not daily:** the app's own daily self-test stays independent of HA, as the sign of life that tells "offline" from "the push path is broken". And each check is a high-priority Firebase message that shows nothing; Firebase may deprioritize an app's high-priority messages that lead to no visible notification ([FCM docs](https://firebase.google.com/docs/cloud-messaging/android/message-priority)), and ours count as the Companion app's, so few are better.
- **Covers** delivery through Firebase and the Companion app, waking the app, decryption and the way back to HA. **Not** sound, the foreground service or the full-screen display; the test alarm covers those.
- **Failed** (`check_failed`) if the check could not be sent (tried again every hour), or if the app has not answered 30 minutes after its first contact with HA since: the device was online, so the check was lost or not handled. A late answer still counts and clears it. A device that is offline is no failure here; `not_reporting` covers it.
- **Slow:** the delay is the time from sending to the answer minus `check_age`, so a wrong clock on the device does not matter. Above 60 seconds a test is slow and repeated the next day; two slow ones in a row are `check_slow`, cleared by the next one in time. **Why** two: a single slow one is often a device that was offline for a moment, which cannot be told apart.
- **On each device's page:** _Last silent test_ (the last answered one), _Silent test delivery time_ (its delay), _Next silent test_ (disabled by default) and _Send silent test_, which sends one at once ([entities](../integration/entities.md)).
- **Against slow delivery,** measuring comes first. Not recommended: the Companion app's persistent connection, which delivers without Firebase but costs much battery when always on, and helps only at home when limited to the home network. If measurements show deprioritization, more delivery routes would help, Web Push among them, whose messages go to Avertly itself ([planning](../planning/features/delivery-routes.md)).

## Stopped and restricted apps

- **A stopped Avertly still rings:** force stop and hibernation do not keep alarms out. Android leaves stopped apps out only when it resolves implicit broadcasts (`FLAG_EXCLUDE_STOPPED_PACKAGES` is checked in `ResolveIntentHelper` only without a component), and the Companion app's broadcast names Avertly's receiver explicitly. Seen on the Android 16 emulator (a force-stopped Avertly received a push, which also took it out of the stopped state) and on the Samsung (it still rang). Such a broadcast counts as use, so Android does not hibernate the app, and a reboot stops no app. Only the daily self-test and the reminders the app schedules stay off after a force stop until the next push or app start, which HA notices through `not_reporting` and the silent test.
- **A stopped Companion app does not:** Google Play services drops every push to an app in the stopped state, alarms included, and they do not arrive later either (seen on the Samsung with the silent test). Avertly reads that state (`ApplicationInfo.FLAG_STOPPED`, seen on the Android 16 emulator) and reports it as `companion_running`, with a button that opens the Companion app, which ends it. Avertly does not wake it by itself: a force stop is the user's decision.
- **The Companion app is required:** setup shows a step with a Play Store link right after the welcome screen while it is missing, and the status card shows it as a problem with the same link if it is uninstalled later.
- **The Companion app held back:** it needs the battery exemption as much as Avertly, since every alarm passes through it. Android answers `isIgnoringBatteryOptimizations` for any package, so the self-test reports a missing one as `companion_battery`, with a button to the Companion app's settings. Its Play Store version also needs Google Play services, installed and exempt: devices with Google ship them that way, GrapheneOS only with sandboxed Google Play, whose exemption the user sets by hand (`play_services`). The minimal version (F-Droid) does not use them, so it is not checked for it. Setup and the settings list these rows only while they fail, as they concern another app; a force-stopped Companion app hides them, as it is the one fix then.
- **Manufacturers' own battery management:** Android cannot tell whether it holds an app back, so setup and the settings show a hint by `Build.MANUFACTURER` with the setting names from [dontkillmyapp.com](https://dontkillmyapp.com/): Samsung (sleeping apps); Xiaomi, Redmi and Poco (Autostart, battery saver); OnePlus, Oppo and Realme (auto-launch, background activity, pop-up windows in the background); Huawei and Honor (App launch); Vivo and iQOO (Autostart, background power); Motorola (unrestricted battery). Each hint names both apps, with buttons to the settings of each. **Why** not the vendor's settings page directly: their activity names are undocumented and change with the firmware. With the Companion app's minimal version, a hint says to keep its Persistent Connection on Always, its only way to receive alarms.
