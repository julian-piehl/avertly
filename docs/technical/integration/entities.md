# Devices and entities

How Avertly's devices and entities are laid out and why each behaves as it does. The full list with every entity's name and state is in the user [Reference](../../user/reference/entities.md).

## Devices

- **Three kinds:** the service device "Avertly" (model "Integration") for the whole integration, a service device per [alarm type](alarm-types.md#device), and a device per paired device with the app ([Data](data.md#installations)).
- **Entities, not attributes,** following HA's guidance ("ask whether it should be an entity of its own"): entities get long-term statistics, translations and every dashboard card.
- **Told apart by the test button:** service devices have none, and the device selectors filter for it, so they never offer a service device.
- **Not deleted on their own:** a device with the app goes with its subentry; the service devices go with the integration or the alarm type.

## Events and counters

- **Event entities** fire `triggered`, `acknowledged` (once per person, like the logbook) and `ended`. Their state is the time of the last one; the attributes are the alarm ID, title, level, icon, color, alarm type and its name, with `acknowledged` who, with `ended` the reason and who ended it.
- **Counters** (`state_class: total`) count from the moment they exist and survive restarts in the alarm store. Long-term numbers come from their statistics, not from stored alarms, which are cleaned up ([Data](data.md#alarms)).
- **Unacknowledged** counts alarms nobody reacted to: ended without any acknowledgement and not by a person. Ending in the app or by a user in HA (the siren on a dashboard, a manual action; the context carries the user) is a reaction; an automation or the auto end is not. Only this counter treats ending as a reaction; "acknowledged by" lists acknowledgements only.
- **Active alarms** lists the newest 20 in its attribute `alarms`, which is not recorded.

## Test alarms

- **Not alarms of the house:** they check one device, so they show in the logbook (the proof the test worked) and in the app, but not in the counters, event entities, active alarms or bus events. Triggers and conditions never react to them.
- **They end** when acknowledged, or by themselves after 10 minutes (`TEST_ALARM_AUTO_END`).

## Diagnostic entities

- **Disabled by default** where hardly anyone needs them day to day: Last contact, Last and Next key renewal, Next silent test. The diagnostics have them too.
- **Last contact** is the app's last request for its own installation (status, sync, key, test, self-test). It moves at most once a minute (`LAST_SEEN_STEP`), so a burst of requests during an alarm is one contact. Like Z-Wave JS's _Last seen_ it is still disabled by default, per HA's rule for noisy entities; Alarm readiness covers a device that dropped out.
- **Key renewal:** "Last" is when the current key became current, at pairing or the last renewal; "Next" is when it renews by itself, 90 days later. An open renewal shows only in the diagnostics: it is no readiness problem and normally done within seconds.
- **Silent test:** "Last" changes only with the device's answer, not when a test is sent. "Delivery time" is how long that test took to reach the device, unknown if the device restarted in between ([weekly silent test](../system/reliability.md#weekly-silent-test)).

## Buttons and switches

- **Test alarm** and **Send silent test** are diagnostic buttons, so generated dashboards leave them out.
- **Send silent test** sends one right away, e.g. to check a fix without waiting a week; the next regular one follows a week later. It also tests the failure path: force-stop the Companion app (a force-stopped Avertly still gets pushes, see [receiving](../app/alarming.md#receiving)), press it, open Avertly, and the hourly round at least 30 minutes later reports `check_failed`.
- **Renew key** stays enabled: it is the tool for a key that may have leaked, which nobody should have to enable first. It doesn't help against a lost or stolen device, which would simply take the new key too; deleting that device does ([security](../security.md#removing-a-device-or-user)).
- **Sync acknowledgements** has a short name, since HA builds the entity ID from the name in the configured language. What it does: [Data](data.md#installations).

## Logbook

- **Context:** every change carries its cause as HA context: the action or automation that triggered or ended an alarm, the siren's own action, or a new context with the person's user for reports and ending from the app (the frontend shows "by <person>"). The siren's state change, the events and the entries share it.
- **Entries:** written directly with `logbook.async_log_entry` (after-dependency `logbook`), named after the alarm's title and linked to the alarm type's siren:
  - every alarm triggered;
  - acknowledged, once per person even with several devices;
  - every alarm ended, with who or what ended it;
  - a device an `emergency` or `alert` alarm didn't reach within a minute, by its device name.
- **Left out:** delivered and displayed, as noise; they are in the app's history and in the events.
- **Why not describe the events instead:** HA's logbook shows every event of a described type, so delivered and displayed could not be left out. And with several alarms of one type the siren only switches on with the first and off with the last, so siren rows alone would miss the others; for the first and last alarm the logbook shows both the siren row and the entry.
- **Language:** HA's logbook has no translations, and core integrations write English. Ours come from the translation files' `common` section (`logbook_<key>`, where hassfest allows shared texts), in HA's configured language when the entry is written.
