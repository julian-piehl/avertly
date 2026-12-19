<p align="center"><img src="docs/logo/logo.svg" width="120" alt="Avertly logo"></p>

<h1 align="center">Avertly</h1>

<p align="center"><strong>Real full-screen alarms for Home Assistant on Android</strong></p>

<p align="center">
  <a href="#installation"><img src="https://img.shields.io/badge/Home%20Assistant-2026.11%2B-18BCF2" alt="Home Assistant 2026.11 or later"></a>
  <a href="#installation"><img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84" alt="Android 8.0 or later"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-blue" alt="License: GPL-3.0"></a>
</p>

Shown above the lock screen like an incoming call, with actions, and ringing through silent mode when it matters.

> **Status:** in development, not ready for daily use yet.

Avertly consists of a Home Assistant integration and an Android app. Alarms travel through the official Home Assistant Companion app, end-to-end encrypted. No third-party server is required.

## Installation

You need Home Assistant 2026.11 or later with the Companion app on your Android device, and an administrator account in Home Assistant.

1. **Integration:** open this repository in the Marketplace:

   [![Open in the Marketplace](https://my.home-assistant.io/badges/marketplace_repository.svg)](https://my.home-assistant.io/redirect/marketplace_repository/?owner=julian-piehl&repository=avertly&category=integration)

   Or go to **Settings › Marketplace**, select **Add from link** and enter `https://github.com/julian-piehl/avertly`. The Marketplace asks for a GitHub connection for repositories outside its catalog. Select **Install**: the setup of the integration opens right away. If it does not, add **Avertly** under **Settings › Devices & services › Add integration**.

2. **App:** install the APK of the [latest release](https://github.com/julian-piehl/avertly/releases/latest) on your device and follow the app's setup. It checks that the integration is there, signs in to Home Assistant and links with the Companion app. If the integration is missing, the app shows the same steps with buttons that open your Home Assistant.

   The APK is signed with a certificate whose SHA-256 fingerprint is `D4:31:CC:70:EE:25:28:77:79:DF:39:90:3F:B3:9F:00:45:DB:A5:C1:BA:B5:C0:3E:A1:42:4A:20:75:B0:9C:24`; apps like AppVerifier compare it before you install.

## Development

Setup and commands: [CONTRIBUTING.md](CONTRIBUTING.md). Technical documentation: [docs/technical/](docs/technical/README.md).

## License

© 2026 Julian Piehl (Peace). [GPL-3.0](LICENSE). The app bundles libraries under Apache 2.0 and BSD-3-Clause; it lists them with their license texts under About › Open-source licenses.
