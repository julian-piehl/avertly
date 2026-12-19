---
title: Installation
description: Install the integration in Home Assistant and the app on your phone.
---

Avertly has two parts: an integration in Home Assistant, which knows your alarm types and sends alarms, and an app on each Android phone, which shows them.

## What you need

- Home Assistant 2026.11 or later
- An administrator account in Home Assistant
- The Home Assistant Companion app on every phone that should get alarms
- Android 8.0 or later

## 1. Install the integration

Open the repository in the Marketplace:

[![Open in the Marketplace](https://my.home-assistant.io/badges/marketplace_repository.svg)](https://my.home-assistant.io/redirect/marketplace_repository/?owner=julian-piehl&repository=avertly&category=integration)

Or go to **Settings › Marketplace**, select **Add from link** and enter `https://github.com/julian-piehl/avertly`. Select **Install**: the setup of the integration opens right away.

:::note
The Marketplace asks for a GitHub connection for repositories outside its catalog.
:::

## 2. Install the app

Install the APK of the [latest release](https://github.com/julian-piehl/avertly/releases/latest) on your phone and open it. The app walks you through the rest:

1. It checks that the integration is there; if not, it shows the steps above with buttons that open your Home Assistant.
2. You sign in to Home Assistant in the browser. Avertly never sees your password.
3. It links with the Companion app on the same phone, by itself.
4. It asks for the permissions an alarm needs, and explains each one.

## Next

Create your first [alarm type](/docs/customize/per-alarm/) and send a test alarm.
