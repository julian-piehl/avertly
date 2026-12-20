# Dev Home Assistant

The dev stack's Home Assistant (`dev/compose.yaml`) can be put into known states, so testing never starts from whatever was clicked together before:

- **`ha-reset --empty`:** a fresh instance, onboarded with the dev login `admin` / `admin` (local only, nothing about it is secret), Avertly not set up: for the integration's setup and the app's path without it.
- **`ha-reset --demo`:** the same with Avertly set up: four alarm types (one per level, the doorbell ending at the first acknowledgement), a second person, `input_boolean` switches standing in for sensors, and an automation with a template. The HA screenshots of the docs use the same setup in an instance of their own.
- **Built through HA's own APIs** (onboarding, config and subentry flows, automation config), never by writing HA's internal files, so a new HA version does not break it; people and switches come as a YAML package in `packages/`, which `configuration.yaml` includes.
- **`ha-save` / `ha-restore`** keep a whole instance in `dev/ha-states/` (git-ignored). HA is stopped meanwhile, so its database is consistent; the archive is made in a container of HA's image, as its files belong to root. Every reset first saves the instance before as `before-reset-<time>`, never overwriting an earlier one.
- **Devices are not part of a state:** pairing needs the app, and made-up devices with test keys would make tests misleading. After a reset the app has to be set up again.
