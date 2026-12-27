# Dev commands

How to work with `dev/dev.py` day to day: which command serves which task, what it needs and what it changes. Installing the tools and `dev/.env` are in [CONTRIBUTING.md](../../../CONTRIBUTING.md); `dev/dev.py <command> --help` lists every option.

- **Run from the repository root:** `dev/dev.py <command>`.
- **Only the development build:** every command that touches a device works on "Avertly Dev" (`de.rimuru.avertly.dev`) and never on the app ([development build](dev-app.md)).
- **One module per area:** a new command goes into the module of its area in `dev/devtools/` (`android`, `checks`, `docs`, `ha`, `ha_states`, `push`, `screenshots`, `stack`) and is registered in its `register` function.

## The dev stack

`dev/dev.py up` starts it with Docker Compose (`dev/compose.yaml`); `down` stops it.

| Service        | Address                 | For                                         |
| -------------- | ----------------------- | ------------------------------------------- |
| Home Assistant | `http://localhost:8123` | the integration under development           |
| Scalar         | `http://localhost:8080` | reading the API docs of `spec/openapi.yaml` |
| Prism          | `http://localhost:4010` | a mock API answering after the spec         |

- **The integration is a copy** of `custom_components/avertly` that `up` and `restart` refresh. Its version names the commit (`1.1.0+dev.a1b2c3d`, `.dirty` with uncommitted changes), as the app's development builds do.
- **Scalar and Prism read the spec only at start:** after changing `spec/openapi.yaml`, run `docker compose -f dev/compose.yaml up -d --force-recreate scalar prism`.

## Known Home Assistant states

The dev stack's Home Assistant can be put into known states, so testing never starts from whatever was clicked together before.

- **`dev/dev.py ha-reset --empty`:** a fresh instance, onboarded with the dev login `admin` / `admin` (local only, nothing about it is secret), Avertly not set up: for the integration's setup and the app's path without it.
- **`dev/dev.py ha-reset --demo`:** the same with Avertly set up: five alarm types (every level, including a cat whose needs count as an emergency; the cat and the doorbell end at the first acknowledgement), a second person, `input_boolean` switches standing in for sensors, and an automation with a template. The HA screenshots of the docs use the same setup in an instance of their own.
- **Built through HA's own APIs** (onboarding, config and subentry flows, automation config), never by writing HA's internal files, so a new HA version doesn't break it. People and switches come as a YAML package in `packages/`, which `configuration.yaml` includes.
- **`ha-save <name>` / `ha-restore <name>`** keep a whole instance in `dev/ha-states/` (git-ignored). HA is stopped meanwhile, so its database is consistent; the archive is made in a container of HA's image, as its files belong to root. Saving under an existing name replaces that state only once the new archive is complete.
- **Nothing is lost:** every reset first saves the instance before as `before-reset-<time>`, never overwriting an earlier one.
- **Devices are not part of a state:** pairing needs the app, and made-up devices with test keys would make tests misleading. After a reset the app has to be set up again.

## Changing the integration

1. `dev/dev.py up` once, then `dev/dev.py watch` while editing: it polls the integration's files every second and restarts HA 2 seconds after the last change, since HA loads code and translations only at startup. `restart` does the same once.
2. `dev/dev.py ha-logs` prints HA's log lines about Avertly from the last 10 minutes; `--follow` keeps following.
3. `uv run pytest` runs the integration's tests; `dev/dev.py hassfest` validates manifest, translations, services and icons like HA's CI (needs Docker).

## Changing the app

1. `dev/dev.py install` builds, installs and starts the development build on the device.
   - `--fresh` uninstalls first, so key, data and every permission are gone, like a first install. It also drops the special permissions (full screen, battery exemption) that clearing the data keeps.
   - `--release` installs the release build shrunk with R8, signed with the debug key and still the development build (`-Pavertly.debugSigned`), to find missing keep rules. Never for publishing.
   - `--no-build` installs the last build again.
2. `dev/dev.py logs` prints the app's log tags (pushes, failures, crashes) once; `--follow` keeps following until Ctrl+C, which works only in a normal terminal, not in an AI assistant's shell.

## Choosing the device

