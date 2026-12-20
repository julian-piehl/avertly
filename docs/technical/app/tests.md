# Tests

How the app is tested, from plain JVM tests to tests on a device. The rules every test follows are in the [core principles](../principles.md#tests); there is no fixed coverage percentage.

## Kinds of tests

- **Plain JVM tests** for logic without Android: crypto, push decisions, policies, login. Crypto is tested against the shared vectors in `spec/fixtures/`.
- **App tests** (`testing/AppTest`) run the real app on Robolectric, built by Hilt with test modules that replace only the Android Keystore, the clock, the stores and the network.
  - Behind the API sits `FakeHa`, the integration in memory, which also sends the pushes.
  - Tests act like Android and HA (a push, a notification tap, a lost connection, time passing) and check what the user and HA get.
  - Work queued in WorkManager runs as it would on the device.
- **Development build tests** (`src/testDebug`) cover the dev tools, which only the development build has ([dev tools](../development/dev-app.md#dev-tools)).
- **Device tests** (`src/androidTest`, base `testing/DeviceTest`) check what Robolectric only simulates, on an emulator or device: an emergency turns the screen on and shows the alarm screen over the lock screen, and it rings on the alarm stream at full volume with Do Not Disturb on and media muted.
  - The app is real except for the network: `FakeHa` stands behind the API, shared with the JVM tests through `src/sharedTest`.
  - Each test runs in its own process with the app's data cleared (AndroidX Test Orchestrator), so never on a device in daily use.

## Where they run

- **CI** runs Android lint and the JVM tests (`lintDebug testDebugUnitTest`).
- **Device tests** run locally with `dev/dev.py check --device emulator`, which uses the configured adb, since Gradle's connected tests only see WSL's adb. Before every release they run on the oldest and the newest supported Android version; not in CI.
