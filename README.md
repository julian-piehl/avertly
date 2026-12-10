# Avertly

Real full-screen alarms for Home Assistant on Android: shown above the lock screen like an incoming call, with actions, and ringing through silent mode when it matters.

> **Status:** in development, not ready for daily use yet.

Avertly consists of a Home Assistant integration and an Android app. Alarms travel through the official Home Assistant Companion app, end-to-end encrypted. No third-party server is required.

## Installation

You need Home Assistant with the Companion app on your Android phone, and an administrator account in Home Assistant.

1. **Integration:** in Home Assistant 2026.11 or later, open this repository in the Marketplace:

   [![Open in the Marketplace](https://my.home-assistant.io/badges/marketplace_repository.svg)](https://my.home-assistant.io/redirect/marketplace_repository/?owner=julian-piehl&repository=avertly&category=integration)

   Or go to **Settings › Marketplace**, select **Add from link** and enter `https://github.com/julian-piehl/avertly`. The Marketplace asks for a GitHub connection for repositories outside its catalog. Select **Install**: the setup of the integration opens right away. If it does not, add **Avertly** under **Settings › Devices & services › Add integration**.

   Before 2026.11 the Marketplace was HACS: add this repository there as a custom repository of the type Integration, download it, restart Home Assistant and add the integration.

2. **App:** install the Avertly app on your phone and follow its setup. It checks that the integration is there, signs in to Home Assistant and links with the Companion app. If the integration is missing, the app shows the same steps with buttons that open your Home Assistant.

## Development

Setup and commands: [CONTRIBUTING.md](CONTRIBUTING.md). Technical documentation: [docs/technical/](docs/technical/README.md).

## License

© 2026 Julian Piehl (Peace). [GPL-3.0](LICENSE). The app bundles libraries under Apache 2.0 and BSD-3-Clause; it lists them with their license texts under About → Open-source licenses.
