# Your first alarm

An alarm in Avertly usually belongs to an **alarm type**: a template for a recurring situation such as smoke, a water leak or the doorbell. It sets how the alarm looks, sounds and who gets it. This page creates one, tests it and lets a smoke detector set it off.

## Create an alarm type

1. Open [Avertly in your Home Assistant](https://my.home-assistant.io/redirect/integration/?domain=avertly), or go to **Settings › Devices & services › Avertly**.
2. Select **Add alarm type**.
3. Fill in the top of the form:
   - **Name:** shown in Home Assistant and in the app's history, e.g. `Smoke`.
   - **Level:** how loud the alarm gets. Pick **Emergency** for smoke.
   - **Title:** shown large on the alarm screen; the name if empty, e.g. `Smoke in the house`.
   - **Text:** details below the title, e.g. `Leave the house and call the fire brigade.`
4. Leave the sections below as they are for now: the alarm goes to all people, with the level's color and sound.
5. Select **Submit**.

The three levels:

- **Emergency:** full screen, rings for 5 minutes, also on silent and in Do Not Disturb (not in Total silence).
- **Alert:** full screen, rings for 1 minute as the phone is set: with sound, only vibrating, or silent.
- **Info:** a normal notification with the phone's notification sound, no alarm screen.

The alarm type gets its own device with a siren, named after it, e.g. `siren.smoke`. Turning the siren on triggers the alarm; turning it off ends it for everyone.

## Try it

Open the alarm type's device and turn on its siren. Every phone with Avertly rings and shows the alarm screen:

![Screenshot of the alarm screen: a red emergency "Smoke in the kitchen" with the slider to acknowledge at the bottom](../screenshots/app/alarm-light.png#gh-light-mode-only)
![Screenshot of the alarm screen: a red emergency "Smoke in the kitchen" with the slider to acknowledge at the bottom](../screenshots/app/alarm-dark.png#gh-dark-mode-only)

On the phone, slide to acknowledge: the alarm stops ringing there and Home Assistant learns that you saw it. Then turn the siren off in Home Assistant, which ends the alarm on every phone.

To test a single phone instead, select **Test alarm** on that phone's device.

## Let a smoke detector set it off

1. Go to **Settings › Automations & scenes** and select **Create automation**, then **Create new automation**.
2. Under **When**, add a **State** trigger: your smoke detector, e.g. `binary_sensor.smoke_kitchen`, changing to **Detected**.
3. Under **Then do**, add the action **Siren: Turn on** and choose the siren of your alarm type.
4. Save the automation.

The same in YAML:

```yaml
alias: Smoke alarm
triggers:
  - trigger: state
    entity_id: binary_sensor.smoke_kitchen
    to: "on"
actions:
  - action: siren.turn_on
    target:
      entity_id: siren.smoke
```

The alarm now rings until someone ends it: in the app with **End for everyone**, or in Home Assistant by turning the siren off.

## Next

- [Change an alarm per automation](../customize/per-alarm.md): name the room in the title, with templates.
- [Alarm colors](../customize/colors.md): give each alarm type its own color.
- [What makes alarms reliable](../how-it-works/reliability.md): what Avertly does so that alarms arrive.
