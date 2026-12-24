"""Everything CI runs, and the device tests."""

import argparse
import re
import subprocess
import sys

from . import docs
from .android import APK, ORCHESTRATOR, TEST_RUNNER, adb, adb_command, adb_file
from .common import ANDROID, INTEGRATION, ROOT, DevError, add, run, tool_env

DEVICE_TEST_APK = ANDROID / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
DEVICE_TEST_TOOLS = ANDROID / "app/build/device-test-tools"
HASSFEST_IMAGE = "ghcr.io/home-assistant/hassfest"


def cmd_hassfest(_: argparse.Namespace) -> None:
    """HA's own validation of manifest, translations, services and icons.

    Copied into the container instead of mounted: on a CI runner the Docker host does not see the
    job's paths.
    """
    run(["docker", "pull", "--quiet", HASSFEST_IMAGE])
    container = subprocess.run(
        ["docker", "create", HASSFEST_IMAGE], capture_output=True, text=True, check=True
    ).stdout.strip()
    try:
        run(["docker", "cp", str(INTEGRATION.parent), f"{container}:/github/workspace/"])
        run(["docker", "start", "--attach", container])
    finally:
        subprocess.run(["docker", "rm", container], capture_output=True, check=False)


def cmd_check(args: argparse.Namespace) -> None:
    """What CI runs. New files must be known to git for pre-commit to check them."""
    untracked = subprocess.run(
        ["git", "ls-files", "--others", "--exclude-standard"], cwd=ROOT, capture_output=True, text=True, check=True
    ).stdout.split()
    if untracked:
        print(f"Note: {len(untracked)} untracked files are skipped by pre-commit; `git add -N .` includes them")
    run(["pre-commit", "run", "--all-files"])
    run(["uv", "run", "pytest"])
    cmd_hassfest(args)
    docs.build()
    # The release build runs R8, which fails on missing keep rules
    run(["./gradlew", "lintDebug", "testDebugUnitTest", "assembleDebug", "assembleRelease"], cwd=ANDROID)
    if args.device:
        device_tests()
    else:
        print("Device tests skipped; `dev/dev.py check --device emulator` runs them")


def device_tests() -> None:
    """The app's device tests with the configured adb, as Gradle's connected tests only see the WSL adb.

    Like those, the orchestrator runs each test in its own process with the app's data cleared.
    """
    run(["./gradlew", "assembleDebug", "assembleDebugAndroidTest", "deviceTestTools"], cwd=ANDROID)
    sdk = int(
        subprocess.run(
            adb_command("shell", "getprop", "ro.build.version.sdk"),
            capture_output=True,
            text=True,
            env=tool_env(),
            check=True,
        ).stdout
    )
    # Android 11+ hides other apps; Gradle installs the orchestrator queryable too
    queryable = ["--force-queryable"] if sdk >= 30 else []
    for tool in sorted(DEVICE_TEST_TOOLS.glob("*.apk")):
        adb("install", "-r", "-t", *queryable, adb_file(tool))
    adb("install", "-r", "-t", adb_file(APK))
    adb("install", "-r", "-t", adb_file(DEVICE_TEST_APK))
    instrument = (
        "CLASSPATH=$(pm path androidx.test.services) app_process / androidx.test.services.shellexecutor.ShellMain"
        f" am instrument -w -e targetInstrumentation {TEST_RUNNER} -e clearPackageData true {ORCHESTRATOR}"
    )
    print("$ adb shell am instrument …", file=sys.stderr)
    result = subprocess.run(
        adb_command("shell", instrument), capture_output=True, text=True, env=tool_env(), check=False
    )
    print(result.stdout.strip())
    # The reason when the run never started, e.g. "Killed" when the emulator ran out of memory
    if result.stderr.strip():
        print(result.stderr.strip(), file=sys.stderr)
    # am instrument exits 0 on failures too; an empty run fails as well
    passed = re.search(r"^OK \((\d+) tests?\)", result.stdout, re.MULTILINE)
    if not passed or passed.group(1) == "0":
        raise DevError(
            "device tests failed" if result.stdout.strip() else "device tests did not run; see the output above"
        )


def register(commands: argparse._SubParsersAction) -> None:
    add(commands, "hassfest", cmd_hassfest, "validate the integration with Home Assistant's hassfest (needs Docker)")
    check = add(commands, "check", cmd_check, "run everything CI runs; with --device also the device tests")
    # Not the shared option: no default device, as the tests clear the app's data there
    check.add_argument(
        "-d", "--device", help="also run the device tests there (emulator, phone, …); clears the app's data"
    )
    check.set_defaults(device_tests=True)
