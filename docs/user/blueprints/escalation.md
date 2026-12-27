# Escalation

Send an alarm and, if nobody acknowledges it in time, pass it on to more people, with the blueprint **Avertly alarm with escalation**. E.g. a smoke alarm first to the family, after 5 minutes to the neighbours, and after 5 more a call. It is the example from [Wait for an answer](../automations/wait.md), ready to use and with one more step.

## Import it

[![Import blueprint to My Home Assistant](import-blueprint.svg)](https://my.home-assistant.io/redirect/blueprint_import/?blueprint_url=https%3A%2F%2Fgithub.com%2Fjulian-piehl%2Favertly%2Fblob%2Fmain%2Fblueprints%2Fautomation%2Fescalation.yaml)

Then select **Preview** and **Import blueprint**. Without the button: go to **Settings › Automations & scenes › Blueprints**, select **Import blueprint** and paste the address of the [blueprint on GitHub](https://github.com/julian-piehl/avertly/blob/main/blueprints/automation/escalation.yaml).

## Set it up

[Create an automation from it](README.md#use-an-imported-blueprint) and fill in:

- **Alarm**
  - **When:** what sets the alarm off, e.g. **Smoke detected** with your smoke detectors.
  - **Only if:** conditions that all have to be met, e.g. nobody is home. Not set: always.
  - **Alarm type:** the alarm first goes to its recipients, with its title, text and sound.
- **Second**
  - **After:** how long the first recipients have to acknowledge, 5 minutes by default.
  - **People:** who gets the alarm if nobody acknowledged it in time.
- **Third**, optional
  - **After:** how long everyone so far has to acknowledge before the third step, 5 minutes by default.
  - **People:** who gets the alarm if still nobody acknowledged it.
  - **Then do:** actions after that, or instead if no people are set, e.g. a call or a speaker announcement.

## How it behaves

- **It stops** as soon as anyone acknowledges one of its alarms or one of them ends, at any step. Other alarms of the same alarm type, e.g. an older one still ringing, don't stop it.
- **Each step sends an alarm of its own**, with the same alarm type. The first alarm keeps ringing for the family; the neighbours' alarm rings for them until they acknowledge or end it.
- **One at a time:** a second smoke detector going off while the escalation runs doesn't start it again; the alarm is already ringing.
- **A restart of Home Assistant** stops a running escalation. The alarms already sent keep ringing.

To change more, e.g. a different text for the neighbours, select **Take control** in the automation's three-dot menu: the automation then becomes a normal one you can edit freely, no longer tied to the blueprint.
