# Tests

- Rules in [../principles.md](../principles.md#tests); no fixed coverage percentage.
- **Plain JVM tests** for logic without Android: crypto, push decisions, policies, login.
- **App tests** (`testing/AppTest`) run the real app on Robolectric, built by Hilt with test modules that replace only the Android Keystore, the clock, the stores and the network. Behind the API sits `FakeHa`, the integration in memory, which also sends the pushes. Tests act like Android and HA (push, notification tap, lost connection, time) and check what the user and HA get; work queued in WorkManager runs as it would on the device.
- **Device tests** (`src/androidTest`, base `testing/DeviceTest`) check what Robolectric only simulates, on an emulator or device: an emergency turns the screen on and shows the alarm screen over the lock screen, and it rings on the alarm stream at full volume with Do Not Disturb on and media muted. The app is real except for the network: `FakeHa` stands behind the API (shared with the JVM tests through `src/sharedTest`). Each test runs in its own process with the app's data cleared (AndroidX Test Orchestrator). `dev/dev.py check --device emulator` runs them with the configured adb, as Gradle's connected tests only see the WSL adb; locally and before every release on the oldest and the newest supported Android version, not in CI. They clear the app's data, so not on a device in daily use.
- CI runs lint and the JVM unit tests.
- Crypto is tested against the shared vectors in `spec/fixtures/`.
