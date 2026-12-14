# Home Assistant integration

Domain: `avertly`. Everything should feel native in HA.

The minimum Home Assistant version is 2026.11 (`hacs.json`): the Marketplace is built in from then on, so installing has one way, and the device rule below needs 2026.8. Since HA 2026.8 a device belongs to exactly one config entry and at most one subentry. The layout below follows from that rule; attaching entities to the Companion app's device is no longer allowed.

| Building block                          | In HA                                                                                                                               |
| --------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------- |
| Avertly                                 | A single config entry (`single_config_entry`)                                                                                       |
| Alarm type (fire, burglary, doorbell …) | Config subentry "Alarm type" with its own service device and a siren entity: turning on triggers, turning off ends for everyone     |
| App installation                        | Config subentry "Phone", created by the integration once paired, with its own device: test button, settings and status              |
| Trigger with extras or without a type   | Action `avertly.trigger`: an alarm type with overrides, or an alarm without type                                                    |
| Alarm progress                          | Avertly triggers in the automation editor, built on events on the HA bus                                                            |
| State and statistics                    | Sensors, counters and event entities (see [Devices and entities](#devices-and-entities)), logbook entries (see [Logbook](#logbook)) |
| Problems                                | Repair issues                                                                                                                       |
| Support                                 | Diagnostics, safe to share (see [Diagnostics](#diagnostics))                                                                        |

- **Recipients:** either "all people", or people (person → HA user → their paired installations) and individual installations, combined and without duplicates; HA labels later. "All people" together with people or phones is refused in the form and the action, since it is unclear whether the choice should narrow it. An alarm that reaches nobody fails with a clear error.
- **Installations** are created by the app through registration, not by a flow. Once paired, the integration adds a subentry "Phone" for it (`async_add_subentry`), named like its device, so each phone is its own section of the integration page, apart from the Avertly device. "Add phone" only explains that phones are added in the app, until adding by code exists. Deleting the subentry removes the device, the installation and its key; the device cannot be deleted on its own. Signing out in the app does the same through the API (`DELETE /installations/{id}`, only for the user's own phone), so HA stops sending alarms to a phone that can no longer show them. Unpaired installations have no subentry and no device. Phone subentries change without reloading the entry; only alarm type changes reload it.
- **Siren:** `turn_on` triggers the alarm type exactly as configured (texts, level, recipients); `duration` becomes `auto_end_after`; it shows the alarm type's icon, or its own without one; `tone` picks the sound for this alarm, among the built-in sounds (by key or English name, since HA cannot translate tones) and the own sounds (by name or `own:<id>`), only for `emergency` and `alert` types. `turn_off` ends all active alarms of the type for everyone. The siren is on while an alarm of its type is active, also one triggered through `avertly.trigger`; its attributes show the newest active alarm (ID, title, text, level, start, who acknowledged) and how many of its alarms are active, for dashboards.
- **Permissions:** every HA user may register their own installations, report status for alarms addressed to them and end alarms unless the alarm type forbids it. Admin rules may follow later.
- **Configuration per alarm type:** level, texts, actions and behavior are set when creating the alarm type. Some of it can be overridden when triggering, but not everything. The configuration decides which actions the alarm screen may trigger.
- **Alarm screen in the long run:** details such as the triggering sensor, quick actions, a link to a detail page or dashboard, later a camera image.
- **Translations:** English and German.
- **Field texts** follow [development.md](development.md#ui-texts).
- **HTTP API:** served by the integration, authenticated with HA tokens (see [protocol.md](protocol.md)).

## Alarm types

Optional templates for recurring situations; alarms without alarm type through `avertly.trigger` need none. An alarm type with overridden title, text or recipients stays an alarm of that type.

- **Subentry** "Alarm type", added and changed in the HA UI (`user` and `reconfigure` steps): name, level, title (defaults to the name), optional text, optional icon (`mdi:` only) and color ([alarm look](architecture.md#alarm-look)), optional sound and ring time in seconds (`0` once through; [alarm sounds](architecture.md#alarm-sounds); refused for `info`, which rings once through its notification channel), recipients ("all people", people, phones), optional auto-end, whether acknowledging ends it (never, on the first acknowledgement, or once every recipient acknowledged; e.g. a doorbell is done as soon as someone answers), and whether anyone may end it for everyone (in the app and through HA; otherwise only administrators and automations, [security.md](security.md#actions-and-entities-integration)). Optional fields are filled with the stored value as a suggestion, not a default: the form leaves an emptied field out, and a default would bring the old value back. Ending on acknowledgement is not the default: acknowledged means someone is on it, not that the cause is gone.
- **Device:** one per alarm type, so its siren and sensors have a device; HA does not require one per subentry, but a device belongs to at most one subentry. It is a service device named after the type (manufacturer Avertly, model "Alarm type" in English like the models of HA's own integrations, software version the integration version, serial number the alarm type ID that events carry as `alarm_type`), so it is clearly told apart from the phones, which carry the real phone's manufacturer and model and link to their Companion device. Child devices cannot group the types: a child must share its parent's subentry.
- **Form:** name, level, title and text on top, then sections in the order of `avertly.trigger`: recipients (always open), look, sound (`ringing`) and ending, which open by themselves where a setting differs from a new type's, so nothing changed hides in a closed section. The stored data stays flat.
- **Changes** to alarm types reload the entry through an update listener; active alarms are stored, so nothing is lost.

## Own sounds

- **Configure → Sounds** (the options flow opens on an "Options" menu, so later options join it as entries): a menu with "Add sound" (name and file upload), every sound by name, and "Back"; picking a sound opens a form to rename it or, with a switch, remove it. At most 20. HA's flow dialogs have no back button, so menus carry a "Back" entry; forms cannot. Menu entries the frontend shows translated must be known by key, so the sounds fill fixed entries `sound_0` … `sound_19` whose label is a placeholder for the name; one step edits them all (`__getattr__` maps `async_step_sound_<n>` to it). Not subentries: those would list every sound among the alarm types and phones, hide "Add" in the entry's menu, and could not refuse removing a sound in use. Names are unique, ignoring case. Each sound gets a random ID; alarm types and automations name it `own:<id>`, so a rename changes nothing for them.
- **Upload:** HA's file selector uploads the file; the integration encodes it at once ([alarm sounds](architecture.md#alarm-sounds), [security.md](security.md#api-integration)) and errors show in the form: not audio, larger than 5 MB, longer than 60 seconds, no ffmpeg with Opus. ffmpeg comes from HA's `ffmpeg` integration, so a custom binary in `configuration.yaml` is used too. HA's docs say ffmpeg comes pre-installed on Home Assistant OS and Container, the two installation types HA offers; the Container image (2026.12.0, ffmpeg 8.1.3) has libopus and encodes with the integration's exact arguments, M4A included, and on OS Core runs in a container of the same project. Elsewhere (Core in a venv, Supervised) it must be installed with libopus, else adding a sound says so.
- **Storage:** the list lives in the entry's options, the files in `.storage/avertly/sounds/<id>.ogg` ([storage](#storage)). Files without a sound are deleted when the entry is set up, so a removal cannot leave one behind.
- **Phones hear of changes:** every add, rename or removal pushes `sounds_changed` to all paired phones, which then sync; one that misses it catches up at its next regular sync.
- **Removing** is refused while an alarm type uses the sound (the form names them); the phones delete it at their next sync. An action naming an unknown own sound fails with `unknown_sound`.
- **Offered by name:** the alarm type form and the siren's tones list built-in sounds and own ones. `services.yaml` can only list the built-in ones, so the integration replaces the action's description at setup (`async_set_service_schema`) with own sounds added by name.
- **API:** `GET /sounds` lists ID, name, size and SHA-256, `GET /sounds/{id}` returns the file; both only for the asking user's own installation.

## Actions

Actions, triggers and conditions choose alarm types through their sirens in a field (see [Automations](#automations) for why not as target). Who may call them, end which alarms and how often: [security.md](security.md#actions-and-entities-integration).

| Action            | Alarm types               | Fields                                                                                                                                                                        | Effect                                                                                               |
| ----------------- | ------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------- |
| `avertly.trigger` | `alarm_type`: one or none | `title`, `text`, `level`, `icon`, `color`, `sound`, `ring_for`, `all_people`, `people`, `phones`, `auto_end_after`, `end_when_acknowledged`, `can_end`, `wait_for`, `timeout` | Sends an alarm; returns the `alarm_id` as response data, with `wait_for` also the outcome            |
| `avertly.end`     | `alarm_types`             | `alarm_id`, `all_alarms`                                                                                                                                                      | Ends the active alarms of the chosen types, the given alarm, or with `all_alarms` every active alarm |

- **With an alarm type** every field defaults to the type's configuration and can be overridden, the level too (e.g. the doorbell only as a notification at night), also whether acknowledging or the app ends it: whoever may trigger may also end any alarm through `avertly.end`, so this grants nothing, and it only applies to this one alarm.
- **Sound** and ring time only apply to `emergency` and `alert`; for an `info` alarm the call's are dropped, not sent, since the phone would ignore them.
- **Without alarm type** (no `alarm_type`): `title` is required, `level` defaults to `emergency`, recipients to all people; anyone may end it for everyone and it does not end on acknowledgement unless the call says so. The push carries the alarm type `custom`; the test button uses `test`.
- **Sections:** in the UI the fields beyond title, text and level sit in collapsed sections (recipients, look, sound, ending, waiting), as in the alarm type form, so `timeout`, shown as "Wait at most", stands next to `wait_for` and apart from `auto_end_after`; the call data stays flat.
- **Waiting** like `assist_satellite.ask_question`: with `wait_for` (`acknowledged` or `ended`) the action returns only when the first person acknowledges, the alarm ends or `timeout` passes. The response adds `result` (`acknowledged`, `ended` or `timeout`), `acknowledged_by` and `end_reason`. Waiting for `acknowledged` also returns when the alarm ends unacknowledged.
- **Ending needs an explicit choice:** without `alarm_types`, `alarm_id` or `all_alarms` the action fails rather than ending every alarm. Turning off an alarm type's siren ends its alarms as well.
- A siren that is no Avertly alarm type is an error, never an alarm without type.
- **Alarm types and alarm ID together** end both: everything named is ended. `all_alarms` with anything else simply ends all.

## Alarms

- **Storage:** `.storage/avertly/alarms` keeps every alarm with its content, recipients, per installation the times it was delivered, displayed and acknowledged, and when and by whom it ended. Active alarms and auto-end timers survive restarts.
- **Cleanup:** ended alarms are removed after 7 days, at most 100 are kept; it runs at startup and daily. Long-term numbers come from the counter sensors with statistics, not from stored alarms.
- **Sending:** every push goes to all its phones at once, so a slow or failing phone holds up none of the others. A phone that cannot be reached is left out and logged; the alarm fails only if it reaches none. Ending is sent to every phone that received the alarm, also on a best-effort basis: a phone that misses it stops at its maximum ring time.
- **Ending:** by the app ("end for everyone"), `avertly.end`, the siren or auto-end; every phone that received the alarm gets `ended`.
- **API access:** an installation sees, reports and ends only alarms addressed to it; ending also needs the alarm type to allow it.

## Automations

Avertly ships its own triggers and conditions for the automation editor, like the purpose-specific triggers of HA's own integrations (`triggers.yaml`, `trigger.py`, `conditions.yaml`, `condition.py`), so automations need neither IDs nor YAML.

| Trigger                                    | Options                                                                        |
| ------------------------------------------ | ------------------------------------------------------------------------------ |
| `avertly.alarm_triggered`                  | `alarm_types`                                                                  |
| `avertly.alarm_acknowledged`               | `alarm_types`, `people`                                                        |
| `avertly.alarm_status`                     | `alarm_types`, `people`, `status` (`delivered`, `displayed`)                   |
| `avertly.alarm_ended`                      | `alarm_types`, `reason` (`app`, `action`, `siren`, `auto_end`, `acknowledged`) |
| `avertly.alarm_not_acknowledged` (planned) | `alarm_types`, `for` (required, default 2 min), `people`                       |
| `avertly.alarm_not_delivered` (planned)    | `alarm_types`, `people`                                                        |

- **Alarm not acknowledged** (planned) fires once per alarm that is still active after `for` and acknowledged by none of `people` (not set: by nobody), e.g. _Anna has not acknowledged after 2 minutes → alarm Bob_. Like HA's own `for`, the wait does not survive a restart of HA; the condition "Alarm acknowledged" can check afterwards.
- **Alarm not delivered** (planned) fires per phone when an `emergency` or `alert` alarm has no "delivered" 60 s after sending, together with the [fallback notification](architecture.md#escalation-planned).

- **Every option is optional; empty or missing means all:** no `alarm_types` is every alarm, alarms without type included; no `people` is everyone; no `status` or `reason` is every status or reason. In the editor these fields are off unless ticked, so an automation saved without them also catches statuses and reasons added later; ticked, they start with every value checked.
- **Alarm types are a field, not a target**, like the filters of KNX's and MQTT's triggers: HA's editor flags a trigger without target as an error even when the integration accepts it, and "every alarm" could not be expressed otherwise. The field picks sirens only, not devices, areas or labels; the actions use the same field so all blocks read alike. Rejected: a required target with a label on all sirens as "all alarms" (new types need the label, alarms without type never match), an optional target (the editor's warning) and a switch "all alarms" next to the target (still flagged).
- **Conditions:** `avertly.alarm_active` (alarm types) and `avertly.alarm_acknowledged` (alarm types, people) check the active alarms, e.g. _Wait 2 minutes → If not acknowledged → call the neighbour_. The siren's own `is_on` condition works too for a single type.
- **Trigger variables** carry the event's data (alarm ID, type, siren, title, level, phone, person, reason) for later steps.
- **Different paths** per alarm type use HA's own building blocks: one trigger per type with a trigger ID, then _Choose_ with "Triggered by", or one trigger for all alarms and conditions on `trigger.entity_id` or `trigger.level`.
- **Waiting for a reply** uses `wait_for` on `avertly.trigger`, or the _Wait for trigger_ block with an Avertly trigger.
- **Answer buttons** on the alarm screen (e.g. "Open door") with a trigger "Alarm answered" come later; see the roadmap.

## Events

The triggers are built on these events. They stay for YAML users and carry `alarm_id`, `alarm_type`, `alarm_type_name`, `entity_id` (the alarm type's siren, `null` for alarms without type), `level` and `title`:

| Event                                   | When                                                  | Extra data                                                                                            |
| --------------------------------------- | ----------------------------------------------------- | ----------------------------------------------------------------------------------------------------- |
| `avertly_alarm_triggered`               | An alarm was sent                                     | `recipients` (installation IDs)                                                                       |
| `avertly_alarm_status`                  | A phone reported delivered, displayed or acknowledged | `status`, `installation_id`, `device_id` (the phone's Avertly device), `user_id`, `person`            |
| `avertly_alarm_not_delivered` (planned) | A phone did not report delivered within 60 s          | the phone's `installation_id`, `device_id`, `user_id`, `person`                                       |
| `avertly_alarm_ended`                   | The alarm ended                                       | `reason` (`app`, `action`, `siren`, `auto_end`, `acknowledged`), with `app` also the phone and person |

Planned additions (phase 6, with escalation): every event also carries `text` and `started`; `avertly_alarm_triggered` adds the recipients as `phones` (device IDs) and `people` (person entities), since installation IDs mean nothing to automations; `_status` and `_ended` add `acknowledged_people` (who acknowledged so far); `_ended` adds `duration` in seconds; "Alarm not acknowledged" adds `phones_not_delivered`. `recipients` stays.

## Devices and entities

Data lives where it belongs, as entities rather than attributes, following HA's guidance ("ask whether it should be an entity of its own"): entities get long-term statistics, translations and every dashboard card.

| Device                                                                                                                             | Entities                                                                                                                                                                                                                                                                                                                                                                                                              |
| ---------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Avertly** (service device of the entry, model "Integration"; the place for integration settings as configuration entities later) | _Active alarms_ (number; the active alarms, newest 20, as attribute `alarms`, not recorded); _Alarm_ (event of every alarm, also without alarm type); _Alarms_ and _Unacknowledged alarms_ (counters)                                                                                                                                                                                                                 |
| **Alarm type** (service device per subentry)                                                                                       | Siren; _Alarm_ (event of this type's alarms); _Alarms_ (counter)                                                                                                                                                                                                                                                                                                                                                      |
| **Phone** (subentry and device per paired installation)                                                                            | _Alarm readiness_ (problem binary sensor); _Test alarm_ (button); _Send silent test_ (diagnostic button); _Renew key_ (configuration button, also every 90 days by itself); _Sync acknowledgements_ (configuration switch); _Person_, _Last contact_, _Last key renewal_, _Next key renewal_, _Last silent test_ and _Next silent test_ (diagnostic sensors; all but person and last silent test disabled by default) |

- **Telling them apart:** the Avertly device and the alarm types are service devices without a test button, so the phone selectors, which filter for it, never offer them. Neither can be deleted on its own; a phone is deleted through its subentry.
- **Events:** `triggered`, `acknowledged` (once per person, like the logbook) and `ended`. The state is the time of the last one; attributes are the alarm ID, title, level, alarm type and its name, with `acknowledged` who, with `ended` the reason and who ended it.
- **Test alarms** end when acknowledged, or by themselves after 10 minutes. They check one phone and are no alarms of the house: they show in the logbook (the proof the test worked) and in the app, but not in the entities (counters, events, active alarms) nor in the bus events, so triggers and conditions never react to them.
- **Counters** (`state_class: total`) count from the moment they exist and survive restarts in the alarm store. Unacknowledged counts alarms nobody reacted to: ended without any acknowledgement and not by a person. Ending in the app or by a user in HA (siren off on a dashboard, a manual action; the context carries the user) is a reaction too; an automation or the auto end is not. Only the counter treats ending as a reaction; _acknowledged by_ lists acknowledgements only.
- **Last key renewal** is when the phone's current key became current, at pairing or the last renewal; **Next key renewal** is when it renews by itself (90 days later). Hardly anyone needs it day to day and the diagnostics have it too, so it is disabled by default. Whether a renewal is open shows only in the diagnostics: it is no readiness problem, and normally done within seconds.
- **Last silent test** is when the phone last answered the [weekly silent test](architecture.md#weekly-silent-test), the proof that it works without anyone noticing; **Next silent test** is when the next is due, disabled by default like the key renewal. _Send silent test_ sends one right away, e.g. to check a fix without waiting a week (the weekly one then moves a week ahead), and to test the failure path: force-stop Avertly, press it, open Avertly more than an hour later, and the next hourly round reports `check_failed`.
- **Renew key** stays enabled: it is the tool for a key that may have leaked, which nobody should have to enable first. It does not help against a lost or stolen phone, which would simply take the new key too; delete that phone in HA instead, which removes its key and signs the app out ([security.md](security.md#removing-a-phone-or-user)), so alarms no longer reach it.
- **Last contact** is the app's last request for its own installation (status, sync, key, test, self-test). It moves at most once a minute, so a burst of requests such as during an alarm is one contact; still, like Z-Wave JS's _Last seen_, it is disabled by default (HA's rule entity-disabled-by-default for noisy entities); _Alarm readiness_ covers a phone that dropped out.
- **Integration settings** later: settings set once go to the options flow ("Configure"), settings worth changing from dashboards or automations become configuration entities on the Avertly device.

## Logbook

- **Context:** every change carries its cause as HA context: the action or automation that triggered or ended an alarm, the siren's own action, or a new context with the person's user for reports and ending from the app (the frontend shows "by <person>"). The siren's state change, the events and the entries share it.
- **Entries:** written directly with `logbook.async_log_entry` (after-dependency `logbook`), named after the alarm's title and linked to the alarm type's siren: every alarm triggered; acknowledged, once per person even with several phones; every alarm ended, by a person in the app, by an action, by turning off the siren, automatically, or on acknowledgement. Delivered and displayed are left out as noise; they are in the app's history and in the events.
- **Why not describing the events:** HA's logbook shows every event of a described type, so delivered and displayed could not be left out. With several alarms of one type the siren only switches on with the first and off with the last, so the siren rows alone would miss the others; for the first and last alarm the logbook therefore shows both the siren row and the entry.
- **Language:** HA's logbook has no translations, and core integrations write English. Ours come from the translation files' `common` section (`logbook_<key>`, the place hassfest allows for shared texts), in HA's configured language when the entry is written.

## Sending

- The target is stored as the Companion **device**, not as a notify action. When sending, the action is derived from the device's `mobile_app` config entry as `notify.mobile_app_<slug of the device name>`, the naming the Companion docs describe, and checked to exist. Renaming the phone therefore breaks nothing, and `mobile_app` internals are not imported.
- Push payloads are built from dataclasses, checked against `spec/fixtures/examples.json`. Too long a `text` is shortened to fit the size limit; an alarm whose title alone does not fit is refused before anything is sent or stored.

## Brand

`brand/icon.png` (256×256) and `icon@2x.png` (512×512), which HA serves for custom integrations from their own folder (checked by hassfest's `brand_images`): the app icon's alarm symbol (Material Symbols Rounded "alarm", Apache 2.0) in the emergency red `#C62828`, transparent and trimmed. Logo and dark variants fall back to the icon.

## Installations

- **Storage:** installations and their keys live in `.storage/avertly/installations`, written as a private file. Pairing codes and rate limits are kept in memory only; a restart drops pending codes.
- **Device:** a paired installation is a device in its own subentry, with the entities listed under [Devices and entities](#devices-and-entities). _Sync acknowledgements_ is short, since HA builds the entity ID from the name in the configured language. _Person_ shows whom the phone belongs to: the person's name, or the HA user's if no person is linked, with the person entity as attribute; HA shows the user nowhere else, not even on the Companion device.
- **Test alarm:** the button sends a normal `alarm` of type `test` through the Companion app, an `emergency` with the sound `glass` ([why](architecture.md#alarm-sounds)), with texts in HA's language, which ends when acknowledged. The app sends the same test through `POST /installations/{id}/test`, with texts in its own language and optionally 5 seconds later.
- **Own phones:** when a user acknowledges on one phone, HA sends an `acknowledged` push to the user's other phones that still ring, so a person with two phones does not acknowledge twice. The switch is on by default; turned off, e.g. for a tablet several people share or a child's phone, that phone rings until acknowledged there. "All acknowledged" counts a phone stopped this way as acknowledged. The API lists the asking phone's own user in `acknowledged_on` (the other phones by name) instead of `acknowledged_by`, so the app says "acknowledged by you on Pixel 9" rather than naming the user as someone else.
- **Name:** the app registers with the phone's name from the Android settings, which the Companion app also uses as default. Once paired, the device's name follows the linked Companion device, including later renames. A name the user gives the Avertly device in HA wins and is never overwritten.
- **Device information:** "Connected via" links to the Companion device (`via_device_id`, clickable in HA). Manufacturer and model come from the Companion device, software version is the app version, hardware version the Android version, serial number the installation ID (also shown in the app's debug mode). App and Android version come from registration and are updated by every self-test report.
- **Home Assistant Link:** `GET …/installations/{id}` carries `remote_ui_url` (Nabu Casa remote access) under the same conditions as HA's mobile app: cloud loaded, active subscription, remote access on, and a user who is not "local only" (HA refuses those over the cloud). The cloud integration is imported only when loaded, since it pulls in heavy requirements; `cloud` is an after-dependency.
- **Pairing:** every Companion device of the user gets its own code, so the confirmed code tells which device the app runs on. The code is encrypted with the installation's key, so pairing needs a confirmed key (`409 no_key`).
- **App uninstalled or its data cleared:** HA cannot notice it; the phone stays with its key and keeps getting alarms that nothing on it takes (no status reports, so they show as not delivered). After 48 hours its readiness turns to `not_reporting`. Setting the app up again and pairing with the same Companion device replaces the old installation and its key; otherwise the phone stays until its "Phone" entry is deleted. The app keeps nothing across it (no Android backup). Its HA login stays under Profile → Security until either of these removes it, as with the Companion app; signing out in the app removes the phone and revokes the login itself.
- **Keys** ([protocol.md](protocol.md#keys)): `POST …/key` hands out a new key exactly once, at most 5 per installation and hour; the timestamps of the last day's handouts are stored with the installation, so a restart does not reset the limit or the hint. _Renew key_ and the 90-day renewal only set `renew_key` and send the push; the app asks for the key itself.

## Health

Whether a phone can ring, from the app's [self-test](android-app.md#self-test), its last contact and the weekly silent test:

- **Repair issues** (severity error, not fixable in HA) per phone and problem, so each explains its own fix on the phone: one per failed check (unknown check names get a generic text), `not_reporting` when the app made no request for 48 hours, and `check_failed` when the [weekly silent test](architecture.md#weekly-silent-test) could not be sent or the app contacted HA more than an hour after it without answering. The app reports daily, but Android may delay that by hours. Not reporting catches what the app cannot report: force-stopped, uninstalled, phone off, login expired. An issue goes away with the next report or request that no longer shows the problem, and with the phone.
- **Alarm readiness** per phone: a binary sensor of class problem, on while there is any of these problems, with them as attribute `problems`; unknown until the first report.
- **Unusually many new keys** (more than 3 within a day) raise the issue `key_renewals`, severity warning: alarms still work, so it is no readiness problem. It points to the user's logins under Profile → Security and goes away once a day passed without that many.
- An hourly check updates the issues that time alone changes (a phone that stopped reporting, a silent test left unanswered, a day of new keys that passed) and sends the silent tests that are due; issues name the phone and follow renames.

## Diagnostics

HA's _Download diagnostics_ on the integration and on each device, for bug reports. It must be safe to share, since HA offers no private variant and such files often end up in public issues:

- **Contents:** alarm types (settings; recipients as counts), phones (HA's device name, not the one from Android's settings, which often contains the owner's name; versions, pairing, last contact, failed checks, key ID, key age, pending key ID, renewal request, times of the last day's new keys, last and next silent test and whether it failed), counters, and the kept alarms with times, levels, per-phone progress and how they ended. A phone's device gives that phone and its alarms; the service devices give everything.
- **Never included:** keys and pairing codes; they are not read at all.
- **Redacted** (`async_redact_data`): alarm titles and texts, who ended an alarm, user IDs and people. Times stay, so the owner can find an alarm in their own logbook.
- **Kept:** installation and key IDs, to match the app's debug screen; they are not secret ([security.md](security.md#logging-and-debug-mode)).

## Storage

Everything Avertly keeps lives in one folder, `.storage/avertly/`, like KNX's `.storage/knx/`, so removing the integration deletes it as a whole (`async_remove_entry`, after unloading saved the last state): `alarms` and `installations` (HA `Store` files, keys `avertly/alarms` and `avertly/installations`, both private) and `sounds/<id>.ogg`. HA's usual flat `.storage/<domain>.<name>` files would scatter three kinds of data, one of them a folder of binary files. Configuration (alarm types, phones, the list of own sounds) stays in the config entry, its subentries and options, where HA keeps it.
