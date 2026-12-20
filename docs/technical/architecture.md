# Architecture

Avertly has two parts, an integration in Home Assistant (HA) and an Android app, and no server of its own: alarms travel the way HA's notifications already do, through the official Companion app.

## The two parts

- **Integration** (`custom_components/avertly/`, domain `avertly`): holds the alarm types, recipients and paired devices, sends alarms and offers them to automations as actions, triggers and entities ([integration/](integration/README.md)).
- **Android app** (`android/`, package `de.rimuru.avertly`; the development build `de.rimuru.avertly.dev`, see [development build](development/dev-app.md)): receives alarms, rings and shows them full screen, and tells HA who acknowledged ([app/](app/README.md)).

Both are released together under one version and stay compatible in both directions ([releases](development/releases.md#compatible-in-both-directions)).

## An alarm's path

```mermaid
sequenceDiagram
    participant I as Integration
    participant C as Companion app
    participant A as Avertly app
    I->>C: Encrypted push
    C->>A: Broadcast to the app
    A->>A: Rings at once
    A->>I: Fetches the details
    A-->>I: Delivered, displayed
    A-->>I: Acknowledged
```

1. An automation calls `avertly.trigger`, or a dashboard turns on an alarm type's siren. The integration stores the alarm and sends a small encrypted push to each recipient's Companion app (`notify.mobile_app_*` with `command_broadcast_intent`, high priority), addressed to the package the app named when it registered.
2. The Companion app hands it to Avertly as an explicit broadcast. Avertly decrypts it and rings at once: ringing never waits for the network ([principles](principles.md#an-alarm-may-save-a-life)).
3. The app then fetches the details through the integration's HTTP API. If that fails, the alarm stays a plain alarm that can be acknowledged.
4. The app reports delivered, displayed and acknowledged; the integration turns them into events, triggers and logbook entries.
5. A device that has not reported delivered after a minute gets a fallback notification, and automations hear of it ([reliability](system/reliability.md#fallback-notification)).

## Two channels

- **Push**, from HA to the app, through Firebase and the Companion app: small and encrypted end to end, so neither sees what an alarm says ([protocol](system/protocol.md)).
- **HTTP API**, from the app to HA: details, status reports, keys, sounds and the app's self-test. The app signs in with HA's own OAuth and calls it through the local or the Internet address ([login](system/login.md)).

## Where to go next

The behavior both parts share is in `system/`: [alarms](system/alarms.md), [sounds](system/sounds.md), [reliability](system/reliability.md), [login and pairing](system/login.md), [protocol](system/protocol.md) and [bug reports](system/bug-reports.md). How each part does it is in [integration/](integration/README.md) and [app/](app/README.md).
