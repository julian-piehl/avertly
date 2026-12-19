# Installation

Avertly has two parts: an integration in Home Assistant, which knows your alarm types and sends alarms, and an app on each Android device, which shows them. This page installs the integration; the app comes next.

## What you need

- Home Assistant 2026.11 or later
- An administrator account in Home Assistant, to install and set up the integration
- On every device that should get alarms:
  - Android 8.0 or later
  - The Home Assistant Companion app, signed in to your Home Assistant. Alarms travel through it to Avertly, so Avertly needs no server or account of its own.

## Install the integration

Open the repository in the Marketplace:

[![Open in the Marketplace](https://my.home-assistant.io/badges/marketplace_repository.svg)](https://my.home-assistant.io/redirect/marketplace_repository/?owner=julian-piehl&repository=avertly&category=integration)

Or go to **Settings › Marketplace**, select **Add from link** and enter `https://github.com/julian-piehl/avertly`. Select **Install**: the setup of the integration opens right away. It has nothing to fill in; select **Submit**.

> [!NOTE]
> The Marketplace asks for a GitHub connection for repositories outside its catalog.

Avertly now shows up under **Settings › Devices & services** ([open it](https://my.home-assistant.io/redirect/integration/?domain=avertly)). It has no devices yet: each device adds itself when you set up the app on it.

## Next

[Set up the app](app.md) on your device.
