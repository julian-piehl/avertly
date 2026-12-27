# Sounds

What an alarm sounds like: the built-in sounds, how an alarm type or a single alarm chooses one, and own sounds, which the integration converts and every device loads in advance. Which stream plays and how long is in [alarms](alarms.md#ringing).

## Built-in sounds

Each level has a sound of its own, so an alarm is recognizable by ear and sounds the same on every device.

- **Defaults:** `emergency` plays the falling tone of DIN 33404-3 (the German unified emergency signal, 1200 to 500 Hz once a second), unmistakable and unlike any wake-up sound; `alert` a glass-like two-tone chime; `info` a short marimba figure. **Why** not the device's ringtone: an alert would sound like a call.
- **Test alarms** (HA's button, the app's test and its local test) are `emergency` alarms at full volume, so they prove the whole path, but play glass instead of the falling tone. **Why:** the evacuation signal out of nowhere makes people panic and fear the test button, and a test proves the stream and the volume, not the sound. The falling tone can be heard on the app's Sounds page.
- **Stable names:** without a chosen sound, HA leaves the sound out instead of naming the default, so the defaults can change with an app update. Built-in sounds are named for their character (`falling_tone`, `glass`, `marimba`), not their role: who picks "glass" for a doorbell wants that sound. A sound may be improved under its name but never renamed or removed; an unknown name plays the level's sound.
- **Generated** by `dev/alarm_sounds.py`, so there are no license questions: one loop each, encoded with ffmpeg to mono Ogg Opus, the same format as own sounds, so the app handles one format. Without metadata, so the same ffmpeg version gives the same files.
- **Channel sounds:** Android fixes a notification channel's sound when the channel is created. The info channel and the fallback channels therefore point to raw resources by name (`channel_info`, `channel_fallback`, `channel_alert_fallback`; resource IDs change between builds), whose content may change but never their names; a test checks that every sound a channel or an alarm names exists. Dropping a name would need a new channel and lose the user's settings for it once.

## Choosing a sound

- **Choices:** none (the level's sound, decided by the app), a built-in sound, the device's alarm sound or ringtone (`device_alarm`, `device_ringtone`), or an own sound (`own:<id>`). Set per alarm type, overridable per alarm (`sound`), and on the siren through HA's `tone`.
- **Only for `emergency` and `alert`:** `info` rings once through its notification channel, so it follows the device's notification settings and can be changed there. An own sound for `info` would need the app to play it next to a silent notification; left for later. An `info` alarm's sound and ring time are dropped, not sent, since the device would ignore them.
- **Ring for** (`ring_for`): the level's ring time when not set, a number of seconds up to 30 minutes for any level, or `0` for once through the sound. The alarm stays shown, silent, after the sound stops.
- **A sound that cannot play** (a deleted ringtone, an unknown name, an own sound not loaded yet) is replaced by the level's sound, then by the device's first alarm sound; without any, vibration and the alarm screen remain ([app/alarming.md](../app/alarming.md#ringing)).

## Own sounds

Added by an administrator under **Avertly › Configure › Sounds** with a name and a file: MP3, Ogg, WAV, FLAC or M4A, at most 5 MB and 60 seconds. The integration converts each once to mono Ogg Opus and keeps only its own result. At most 20, since every device keeps all of them. Each gets a random ID, which alarm types and automations name as `own:<id>`, so renaming one changes nothing for them. Without ffmpeg, adding a sound says why it isn't possible; everything else works.

### In the integration

- **The menu:** the options flow opens on an "Options" menu, so later options join it as entries. **Sounds** is a menu with "Add sound", every sound by name and "Back"; picking a sound opens a form to rename it or, with a switch, remove it. Names are unique, ignoring case.
- **How the menu is built:** HA's flow dialogs have no back button, so menus carry a "Back" entry; forms cannot. Menu entries the frontend translates must be known by key, so the sounds fill fixed entries `sound_0` … `sound_19` whose label is a placeholder for the name, and one step edits them all (`__getattr__` maps `async_step_sound_<n>` to it). **Why** not subentries: those would list every sound among the alarm types and devices, hide "Add" in the entry's menu, and could not refuse removing a sound in use.
- **Upload:** HA's file selector uploads the file and the integration converts it at once, one at a time on a single thread; errors show in the form (not audio, larger than 5 MB, longer than 60 seconds, no ffmpeg with Opus). The file's signature decides the format, never its name; the upload is treated as untrusted ([security](../security.md#api-integration)).
- **ffmpeg** comes from HA's `ffmpeg` integration, so a custom binary set in `configuration.yaml` is used too. HA's docs say it is pre-installed on Home Assistant OS and Container, the two installation types HA offers; the Container image (2026.12.0, ffmpeg 8.1.3) has libopus and converts with the integration's exact arguments, M4A included, and on OS, Core runs in a container of the same project. Elsewhere (Core in a venv, Supervised) it has to be installed with libopus.
- **Storage:** the list lives in the entry's options, the files in `.storage/avertly/sounds/<id>.ogg` ([storage](../integration/data.md#storage)). Files without a sound are deleted when the entry is set up, so a removal never leaves one behind.
- **Removing** is refused while an alarm type uses the sound; the form names those types. An action naming an unknown own sound fails with `unknown_sound`.
- **Offered by name:** the alarm type form and the siren's tones list built-in and own sounds. `services.yaml` can only list the built-in ones, so the integration replaces the action's description at setup (`async_set_service_schema`) with the own sounds added by name.
- **Devices hear of changes:** every add, rename or removal pushes `sounds_changed` to all paired devices, which then sync; one that misses it catches up at its next regular sync.
- **API:** `GET /sounds` lists ID, name, size and SHA-256; `GET /sounds/{id}` returns the file. Both answer only the asking user's own installation.

### In the app

Own sounds are loaded in advance, never at alarm time, so an alarm never waits for the network.

- **When it syncs** (`SoundWork`, WorkManager with a network constraint and retries): right after pairing, in the background while setup goes on, which neither waits for nor shows them; on a `sounds_changed` push; with the daily self-test, before its checks; when the Sounds page opens, and by hand there; and when an alarm names one that isn't loaded, which then plays the level's sound. The self-test reports a missing one as `sounds`. **Why** not at app start: the process also starts for every push and background job, and while HA can't be reached each start would begin the retries anew.
- **Checked before it is kept** (`SoundStore`, `filesDir/sounds/<id>.ogg` with the last list): the ID must match the integration's format, so no ID names another file; a download stops reading past the announced size; the file is kept only if its SHA-256 matches and it is a single mono Ogg Opus stream of at most 60 seconds (every page walked, nothing before, between or after). It is written as `.part` and renamed, so a killed process never leaves half a sound.
- **Never changes under its ID:** a new upload gets a new ID. A sound HA removed is deleted only once no active alarm names it, so it never disappears while it plays or before a waiting alarm rings.
- **Logs** name sounds by ID, never by name.

## The Sounds page

**Settings › Sounds** in the app lists every built-in sound with the level it is the default for, the own sounds, and the device's alarm sound and ringtone (alarm types can choose them, and the alarm sound is the last fallback), each with a play button.

- An own sound that isn't loaded yet says so, and becomes playable as soon as a sync loads it, even while the page is open. **Load from Home Assistant** syncs at once and shows its progress; if HA can't be reached it says so, and the sync waits for the network in the background. A hint in small grey text always says where in HA sounds are configured, not only while there are none.
- Previews loop until stopped, as an alarm rings, so a short sound is heard repeating. A ring around the stop button fills during each pass, counted from the start in passes of the sound's length, since a player started by `setNextMediaPlayer` reports its position late.
- They play on the media stream, so the volume buttons set them there; leaving the page or the app stops them. The player is the alarm's own (`SoundPlayer`), so a preview sounds like the alarm.
