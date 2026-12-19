# People and devices

Avertly sends alarms to devices, but you usually choose people: "Alex and Sam" stays right when Alex gets a new device.

## How a device belongs to a person

A device belongs to the Home Assistant user it is signed in with, in the Companion app and in Avertly alike. That user belongs to a person in Home Assistant (**Settings › People**), and alarms for that person go to all of the user's devices.

On each device's page in Home Assistant, **Person** shows whom the device belongs to.

## Choosing recipients

Alarm types and the action **Avertly: Trigger alarm** choose recipients the same way. Choose either:

- **All devices:** every device with Avertly, also those added later and those of users without a person. This is the default.
- **People, devices or both:**
  - **People:** all devices of these people, also those they add later.
  - **Devices:** these devices. On their own, only they get the alarm; together with people, they get it in addition to the people's devices.

All devices can't be combined with people or devices. A device that is chosen by itself and also belongs to a chosen person gets the alarm once.

<details>
<summary>In YAML</summary>

The action takes the same choice as `all_devices`, `people` and `devices`. People are person entities, devices are device IDs: pick the device in the action's UI mode, then switch to YAML to see its ID.

```yaml
action: avertly.trigger
data:
  alarm_type: siren.doorbell
  people:
    - person.alex
  devices:
    - 0123456789abcdef0123456789abcdef
```

Without `all_devices`, `people` and `devices`, the alarm goes to the alarm type's recipients, and without alarm type to all devices.

</details>

## A family

Give everyone their own Home Assistant user, linked to their person, and set up the Companion app and Avertly on their device with it. Then choose:

- **All devices** for what concerns everyone: smoke, water, a burglary.
- **People** for what concerns some: the freezer for those who do the shopping, the doorbell only for the adults.

A child's device works the same way. If a child shouldn't end alarms for everyone, turn off **Anyone may end it for everyone** in the alarm types that matter.

## A shared device

A wall tablet or a device in the hallway belongs to nobody in particular:

1. Create a Home Assistant user for it, e.g. `Kitchen tablet`, without a person.
2. Set up the Companion app and Avertly on it with that user.
3. Choose it under **Devices** wherever it should ring. **All devices** includes it too.

If the tablet uses someone's own user instead, turn off **Sync acknowledgements** on its page in Home Assistant, so it keeps ringing when that person acknowledges on their own device.

## Names

A device is named like its Companion app device, and follows when that is renamed. If you rename it in Home Assistant, your name stays.

## Removing a device

- **In the app:** **Settings › Account › Sign out and reset** removes the device from Home Assistant and deletes everything Avertly keeps on it.
- **In Home Assistant:** on the [Avertly page](https://my.home-assistant.io/redirect/integration/?domain=avertly), open the three-dot menu in the device's row and select **Delete**, e.g. for a lost device, see [Privacy and security](../how-it-works/privacy.md#a-lost-or-stolen-device).

Deactivating a Home Assistant user stops alarms to their devices; deleting the user removes their devices as well.
