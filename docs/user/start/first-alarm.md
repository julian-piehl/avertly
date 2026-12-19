# Your first alarm

Create your first alarm type, test it and let a smoke detector set it off. An alarm in Avertly usually belongs to an **alarm type**: a template for a recurring situation such as smoke, a water leak or the doorbell, which sets how the alarm looks, sounds and who gets it.

## Create an alarm type

1. Open [Avertly in your Home Assistant](https://my.home-assistant.io/redirect/integration/?domain=avertly), or go to **Settings › Devices & services › Avertly**.
2. Select **Add alarm type**.
3. Fill in the top of the form:
   - **Name:** shown in Home Assistant and in the app's history, e.g. `Smoke`.
   - **Level:** how loud the alarm gets. Pick **Emergency** for smoke.
   - **Title:** shown large on the alarm screen; the name if empty. Short reads best, e.g. `Fire`.
   - **Text:** details below the title, e.g. `Smoke detector went off. Leave the house.`
4. Leave the sections below as they are for now: the alarm goes to all devices, with the level's color and sound.
5. Select **Submit**.

The three levels, in short ([more](../how-it-works/levels.md)):

- **Emergency:** full screen, rings also on silent and in Do Not Disturb.
- **Alert:** full screen, rings as the device is set: with sound, only vibrating, or silent.
- **Info:** a normal notification, no alarm screen.

Alarms of this type are sent with the action **Avertly: Trigger alarm**, from automations, scripts or a dashboard button.

## Try it

1. Open the action in your Home Assistant: [Avertly: Trigger alarm](https://my.home-assistant.io/redirect/developer_call_service/?service=avertly.trigger), or go to **Settings › Tools › Actions** and choose **Trigger alarm**.
2. Tick **Alarm type** and choose your alarm type. Leave the other fields unticked: they would change the alarm type's settings for this one alarm.

   ![Screenshot of the Trigger alarm action in Home Assistant: the Alarm type box ticked and Smoke chosen](../screenshots/ha/trigger-alarm-type-chosen-light.png#gh-light-mode-only)
   ![Screenshot of the Trigger alarm action in Home Assistant: the Alarm type box ticked and Smoke chosen](../screenshots/ha/trigger-alarm-type-chosen-dark.png#gh-dark-mode-only)

3. Select **Perform action** at the bottom of the form.

Every device with Avertly rings and shows the alarm screen:

![Screenshot of the alarm screen: a red emergency "Smoke in the kitchen" with the slider to acknowledge at the bottom](../screenshots/app/alarm-light.png#gh-light-mode-only)
![Screenshot of the alarm screen: a red emergency "Smoke in the kitchen" with the slider to acknowledge at the bottom](../screenshots/app/alarm-dark.png#gh-dark-mode-only)

On the device, slide to acknowledge: the alarm stops ringing there and Home Assistant learns that you saw it. Then end it on every device: open it again from its notification and select **End for everyone**. What else ends an alarm: [Acknowledge and end](../how-it-works/acknowledge-and-end.md).

To test a single device instead, select **Test alarm** on that device's page in Home Assistant, or in the app.

## Let a smoke detector set it off

1. Go to **Settings › Automations & scenes** and select **Create automation**, then **Create new automation**.
2. Under **When**, select **Add trigger**, search for **Smoke detected** and choose your smoke detector.
3. Under **Then do**, select **Add action**, choose **Avertly: Trigger alarm**, tick **Alarm type** and choose yours.
4. Save the automation.

The same in YAML:

```yaml
alias: Smoke alarm
triggers:
  - trigger: air_quality.smoke_detected
    target:
      entity_id: binary_sensor.smoke_detector_kitchen
actions:
  - action: avertly.trigger
    data:
      alarm_type: siren.smoke
```

In YAML, the alarm type is named by its siren, `siren.smoke` for the type "Smoke". The alarm now rings until someone ends it, in the app with **End for everyone** or with the action **Avertly: End alarm**.

## Next

- [Trigger and end alarms](../automations/trigger-and-end.md): more sensors, and ending alarms automatically.
- [Change an alarm per automation](../customize/per-alarm.md): name the room in the title, with templates.
- [Alarm colors](../customize/colors.md): give each alarm type its own color.
- [Sounds](../customize/sounds.md): choose another sound, or add your own.
- [What makes alarms reliable](../how-it-works/reliability.md): what Avertly does so that alarms arrive.
