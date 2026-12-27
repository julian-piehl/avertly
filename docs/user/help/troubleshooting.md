# Troubleshooting

Most problems already show with their fix: on the app's home screen, in the device's **Alarm readiness** and in its [repair issues](../reference/repairs.md) under **Settings › System › Repairs**. Look there first, then find the symptom below.

## The alarm doesn't arrive

1. **Did Home Assistant send it?** The logbook of the alarm type's siren shows every alarm sent. If it isn't there, the automation didn't run: its **Traces** show why. An action that failed shows its error ([Error messages](../reference/actions.md#error-messages)).
2. **Was the device a recipient?** The alarm type's recipients, or those of the action, decide. A person's devices count only if Avertly on them is signed in with that person's user ([People and devices](../setup/people-and-devices.md)).
3. **Does the device receive anything?** Send a **Test alarm** from the device's page in Home Assistant. If that doesn't arrive either:
   - The Companion app has to be installed, signed in and running: open it once. A force-stopped Companion app loses alarms until it is opened again.
   - Battery usage of both apps on **Unrestricted**, and your manufacturer's settings: [Device manufacturers](manufacturers.md).
   - The device needs an internet connection; alarms sent while it was offline arrive once it's back ([When the device was offline](../how-it-works/delivery.md#when-the-device-was-offline)).
4. **Still nothing?** [Report a problem](report.md).

If an emergency or alert doesn't arrive within a minute, Home Assistant sends a plain notification through the Companion app instead, "Avertly: possibly an alarm". If you get that one, the Companion app works, and the problem is between it and Avertly: open Avertly, its home screen shows what's wrong.

## It arrives late

Usually battery saving held the message back. Set both apps to **Unrestricted** and check your [manufacturer's settings](manufacturers.md). The device's **Silent test delivery time** in Home Assistant shows how long the weekly test took; more than a minute twice in a row raises a repair issue.

## It arrives, but doesn't ring

- **Check the level:** only emergencies ring on silent and in Do Not Disturb; alerts follow the device's sound profile, info alarms are normal notifications ([Alarm levels](../how-it-works/levels.md)).
- **Do Not Disturb set to block alarms**, or Total silence, mutes even emergencies. Avertly warns while one is on.
- **Test the device on its own:** **Test alarm on this device** under **Settings › Alarm reliability** in Avertly rings without Home Assistant, to check sound and screen. **Settings › Sounds** plays every sound an alarm can use.
- **An own sound** that the device couldn't load yet plays the level's sound instead.

## It shows only a notification, not full screen

- Avertly needs the permission for **full-screen alarms**; its settings show a problem while it's missing, with a button to fix it.
- **Info** alarms are always notifications.
- An alarm that arrives more than an hour late shows only as a notification: an alarm from yesterday shouldn't wake anyone.

## It keeps ringing on my other device

Acknowledging stops the alarm on your own devices only if they are signed in with the same user and **Sync acknowledgements** is on for them ([Several devices of one person](../how-it-works/acknowledge-and-end.md#several-devices-of-one-person)). Other people's devices keep ringing by design: acknowledge means "I've got it", **End for everyone** ends it.

## I can't end the alarm for everyone

The alarm type doesn't allow it: with **Anyone may end it for everyone** off, only administrators and automations can end it ([End for everyone](../how-it-works/acknowledge-and-end.md#end-for-everyone)).

## Home Assistant doesn't show who acknowledged

The device reports when it can reach Home Assistant. While it can't, the reports wait on the device and go out as soon as it can, e.g. when it's back on the home network. The alarm itself still arrives meanwhile. If the app says **Home Assistant not reachable** for long, check its addresses ([Home network and addresses](../setup/addresses.md)). If it says **Local network blocked**, Android 17 keeps Avertly from Home Assistant's local address: select **Fix** and allow it. **Only reachable at home** means no internet address is set, so the reports wait until you're home again; **Add Internet address** opens the place to enter one.

## The app says app or integration is too old

App and integration have to be close enough in version. Update the one the app names: the integration in Home Assistant's Marketplace, or the app from its release page.
