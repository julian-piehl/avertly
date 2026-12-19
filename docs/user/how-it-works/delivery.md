# How an alarm reaches the device

Avertly has no server of its own. Alarms take the way your Home Assistant notifications already take: from Home Assistant through the Companion app to the device.

```mermaid
sequenceDiagram
    participant HA as Home Assistant
    participant C as Companion app
    participant A as Avertly
    HA->>C: Sealed alarm
    C->>A: Hands it on
    A->>A: Rings, full screen
    A-->>HA: Delivered, displayed
    Note over HA,A: Someone acknowledges
    A-->>HA: Acknowledged by Alex
```

1. **Home Assistant seals the alarm** for each device with a key that only your Home Assistant and Avertly on that device hold. Google's push service and the Companion app carry it like any notification, but see only random-looking data.
2. **The Companion app hands it to Avertly,** which rings at once. The alarm itself carries everything needed to ring; the details, such as who else acknowledged, follow from Home Assistant.
3. **The device reports back** when the alarm arrived, when it was shown and who acknowledged it. Home Assistant always knows where an alarm is.

That is why every device needs the Companion app, signed in to your Home Assistant, and why the alarm still arrives when the device can't reach your Home Assistant directly. Reports that can't be sent wait on the device and go out once the connection is back.

## When the device was offline

Google keeps an alarm for a device that is offline and delivers it as soon as the device is back. An alarm that is less than an hour old then rings as usual. An older one shows only as a normal notification: an alarm from yesterday shouldn't wake anyone.

Each time Avertly opens, it also asks Home Assistant for the active alarms, so a missed alarm rings and one that ended meanwhile stops.

## When the alarm doesn't arrive

If an emergency or alert hasn't arrived on a device after a minute, Home Assistant sends a plain notification through the Companion app and lets automations know. See [What makes alarms reliable](reliability.md).
