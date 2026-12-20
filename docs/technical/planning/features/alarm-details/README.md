# Details on the alarm screen

More than a title and a text on the alarm screen, for people who have to act on an alarm. Collected ideas, not designed yet: the page becomes a full design ([planned features](../../README.md#planned-features)) once the feature is due.

## Goal

An alarm says what happened, but not always what to do. Neighbors or visiting family who don't know the house need instructions and a way to act, e.g. let the fire brigade in, and everyone who acknowledged wants to see what happened since.

## Ideas

- **Layout:** the alarm shrinks to the top part of the screen; a panel below holds the details and actions; "End for everyone" stays at the bottom.
- **Blocks,** set per alarm type, in any order:
  - text and step-by-step instructions, e.g. where the fire extinguisher is;
  - sensor values HA names: how many people are home, a temperature, a switch's state;
  - buttons that run something in HA: unlock the door, turn off the stove, call someone; with a trigger "Alarm answered" for automations;
  - camera pictures, fetched over the API since they are too large for a push; later video.
- **Timeline:** what happened since the alarm started: triggered, delivered to how many devices, who acknowledged when, which actions ran and by whom. HA knows most of it (logbook); the app gets it over the API.
- **Nearby:** an own sound for `info` alarms.

## Sketches

Made with the alarm screen's redesign, after acknowledging:

![Design of the alarm screen with details from blocks: sensor values in tiles, instructions with buttons in between](images/alarm-details-blocks.png)
![Design of the alarm screen with a timeline: detected, delivered, acknowledged by two people, the door unlocked](images/alarm-details-timeline.png)
![Design of the alarm screen with numbered instructions and buttons to unlock the door and call someone](images/alarm-details-instructions.png)

The same sketches as HTML, with exact colors and sizes, open in a browser: `prototypes/alarm-details-blocks.html`, `prototypes/alarm-details-timeline.html` and `prototypes/alarm-details-instructions.html`.

## Open questions

- Details only after acknowledging, so the alarm itself comes first, or for some alarm types from the start?
- Actions need a security concept: which ones, whether the device must be unlocked, who may run them.
- How blocks are set in HA's alarm type form, and whether an alarm can override them.
- Which events the timeline shows, and how the app gets them: with each refresh of the alarm's details, or pushed.
