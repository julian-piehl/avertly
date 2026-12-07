# Home Assistant integration

Domain: `avertly`. Everything should feel native in HA.

Since HA 2026.8 a device belongs to exactly one config entry and at most one subentry. The layout below follows from that rule; attaching entities to the Companion app's device is no longer allowed.

| Building block                          | In HA                                                                                                      |
| --------------------------------------- | ---------------------------------------------------------------------------------------------------------- |
| Avertly                                 | A single config entry (`single_config_entry`)                                                              |
| Alarm type (fire, burglary, doorbell …) | Config subentry and its own device with a siren entity: turning on triggers, turning off ends for everyone |
| App installation                        | Its own device of the main entry, without subentry, with test button and status                            |
| Trigger with extras                     | Action `avertly.trigger`, can override title, text and recipients                                          |
| Acknowledgements                        | Event entities                                                                                             |
| State and statistics                    | Sensors, counters, logbook entries                                                                         |
| Problems                                | Repair issues                                                                                              |
| Support                                 | Diagnostics with redacted keys                                                                             |

- **Recipients:** people (person → HA user → their installations) or individual installations; HA labels later.
- **Installations** are created by the app through registration, not by a flow. Deleting the device in HA removes the installation and its key.
- **Siren:** `turn_on` triggers the alarm type exactly as configured (texts, level, recipients); `duration` becomes `auto_end_after`; `tone` stays unused until there are sounds per alarm type. `turn_off` ends the alarm for everyone. The siren is on while an alarm of its type is active. Anything custom (own text, other recipients) goes through `avertly.trigger`, which the siren shows as well.
- **Permissions:** every HA user may register their own installations, report status for alarms addressed to them and end alarms unless the alarm type forbids it. Admin rules may follow later.
- **Configuration per alarm type:** level, texts, actions and behavior are set when creating the alarm type. Some of it can be overridden when triggering, but not everything. The configuration decides which actions the alarm screen may trigger.
- **Alarm screen in the long run:** details such as the triggering sensor, quick actions, a link to a detail page or dashboard, later a camera image.
- **Translations:** English and German.
- **HTTP API:** served by the integration, authenticated with HA tokens (see [protocol.md](protocol.md)).

## Actions

| Action            | Fields                                                       | Effect                                                                     |
| ----------------- | ------------------------------------------------------------ | -------------------------------------------------------------------------- |
| `avertly.trigger` | `title`, optional `text`, `level`, optional `auto_end_after` | Sends an Alarm; returns the `alarm_id` as response data                    |
| `avertly.end`     | optional `alarm_id`                                          | Sends Ended for this alarm, or for all active alarms without an `alarm_id` |

`avertly.end` stays after the siren entities arrive; it is the general way to end alarms from automations and may later drive end notifications and logging.

## Sending

- The target is stored as the Companion **device**, not as a notify action. When sending, the action is derived from the device's `mobile_app` config entry as `notify.mobile_app_<slug of the device name>`, the naming the Companion docs describe, and checked to exist. Renaming the phone therefore breaks nothing, and `mobile_app` internals are not imported.
- Push payloads are built from dataclasses, checked against `spec/fixtures/examples.json`. Too long a `text` is shortened to fit the size limit.

## Installations

- **Storage:** installations and their keys live in `.storage/avertly.installations`, written as a private file. Pairing codes and rate limits are kept in memory only; a restart drops pending codes.
- **Device:** each installation is a device of the Avertly entry with a _Test alarm_ button, available once paired. It sends a normal `alarm` of type `test` through the Companion app.
- **Name:** the app registers with the phone's name from the Android settings, which the Companion app also uses as default. Once paired, the device's name follows the linked Companion device, including later renames. A name the user gives the Avertly device in HA wins and is never overwritten.
- **Device information:** "Connected via" links to the Companion device (`via_device_id`, clickable in HA). Manufacturer and model come from the Companion device, software version is the app version, hardware version the Android version, serial number the installation ID (also shown in the app's debug mode). App and Android version are updated by the self-test report (phase 5); until then they show the values from registration.
- **Pairing:** every Companion device of the user gets its own code, so the confirmed code tells which device the app runs on.
- **Until recipients exist (phase 4):** `avertly.trigger` and `avertly.end` reach every paired installation.

## Prototype

Replaced by registration and pairing in phase 3 and by subentries in phase 4.

- **Manual installation (bridge in phase 3):** the options pick a Companion device and show a new key as `avk1.<kid>.<key>`; after confirming it was copied, a normal installation device is created and linked right away. For a device with a manual installation the same key is shown again. Removed once login works.
- **Prototype entries** (version 1, one per phone) are not migrated: they fail to load with an error asking to remove them and set Avertly up again.
- **Levels:** `emergency` and `info`; `alert` comes with phase 4.
- **Active alarms** are kept in memory only.
