# Technical documentation

How Avertly is designed and built, and why: for contributors and AI assistants. Each page covers one topic; read the ones your task touches, and change them in the same commit as the code or decision they describe.

## Binding for every change

| Page                             | Read it                                                       |
| -------------------------------- | ------------------------------------------------------------- |
| [Core principles](principles.md) | before any work: what Avertly values and how we work          |
| [Security](security.md)          | before any change: the security rules for app and integration |

## The system

| Page                                 | Read it when you change                                                          |
| ------------------------------------ | -------------------------------------------------------------------------------- |
| [Architecture](architecture.md)      | anything at all, first: the two parts and the path of an alarm                   |
| [Alarms](system/alarms.md)           | levels, ringing, the alarm's look, acknowledging or ending                       |
| [Sounds](system/sounds.md)           | built-in or own sounds, on either side                                           |
| [Reliability](system/reliability.md) | the self-test, the fallback notification, the silent test, health, repair issues |
| [Login and pairing](system/login.md) | login, addresses, the home network, the setup flow, pairing                      |
| [Protocol](system/protocol.md)       | pushes, the envelope, messages, keys, the API                                    |
| [Bug reports](system/bug-reports.md) | the app's report, the integration's history, issues                              |

## Home Assistant integration

| Page                                                       | Read it when you change                                                            |
| ---------------------------------------------------------- | ---------------------------------------------------------------------------------- |
| [Overview](integration/README.md)                          | the integration at all: building blocks, recipients, devices with the app, sending |
| [Alarm types](integration/alarm-types.md)                  | the alarm type subentry, its form and its siren                                    |
| [Actions, triggers and events](integration/automations.md) | actions, triggers, conditions or events                                            |
| [Devices and entities](integration/entities.md)            | devices, entities or the logbook                                                   |
| [Data](integration/data.md)                                | stored alarms and installations, diagnostics, the storage folder                   |

## Android app

| Page                                      | Read it when you change                                                    |
| ----------------------------------------- | -------------------------------------------------------------------------- |
| [Overview](app/README.md)                 | the app at all: stack, languages, colors, licenses                         |
| [Receiving and alarming](app/alarming.md) | the push receiver, ringing, the alarm screen, notifications, reports to HA |
| [Screens](app/screens.md)                 | the home screen and status card, history, settings, fixes, the account     |
| [Tests](app/tests.md)                     | the app's tests                                                            |

## Development

| Page                                             | Read it when you                                                               |
| ------------------------------------------------ | ------------------------------------------------------------------------------ |
| [Overview](development/README.md)                | start: repository layout and build                                             |
| [Dev commands](development/dev-commands.md)      | use `dev/dev.py`: which command for which task, what it needs and changes      |
| [Development build](development/dev-app.md)      | work on the app: the development build and its dev tools                       |
| [Conventions](development/conventions.md)        | write code, commits or UI texts: language, formatting, commits, comments, logo |
| [Documentation](development/documentation.md)    | write docs: where docs live, how to write and check them                       |
| [Documentation site](development/site.md)        | work on the site: navigation, look, home page, deployment                      |
| [Releases and versions](development/releases.md) | release, or touch compatibility between app and integration                    |
| [CI and dependencies](development/ci.md)         | change CI or update dependencies                                               |

## Planning

[Roadmap](planning/README.md): what waits for others, the open checks, larger features for later and the template for designing one. [Ideas](planning/ideas.md) collects smaller ideas. Planning pages are not listed on the site.
