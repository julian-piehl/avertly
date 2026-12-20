# Android app

How the Android app is built: its stack, languages, colors and the licenses page. How it receives and shows alarms is in [Alarming](alarming.md), its screens in [Screens](screens.md), its tests in [Tests](tests.md).

## Stack

Kotlin with Jetpack Compose, one Gradle module, MVVM with the packages `ui`, `domain` and `data`.

- **Package** `de.rimuru.avertly`; every build but the release is the [development build](../development/dev-app.md) `de.rimuru.avertly.dev`.
- **Android versions:** minimum Android 8 (minSdk 26), targetSdk 37, compileSdk 37.2, which the Compose BOM requires.

| Area                 | Choice                                                                                                      |
| -------------------- | ----------------------------------------------------------------------------------------------------------- |
| Dependency injection | Hilt                                                                                                        |
| Networking           | OkHttp + Retrofit, kotlinx.serialization                                                                    |
| Crypto               | AES-GCM via javax.crypto                                                                                    |
| Storage              | DataStore + Tink + Android Keystore                                                                         |
| Background work      | WorkManager                                                                                                 |
| UI                   | Compose with Material 3; a small back stack of its own for the few pages                                    |
| Tests                | JUnit, kotlinx-coroutines-test, Turbine, Robolectric, Compose UI tests, Hilt testing, MockWebServer         |
| Data models          | Written by hand after `spec/openapi.yaml`, checked against `spec/fixtures/examples.json`; API calls by hand |

## Languages

- **English, German and Polish,** each a `values-<language>/strings.xml`. The build derives the list from these folders (also as `BuildConfig.LANGUAGES`), keeps libraries' texts in only these languages, so no screen mixes them, and generates Android's locale config.
- **Settings › Language** (Android 13+) shows the language in use, or "like the device", and opens a sheet with "like the device" and each language by its own name. The choice goes to Android's per-app language setting (`LocaleManager`), which therefore always shows the same.
- **Older Android** has no per-app language: the row is hidden and the app follows the device.
- **Beyond about 8 languages** the sheet gets too long; then a full page with a search replaces it.
- **Trying a language:** `adb shell cmd locale set-app-locales de.rimuru.avertly.dev --locales pl`.

## Colors

- **Dark mode** follows the system setting, without a switch of its own.
- **Avertly's own palette** on every device, not the wallpaper's (Material You). **Why:** screens look like the docs' screenshots everywhere, and no wallpaper can tint a state red, since red marks problems and emergencies only.
- **A calm blue:** Material's standard scheme from a blue, as Android would derive it from a blue wallpaper, far from every alarm color and from the development build's purple marks.
- **Generated:** `site/scripts/palette.mjs` builds it with Material's color utilities for light and dark, as `ui/theme/Palette.kt` and the site's `palette.css`, so app and site share it. Change it there and run `npm run palette` in `site/`; never edit its outputs.

## Licenses of bundled libraries

About shows the GPL notice (copyright, no warranty, link to the license), the source code on the public GitHub mirror (`SOURCE_URL` in `app/build.gradle.kts`) and every bundled library with its version and license. A tap on a license opens its full text in a sheet, readable offline.

- **Generated at build time** by AboutLibraries from the Gradle dependencies, in offline mode, so builds need no network and come out the same every time. License texts therefore come from the repository:
  - `android/app/config/licenses/`: one JSON file per license, named after its SPDX ID in lower case, with `hash` (the SPDX ID), `name`, `url` and `content`; the content has one paragraph per line, so it flows on a device;
  - `android/app/config/libraries/`: entries for what is bundled without a Gradle dependency (the Material Symbols icons).
- **Checked:** `LicenseTextsTest` fails when a library has no license or a license has no text, e.g. after a dependency with a new license came in.
- **Adding a license:** take its text verbatim from SPDX (`https://raw.githubusercontent.com/spdx/license-list-data/main/text/<SPDX-ID>.txt`, already one paragraph per line) as `content` of a new file in `config/licenses/`, with the SPDX ID as `hash`. A license whose text carries the author's copyright (BSD, MIT) comes from the library's own license file instead, with only its line breaks joined, because SPDX has a template there. Then rebuild and run the test.
