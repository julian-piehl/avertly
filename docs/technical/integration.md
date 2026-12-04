# Home Assistant integration

Domain: `avertly`. Everything should feel native in HA.

Since HA 2026.8 a device belongs to exactly one config entry and at most one subentry. The layout below follows from that rule; attaching entities to the Companion app's device is no longer allowed.

| Building block                          | In HA                                                                                                      |
| --------------------------------------- | ---------------------------------------------------------------------------------------------------------- |
| Alarm type (fire, burglary, doorbell …) | Config subentry and its own device with a siren entity: turning on triggers, turning off ends for everyone |
| App installation                        | Its own device, with test button and status                                                                |
| Trigger with extras                     | Action `avertly.trigger`, can override title, text and recipients                                          |
| Acknowledgements                        | Event entities                                                                                             |
| State and statistics                    | Sensors, counters, logbook entries                                                                         |
| Problems                                | Repair issues                                                                                              |
| Support                                 | Diagnostics with redacted keys                                                                             |

- **Recipients:** people or individual devices; HA labels later.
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

## Prototype

Replaced in phase 3 by registration, pairing and subentries.

- **Config flow:** one entry per target phone. Step 1 picks the Companion device; step 2 shows the generated key as `avk1.<kid>.<key>` and creates the entry only after the user confirms they copied it. The options flow can show the key again.
- **Key** stored in the config entry; diagnostics redact it.
- **Levels:** `emergency` and `info`; `alert` comes with phase 4.
- **Active alarms** are kept in memory only.
