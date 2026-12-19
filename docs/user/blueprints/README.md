---
description: "Ready-made automations for Avertly: import a blueprint once, fill in a form, and Home Assistant creates the automation."
---

# Blueprints

A blueprint is a ready-made automation: you import it once, fill in a form, and Home Assistant creates the automation. Avertly has blueprints for flows that take many steps to build yourself; for the simple ones, [Automations](../automations/trigger-and-end.md) shows how.

## Import a blueprint

Select its button below. It opens your Home Assistant through [My Home Assistant](https://my.home-assistant.io/), which asks for its address the first time. There, select **Preview** and **Import blueprint**.

## Use an imported blueprint

1. Go to **Settings › Automations & scenes › Blueprints**.
2. Open the blueprint's three-dot menu and select **Create automation**.
3. Fill in the form and select **Save**.

Several automations can use the same blueprint, e.g. one escalation for smoke and one for water. A newer version of a blueprint comes with **Re-import blueprint** in its three-dot menu; the automations keep their settings.

## All blueprints

| Blueprint                   | What it does                                                                                                       | Import                                                                                                                                                                                                                                              |
| --------------------------- | ------------------------------------------------------------------------------------------------------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| [Escalation](escalation.md) | Sends an alarm and, if nobody acknowledges it in time, to more people, e.g. first the family, then the neighbours. | [![Import blueprint to My Home Assistant](import-blueprint.svg)](https://my.home-assistant.io/redirect/blueprint_import/?blueprint_url=https%3A%2F%2Fgithub.com%2Fjulian-piehl%2Favertly%2Fblob%2Fmain%2Fblueprints%2Fautomation%2Fescalation.yaml) |
