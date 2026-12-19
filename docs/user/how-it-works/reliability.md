# What makes alarms reliable

A smoke alarm that stays silent is worse than none. Avertly therefore doesn't trust a single path: several layers check each other, and each one tells you in Home Assistant when something is wrong, long before an alarm depends on it.

```mermaid
flowchart TD
    A[Alarm sent] --> B{Delivered within a minute?}
    B -- yes --> C[Rings on the device]
    B -- no --> D[Fallback notification through the Companion app]
    D --> E[Your automation passes it on]
    W[Weekly silent test] -. finds broken paths .-> R[Repair issue in Home Assistant]
    S[Daily self-test on the device] -. finds missing permissions .-> R
```

## When an alarm is sent

- **Delivery reports.** Every device reports when an alarm arrived, when it was shown and who acknowledged it, see [How an alarm reaches the device](delivery.md).
- **Fallback notification.** If an emergency or alert hasn't arrived on a device after a minute, that device gets a plain notification through the Companion app: "Avertly: possibly an alarm". Tapping it opens Avertly, which fetches the alarm. This helps when Avertly itself was held back on the device; a device that is off or offline gets neither.
- **Not delivered.** At the same moment Home Assistant writes it to the logbook and fires the automation trigger **Alarm not delivered**, so an automation can call someone else. Likewise **Alarm not acknowledged** fires when nobody acknowledged in time.
- **Backup inside the app.** If the alarm sound can't start, a notification with its own looping sound takes over.

## Before an alarm is needed

- **Daily self-test.** The app checks every day, and each time you open it, what an alarm needs: notifications and the alarm notification categories, full-screen alarms, no battery optimization, Do Not Disturb letting alarms through, your own sounds loaded. It also checks the Companion app, which every alarm passes through: installed, not force-stopped, not held back by battery optimization. A problem shows on the device as a notification that opens the app, where a button leads to the fix, and in Home Assistant.
- **Weekly silent test.** Once a week, at a random time, Home Assistant sends each device a test through the real path. The device shows nothing and answers. If the answer doesn't come, or takes more than a minute twice in a row, Home Assistant reports it and tests daily until it works again.
- **Sign of life.** A device that hasn't contacted Home Assistant for 48 hours is reported too.
- **Versions.** App and integration check that they fit together, and say so when one of them needs an update.
- **Crashes.** If the app crashes, Home Assistant asks the administrator to send a bug report from the app on that device.
- **Device makers.** Some manufacturers stop apps in the background with their own battery management, which Android can't detect. The app names the settings to change on Samsung, Xiaomi, OnePlus, Huawei and other makers, for Avertly and the Companion app: [Device manufacturers](../help/manufacturers.md).

## Where you see it in Home Assistant

- **Alarm readiness** on each device's page is a problem sensor: on while that device couldn't ring right now, with the problems as an attribute. Use it on a dashboard or in an automation.
- **Repairs** under **Settings › System › Repairs** list each problem with the device's name and what to do on the device.
- **Last silent test** and **Silent test delivery time** on each device's page show when the last weekly test came through and how long it took.

## Test it yourself

Every device has a **Test alarm** button on its page in Home Assistant, and the app has one on its home screen. The test takes the normal path, sound and full screen included, and ends when acknowledged.