- **`-d`** picks one when several are connected: `phone`, `emulator`, or part of a serial or model from `dev/dev.py devices` (e.g. `-d SM_S938`). `AVERTLY_DEVICE` in `dev/.env` sets the default; `ANDROID_SERIAL` still works for any adb call.
- **Wireless debugging:** `dev/dev.py pair <ip:pairing-port>` with the code the device shows, then `dev/dev.py connect <ip:port>`. After pairing, Windows' adb usually finds the device by itself, so `connect` is only needed when it doesn't. A device may be listed twice, by IP and by its mDNS name (`adb-<serial>-…._adb-tls-connect._tcp`); `-d` treats both as one.
- **An emulator on Windows:** set `AVERTLY_ADB` to Windows' `adb.exe`.
- **Setting up a device** for the dev stack: [Testing on a device](../../../CONTRIBUTING.md#testing-on-a-device).

## Testing alarms through Home Assistant

The whole way, as users get it: HA, Companion app, push, app. The device must be set up and paired with the dev HA.

- **`dev/dev.py trigger "Fire"`** triggers an alarm and prints its ID; `--level`, `--text`, `--auto-end`, `--icon` and `--color` change it. `dev/dev.py end [<alarm_id>]` ends it, or every active alarm.
- **`dev/dev.py api get installations/<id>`** calls the integration's API like the app (`get`, `post`, `delete` below `/api/avertly/`, with a JSON body). Keys and codes in replies are redacted.
- **Signing in:** the API answers only logins through the app, so these commands sign in like the app (login flow with the app's client ID and PKCE, as `AVERTLY_HA_USER`) and revoke the login afterwards. Users with a second factor can't be used.

## Testing the app without Home Assistant

`dev/dev.py push <kind>` builds an encrypted envelope with the integration's crypto module and broadcasts it over adb, bypassing HA, the Companion app and FCM. That separates "does the app react correctly?" from "does the push arrive?".

- **Needs** `AVERTLY_INSTALLATION`, the installation ID from the app's bug report (About › Report a problem). The key is read from the dev HA's storage, since the API hands each key out only once.
- **Kinds,** each checking one rule of the [protocol](../system/protocol.md):

  | Kind          | Sends                             | Expected                                                                                |
  | ------------- | --------------------------------- | --------------------------------------------------------------------------------------- |
  | `alarm`       | an emergency alarm                | rings                                                                                   |
  | `cat`         | an emergency alarm from the cat   | rings, purple with a cat icon                                                           |
  | `info`        | an info alarm                     | a normal notification                                                                   |
  | `delayed`     | an alarm sent 10 minutes ago      | rings and shows the delay                                                               |
  | `old`         | an alarm sent 2 hours ago         | only a notification                                                                     |
  | `ended`       | the end of the last `push alarm`  | stops it                                                                                |
  | `after-ended` | an end, then the same alarm       | stays silent                                                                            |
  | `replay`      | the same alarm twice              | the second is ignored                                                                   |
  | `future`      | a timestamp 10 minutes ahead      | ignored                                                                                 |
  | `tampered`    | a modified ciphertext             | ignored (`auth_failed`)                                                                 |
  | `wrong-key`   | the right key ID with a wrong key | ignored (`auth_failed`)                                                                 |
  | `check`       | a silent test                     | shows nothing; the app reports its self-test, which HA ignores for the unknown check ID |

- **Ignored pushes** appear in `dev/dev.py logs` with their reason, and in the dev menu's protocol ([Protocol](dev-app.md#protocol)).
- **Look:** `--title`, `--icon` and `--color` change the alarm.

## Testing failure paths

Each switch stays on until turned off, so turn it off after the test; `status` tells its state.

| Command                     | What it does                                                                               | Tests                                                             |
| --------------------------- | ------------------------------------------------------------------------------------------ | ----------------------------------------------------------------- |
| `dev/dev.py doze on`        | screen off, charger unplugged in software, Doze forced as after hours of idle time         | push priority; `off` resets battery and Doze and wakes the device |
| `dev/dev.py offline on`     | cuts Avertly alone off the network through a debugging firewall chain; pushes still arrive | reports that wait, the fallback notification                      |
| `dev/dev.py unreachable on` | disables Avertly, so no push reaches it; data, login and key stay                          | the fallback notification and "not delivered"                     |

- **Inside the app:** the dev menu's faults make HA unreachable or slow, reports fail and pushes late; "Run now" starts the self-test, key check, sound sync and a crash ([dev tools](dev-app.md#faults)).
- **In HA:** each device's "Send silent test" and "Renew key" buttons.

## Documentation

- **`dev/dev.py docs`** serves the site with live reload while editing; `--host` also for other devices on the network. It installs the site's dependencies when they changed. Restart it after changing `site/src/plugins/`, which it doesn't reload.
- **`dev/dev.py docs build`** builds into `site/dist`, checking links and diagrams; `docs preview` serves that build.
- **`dev/dev.py screenshots`** records the app's and HA's screens into `docs/user/screenshots/`; `app` or `ha` for one of them. `ha` runs a throwaway HA on port 8124 with the demo setup and needs Playwright ([CONTRIBUTING.md](../../../CONTRIBUTING.md#setup)). Check the diff before committing. How screenshots are made: [Documentation](documentation.md).

## Before committing

- **`dev/dev.py check`** runs everything CI runs: pre-commit on all files, the integration's tests, hassfest, the site's build, and Android lint, unit tests and both builds (the release build runs R8, which fails on missing keep rules). Files unknown to git are skipped by pre-commit; `git add -N .` includes them.
- **`dev/dev.py check --device emulator`** adds the [device tests](../app/tests.md#where-they-run). They clear the app's data, so never on a device in daily use.

## Generators and scripts

Outside `dev.py`, each generating files that are committed, except the images and clip for posts:

| Script                   | Generates                                                                                                       |
| ------------------------ | --------------------------------------------------------------------------------------------------------------- |
| `dev/alarm_sounds.py`    | the built-in alarm sounds (needs ffmpeg; the same ffmpeg gives the same files)                                  |
| `dev/alarm_colors.py`    | the app's alarm colors from HA's theme colors                                                                   |
| `dev/logo.py`            | the logo in all variants                                                                                        |
| `dev/og_images.py`       | the site's preview images in the alarm screen's style (needs `npm ci` in `site/`)                               |
| `dev/promo_media.py`     | images and a short clip for posts about Avertly, from the app's own screens, into `build/promo/` (needs ffmpeg) |
| `dev/release.py 1.1.0`   | a release pull request, whose merge publishes ([Releases](releases.md))                                         |
| `uv run dev/upstream.py` | a report of what may change upstream, also weekly in CI                                                         |
