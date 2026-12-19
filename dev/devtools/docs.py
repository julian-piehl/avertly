"""The documentation site in site/."""

import argparse

from .common import ANDROID, ROOT, add, run

SCREENSHOTS = ROOT / "docs/user/screenshots/app"


def cmd_screenshots(_: argparse.Namespace) -> None:
    """Records the app's screens for the docs; Roborazzi writes them straight into the site."""
    run(["./gradlew", ":app:recordRoborazziDebug", "--tests", "*DocsScreenshots*", "--rerun"], cwd=ANDROID)
    print(f"Screenshots in {SCREENSHOTS.relative_to(ROOT)}; check the diff before committing")


def register(commands: argparse._SubParsersAction) -> None:
    add(commands, "screenshots", cmd_screenshots, "record the app's screens for the documentation site")
