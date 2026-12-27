# Data

What the integration keeps about alarms and devices, where it keeps it, and what its diagnostics share. The messages and API it exchanges with the app are in the [protocol](../system/protocol.md).

## Storage

- **One folder,** `.storage/avertly/`, like KNX's `.storage/knx/`:
  - `alarms` and `installations`, HA `Store` files (keys `avertly/alarms` and `avertly/installations`), both written as private files;
  - `sounds/<id>.ogg`, the own sounds ([sounds](../system/sounds.md#in-the-integration)).
- **Why a folder:** HA's usual flat `.storage/<domain>.<name>` files would scatter three kinds of data, one of them a folder of binary files. Removing the integration deletes the folder as a whole (`async_remove_entry`, after unloading saved the last state).
- **Configuration** (alarm types, devices, the list of own sounds) stays in the config entry, its subentries and options, where HA keeps it.
- **In memory only:** pairing codes and rate limits; a restart drops pending codes.
- **Versions:** both stores are at version 1, minor version 1, as 1.0 wrote them. A change to what is stored raises the version and migrates older data (HA's `Store` with `_async_migrate_func`), since an update must never lose alarms or paired devices. `tests/fixtures/storage/` keeps the data as each release stored it, never edited afterwards, and `tests/test_storage.py` reads every one of them.

## Alarms

- **Kept per alarm:** its content and recipients, per device when it was delivered, displayed and acknowledged, and when and by whom it ended. Active alarms and auto-end timers survive restarts.
- **Cleanup:** ended alarms are removed after 7 days (`ALARM_RETENTION`), and at most 100 are kept (`MAX_STORED_ALARMS`). It runs at startup, hourly (`CLEANUP_INTERVAL`) and after every new alarm.
- **Sending** goes to all devices at once, so a slow or failing device holds up none of the others. A device that can't be reached is left out and logged; the alarm fails only if it reaches none.
- **Ending** is sent to every device that received the alarm, on a best-effort basis too: a device that misses it stops at its maximum ring time. Who may end and how: [acknowledge and end](../system/alarms.md#acknowledge-and-end).
- **API access:** a device sees, reports and ends only alarms addressed to it; ending also needs the alarm type to allow it.

## Installations

An installation is the app on one device, as HA knows it: registered by the app, paired with a Companion device, then shown as a device in its own subentry ([Entities](entities.md#devices)).

- **Name:** the app registers with the device's name from the Android settings, which the Companion app also uses as default. Once paired, the device's name follows the linked Companion device, including later renames. A name the user gives the Avertly device in HA wins and is never overwritten.
- **Device information:** "Connected via" links to the Companion device (`via_device_id`). Manufacturer and model come from the Companion device; software version is the app version, hardware version the Android version, serial number the installation ID (also in the app's bug report). App and Android version come from registration and are updated by every self-test report.
- **Person:** the entity shows whom the device belongs to, the person's name or the HA user's if no person is linked, with the person entity as attribute. HA shows the user nowhere else, not even on the Companion device.
- **Pairing:** every Companion device of the user gets its own code, so the confirmed code tells which device the app runs on. The code is encrypted with the installation's key, so pairing needs a confirmed key (`409 no_key`). Flow and limits: [pairing](../system/login.md#pairing).
- **Keys:** `POST …/key` hands out a new key exactly once, at most 5 per installation and hour (`KEY_HANDOUTS_PER_HOUR`). The times of the last day's handouts are stored with the installation, so a restart resets neither the limit nor the hint. Renew key and the 90-day renewal only set `renew_key` and send the push; the app asks for the key itself ([keys](../system/protocol.md#keys)).
- **Home Assistant Link:** `GET …/installations/{id}` carries `remote_ui_url` (Nabu Casa remote access) under the same conditions as HA's mobile app: the cloud integration loaded, an active subscription, remote access on, and a user who is not "local only", whom HA refuses over the cloud. The cloud integration is imported only when loaded, since it pulls in heavy requirements; `cloud` is an after-dependency.

## Test alarm

- **The button** sends a normal `alarm` of type `test` through the Companion app: an `emergency` with the sound `glass` ([why](../system/sounds.md#built-in-sounds)), with texts in HA's language, which ends when acknowledged.
- **The app** sends the same test through `POST /installations/{id}/test`, with texts in its own language and optionally 5 seconds later.

## Sync acknowledgements

- **What it does:** when a user acknowledges on one device, HA sends an `acknowledged` push to the user's other devices that still ring, so a person with two devices doesn't acknowledge twice. An acknowledgement that arrives after the alarm ended is recorded and fires its events, but sends nothing: the devices already got `ended`.
- **On by default.** Turned off, e.g. for a tablet several people share or a child's device, that device rings until acknowledged there.
- **"All acknowledged"** counts a device stopped this way as acknowledged.
- **"By you":** the API lists the asking device's own user in `acknowledged_on` (the other devices by name) instead of `acknowledged_by`, so the app says "acknowledged by you on Pixel 9" rather than naming the user as someone else.

## App uninstalled or its data cleared

- **HA can't notice it:** the device stays with its key and keeps getting alarms that nothing takes. Without status reports they show as not delivered, and after 48 hours its readiness turns to `not_reporting`.
- **Setting the app up again** and pairing with the same Companion device replaces the old installation and its key; otherwise the device stays until its "Device" entry is deleted. The app keeps nothing across it (no Android backup).
- **The HA login** stays under Profile › Security until one of these removes it, as with the Companion app. Signing out in the app removes the device and revokes the login itself.

## Diagnostics

HA's _Download diagnostics_ on the integration and on each device, for bug reports. They must be safe to share, since HA offers no private variant and such files often end up in public issues.

- **Contents:**
  - alarm types: settings, recipients as counts;
  - devices: HA's device name (not the one from Android's settings, which often contains the owner's name), versions, pairing, last contact, failed checks, key ID and age, pending key ID, renewal request, times of the last day's new keys, last and next silent test, its delay, slow tests in a row and whether it failed;
  - counters, and the kept alarms with times, levels, per-device progress and how they ended;
  - history per device and the integration's errors (`history.py`, [bug reports](../system/bug-reports.md#in-the-integration)).
- **Scope:** a device's diagnostics cover that device and its alarms; the service devices give everything.
- **Never included:** keys and pairing codes; they are not read at all.
- **Redacted** (`async_redact_data`): alarm titles and texts, who ended an alarm and user IDs. People appear only as counts. Times stay, so the owner can find an alarm in their own logbook.
- **Kept:** installation and key IDs, to match the app's bug report; they are not secret ([security](../security.md#bug-reports)).
