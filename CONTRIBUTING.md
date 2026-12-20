# Contributing

How to set up Avertly for development. Outside contributions are not planned for now; this is for the maintainer and future helpers. The [core principles](docs/technical/principles.md) are binding; design and decisions live in [docs/technical/](docs/technical/README.md); AI assistants read [AGENTS.md](AGENTS.md).

The GitHub repository is a mirror: issues are welcome, pull requests are not merged. Avertly is licensed under [GPL-3.0](LICENSE) by its only copyright holder; code by others would remain theirs, so before accepting contributions a contributor agreement (CLA) has to be decided.

## Requirements

Development happens on Linux (WSL2 on Windows works). Install:

- [uv](https://docs.astral.sh/uv/) and [pre-commit](https://pre-commit.com/)
- Docker with Compose
- [Node.js](https://nodejs.org/) in the version of `site/.nvmrc`, for the documentation site, e.g. with [nvm](https://github.com/nvm-sh/nvm): `nvm install` in `site/`
- [ffmpeg](https://ffmpeg.org/) with libopus, for the integration's tests of own sounds and to regenerate the built-in alarm sounds (`dev/alarm_sounds.py`)
- Optional: Gitea's CLI [`gt`](https://gitea.com/gitea/cli), signed in to the Gitea instance, so `dev/release.py` opens the release pull request itself
- JDK 21, e.g. [Temurin](https://adoptium.net/), unpacked to `~/.local/jdks/`
- Android SDK [command-line tools](https://developer.android.com/studio#command-line-tools-only), unpacked to `~/Android/Sdk/cmdline-tools/latest/`

Then set the environment, e.g. in `~/.bashrc`:

```sh
export JAVA_HOME="$HOME/.local/jdks/jdk-21.<version>"
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
```

VS Code and its extensions run in non-interactive shells that skip the usual `~/.bashrc`, so also point Gradle at the SDK in the git-ignored `android/local.properties`; the Kotlin extension needs it to import the project:

```sh
echo "sdk.dir=$HOME/Android/Sdk" > android/local.properties
```

On WSL2, keep the SDK inside WSL. Android Studio on Windows is only used for the emulator, device connection and Compose previews.

## Setup

```sh
pre-commit install          # formatting and commit message hooks
uv sync                     # Python environment in .venv
cp dev/.env.example dev/.env   # settings for dev/dev.py, git-ignored
```

Only for recording Home Assistant's screens for the documentation site: Playwright with its browser and the system libraries the browser needs (`sudo` for those, through apt on Debian and Ubuntu). CI does not need it, so it is not in the default `uv sync`; `uv run --group screenshots` installs it when used:

```sh
uv run --group screenshots playwright install --with-deps chromium-headless-shell
```

## Everyday commands

`dev/dev.py` wraps the repeated steps; run it from the repository root. `dev/dev.py --help` lists everything, `dev/dev.py <command> --help` explains a command. A new command goes into the module of its area in `dev/devtools/` and is registered in its `register` function.

| Task                                                                     | Command                                                                                                                                                                                                                                      |
| ------------------------------------------------------------------------ | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Everything CI runs                                                       | `dev/dev.py check`                                                                                                                                                                                                                           |
| Plus the device tests on the emulator                                    | `dev/dev.py check --device emulator` (clears the app's data there)                                                                                                                                                                           |
| Validate the integration like HA does                                    | `dev/dev.py hassfest` (needs Docker)                                                                                                                                                                                                         |
| Start / stop the dev stack                                               | `dev/dev.py up` / `dev/dev.py down`                                                                                                                                                                                                          |
| Restart Home Assistant after changes                                     | `dev/dev.py restart`                                                                                                                                                                                                                         |
| Restart it on every integration change                                   | `dev/dev.py watch`                                                                                                                                                                                                                           |
| Home Assistant log lines about Avertly                                   | `dev/dev.py ha-logs`                                                                                                                                                                                                                         |
| Fresh Home Assistant, onboarded, Avertly not set up                      | `dev/dev.py ha-reset --empty`; login `admin` / `admin`; the instance before is saved as `before-reset-<time>`                                                                                                                                |
| Fresh Home Assistant with a demo setup                                   | `dev/dev.py ha-reset --demo`: Avertly with four alarm types, two people, switches standing in for sensors and an automation                                                                                                                  |
| Save / restore a Home Assistant instance                                 | `dev/dev.py ha-save <name>` / `dev/dev.py ha-restore <name>`; kept in `dev/ha-states/`, git-ignored                                                                                                                                          |
| Documentation site with live reload while editing                        | `dev/dev.py docs`; `--host` also for other devices; installs the site's dependencies when they changed; restart it after changing `site/src/plugins/`, which it does not reload (the restart also drops pages rendered with the old plugins) |
| Build the documentation site, checking links and diagrams                | `dev/dev.py docs build`; `dev/dev.py docs preview` serves the build                                                                                                                                                                          |
| Record the app's and Home Assistant's screens for the documentation site | `dev/dev.py screenshots`; `app` or `ha` for one of them; into `docs/user/screenshots/`, check the diff before committing. `ha` runs a throwaway HA on port 8124 and needs Playwright (above)                                                 |
| Build, install and start the development build "Avertly Dev"             | `dev/dev.py install`; `--fresh` resets key, data and permissions like a first install; installs next to the app ([development/dev-app.md](docs/technical/development/dev-app.md))                                                            |
| Test the shrunk release build (R8)                                       | `dev/dev.py install --release`; signed with the debug key, never for publishing                                                                                                                                                              |
| Call the integration API like the app                                    | `dev/dev.py api get installations/<id>`; keys and codes in replies are redacted                                                                                                                                                              |
| App logs (pushes, failures, crashes)                                     | `dev/dev.py logs`                                                                                                                                                                                                                            |
| Trigger / end an alarm through HA                                        | `dev/dev.py trigger "Fire"` / `dev/dev.py end`                                                                                                                                                                                               |
| Send a test push straight to the app                                     | `dev/dev.py push <kind>`                                                                                                                                                                                                                     |
| Force Doze, as after hours of idle time                                  | `dev/dev.py doze on` / `dev/dev.py doze off`                                                                                                                                                                                                 |
| Avertly without network, pushes still arriving (fallback notification)   | `dev/dev.py offline on` / `dev/dev.py offline off`                                                                                                                                                                                           |
| Avertly not reached at all, data and login kept (fallback notification)  | `dev/dev.py unreachable on` / `dev/dev.py unreachable off`                                                                                                                                                                                   |
| Regenerate the built-in alarm sounds                                     | `dev/alarm_sounds.py` (needs ffmpeg; same ffmpeg, same files)                                                                                                                                                                                |
| Regenerate the logo in all variants                                      | `dev/logo.py`                                                                                                                                                                                                                                |
| Prepare a release (pull request; its merge publishes)                    | `dev/release.py 1.1.0` or `dev/release.py 1.1.0-beta.1`                                                                                                                                                                                      |
| Check what may change upstream (also weekly in CI)                       | `uv run dev/upstream.py`                                                                                                                                                                                                                     |

Settings in `dev/.env`:

| Variable                                 | For                                                                                                                                                                                                                                                                                                                                              |
| ---------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `AVERTLY_HA_URL`                         | `trigger`, `end`, `api`, `push`; defaults to <http://localhost:8123>                                                                                                                                                                                                                                                                             |
| `AVERTLY_HA_USER`, `AVERTLY_HA_PASSWORD` | `trigger`, `end`, `api`, `push`; user the device signed in as, by default the `admin` / `admin` of the instances `ha-reset` sets up. The API answers only logins through the app, so all commands sign in the same way (login flow with the app's client ID and PKCE) and revoke the login afterwards; users with a second factor cannot be used |
| `AVERTLY_INSTALLATION`                   | `push`; the installation ID from the app's bug report (About › Report a problem, `installation_id`); the key is read from the dev HA's storage, since the API hands each key out only once                                                                                                                                                       |
| `AVERTLY_ADB`                            | Optional adb binary, e.g. Windows' `adb.exe` to reach an emulator running on Windows                                                                                                                                                                                                                                                             |
| `AVERTLY_DEVICE`                         | Optional default for `-d`: `phone`, `emulator`, or part of a serial or model                                                                                                                                                                                                                                                                     |

`watch` polls the integration's files every second and restarts Home Assistant 2 seconds after the last change, since HA loads code and translations only at startup. `logs` and `ha-logs` print once and exit; `--follow` keeps following until Ctrl+C, which only works in a normal terminal, not in Claude Code's `!` prompt.

With several devices connected, `install`, `logs` and `push` take `-d phone`, `-d emulator`, or part of a serial or model from `dev/dev.py devices` (e.g. `-d SM_S938`). `AVERTLY_DEVICE` in `dev/.env` sets the default; `ANDROID_SERIAL` still works for any adb call. A device on wireless debugging may be listed twice, by IP and by its stable mDNS name (`adb-<serial>-….\_adb-tls-connect.\_tcp`); `-d` treats both as one device. After pairing, Windows' adb usually finds the device by itself, so `connect` is only needed when it doesn't.

`push` builds encrypted envelopes with the integration's crypto module and broadcasts them over adb, bypassing Home Assistant, the Companion app and FCM. That separates "does the app react correctly?" from "does the push arrive?"; each kind (`alarm`, `info`, `delayed`, `old`, `ended`, `after-ended`, `replay`, `future`, `tampered`, `wrong-key`) checks one rule from [system/protocol.md](docs/technical/system/protocol.md). Ignored pushes appear in `dev/dev.py logs` with their reason.

The dev stack serves:

- Home Assistant at <http://localhost:8123> with a copy of `custom_components/avertly` that `up` and `restart` refresh; its version names the commit (`1.1.0+dev.a1b2c3d`, `.dirty` with uncommitted changes), as the app's dev builds do
- Scalar (API docs for `spec/openapi.yaml`) at <http://localhost:8080>
- Prism (mock API) at <http://localhost:4010>

Scalar and Prism read the spec only at start: after changing `spec/openapi.yaml`, run `docker compose -f dev/compose.yaml up -d --force-recreate scalar prism`.

## Testing on a device

The device reaches the dev Home Assistant through the PC's address on the local network; Docker Desktop publishes the container ports there.

1. `dev/dev.py up` and finish Home Assistant's onboarding at <http://localhost:8123> once, or let `dev/dev.py ha-reset --empty` do it (`admin` / `admin`).
2. Find the PC's address on the local network (Windows: `ipconfig`, the Wi-Fi or Ethernet IPv4 address). A fixed DHCP lease in the router keeps it stable.
3. On the device (same network), add the dev instance as an additional server in the Companion app: `http://<pc-address>:8123`.
4. Connect for installing and logs: on the device, enable Developer options (tap Build number 7 times) and Wireless debugging; Xiaomi additionally needs "Install via USB" and "USB debugging (Security settings)". Then `dev/dev.py pair <ip:pairing-port>` with the shown code, and `dev/dev.py connect <ip:port>`.
5. `dev/dev.py install`.
6. In Home Assistant, add the Avertly integration (Settings › Devices & services).
7. In the Avertly app, go through the setup with `http://<pc-address>:8123`: sign in, pair and fix every item in the permission list. For `push`, put the installation ID from the bug report (About › Report a problem) into `dev/.env` as `AVERTLY_INSTALLATION`.
8. Trigger an alarm: `dev/dev.py trigger "Fire"`, or Developer tools › Actions › `avertly.trigger`.

The emulator only shows alarms full screen while locked: press its power button (`Ctrl+P`) and set a screen lock if there is none.

## Commits

Conventional Commits with fixed scopes, checked by the commit-msg hook; see [development/conventions.md](docs/technical/development/conventions.md#commits).
