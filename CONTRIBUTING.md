# Contributing

How to set up Avertly for development. Outside contributions are not planned for now; this is for the maintainer and future helpers. Design and decisions live in [docs/technical/](docs/technical/README.md); AI assistants read [AGENTS.md](AGENTS.md).

## Requirements

Development happens on Linux (WSL2 on Windows works). Install:

- [uv](https://docs.astral.sh/uv/) and [pre-commit](https://pre-commit.com/)
- Docker with Compose
- JDK 21, e.g. [Temurin](https://adoptium.net/), unpacked to `~/.local/jdks/`
- Android SDK [command-line tools](https://developer.android.com/studio#command-line-tools-only), unpacked to `~/Android/Sdk/cmdline-tools/latest/`

Then set the environment, e.g. in `~/.bashrc`:

```sh
export JAVA_HOME="$HOME/.local/jdks/jdk-21.<version>"
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
```

On WSL2, keep the SDK inside WSL. Android Studio on Windows is only used for the emulator, device connection and Compose previews.

## Setup

```sh
pre-commit install          # formatting and commit message hooks
uv sync                     # Python environment in .venv
```

## Everyday commands

| Task                    | Command                                                   |
| ----------------------- | --------------------------------------------------------- |
| Integration tests       | `uv run pytest`                                           |
| App build and unit test | `cd android && ./gradlew assembleDebug testDebugUnitTest` |
| Format and lint         | `pre-commit run --all-files`                              |
| Dev stack               | `docker compose -f dev/compose.yaml up -d`                |
| Stop dev stack          | `docker compose -f dev/compose.yaml down`                 |

The dev stack serves:

- Home Assistant at <http://localhost:8123> with `custom_components/avertly` mounted; restart the container after code changes
- Scalar (API docs for `spec/openapi.yaml`) at <http://localhost:8080>
- Prism (mock API) at <http://localhost:4010>

Scalar and Prism read the spec only at start: after changing `spec/openapi.yaml`, run `docker compose -f dev/compose.yaml up -d --force-recreate scalar prism`.

## Commits

Conventional Commits with fixed scopes (`app`, `integration`, `protocol`, `ci`, `deps`, `dev`); the commit-msg hook checks them. See [docs/technical/development.md](docs/technical/development.md#commits).
