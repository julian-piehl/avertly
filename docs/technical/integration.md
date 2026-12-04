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
