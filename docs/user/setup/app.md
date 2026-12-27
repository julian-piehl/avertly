# The app

Once set up, the app waits for alarms: its home screen shows whether it is ready, and the settings behind the gear icon are for setting up and fixing.

## Home screen

![Screenshot of the home screen: "Ready for alarms" with the address in use and the Test alarm button, below it Open Home Assistant and the three most recent alarms](../screenshots/app/home-light.webp#gh-light-mode-only)
![Screenshot of the home screen: "Ready for alarms" with the address in use and the Test alarm button, below it Open Home Assistant and the three most recent alarms](../screenshots/app/home-dark.webp#gh-dark-mode-only)

- **Status:** **Ready for alarms**, or what keeps the device from ringing, each problem with a button that fixes it. The button **Test alarm** sends a test through Home Assistant; the arrow next to it offers **Test with locked device**.
- **Active alarms:** while there are any, with how long they have been running. Tapping one opens its alarm screen, also for one you already acknowledged.
- **Recent alarms:** the last three, and **Show all** for the history of the last 7 days: when an alarm arrived, was shown and who acknowledged and ended it.
- **Open Home Assistant:** opens it in the Companion app.
- **Updates:** a card when Home Assistant runs a newer Avertly, with a link to the release page.

If Home Assistant can't be reached, the status says so, but stays **Ready for alarms**: alarms still arrive, unless Home Assistant itself is down. After 48 hours without an answer it counts as a problem.

## Settings

- **Connection:** your Home Assistant's addresses and your home network, see [Home network and addresses](addresses.md). Under **Advanced**, the server name in the Companion app, only needed if you use several servers there and renamed this one.
- **Alarm reliability:** every permission an alarm needs, with a fix for each, and hints for your device's manufacturer. **Test alarm on this device** rings without Home Assistant, to check sound and screen on their own.
- **Sounds:** listen to every sound an alarm can play, including your own sounds from Home Assistant.
- **Account:** the user you're signed in with, this device and its Companion app device in Home Assistant, and **Sign out and reset**, which removes the device from Home Assistant and deletes everything Avertly keeps on it.
- **About:** the version, **Report a problem**, the source code and licenses.
- **Language:** English, German or Polish, or like the device (Android 13 and later; before, the app follows the device).

Light or dark follows the device's setting.
