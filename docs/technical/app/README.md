# Android app

Kotlin with Jetpack Compose. Package `de.rimuru.avertly` (the development build `de.rimuru.avertly.dev`, [../development/dev-app.md](../development/dev-app.md)), minimum Android 8 (minSdk 26), compileSdk 37.2 (the Compose BOM requires 37.1+), targetSdk 37. One Gradle module, MVVM, packages `ui`, `domain` and `data`.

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

- **Languages:** English, German and Polish. Each is a `values-<language>/strings.xml`; the build derives the list from these folders (also as `BuildConfig.LANGUAGES` for the sheet), keeps libraries' texts in only these languages (no screen mixes them) and generates Android's locale config. Settings › Language (Android 13+) shows the language in use, with "like the device" when none is chosen, and opens a sheet with "like the device" and each language by its own name; the choice goes to Android's per-app language setting (`LocaleManager`), which therefore always shows the same. Older Android has no per-app language, so the row is hidden there and the app follows the device. Beyond about 8 languages the sheet gets too long: then a full page with a search replaces it. For tests: `adb shell cmd locale set-app-locales de.rimuru.avertly.dev --locales pl`.
- **Dark mode** follows the system setting, without a manual switch.
- **Colors:** Avertly's own palette on every device, not the wallpaper's (Material You): screens look like the docs' screenshots everywhere, and no wallpaper can tint a state red, as red marks problems and emergencies only. It is Material's standard scheme from a calm blue, as Android would derive it from a blue wallpaper, far from every alarm color and from the development build's purple marks. `site/scripts/palette.mjs` generates it with Material's color utilities for light and dark, as `ui/theme/Palette.kt` and the site's `palette.css`, so app and site share it; change it there and run `npm run palette` in `site/`, never edit its outputs.
- Behavior of levels, sound, vibration and login: see [../architecture.md](../architecture.md).

## Licenses of bundled libraries

The app's licenses page is generated at build time by AboutLibraries from the Gradle dependencies, in offline mode: builds need no network and come out the same every time. License texts therefore come from the repository, not from the plugin's download:

- `android/app/config/licenses/` holds one JSON file per license, named after its SPDX ID in lower case, with `hash` (the SPDX ID), `name`, `url` and `content`. The content has one paragraph per line, so it flows on a device.
- `android/app/config/libraries/` holds entries for what is bundled without a Gradle dependency (the Material Symbols icons).
- `LicenseTextsTest` fails when a library has no license or a license has no text, e.g. after a dependency with a new license came in.

To add a license, take its text verbatim from SPDX (`https://raw.githubusercontent.com/spdx/license-list-data/main/text/<SPDX-ID>.txt`, already one paragraph per line) and add it as `content` of a new file in `config/licenses/`, with the SPDX ID as `hash`. A license whose text carries the author's copyright (BSD, MIT) is taken from the library's own license file instead, with only its line breaks joined, because SPDX has a template there. Then rebuild and run the test.

- **Licenses:** About shows the GPL notice (copyright, no warranty, link to the license), the source code on the public GitHub mirror (`SOURCE_URL` in `app/build.gradle.kts`) and every bundled library with its version and license as chips; a tap opens a sheet with the full license text, readable offline, title and text centered like in the Companion app; the bundled license texts hold one paragraph per line so they flow on a device (Apache 2.0 verbatim from SPDX's license-list-data, which the AboutLibraries plugin would download too; BSD from protobuf with only its line breaks joined, as it carries protobuf's copyright). The list is generated at build time by AboutLibraries in offline mode; license texts the build cannot download come from `android/app/config/licenses/`, entries without a Gradle dependency (Material Symbols) from `config/libraries/`. A new dependency under another license needs its text there.
