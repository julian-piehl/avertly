# Ideas

Smaller or vaguer ideas that may come later, not yet planned; larger features are on the [roadmap](README.md#later).

- A cue in the headphones during an alarm: on the Samsung (Jabra Elite 85h over A2DP) any second sound on the headphones while the speaker plays, as alarm or as media sound, made the speaker siren stutter on some passes; find out why (a full audio log, Samsung's audio processing) before trying again.
- Deleting alarms from the history, in HA so they are gone on every device; who may delete (admins, or per alarm type like ending).
- Post-quantum app signing: Android 17 verifies a hybrid signature (classic key plus ML-DSA, scheme v3.2), older versions ignore it. Self-signed APKs cannot use it yet: neither `apksigner` nor the Android Gradle Plugin documents it, Google rolls it out through Play App Signing first. Once the tools support it, add the hybrid keys; the release key stays in the signing lineage, so installed apps keep updating. A check in `dev/upstream.py` could watch for the tool support.
- Several Home Assistant instances at once in one app (e.g. home and holiday home or parents' house): a login, key, pairing, addresses and home network per instance, alarms from all of them on one screen, marked with their instance.
- Full Android Auto and Wear OS support: the alarm on the car screen (Android Auto shows notifications only from apps that support it) and on the watch, with acknowledging there.

- More context with an alarm, designed together: sensor states HA names in the alarm, fetched by the app; camera pictures (fetched over the API, too large for a push), later video; quick actions that run something in HA from the alarm or the app, which needs a security concept first (which actions, unlocked device or not).
- Instructions per alarm type, step by step, as an element of their own on the alarm screen: what to do for people who don't know the house, e.g. family visiting ("go to my door, press this button to open it, go in …"); the alarm's text then stays for what happened and where.
- A building block for automations that waits for something to happen to an alarm sent earlier in the same automation (acknowledged by a chosen person, delivered, ended for a reason) before going on: like `wait_for` on the trigger action, but its own step and more versatile. HA's _Wait for a trigger_ with an Avertly trigger comes close, but can't be limited to the alarm the automation just sent.
- Changelog in the app after an update, as HA shows it.
- A skill for release notes of big releases: from the generated changelog section, an intro, highlights and entries described for users, written together in the release pull request ([../development/releases.md](../development/releases.md#changelog)).
- A script that makes promotional material: screenshots of the app in set states, designed pictures with text, maybe a short video.

- Links into the app (`avertly://settings/connection` and the like), to send someone straight to a page or to open the app from HA. Set aside for now: messengers do not make custom schemes clickable, clickable `https` links need a website that confirms the app, and links from HA open on whichever device shows HA, not necessarily the affected one. Links would only navigate, never trigger an action.
- A dedicated dashboard card, if HA's own cards turn out not to be enough. Most worth it: active alarms like the app's home screen (level color, running time, who acknowledged on which device, ending for everyone), which HA's cards only show as an attribute. Also possible: device readiness at a glance, buttons per alarm type. Costs a frontend part of its own (Lit, own build and tests) that follows HA's frontend changes.
