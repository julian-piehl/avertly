# Versions and compatibility

How app and integration stay compatible across versions. The release flow will be described here too (phase 6).

## One version

App and integration share one version number and are released together ([development.md](development.md#distribution-and-ci)). Users still update them separately: the integration through the HA Marketplace, the app by installing the APK of the release. So for a while every combination happens: a new integration with an old app, and a new app with an old integration.

## Compatible in both directions

An app works with an older and with a newer integration, and an integration with an older and with a newer app. That is binding ([principles.md](principles.md)); breaking it is the exception below, never a shortcut.

- **The protocol only grows.** New fields are optional; nothing is renamed, removed or given a new meaning. A field that is no longer needed keeps being sent while supported versions still read it.
- **Unknown fields and message types are ignored** on both sides ([protocol.md](protocol.md#messages)).
- **Unknown values are tolerated, not only unknown fields.** A value from a newer version, e.g. a new level, must not fail the whole message, or an alarm could get lost. Every field with a fixed set of values says in [openapi.yaml](../../spec/openapi.yaml) how a reader treats one it does not know; a new field of this kind needs that too.
- **New behavior works without the other side.** The integration knows each phone's app version (registration and self-test) and sends something new only to apps that understand it; the app treats whatever the integration does not send as not available.
- **Tests:** each tolerated value has a test on the reading side. From version 1.0 on, the protocol examples of every release are kept in `spec/fixtures/compat/<version>/`, and both sides must still read them; that proves a new side reads an old one. The other direction, an old app reading new messages, cannot be tested without the old code: it rests on the rules above.

## How the app learns of versions

The app is rarely opened, so it learns of versions in the background: HA answers the [daily self-test report](android-app.md#self-test) with its integration version and the oldest app version it works with (`min_app_version`); the installation answer the app fetches when opened carries the same. The app compares them with its own version and its oldest supported integration version (`MIN_INTEGRATION_VERSION`) and remembers the result:

| Result              | When                                          | On the phone                                                                                                                                                    | In HA                                               |
| ------------------- | --------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------- |
| Compatible          | Same version, or HA older but still supported | nothing                                                                                                                                                         | nothing                                             |
| Update available    | HA runs a newer version                       | a notification once per version ("Updates" channel) and a card that can be closed per version; both open the release page                                       | nothing: the Marketplace announces HA's own updates |
| App too old         | The app is older than `min_app_version`       | a notification every day while it lasts ("Compatibility" channel, high importance) and a problem on the status card, both with the release page of HA's version | a repair issue for that phone                       |
| Integration too old | HA is older than `MIN_INTEGRATION_VERSION`    | the same, telling to update the integration in HA's Marketplace                                                                                                 | a repair issue for that phone                       |

- HA hears of it through the self-test check `compatible`, which becomes a repair issue like any failed check. That works with an older integration too, which shows checks it does not know with a generic text. When HA's answer changes the result, the app reports again at once instead of the next day.
- Until HA answered, the app counts as compatible.
- Releases are tagged `v` and the version; the release page is `…/releases/tag/v<version>` on the public GitHub mirror. There is no automatic update.

## When it breaks anyway

If a change cannot be made compatible, both sides must notice and say so, instead of failing silently:

- The integration names the oldest app version it works with (`MIN_APP_VERSION` in `const.py`), the app the oldest integration version (`MIN_INTEGRATION_VERSION`); a change that cannot stay compatible raises them in the same commit.
- A side that is too old for the other is shown as above, regularly and clearly, since alarms may not arrive.
- Alarms are still sent and received as far as possible. A version check never blocks or delays ringing ([principles.md](principles.md): never wait before ringing).
