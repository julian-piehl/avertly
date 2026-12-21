<p align="center"><img src="docs/logo/logo.svg" width="120" alt="Avertly logo"></p>

<h1 align="center">Avertly</h1>

<p align="center"><strong>Real full-screen alarms for Home Assistant on Android</strong></p>

<p align="center">
  <a href="#installation"><img src="https://img.shields.io/badge/Home%20Assistant-2026.11%2B-18BCF2" alt="Home Assistant 2026.11 or later"></a>
  <a href="#installation"><img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84" alt="Android 8.0 or later"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-blue" alt="License: GPL-3.0"></a>
</p>

<p align="center"><a href="https://avertly.rimuru.de"><strong>Website and documentation</strong></a></p>

Avertly turns Home Assistant alarms into real alarms on Android: full screen above the lock screen like an incoming call, loud even on silent, until someone answers. And Home Assistant knows who did.

It is for homes where a smoke detector, a leak or a door opened at night has to wake someone, whether the device is on silent, in a pocket or away from home, and for automations that pass an alarm on when nobody answers.

> **Status:** in development, not ready for daily use yet.

<p align="center">
  <img src="docs/user/screenshots/app/alarm.webp" width="220" alt="Screenshot of an emergency in red: Smoke in the kitchen, with the slider to acknowledge">
  <img src="docs/user/screenshots/app/alarm-water.webp" width="220" alt="Screenshot of an emergency in blue: Water in the basement">
  <img src="docs/user/screenshots/app/alarm-door.webp" width="220" alt="Screenshot of an alert in deep orange: Back door opened">
</p>

## What it does

- **Levels:** an **emergency** rings at full volume through silent mode and Do Not Disturb; an **alert** is full screen too, following the device's sound mode; **info** is a plain notification for what can wait.
- **Alarm types** set up in Home Assistant, each with its own icon, color, sound and texts, so you know what's wrong before you're awake. Any automation can change them for one alarm, from templates.
- **Every device rings,** at home or away. Home Assistant sees where the alarm is on each device and who acknowledged it; if a device doesn't get it within a minute, a trigger lets an automation pass the alarm on, e.g. to a neighbor.
- **Checked while nothing happens:** a daily self-test on every device and a weekly silent test through the real path find problems before an alarm does. They show up as repair issues in Home Assistant, with a fix button in the app.
- **No cloud of ours, no account:** alarms are encrypted for each device and carried by the Home Assistant Companion app you already have. Integration and app are open source.

<p align="center">
  <img src="docs/user/screenshots/app/home-light.webp#gh-light-mode-only" width="220" alt="Screenshot of the app's home screen: Ready for alarms, Test alarm and the most recent alarms">
  <img src="docs/user/screenshots/app/home-dark.webp#gh-dark-mode-only" width="220" alt="Screenshot of the app's home screen: Ready for alarms, Test alarm and the most recent alarms">
  <img src="docs/user/screenshots/ha/trigger-alarm-type-chosen-light.png#gh-light-mode-only" width="420" alt="Screenshot of the Trigger alarm action in a Home Assistant automation, with the alarm type Smoke chosen">
  <img src="docs/user/screenshots/ha/trigger-alarm-type-chosen-dark.png#gh-dark-mode-only" width="420" alt="Screenshot of the Trigger alarm action in a Home Assistant automation, with the alarm type Smoke chosen">
</p>

How it all works: [the documentation](https://avertly.rimuru.de/docs/).

## Installation

You need Home Assistant 2026.11 or later with the Companion app on your Android device, and an administrator account in Home Assistant. The [getting started guide](https://avertly.rimuru.de/docs/start/installation/) walks through it, up to your first alarm.

1. **Integration:** open this repository in the Marketplace:

   [![Open in the Marketplace](https://my.home-assistant.io/badges/marketplace_repository.svg)](https://my.home-assistant.io/redirect/marketplace_repository/?owner=julian-piehl&repository=avertly&category=integration)

   Or go to **Settings › Marketplace**, select **Add from link** and enter `https://github.com/julian-piehl/avertly`. The Marketplace asks for a GitHub connection for repositories outside its catalog. Select **Install**: the setup of the integration opens right away. If it does not, add **Avertly** under **Settings › Devices & services › Add integration**.

2. **App:** install the APK of the [latest release](https://github.com/julian-piehl/avertly/releases/latest) on your device and follow the app's setup. It checks that the integration is there, signs in to Home Assistant and links with the Companion app. If the integration is missing, the app shows the same steps with buttons that open your Home Assistant.

   The APK is signed with a certificate whose SHA-256 fingerprint is `D4:31:CC:70:EE:25:28:77:79:DF:39:90:3F:B3:9F:00:45:DB:A5:C1:BA:B5:C0:3E:A1:42:4A:20:75:B0:9C:24`; apps like AppVerifier compare it before you install.

## Development

Setup and commands: [CONTRIBUTING.md](CONTRIBUTING.md). Technical documentation: [docs/technical/](docs/technical/README.md).

## License

© 2026 Julian Piehl (Peace). [GPL-3.0](LICENSE). The app bundles libraries under Apache 2.0 and BSD-3-Clause; it lists them with their license texts under About › Open-source licenses.
