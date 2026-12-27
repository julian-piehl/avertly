# Home Assistant integration

How the integration (domain `avertly`) maps Avertly onto Home Assistant's building blocks, and the rules it follows to feel native there. What each action, trigger, entity and repair issue does is listed in the user [Reference](../../user/reference/actions.md); these pages say how and why.

## Building blocks

| Avertly                  | In Home Assistant                                                                                                     |
| ------------------------ | --------------------------------------------------------------------------------------------------------------------- |
| Avertly itself           | One config entry (`single_config_entry`) with a service device "Avertly"                                              |
| Alarm type               | Config subentry "Alarm type" with its own service device and a siren ([Alarm types](alarm-types.md))                  |
| Device with the app      | Config subentry "Device", added by the integration once paired, with its own device ([Entities](entities.md#devices)) |
| Alarm with extras        | Action `avertly.trigger`, ended with `avertly.end` ([Automations](automations.md#actions))                            |
| What happens to an alarm | Triggers, conditions and events ([Automations](automations.md#triggers-and-conditions)), logbook entries              |
| State and statistics     | Sensors, counters and event entities ([Entities](entities.md))                                                        |
| Problems                 | Repair issues ([reliability](../system/reliability.md#health-in-home-assistant))                                      |
| Support                  | Diagnostics, safe to share ([Data](data.md#diagnostics))                                                              |
| The app's API            | HTTP views under `/api/avertly`, authenticated with HA tokens ([protocol](../system/protocol.md))                     |

## Home Assistant version

- **Minimum 2026.11** (`hacs.json`): the Marketplace is built in from then on, so installing has a single way.
- **One device, one subentry:** since HA 2026.8 a device belongs to exactly one config entry and at most one subentry. That is why every alarm type and every device has its own device, and why nothing is attached to the Companion app's device.

## Recipients

- **Who:** either "all devices", or people (person → HA user → their paired devices) and single devices, combined and without duplicates.
- **"All devices" with people or devices is refused**, in the form and in the action: it would be unclear whether the choice should narrow it.
- **An alarm that reaches nobody fails** with a clear error instead of being sent to no one.

## Devices with the app

- **Added by pairing, not by a flow:** the app registers itself; once paired, the integration adds a "Device" subentry (`async_add_subentry`) named like its Companion device. Each device is then its own section on the integration page. "Add device" only explains that devices are added in the app (`add_in_app`).
- **Deleting** the subentry removes the device, the installation and its key; the device can't be deleted on its own. Signing out in the app does the same through `DELETE /installations/{id}`, so HA stops sending alarms to a device that can no longer show them.
- **Unpaired installations** have no subentry and no device.
- **No reload:** device subentries change without reloading the entry; only changes to alarm types or own sounds reload it.

## Sending

- **Through the Companion app:** the target is stored as the Companion **device**, not as a notify action. When sending, the action is derived from the device's `mobile_app` config entry as `notify.mobile_app_<slug of the device name>`, the naming the Companion docs describe, and checked to exist. **Why:** renaming the device breaks nothing, and no `mobile_app` internals are imported.
- **Payloads** are built from dataclasses and checked against `spec/fixtures/examples.json`. Too long a `text` is shortened to fit the push size limit; an alarm whose title alone doesn't fit is refused before anything is sent or stored.
- **All devices at once:** what happens after sending is in [Data](data.md#alarms).

## Permissions

Every HA user may register their own devices, report status for alarms addressed to them and end alarms unless the alarm type forbids it. Who may call the actions and end which alarms: [security](../security.md#actions-and-entities-integration).

## Texts

- **Translations:** English, German and Polish. HA reads `translations/<language>.json` as they are: custom integrations get no `strings.json` and no `[%key:…%]` references, so a text used in several places is written out in each, as HA advises.
- **Checked by a test:** every language has the keys English has, and the alarm type's add and change forms stay the same.
- **Field texts** follow the [conventions](../development/conventions.md#ui-texts).

## Brand

`brand/icon.png` (256×256) and `icon@2x.png` (512×512), which HA serves for custom integrations from their own folder (checked by hassfest's `brand_images`). They show the [logo](../development/conventions.md#logo), generated by `dev/logo.py`, the same on HA's light and dark theme; logo and dark variants fall back to the icon.
