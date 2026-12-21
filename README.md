<p align="center"><img src="docs/logo/logo.svg" width="120" alt="Avertly logo"></p>

<h1 align="center">Avertly</h1>

<p align="center">
  <strong>Real alarms for Home Assistant on Android.</strong><br>
  Full screen above the lock screen, loud through silent mode, until someone answers.
</p>

<p align="center">
  <a href="https://my.home-assistant.io/redirect/marketplace_repository/?owner=julian-piehl&repository=avertly&category=integration"><img src="https://my.home-assistant.io/badges/marketplace_repository.svg" alt="Open Avertly in the Home Assistant Marketplace"></a>
  &nbsp;
  <a href="https://github.com/julian-piehl/avertly/releases/latest"><img src="https://img.shields.io/badge/Download-Android%20app-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Download the Android app"></a>
</p>

<p align="center">
  <a href="https://avertly.rimuru.de/docs/"><img src="https://img.shields.io/badge/Docs-avertly.rimuru.de-C62828" alt="Documentation"></a>
  <img src="https://img.shields.io/badge/Home%20Assistant-2026.11%2B-18BCF2" alt="Home Assistant 2026.11 or later">
  <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84" alt="Android 8.0 or later">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-blue" alt="License: GPL-3.0"></a>
</p>

<p align="center">
  <img src="docs/user/screenshots/app/alarm.webp" width="230" alt="Screenshot of an emergency in red: Smoke in the kitchen, with the slider to acknowledge">
  <img src="docs/user/screenshots/app/alarm-water.webp" width="230" alt="Screenshot of an emergency in blue: Water in the basement">
  <img src="docs/user/screenshots/app/alarm-cat.webp" width="230" alt="Screenshot of an emergency in purple, by the cat's standards: Cat needs attention, food bowl only half full">
</p>

> **Status:** in development, not ready for daily use yet.

## Why Avertly

A notification is easy to miss: Do Not Disturb holds it back, silent mode mutes it, and nobody knows whether you saw it. When the smoke detector goes off at 3 a.m., that isn't good enough.

Avertly turns the alarms of your Home Assistant into real alarms on every Android device you choose: on the screen like an incoming call, ringing until someone slides to acknowledge. And Home Assistant knows who did.

## Features

- **Loud when it matters.** An emergency rings at full volume through silent mode and Do Not Disturb. An alert is full screen too, but follows the device's sound mode. Info is a plain notification for what can wait.
- **A leak shouldn't sound like a fire.** Each alarm type has its own icon, color, sound and texts, so you know what's wrong before you're awake.
- **Every device, at home or away.** Home Assistant sees which device got the alarm and who acknowledged it. If a device doesn't get it within a minute, an automation can pass it on, e.g. to a neighbor.
- **Made for automations.** Trigger and end alarms with actions, change any of their texts per alarm with templates, and react when someone acknowledges.
- **Checks itself.** A daily self-test on every device and a weekly silent test through the real path find problems before an alarm does, as repair issues in Home Assistant with a fix in the app.
- **No cloud of ours, no account.** Alarms are encrypted for each device and carried by the Home Assistant Companion app you already have. Integration and app are open source.

## Installation

You need Home Assistant 2026.11 or later with the Companion app on your Android device, and an administrator account in Home Assistant.

1. **Integration:** open this repository in the Marketplace:

   [![Open Avertly in the Home Assistant Marketplace](https://my.home-assistant.io/badges/marketplace_repository.svg)](https://my.home-assistant.io/redirect/marketplace_repository/?owner=julian-piehl&repository=avertly&category=integration)

   Or go to **Settings › Marketplace**, select **Add from link** and enter `https://github.com/julian-piehl/avertly`; the Marketplace asks for a GitHub connection for repositories outside its catalog. Select **Install**: the setup of the integration opens right away. If it does not, add **Avertly** under **Settings › Devices & services › Add integration**.

2. **App:** install the APK of the [latest release](https://github.com/julian-piehl/avertly/releases/latest) and follow the app's setup. It checks that the integration is there, signs in to Home Assistant and links with the Companion app.

   The APK is signed with a certificate whose SHA-256 fingerprint is `D4:31:CC:70:EE:25:28:77:79:DF:39:90:3F:B3:9F:00:45:DB:A5:C1:BA:B5:C0:3E:A1:42:4A:20:75:B0:9C:24`; apps like AppVerifier compare it before you install.

3. **First alarm:** create an alarm type and let a sensor trigger it, step by step in [Your first alarm](https://avertly.rimuru.de/docs/start/first-alarm/).

## Documentation

Everything else, from alarm levels to automations, blueprints and troubleshooting: **[avertly.rimuru.de/docs](https://avertly.rimuru.de/docs/)**.

## Development

Setup and commands: [CONTRIBUTING.md](CONTRIBUTING.md). Technical documentation: [docs/technical/](docs/technical/README.md).

## License

© 2026 Julian Piehl (Peace). [GPL-3.0](LICENSE). The app bundles libraries under Apache 2.0 and BSD-3-Clause; it lists them with their license texts under About › Open-source licenses.
