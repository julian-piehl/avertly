---
title: What makes alarms reliable
description: The layers that make sure an alarm rings, and tell you when it would not.
---

A smoke alarm that stays silent is worse than none. Avertly therefore does not trust a single path: several layers check each other, and each one tells you in Home Assistant when something is wrong, long before an alarm depends on it.

## How an alarm travels

```mermaid
sequenceDiagram
    participant HA as Home Assistant
    participant C as Companion app
    participant A as Avertly
    HA->>C: Encrypted alarm
    C->>A: Hands it on
    A->>A: Rings, full screen
    A-->>HA: Delivered, displayed
    Note over HA,A: Someone taps Acknowledge
    A-->>HA: Acknowledged by Alex
```

Only Avertly on the phone can read the alarm. The Companion app and Google's push service carry it, but see nothing but a random-looking message.

## The layers

```mermaid
flowchart TD
    A[Alarm sent] --> B{Delivered within a minute?}
    B -- yes --> C[Rings on the phone]
    B -- no --> D[Fallback notification through the Companion app]
    D --> E[Your automation passes it on]
    W[Weekly silent test] -. finds broken paths .-> R[Repair issue in Home Assistant]
    S[Daily self-test on the phone] -. finds missing permissions .-> R
```

**Delivery confirmation.** Every phone reports back when an alarm arrived, when it was shown, and who acknowledged it. Home Assistant always knows where an alarm is.

**Fallback notification.** If an emergency or alert has not arrived on a phone after a minute, the phone gets a plain notification through the Companion app: "Avertly: possibly an alarm". Tapping it opens Avertly, which fetches the alarm. At the same moment Home Assistant fires the trigger _Alarm not delivered_, so an automation can call someone else.

**Weekly silent test.** Once a week, at a random time, Home Assistant sends each phone a test through the real path. The phone shows nothing and answers. If the answer does not come, or comes slowly, Home Assistant shows a repair issue and tests daily until it works again.

**Daily self-test.** The app checks every day what an alarm needs: notification and full-screen permissions, the battery exemption, Do Not Disturb, the Companion app. What is missing appears in the app with a button to fix it, and in Home Assistant as a repair issue.

**Inside the app.** If the alarm sound fails, a looping notification takes over.

## Test it yourself

Every phone has a **Send test alarm** button in Home Assistant and in the app. It uses the normal path, sound and screen included.
