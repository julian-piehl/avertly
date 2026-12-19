# Wait for an answer

**Avertly: Trigger alarm** can wait until someone acknowledges the alarm or it ends, and the automation then decides what comes next. E.g. if nobody acknowledges the smoke alarm within 5 minutes, it also goes to the neighbours.

## Wait in the action

1. In the action **Avertly: Trigger alarm**, open **Wait for the outcome**.
2. Tick **Wait for** and choose **Acknowledged**, to go on as soon as the first person acknowledges, or **Ended**, to go on once the alarm is over. Waiting for **Acknowledged** also goes on when the alarm ends without anyone acknowledging it.
3. Tick **Wait at most** and enter the time in seconds, e.g. `300` for 5 minutes. The alarm keeps running after that; only the automation stops waiting.
4. Tick **Response variable** at the bottom of the action and enter a name, e.g. `outcome`.

The following actions find in `outcome`:

| Name              | What it is                                                                                                 |
| ----------------- | ---------------------------------------------------------------------------------------------------------- |
| `result`          | `acknowledged`, `ended` or `timeout` when nothing happened in time                                         |
| `acknowledged_by` | the names of those who acknowledged, oldest first                                                          |
| `end_reason`      | how the alarm ended: `app`, `action`, `siren`, `auto_end` or `acknowledged`; empty while it's still active |
| `alarm_id`        | the alarm, e.g. to end it later                                                                            |

Without **Wait for**, the action goes on at once, and the response holds only the `alarm_id`.

## Example: send it to the neighbours

1. **Avertly: Trigger alarm** with your smoke alarm type, waiting for **Acknowledged** at most `300` seconds, response variable `outcome`.
2. Then the building block **If-then** from the **Blocks** tab. As its condition, choose **Template** with `{{ outcome.result == 'timeout' }}`.
3. Under its **Then**, **Avertly: Trigger alarm** once more with the smoke alarm type, and under **Recipients** the neighbours.

<details>
<summary>In YAML</summary>

```yaml
alias: Smoke alarm, then the neighbours
triggers:
  - trigger: air_quality.smoke_detected
    target:
      entity_id: binary_sensor.smoke_detector_kitchen
actions:
  - action: avertly.trigger
    data:
      alarm_type: siren.smoke
      wait_for: acknowledged
      timeout: 300
    response_variable: outcome
  - if:
      - condition: template
        value_template: "{{ outcome.result == 'timeout' }}"
    then:
      - action: avertly.trigger
        data:
          alarm_type: siren.smoke
          people:
            - person.neighbour
```

</details>

The neighbours get an alarm of their own: acknowledging or ending it doesn't touch the first one.

## Or with a trigger

The trigger **Alarm not acknowledged** does the same in an automation of its own: it triggers once an alarm is still unacknowledged after the time you set ([React to an alarm](react.md)). It is the better choice when the alarm comes from several automations, or from the alarm type's siren on a dashboard. Waiting in the action keeps everything in one place and also tells you who acknowledged.

A waiting automation is still running. With the automation's mode **Single**, the default, a second smoke detector going off meanwhile doesn't start it again, and Home Assistant notes that in its log; the alarm is already ringing then. Restarting Home Assistant stops the wait.

The [escalation blueprint](../blueprints/escalation.md) does all this with one more step, ready to use.
