# Data

## Alarms

- **Storage:** `.storage/avertly/alarms` keeps every alarm with its content, recipients, per installation the times it was delivered, displayed and acknowledged, and when and by whom it ended. Active alarms and auto-end timers survive restarts.
- **Cleanup:** ended alarms are removed after 7 days, at most 100 are kept; it runs at startup and daily. Long-term numbers come from the counter sensors with statistics, not from stored alarms.
- **Sending:** every push goes to all its devices at once, so a slow or failing device holds up none of the others. A device that cannot be reached is left out and logged; the alarm fails only if it reaches none. Ending is sent to every device that received the alarm, also on a best-effort basis: a device that misses it stops at its maximum ring time.
- **Ending:** by the app ("end for everyone"), `avertly.end`, the siren or auto-end; every device that received the alarm gets `ended`.
- **API access:** an installation sees, reports and ends only alarms addressed to it; ending also needs the alarm type to allow it.

## Installations

- **Storage:** installations and their keys live in `.storage/avertly/installations`, written as a private file. Pairing codes and rate limits are kept in memory only; a restart drops pending codes.
- **Device:** a paired installation is a device in its own subentry, with the entities listed under [Devices and entities](entities.md). _Sync acknowledgements_ is short, since HA builds the entity ID from the name in the configured language. _Person_ shows whom the device belongs to: the person's name, or the HA user's if no person is linked, with the person entity as attribute; HA shows the user nowhere else, not even on the Companion device.
- **Test alarm:** the button sends a normal `alarm` of type `test` through the Companion app, an `emergency` with the sound `glass` ([why](../system/sounds.md)), with texts in HA's language, which ends when acknowledged. The app sends the same test through `POST /installations/{id}/test`, with texts in its own language and optionally 5 seconds later.
- **Own devices:** when a user acknowledges on one device, HA sends an `acknowledged` push to the user's other devices that still ring, so a person with two devices does not acknowledge twice. The switch is on by default; turned off, e.g. for a tablet several people share or a child's device, that device rings until acknowledged there. "All acknowledged" counts a device stopped this way as acknowledged. The API lists the asking device's own user in `acknowledged_on` (the other devices by name) instead of `acknowledged_by`, so the app says "acknowledged by you on Pixel 9" rather than naming the user as someone else.
- **Name:** the app registers with the device's name from the Android settings, which the Companion app also uses as default. Once paired, the device's name follows the linked Companion device, including later renames. A name the user gives the Avertly device in HA wins and is never overwritten.
- **Device information:** "Connected via" links to the Companion device (`via_device_id`, clickable in HA). Manufacturer and model come from the Companion device, software version is the app version, hardware version the Android version, serial number the installation ID (also shown in the app's debug mode). App and Android version come from registration and are updated by every self-test report.
- **Home Assistant Link:** `GET …/installations/{id}` carries `remote_ui_url` (Nabu Casa remote access) under the same conditions as HA's mobile app: cloud loaded, active subscription, remote access on, and a user who is not "local only" (HA refuses those over the cloud). The cloud integration is imported only when loaded, since it pulls in heavy requirements; `cloud` is an after-dependency.
- **Pairing:** every Companion device of the user gets its own code, so the confirmed code tells which device the app runs on. The code is encrypted with the installation's key, so pairing needs a confirmed key (`409 no_key`).
- **App uninstalled or its data cleared:** HA cannot notice it; the device stays with its key and keeps getting alarms that nothing on it takes (no status reports, so they show as not delivered). After 48 hours its readiness turns to `not_reporting`. Setting the app up again and pairing with the same Companion device replaces the old installation and its key; otherwise the device stays until its "Device" entry is deleted. The app keeps nothing across it (no Android backup). Its HA login stays under Profile › Security until either of these removes it, as with the Companion app; signing out in the app removes the device and revokes the login itself.
- **Keys** ([../system/protocol.md](../system/protocol.md#keys)): `POST …/key` hands out a new key exactly once, at most 5 per installation and hour; the timestamps of the last day's handouts are stored with the installation, so a restart does not reset the limit or the hint. _Renew key_ and the 90-day renewal only set `renew_key` and send the push; the app asks for the key itself.

## Diagnostics

HA's _Download diagnostics_ on the integration and on each device, for bug reports. It must be safe to share, since HA offers no private variant and such files often end up in public issues:

- **Contents:** alarm types (settings; recipients as counts), devices (HA's device name, not the one from Android's settings, which often contains the owner's name; versions, pairing, last contact, failed checks, key ID, key age, pending key ID, renewal request, times of the last day's new keys, last and next silent test, its delay, slow tests in a row and whether it failed), counters, and the kept alarms with times, levels, per-device progress and how they ended. A device's device gives that device and its alarms; the service devices give everything.
- **Never included:** keys and pairing codes; they are not read at all.
- **Redacted** (`async_redact_data`): alarm titles and texts, who ended an alarm, user IDs and people. Times stay, so the owner can find an alarm in their own logbook.
- **Kept:** installation and key IDs, to match the app's bug report; they are not secret ([../security.md](../security.md#bug-reports)).
- **History** per device and the **integration's errors** (`history.py`), see [Bug reports](../system/bug-reports.md#in-the-integration).

## Storage

Everything Avertly keeps lives in one folder, `.storage/avertly/`, like KNX's `.storage/knx/`, so removing the integration deletes it as a whole (`async_remove_entry`, after unloading saved the last state): `alarms` and `installations` (HA `Store` files, keys `avertly/alarms` and `avertly/installations`, both private) and `sounds/<id>.ogg`. HA's usual flat `.storage/<domain>.<name>` files would scatter three kinds of data, one of them a folder of binary files. Configuration (alarm types, devices, the list of own sounds) stays in the config entry, its subentries and options, where HA keeps it.
