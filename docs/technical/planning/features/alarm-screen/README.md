# Alarm screen redesign

A new look for the alarm screen: obviously an alarm, readable at a glance and half asleep, without dazzling at night.

## Goal

Today's screen is one flat color with small text spread over six lines and much empty space: it says "alarm", but neither how urgent nor what matters first, and at night the full-bright color dazzles. Everyone who gets an alarm, older people included, should see in a second what happened and how to respond.

## What the user sees

![Design of the alarm screen for an emergency: dark red, the fire icon in a red circle with a soft halo and two rings, "Smoke in the kitchen", an off-white slider "Slide to acknowledge" and "End for everyone"](images/emergency.png)
![Design of the alarm screen for an alert: dark orange, a door icon without rings, "Back door opened"](images/alert.png)
![Design of the acknowledged alarm screen: darker, no rings, "Acknowledged by you and Anna" with a check above a "Close" button](images/acknowledged.png)

- **From top to bottom:**
  - the level and the alarm type in one line ("Emergency · Fire"; only the level when the type isn't known);
  - the icon, large in a circle of the alarm's color with a soft halo;
  - the title, then the alarm's text;
  - one line for the time: "Since 3:12 AM · 2 min", and "Delayed by 5 min" after it when the push came late;
  - at the bottom the slider "Slide to acknowledge" and, where the alarm may be ended, "End for everyone" as an outlined button, 24 dp below it so a slide that goes too far doesn't land on it.
- **Colors:** the screen is a dark shade of the alarm's color, darker towards the bottom, with a glow of it behind the icon. Only the icon's circle and the slider's thumb are the color at full strength; the slider's track is off-white with a hint of the color, not pure white. The same in light and dark mode: an alarm mostly comes at night, and a bright screen would dazzle.
- **Motion,** only while it rings:
  - an emergency sends two rings from the icon's halo, one every 1.5 s, fading in and out: it needs you now;
  - the glow behind the icon breathes gently, once every 4 s, for emergencies and alerts;
  - the slider's thumb nudges 12 dp to the right after about a second, then every 6 s, so everyone sees that it slides. Without motion, its label and the arrow on its thumb say the same.

  The text never moves. Acknowledged, everything stands still; with animations turned off in Android's settings, nothing moves at all.

- **Acknowledged:** the background darkens, a line with a check says who acknowledged ("Acknowledged by you and Anna"), and "Close" replaces the slider.
- **Unchanged:** info alarms get no alarm screen; pocket protection, the volume buttons, several alarms as pages, the "New alarm" notice, the question before ending, and screen readers getting the slider as a plain button ("Acknowledge").

### Several alarms

![Design with two alarms: "Alarm 1 of 2" in the middle and "Next" on the right above the level line, one slider](images/two-alarms.png)
![The second of two alarms: "Previous" on the left, "Alarm 2 of 2" in the middle](images/two-alarms-second.png)

- **Changed while building:** no "Next alarm" button after acknowledging. An acknowledged alarm already leaves the screen and the next one comes forward on its own (`AlarmPolicy.shown`), so the button would never show.

- **One slider only:** every alarm is acknowledged on its own, after it was seen. "Acknowledge all" goes: it acknowledged alarms nobody had looked at.
- **Acknowledging one silences the device:** sound and vibration stop for all alarms on screen. The others stay until each is acknowledged; a new alarm that comes later rings again.
- **The way to the others:** a row above the level line: "Previous" on the left, "Alarm 1 of 2" in the middle, "Next" on the right, each button only where there is one to go to; swiping still works. Moving on acknowledges nothing: the alarm stays as it was, and keeps ringing until one is acknowledged.
- **After acknowledging,** "Next alarm" takes the place of "Close" while others are left.

### Long texts and large fonts

![Long title, level line and text: the title on two lines, the level line ending in "…", the text start-aligned](images/long-texts.png)
![Text that doesn't fit: a smaller icon, the text fading out at the bottom, a scrollbar and a round arrow button](images/text-that-does-not-fit.png)
![The largest system font: everything larger, the slider's label on two lines](images/largest-font.png)

- **Level line:** one line; a long alarm type ends in "…", the level is never cut.
- **Title:** never cut. Up to two lines in 36 sp, longer in 28 sp.
- **Text:** in full. Up to two lines centered in 22 sp; longer, start-aligned in 18 sp, which reads better than centered lines.
- **When it doesn't fit,** the middle scrolls, and that is clearly visible: the icon shrinks to 64 dp first, the text fades out at the lower edge, a scrollbar shows how much is left, and a round arrow (48 dp) below the text scrolls down when tapped. Fade and arrow go once the end is reached. The level line and the actions never scroll.
- **Large fonts:** everything follows the system font size; the slider and the buttons grow with their label instead of cutting it, and the icon shrinks to 64 dp.

### Other screens

![A small phone, 360 × 640: the icon at 64 dp](images/small-screen.png)
![A phone in landscape: the alarm on the left without the icon, the slider and "End for everyone" on the right](images/landscape.png)
![A tablet in portrait: the phone layout in a column in the middle, the icon and type one step larger](images/tablet-portrait.webp)
![A tablet in landscape: the icon and the alarm on the left, the actions on the right](images/tablet-landscape.webp)
![An open foldable: the phone layout in a column of at most 560 dp](images/foldable-open.webp)
![A flip phone's outer screen: no icon, the title and text scrolling with a fade, a scrollbar and an arrow, the slider and "End for everyone"](images/flip-outer-screen.webp)

The layout follows the window, not the device, by Material's window size classes, so it also changes when a foldable opens or the app runs in split screen:

- **Narrow (under 600 dp wide), phones in portrait:** the layout above; below 700 dp height, the icon is 64 dp.
- **Medium and wide in portrait, tablets and open foldables:** the same in a column of at most 560 dp in the middle, so lines and the slider don't stretch across the screen. From 840 dp wide the icon is 160 dp and the type one step larger (title 45 sp).
- **Wide and tall enough, tablets in landscape:** side by side, the icon and the alarm on the left, the actions (360 dp wide) on the right.
- **Low (under 480 dp high), phones in landscape:** side by side without the icon.
- **Very small (under 360 × 400 dp), a flip phone's outer screen:** everything but the icon. Title, text and time scroll between the level line and the actions, with the same fade, scrollbar and arrow as on phones; the arrow sits in the corner, off the text.
- **The actions are at most 360 dp wide** on every screen, centered under the alarm: the slider asks the same thumb movement everywhere, about a phone's width, and a tablet can be acknowledged with one hand.
- **System bars:** content starts 16 dp below the status bar and the camera cutout, and ends 32 dp above the navigation bar; the slider is excluded from the system's back gesture.

### Colors

![Every Home Assistant color on the new screen, and black](images/colors.webp)
![Black for finding a device: true black, a light grey circle with a black phone icon, "Find my phone"](images/black.png)

- **Every color keeps its place:** light colors stay lighter than dark ones, only lowered, so purple and deep purple or grey and dark grey stay apart. The circle carries the color most: some backgrounds stay close (orange, amber and yellow; blue and light blue), as the colors are in Home Assistant itself.
- **Yellow, lime and amber** keep a bright circle with a dark icon; darkened, they would look olive. Yellow's and amber's background turns slightly towards orange for the same reason.
- **Black** is true black (#000, dark on OLED), with a light grey circle, a black icon and a light grey track: nothing pure white.

The prototypes these images come from are in `prototypes/`, one HTML file per image with exact colors, sizes and motion; they open in a browser.

## Design

### App

- **Layout:** `AlarmScreen.kt` keeps its structure (pager of alarms, actions below) with the new content order; everything on the 8 dp grid: 24 dp margins, gaps of 8, 16, 24 and 32 dp, a 128 dp icon circle with a 12 dp halo (64 dp with 8 dp when space is short), a slider of at least 64 dp and buttons of at least 48 dp (Material's minimum touch target).
- **Type:** Material 3's type scale in `sp`, so the system font size applies:
  - title: Display small (36/44), bold; Headline medium (28/36) from three lines;
  - text: Title large (22/28); a long text 18/28;
  - level line, time and acknowledged line: Body large (16/24), the level line medium weight;
  - the row for several alarms ("Previous", "Alarm 1 of 2", "Next"): Label large (14/20), its buttons 48 dp high.
- **Colors:** `dev/alarm_colors.py` gets a set of screen colors per alarm color, one set for both modes: the background's top and bottom, the glow, the icon circle and its icon, the slider's thumb and track, and the text color. Derived in OKLCH like today's, with the rules above, and checked by the script: white and the text color at least 4.5:1 against both ends of the background, the slider's label against its track, the icon at least 3:1 against its circle (WCAG 1.4.3 and 1.4.11). The existing colors for history, notifications and the docs stay.
- **Motion:** Compose's infinite transitions, each with a fixed phase so a screenshot can freeze them all at the same moment; the rings 3 s each, fading in, grown to 1.6 times the circle, so they stay clear of the title; the glow between 75 % and full strength. All motion stops when the alarm is acknowledged and is never started while `ANIMATOR_DURATION_SCALE` is 0: `animationsOff` moves from `CatPeek.kt` to `ui/common` for both. Well below WCAG's limit of three flashes a second; the slider's hint is short and stops with the alarm (WCAG 2.2.2).
- **Slider:** `SlideToConfirm` gets the nudge, the label "Slide to acknowledge" centered on its track, and a height that grows with the label; its accessibility action stays "Acknowledge". No long press as another way: it could trigger by accident, which the slider is there to prevent.
- **Several alarms:** "Acknowledge all" and its slider go; acknowledging one stops the ringing service for all alarms on screen, and a later alarm starts it again. The row gets "Previous" and "Next" around today's "Alarm 1 of 2" at the top.
- **Texts:** new strings for the time line, the slider's label, "Previous" and "Next", in English, German and Polish; "Started at", "Running for" and "Acknowledge all" go. The acknowledged texts become one line.

### Integration and protocol

Nothing changes: the screen shows what the push and the alarm's details already carry, and acknowledging stays per alarm.

## Security

No new threat: the screen shows the same data and allows fewer actions at once, as "Acknowledge all" goes. Pocket protection and the slider against accidental touches stay as they are.

## Tests

- **Colors:** the script fails on any pair below its contrast, for every alarm color.
- **Screen:** Compose tests that the motion stops once acknowledged and doesn't start with animations off, that acknowledging one alarm silences all and leaves the others on screen, and that "Previous" and "Next" lead to the right alarm; the existing tests for acknowledging and ending keep passing.
- **Window sizes:** Compose previews and screenshot tests for each layout above: a small phone, a phone in landscape, a tablet both ways, an open foldable and a flip phone's outer screen.
- **Screenshots:** `DocsScreenshots` re-records every alarm screenshot with all animations frozen at the same moment, checked by eye, including all colors on the colors page.

## Docs that change

- [Receiving and alarming](../../../app/alarming.md#alarm-screen): the alarm screen's look, motion and slider.
- [Alarms](../../../system/alarms.md#look): how the screen's colors are made; "Acknowledge all" replaced by silencing on the first acknowledgement.
- User docs: the alarm screen where it is shown ([your first alarm](../../../../user/start/first-alarm.md), [acknowledge and end](../../../../user/how-it-works/acknowledge-and-end.md), [levels](../../../../user/how-it-works/levels.md) for several alarms, [alarm colors](../../../../user/customize/colors.md)), with new screenshots; the site's home page and 404 page take the new screenshots by themselves.

## Rejected

- **A bright screen in the alarm's color** (today's and the first mockup's): dazzles at night.
- **An alarm clock layout,** a large time with the alarm on a white panel: too plain, and the color fills only half the screen.
- **A different look in light and dark mode:** a light alarm screen dazzles; the dark one works in both.
- **One ring, quiet or fast:** didn't carry the urgency; two rings do, if little else moves.
- **A long press** as an alternative to the slider: could trigger by accident.
- **"Acknowledge all,"** as a second slider or after a question: acknowledges alarms nobody saw; silencing the device on the first acknowledgement gives the quiet without that.
- **The same dark lightness for every color:** the colors looked alike.
- **Dots for several alarms:** don't say that you can swipe, or how.
- **Chevrons along the slider's track** as a cue without motion: no common pattern, and the label and the thumb's arrow already say it.

## Open questions

- **A flip phone's outer screen:** does Android, or the maker (Samsung, Motorola), show an alarm's full-screen intent there, or only after unfolding? To look up before the layout for it is built.
- **Devices without a touch screen** (keypad phones with Android, TVs): a slider can't be dragged. Are they worth supporting, and with what instead that can't be pressed by accident, like holding the center key for 2 s?

## Steps

- [x] Screen colors in `dev/alarm_colors.py` with their contrast checks, and a preview of the screen in every color to check by eye.
- [x] The new layout, type and colors in `AlarmScreen.kt`, long texts, and every window size above, the slider, the texts in all three languages.
- [x] Several alarms: one slider, silencing on the first acknowledgement, the position row; its tests.
- [x] Motion: rings, glow and the slider's nudge, stopping when acknowledged and with animations off; its tests.
- [ ] New screenshots and the docs above; this page deleted.
