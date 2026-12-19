# Device manufacturers

Android lets apps that need it run in the background, and Avertly checks every setting Android knows about ([What makes alarms reliable](../how-it-works/reliability.md)). Some manufacturers add battery management of their own on top, which can stop Avertly or the Companion app although Android says all is well. No app can detect that, so check these settings once on every device.

Avertly shows the hint for your device under **Settings › Alarm reliability**, with buttons to the settings of both apps.

## For every device

Set the battery usage of **both** Avertly and the Home Assistant Companion app to **Unrestricted**: alarms come through the Companion app, so Avertly alone isn't enough. Avertly's settings show a problem while either one is restricted, with a button to fix it.

## By manufacturer

The names of the settings change between versions of the manufacturers' systems; look for the closest match. [Don't kill my app!](https://dontkillmyapp.com/) collects more about each manufacturer.

| Manufacturer               | What to set, for Avertly and the Companion app                                                                                                                                                           | More                                                                                                                             |
| -------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------- |
| **Samsung**                | Under **Settings › Battery › Background usage limits**, add both to **Never sleeping apps**. Samsung puts apps it considers unused to sleep by itself after a few days, and alarms then can't wake them. | [Samsung](https://dontkillmyapp.com/samsung)                                                                                     |
| **Xiaomi**, Redmi, Poco    | In each app's settings, turn on **Autostart** and set **Battery saver** to **No restrictions**.                                                                                                          | [Xiaomi](https://dontkillmyapp.com/xiaomi)                                                                                       |
| **OnePlus**, Oppo, Realme  | In each app's settings under battery usage, allow **auto-launch** and **background activity**. Where offered, also allow Avertly to **display pop-up windows while running in the background**.          | [OnePlus](https://dontkillmyapp.com/oneplus), [Oppo](https://dontkillmyapp.com/oppo), [Realme](https://dontkillmyapp.com/realme) |
| **Huawei**, Honor          | Under **Settings › Battery › App launch**, set both to **Manage manually**, with all switches on.                                                                                                        | [Huawei](https://dontkillmyapp.com/huawei)                                                                                       |
| **Vivo**, iQOO             | Allow **Autostart** and **High background power consumption**.                                                                                                                                           | [Vivo](https://dontkillmyapp.com/vivo)                                                                                           |
| **Motorola**               | Set the battery usage of both to **Unrestricted**.                                                                                                                                                       | [Motorola](https://dontkillmyapp.com/motorola)                                                                                   |
| Google Pixel, other makers | Nothing beyond **Unrestricted**.                                                                                                                                                                         |                                                                                                                                  |

Afterwards, send a **Test alarm** with the device locked: from the device's page in Home Assistant, or in Avertly with **Test alarm**, then **Test with locked device**. Repeat it after a few days, since some of these systems only restrict apps after a while.

## Without Google Play services

The Companion app receives alarms through Google Play services. On GrapheneOS, install Sandboxed Google Play in the profile with Avertly and set its battery usage to **Unrestricted**.

Or use the Companion app's minimal version, which needs no Google: it receives alarms over its own connection to Home Assistant. Keep that connection on: in the Companion app, **Settings › Companion App ›** your server **› Persistent Connection** set to **Always**. Alarms then only arrive while the device can reach Home Assistant.
