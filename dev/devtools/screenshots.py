"""Screenshots for the documentation site: the app's screens from Roborazzi, Home Assistant's from Playwright."""

import argparse
import shutil

from .common import ANDROID, COMPOSE, ROOT, add, run
from .ha import DEV_PASSWORD, DEV_USER, instance
from .ha_states import DEMO_PACKAGE, onboard, set_up_demo, wait_for_ha
from .stack import HA_CONFIG, UI_FILES

SCREENSHOTS = ROOT / "docs/user/screenshots"
# The throwaway instance of compose.yaml's ha-screenshots service
HA_SERVICE = [*COMPOSE, "--profile", "screenshots"]
HA_DIR = ROOT / "dev/ha-screenshots"
HA_URL = "http://localhost:8124"
HA_SCRIPT = ROOT / "dev/ha_screenshots.py"


APP_SCREENSHOTS = SCREENSHOTS / "app"
# Lossy at a quality that shows no difference: the alarm screen's gradients take 750 KB as PNG, 65 KB as WebP
WEBP_QUALITY = 90


def record_app() -> None:
    """Roborazzi writes the screens into docs/user/screenshots/app as PNG, which become WebP. The old ones go first,
    so a screen no longer recorded leaves no file behind.
    """
    # Imported here: dev.py runs in CI with Python's standard library only, and only recording needs Pillow
    from PIL import Image

    for old in [*APP_SCREENSHOTS.glob("*.png"), *APP_SCREENSHOTS.glob("*.webp")]:
        old.unlink()
    run(["./gradlew", ":app:recordRoborazziDebug", "--tests", "*DocsScreenshots*", "--rerun"], cwd=ANDROID)
    for png in APP_SCREENSHOTS.glob("*.png"):
        with Image.open(png) as image:
            image.convert("RGBA").save(png.with_suffix(".webp"), quality=WEBP_QUALITY, method=6)
        png.unlink()


def fresh_ha_config() -> None:
    """The throwaway instance's config: the dev HA's configuration.yaml and the demo package, nothing left over from
    an earlier run. HA's files belong to root, so a one-off container of its image deletes them.
    """
    HA_DIR.mkdir(exist_ok=True)
    run(
        [
            *HA_SERVICE,
            "run",
            "--rm",
            "-T",
            "--no-deps",
            "--entrypoint",
            "find",
            "ha-screenshots",
            "/config",
            "-mindepth",
            "1",
            "-maxdepth",
            "1",
            "!",
            "-name",
            "custom_components",
            "-exec",
            "rm",
            "-rf",
            "{}",
            "+",
        ]
    )
    shutil.copy(HA_CONFIG / "configuration.yaml", HA_DIR)
    for name in UI_FILES:
        (HA_DIR / name).write_text("[]\n")
    (HA_DIR / "packages").mkdir()
    (HA_DIR / "packages/demo.yaml").write_text(DEMO_PACKAGE, encoding="utf-8")


def record_ha() -> None:
    """Starts the throwaway instance with the demo setup, records it and removes the container again."""
    remove = [*HA_SERVICE, "rm", "--stop", "--force", "ha-screenshots"]
    # One left over from an aborted run
    run(remove)
    fresh_ha_config()
    run([*HA_SERVICE, "up", "-d", "--force-recreate", "ha-screenshots"])
    try:
        with instance(HA_URL):
            wait_for_ha(onboarded=False)
            set_up_demo(onboard())
        run(
            [
                "uv",
                "run",
                "--group",
                "screenshots",
                "python",
                str(HA_SCRIPT),
                HA_URL,
                DEV_USER,
                DEV_PASSWORD,
                str(SCREENSHOTS / "ha"),
            ]
        )
    finally:
        run(remove)


def cmd_screenshots(args: argparse.Namespace) -> None:
    if args.which in ("app", "all"):
        record_app()
    if args.which in ("ha", "all"):
        record_ha()
    print(f"Screenshots in {SCREENSHOTS.relative_to(ROOT)}; check the diff before committing")


def register(commands: argparse._SubParsersAction) -> None:
    screenshots = add(
        commands, "screenshots", cmd_screenshots, "record the app's and Home Assistant's screens for the docs"
    )
    screenshots.add_argument(
        "which",
        nargs="?",
        choices=["all", "app", "ha"],
        default="all",
        help="all (default); app: the app's screens, through Gradle; ha: Home Assistant's, in a throwaway instance on"
        " port 8124 with the demo setup, through Playwright (see CONTRIBUTING.md)",
    )
