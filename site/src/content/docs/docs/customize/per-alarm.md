---
title: Change an alarm per automation
description: Override title, text, icon, color and sound for one alarm, with templates.
---

An alarm type sets how its alarms look and sound. An automation can override any of it for a single alarm, and fill it with templates, so one alarm type serves every smoke detector in the house.

## Example

One alarm type "Smoke" for all detectors; the automation names the room:

```yaml
actions:
  - action: avertly.trigger
    data:
      alarm_type: siren.smoke
      title: "Smoke in the {{ area_name(trigger.entity_id) }}"
      text: "{{ trigger.to_state.name }} went off at {{ now().strftime('%H:%M') }}"
```

## How overrides combine

```mermaid
flowchart LR
    L[Level defaults] --> T[Alarm type] --> A[Automation] --> P[What the phone shows]
```

Each step only changes what it sets. A field the automation leaves out comes from the alarm type, and a field the alarm type leaves empty comes from the level: an emergency without its own color is red.

| Field            | Alarm type | Per automation | Templates      |
| ---------------- | ---------- | -------------- | -------------- |
| Title, text      | ✓          | ✓              | in automations |
| Icon, color      | ✓          | ✓              | in automations |
| Sound, ring time | ✓          | ✓              | in automations |
| Recipients       | ✓          | ✓              | in automations |
