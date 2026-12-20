# Home Assistant integration

Domain: `avertly`. Everything should feel native in HA.

The minimum Home Assistant version is 2026.11 (`hacs.json`): the Marketplace is built in from then on, so installing has one way, and the device rule below needs 2026.8. Since HA 2026.8 a device belongs to exactly one config entry and at most one subentry. The layout below follows from that rule; attaching entities to the Companion app's device is no longer allowed.

| Building block                          | In HA                                                                                                                                |
| --------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------ |
| Avertly                                 | A single config entry (`single_config_entry`)                                                                                        |
| Alarm type (fire, burglary, doorbell …) | Config subentry "Alarm type" with its own service device and a siren entity: turning on triggers, turning off ends for everyone      |
| App installation                        | Config subentry "Device", created by the integration once paired, with its own device: test button, settings and status              |
| Trigger with extras or without a type   | Action `avertly.trigger`: an alarm type with overrides, or an alarm without type                                                     |
| Alarm progress                          | Avertly triggers in the automation editor, built on events on the HA bus                                                             |
| State and statistics                    | Sensors, counters and event entities (see [Devices and entities](entities.md)), logbook entries (see [Logbook](entities.md#logbook)) |
| Problems                                | Repair issues                                                                                                                        |
| Support                                 | Diagnostics, safe to share (see [Diagnostics](data.md#diagnostics))                                                                  |

- **Recipients:** either "all devices", or people (person → HA user → their paired installations) and individual installations, combined and without duplicates; HA labels later. "All devices" together with people or devices is refused in the form and the action, since it is unclear whether the choice should narrow it. An alarm that reaches nobody fails with a clear error.
- **Installations** are created by the app through registration, not by a flow. Once paired, the integration adds a subentry "Device" for it (`async_add_subentry`), named like its Companion app device, so each device is its own section of the integration page, apart from the Avertly device. "Add device" only explains that devices are added in the app, until adding by code exists. Deleting the subentry removes the device, the installation and its key; the device cannot be deleted on its own. Signing out in the app does the same through the API (`DELETE /installations/{id}`, only for the user's own device), so HA stops sending alarms to a device that can no longer show them. Unpaired installations have no subentry and no device. Device subentries change without reloading the entry; only alarm type changes reload it.
- **Siren:** `turn_on` triggers the alarm type exactly as configured (texts, level, recipients); `duration` becomes `auto_end_after`; it shows the alarm type's icon, or its own without one; `tone` picks the sound for this alarm, among the built-in sounds (by key or English name, since HA cannot translate tones) and the own sounds (by name or `own:<id>`), only for `emergency` and `alert` types. `turn_off` ends all active alarms of the type for everyone. The siren is on while an alarm of its type is active, also one triggered through `avertly.trigger`; its attributes show the newest active alarm (ID, title, text, level, start, who acknowledged) and how many of its alarms are active, for dashboards.
- **Permissions:** every HA user may register their own installations, report status for alarms addressed to them and end alarms unless the alarm type forbids it. Admin rules may follow later.
- **Configuration per alarm type:** level, texts, actions and behavior are set when creating the alarm type. Some of it can be overridden when triggering, but not everything. The configuration decides which actions the alarm screen may trigger.
- **Alarm screen in the long run:** details such as the triggering sensor, quick actions, a link to a detail page or dashboard, later a camera image.
- **Translations:** English, German and Polish. HA reads `translations/<language>.json` as they are: custom integrations get no `strings.json` and no `[%key:…%]` references, so a text used in several places is written out in each (HA's own advice). A test checks every language against English, and that the alarm type's add and change forms stay the same.
- **Field texts** follow [../development/conventions.md](../development/conventions.md#ui-texts).
- **HTTP API:** served by the integration, authenticated with HA tokens (see [../system/protocol.md](../system/protocol.md)).

## Sending

- The target is stored as the Companion **device**, not as a notify action. When sending, the action is derived from the device's `mobile_app` config entry as `notify.mobile_app_<slug of the device name>`, the naming the Companion docs describe, and checked to exist. Renaming the device therefore breaks nothing, and `mobile_app` internals are not imported.
- Push payloads are built from dataclasses, checked against `spec/fixtures/examples.json`. Too long a `text` is shortened to fit the size limit; an alarm whose title alone does not fit is refused before anything is sent or stored.

## Brand

`brand/icon.png` (256×256) and `icon@2x.png` (512×512), which HA serves for custom integrations from their own folder (checked by hassfest's `brand_images`): the [logo](../development/conventions.md#logo), a red house (`#C62828`) with a white siren, the same on HA's light and dark theme, transparent and trimmed, generated by `dev/logo.py`. Logo and dark variants fall back to the icon.
