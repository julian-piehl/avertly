# Set up the app

Install the app on each Android device and sign it in to your Home Assistant: the app guides you step by step, and this page shows what each step does.

## Install the app

Download the APK of the [latest release](https://github.com/julian-piehl/avertly/releases/latest) on your device and open it. Android asks whether the browser or file manager may install apps; allow it for this once.

## The steps

1. **Welcome to Avertly.** If the Companion app is missing, the app sends you to the Play Store first. Install it, sign in there to your Home Assistant, then come back.
2. **Connect to Home Assistant.** Enter the address you open Home Assistant with, e.g. `http://192.168.1.2:8123` or `https://ha.example.com`. The app checks that Home Assistant answers and that the integration is set up. For a local address, Android 17 and later first ask whether Avertly may access your local network: allow it, or Avertly can't reach Home Assistant there. If it isn't, the app shows buttons that open the [installation](installation.md) in your Home Assistant, and **Check again** once you're done.
3. **Home network.** Tell the app which Wi-Fi networks are your home, so it can use a local address of Home Assistant there. Android reveals the Wi-Fi name only with location access, and in the background only with **Allow all the time**. The setup works without one: select **Later**. For an internet address starting with `http://`, the button is **Without home network** and allows the address everywhere after a warning, since Avertly otherwise only sends your login unencrypted on your home network.
4. **Sign in.** You sign in with your Home Assistant user in the browser. Avertly never sees your password.
5. **Addresses.** Avertly takes the addresses from your Home Assistant settings (**Settings › System › Network**) and follows them when they change. You can change them later in the app's settings.
6. **Link with the Companion app.** Home Assistant sends a code to the Companion app on this device, and Avertly picks it up by itself. There is nothing to type. If it takes long, select **Send again**.

   If Home Assistant has no internet address, the app says so next, under **Reaching Home Assistant on the go**: away from home, acknowledgements then reach Home Assistant only once you're back. Enter an internet address there with the pencil, or select **Set it in Home Assistant** to set it in Home Assistant's network settings; **Continue without** goes on.

7. **Permissions.** Alarms need a few permissions to wake you reliably. The app explains each one and opens the right setting; fix every item marked red:
   - **Notifications:** shows the alarm and lets you end it.
   - **Alarm categories:** on and not turned down, so alarms ring and show.
   - **Do Not Disturb:** lets alarms through, so emergencies ring.
   - **Full-screen alarms:** shows the alarm over the lock screen.
   - **No battery optimization:** lets alarms wake the app at any time.
   - **Local network:** reaches Home Assistant at its local address. Shown only on Android 17 and later, and only while Avertly uses a local address.
8. **You're all set.** Send yourself a test alarm. It goes through Home Assistant like a real alarm, so the whole way is tested. The arrow next to the button offers **Test with locked device**: lock your device during the countdown, to see the alarm over the lock screen.

If the test alarm doesn't arrive within 30 seconds, check that the Companion app is signed in on this device and may show notifications. The app then also offers **Test alarm on this device**: it rings without Home Assistant, to check sound and screen on their own.

## In Home Assistant

The device now shows up in [Avertly in your Home Assistant](https://my.home-assistant.io/redirect/integration/?domain=avertly), named like the device. Its device has, among others:

- **Alarm readiness:** reports a problem when the device couldn't wake you right now, e.g. a permission was taken away.
- **Test alarm:** sends a test alarm to this device.

Set up the app on every device that should get alarms, the same way.

## Next

Create [your first alarm](first-alarm.md).
