---
description: "Every repair issue Avertly raises in Home Assistant when a device can't ring reliably: what it means and how to fix it."
---

# Repair issues

When a device can't ring reliably, Home Assistant shows a repair issue under **Settings › System › Repairs**, and at the top of **Settings**. Each one names the device and says how to fix it. Most are fixed on the device itself: open Avertly there, and its settings show what is missing, with a button that leads to the fix. An issue goes away by itself once the device reports that the problem is gone.

The device's **Alarm readiness** sensor is on while it has any of these issues except **asked for unusually many new keys** and **The Avertly app crashed on …**, with their names as attribute `problems` ([Entities](entities.md#each-device)). An automation can watch it, e.g. to notify you when a device can't ring.

## Settings on the device

| Issue                                                  | What it means                                                                                                                                                                                                                                                  |
| ------------------------------------------------------ | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| notifications are off<br>`notifications`               | Avertly may not show notifications, so alarms can neither ring nor show.                                                                                                                                                                                       |
| alarm notifications are muted<br>`alarm_channels`      | One of Avertly's alarm notification categories is turned off or muted.                                                                                                                                                                                         |
| Do Not Disturb blocks alarms<br>`alarm_sound`          | Do Not Disturb is set to mute alarms too, e.g. Total silence; emergencies stay silent while it is on.                                                                                                                                                          |
| full-screen alarms not allowed<br>`full_screen_intent` | A locked device only shows a notification instead of the alarm screen.                                                                                                                                                                                         |
| battery optimization is on<br>`battery_optimization`   | Android may hold Avertly back to save battery, which can delay or block alarms.                                                                                                                                                                                |
| local network blocked<br>`local_network`               | Since Android 17, Avertly needs access to the local network to reach Home Assistant at its local address. Without it, acknowledgements wait. Alarms still arrive.                                                                                              |
| own sounds not loaded<br>`sounds`                      | An alarm with a missing [own sound](../customize/sounds.md) plays its level's sound. The device tries again by itself, and **Load from Home Assistant** in its **Settings › Sounds** tries at once; if it stays, check that the device reaches Home Assistant. |

## The Companion app

Alarms reach Avertly through the Home Assistant Companion app ([How an alarm reaches the device](../how-it-works/delivery.md)), so it has to work too.

| Issue                                                                   | What it means and what to do                                                                                                                                   |
| ----------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Companion app missing<br>`companion_app`                                | It is no longer installed. Install it again and sign in.                                                                                                       |
| Companion app stopped<br>`companion_running`                            | It was force-stopped, e.g. with **Force stop** or by a cleaner app. Until it runs again, alarms are lost, they don't arrive later. Open it once on the device. |
| battery optimization is on for the Companion app<br>`companion_battery` | Android may hold it back. Avertly has a button to its settings, where battery usage is set to **Unrestricted**.                                                |
| Google Play services missing or restricted<br>`play_services`           | The Companion app receives alarms through them, e.g. GrapheneOS without sandboxed Google Play. Alarms then arrive late or not at all.                          |

## Reachability and tests

| Issue                                         | What it means and what to do                                                                                                                                                                                                                                    |
| --------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| stopped reporting<br>`not_reporting`          | The app hasn't contacted Home Assistant for more than 48 hours: the device may be off or offline, the app force-stopped or uninstalled, or its login expired. Open Avertly on the device; if the device is gone for good, delete it in the Avertly integration. |
| failed the silent test<br>`check_failed`      | The weekly test that runs without showing anything didn't reach the device or wasn't answered. Check that the Companion app is signed in and gets notifications, then open Avertly. **Test alarm** on the device's page shows whether alarms arrive.            |
| receives the silent test late<br>`check_slow` | Warning: the last tests took more than a minute, so alarms may arrive late too. Usually the device was offline or battery saving held the message back. The device is tested daily until a test arrives in time again.                                          |

## Other

| Issue                                                   | What it means and what to do                                                                                                                                                                                                                                                       |
| ------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| app and integration do not fit together<br>`compatible` | The app and the integration are too far apart in version. Update the older one; the app on the device says which and links to it.                                                                                                                                                  |
| secure key storage unavailable<br>`keystore`            | Android's Keystore doesn't work on the device, so Avertly stores its login and key without that protection. A problem of the device; an Android update or reinstalling Avertly may help.                                                                                           |
| asked for unusually many new keys<br>`key_renewals`     | Warning: the app got more than 3 new keys within a day. It asks for one after losing its key, e.g. after a reinstall. If that isn't it, someone else may be using your login for Avertly: delete the logins you don't recognize under **Profile › Security**. Alarms keep working. |
| The Avertly app crashed on …<br>`app_crashed`           | Warning. Android starts it again with the next alarm, but if it keeps crashing, alarms may not ring. Please report it in Avertly on the device under **About › Report a problem**. Goes away when Home Assistant restarts or you ignore it.                                        |
| check "…" failed                                        | Any other check: a check of a newer app version that this integration doesn't know yet. Open Avertly on the device; updating the integration gives the issue its own text.                                                                                                         |
