# Contributing

How to get started developing Avertly: what to install, how to set up the environment, which commands you use every day, and how to test on a device.

## Before you start

- **No outside contributions yet:** this is for the maintainer and future helpers. The GitHub repository is a mirror: issues are welcome, pull requests are not merged. Avertly is licensed under [GPL-3.0](LICENSE) by its only copyright holder; code by others would remain theirs, so a contributor agreement (CLA) has to be decided before accepting contributions.
- **Binding:** the [core principles](docs/technical/principles.md) and the [security rules](docs/technical/security.md).
- **How Avertly is built and why:** [docs/technical/](docs/technical/README.md), whose start page says which pages to read for a task. AI assistants start with [AGENTS.md](AGENTS.md).

## Requirements

Development happens on Linux; WSL2 on Windows works. Install:

- [uv](https://docs.astral.sh/uv/) and [pre-commit](https://pre-commit.com/)
- Docker with Compose
- [Node.js](https://nodejs.org/) in the version of `site/.nvmrc`, for the documentation site, e.g. with [nvm](https://github.com/nvm-sh/nvm): `nvm install` in `site/`
- [ffmpeg](https://ffmpeg.org/) with libopus, for the integration's tests of own sounds and to regenerate the built-in alarm sounds
- JDK 21, e.g. [Temurin](https://adoptium.net/), unpacked to `~/.local/jdks/`
- Android SDK [command-line tools](https://developer.android.com/studio#command-line-tools-only), unpacked to `~/Android/Sdk/cmdline-tools/latest/`
- Optional: Gitea's CLI [`gt`](https://gitea.com/gitea/cli), signed in to the Gitea instance, so `dev/release.py` opens the release pull request itself

## Environment

Set the environment, e.g. in `~/.bashrc`:

```sh
export JAVA_HOME="$HOME/.local/jdks/jdk-21.<version>"
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
```

- **Shells that skip `~/.bashrc`** (VS Code's extensions, some tools) lack Java and the SDK. Point Gradle at the SDK in the git-ignored `android/local.properties`, which the Kotlin extension also needs to import the project:

  ```sh
  echo "sdk.dir=$HOME/Android/Sdk" > android/local.properties
  ```

  pre-commit's ktfmt needs Java on the path there: prefix `PATH=$(echo ~/.local/jdks/jdk-21*/bin):$PATH`.

- **On WSL2** keep the SDK inside WSL. Android Studio on Windows is only used for the emulator, device connection and Compose previews ([why](docs/technical/development/README.md#build)).

## Setup

```sh
pre-commit install             # formatting and commit message hooks
uv sync                        # Python environment in .venv
cp dev/.env.example dev/.env   # settings for dev/dev.py, git-ignored
dev/dev.py check               # everything CI runs, to see that all works
```

Only for recording Home Assistant's screens for the docs: Playwright with its browser and the system libraries the browser needs (`sudo` for those, through apt on Debian and Ubuntu). CI doesn't need it, so it is not in the default `uv sync`:

```sh
uv run --group screenshots playwright install --with-deps chromium-headless-shell
```

## Commands

`dev/dev.py` wraps the repeated steps; run it from the repository root. `dev/dev.py --help` lists every command, `dev/dev.py <command> --help` its options. Which command serves which task, what it needs and what it changes: [Dev commands](docs/technical/development/dev-commands.md).

| Task                                               | Command                                                           |
| -------------------------------------------------- | ----------------------------------------------------------------- |
| Everything CI runs                                 | `dev/dev.py check`, plus `--device emulator` for the device tests |
| Start / stop the dev stack                         | `dev/dev.py up` / `dev/dev.py down`                               |
| Restart Home Assistant on every integration change | `dev/dev.py watch`                                                |
| Home Assistant log lines about Avertly             | `dev/dev.py ha-logs`                                              |
| Fresh Home Assistant, empty or with a demo setup   | `dev/dev.py ha-reset --empty` / `--demo` (`admin` / `admin`)      |
| Build, install and start "Avertly Dev"             | `dev/dev.py install`                                              |
| App logs                                           | `dev/dev.py logs`                                                 |
| Trigger / end an alarm through Home Assistant      | `dev/dev.py trigger "Fire"` / `dev/dev.py end`                    |
| Send a test push straight to the app               | `dev/dev.py push alarm`                                           |
| Documentation site with live reload                | `dev/dev.py docs`                                                 |
| Screenshots for the documentation                  | `dev/dev.py screenshots`                                          |
| Prepare a release                                  | `dev/release.py 1.1.0`                                            |

Settings in `dev/.env`:

| Variable                                 | For                                                                                                                                                                               |
| ---------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `AVERTLY_HA_URL`                         | `trigger`, `end`, `api`, `push`; defaults to `http://localhost:8123`                                                                                                              |
| `AVERTLY_HA_USER`, `AVERTLY_HA_PASSWORD` | `trigger`, `end`, `api`, `push`; the user the device signed in as, by default the `admin` / `admin` of the instances `ha-reset` sets up; users with a second factor can't be used |
| `AVERTLY_INSTALLATION`                   | `push`; the installation ID from the app's bug report (About › Report a problem, `installation_id`)                                                                               |
| `AVERTLY_ADB`                            | Optional adb binary, e.g. Windows' `adb.exe` to reach an emulator running on Windows                                                                                              |
| `AVERTLY_DEVICE`                         | Optional default for `-d`: `phone`, `emulator`, or part of a serial or model                                                                                                      |

## Testing on a device

The device reaches the dev Home Assistant through the PC's address on the local network; Docker Desktop publishes the container ports there.

1. `dev/dev.py up`, then `dev/dev.py ha-reset --empty` for a fresh, onboarded Home Assistant (`admin` / `admin`) at `http://localhost:8123`.
2. Find the PC's address on the local network (Windows: `ipconfig`, the Wi-Fi or Ethernet IPv4 address). A fixed DHCP lease in the router keeps it stable.
3. On the device (same network), add the dev instance as an additional server in the Companion app: `http://<pc-address>:8123`.
4. Connect for installing and logs: on the device, turn on Developer options (tap Build number 7 times) and Wireless debugging; Xiaomi also needs "Install via USB" and "USB debugging (Security settings)". Then `dev/dev.py pair <ip:pairing-port>` with the shown code, and `dev/dev.py connect <ip:port>`.
5. `dev/dev.py install`.
6. In Home Assistant, add the Avertly integration (**Settings › Devices & services**).
7. In the app, go through the setup with `http://<pc-address>:8123`: sign in, pair and fix every item in the permission list. For `push`, put the installation ID from the bug report (**About › Report a problem**) into `dev/.env` as `AVERTLY_INSTALLATION`.
8. Trigger an alarm: `dev/dev.py trigger "Fire"`.

The emulator only shows alarms full screen while locked: press its power button (`Ctrl+P`) and set a screen lock if there is none.

## Making a change

- **Discuss first** for larger or hard-to-reverse changes.
- **Spec first:** change `spec/openapi.yaml` before API code on either side.
- **Docs in the same commit:** every change keeps all docs true ([Documentation](docs/technical/development/documentation.md#keeping-docs-true)).
- **Conventions** for formatting, code comments and UI texts: [Conventions](docs/technical/development/conventions.md).
- **Before committing:** `dev/dev.py check`. pre-commit skips files unknown to git; `git add -N .` includes them.
- **Commits:** Conventional Commits with fixed scopes, checked by the commit-msg hook ([commits](docs/technical/development/conventions.md#commits)).
