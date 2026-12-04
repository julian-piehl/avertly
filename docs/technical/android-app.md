# Android app

Kotlin with Jetpack Compose. Package `de.rimuru.avertly`, minimum Android 8 (minSdk 26), compileSdk 37.2 (the Compose BOM requires 37.1+), targetSdk 37. One Gradle module, MVVM, packages `ui`, `domain` and `data`.

| Area                 | Choice                                                                                                      |
| -------------------- | ----------------------------------------------------------------------------------------------------------- |
| Dependency injection | Hilt                                                                                                        |
| Networking           | OkHttp + Retrofit, kotlinx.serialization                                                                    |
| Crypto               | AES-GCM via javax.crypto                                                                                    |
| Storage              | DataStore + Tink + Android Keystore                                                                         |
| Background work      | WorkManager                                                                                                 |
| UI                   | Compose with Material 3 and Navigation                                                                      |
| Tests                | JUnit, MockK, Turbine, Compose testing                                                                      |
| Data models          | Written by hand after `spec/openapi.yaml`, checked against `spec/fixtures/examples.json`; API calls by hand |

- **Languages:** English and German, more later.
- **No alarm history** in version 1.
- Behavior of levels, sound, vibration and login: see [architecture.md](architecture.md).

## Tests

- Cover a lot from the start; critical parts completely.
- Tests must not slow development down and must not test the same thing twice. No fixed coverage percentage.
- CI runs emulator tests on the oldest and the newest supported Android version.
- Crypto is tested against the shared vectors in `spec/fixtures/`.
