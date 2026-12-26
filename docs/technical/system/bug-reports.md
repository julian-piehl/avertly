# Bug reports

How a problem gets from the device to a GitHub issue: the app's report, the history the integration keeps for it, the issue form and reading stack traces. What a report may contain is in [security](../security.md#bug-reports).

## In the app

_Report a problem_ in About, always visible: one report with everything needed to find a bug, fit for a public issue.

- **Two parts:**
  - **Bug form:** _Open the bug form_ works at once and opens GitHub's bug form with a summary filled in through the link's `summary` field: app, integration and Home Assistant version as last heard from HA, device, Android, crashes and exits by Android in the last 7 days, failed checks. All of it comes from the device, so it waits for nothing.
  - **In the browser, not the GitHub app:** the form opens in a Custom Tab of the browser (`openInBrowser` in `ui/common/Links.kt`), since the GitHub app takes github.com links but shows neither issue forms nor the link's filled-in fields: it offers its own choice of templates and then hands over to the browser anyway. Other links open as usual. **Once the GitHub app shows issue forms with their fields itself,** the form goes back to `openUrl`, so it opens there.
  - **Report file,** optional: _Save report_ (Android's file picker, `avertly-report-<date>.txt`) and _Share report_ (Android's share menu, e.g. to a computer), ready once HA's history is in or has failed (15 s at most). **Why** a file: the full report is too long for a link.
- **Shown first:** the whole report shows below the buttons, as it will be sent.
- **The description is enough:** the form needs nothing else, so an issue without the report is fine.
- **Only GitHub:** reports go nowhere else; questions and ideas go to its Discussions.

### Contents

- the summary;
- the app's state: IDs, addresses, Wi-Fi, permissions, token expiry;
- Android's view: standby bucket, background restriction, battery exemption, power saving, Do Not Disturb, every channel's importance;
- the recorded crashes;
- how the last 10 processes ended (`ApplicationExitInfo`, Android 11+): crash, ANR with the main thread of its thread dump, low memory, excessive resource use, frozen, updated …;
- the app's history;
- HA's history of this installation (`GET …/report`), or why it is missing.

### App history

`ReportLog` keeps the last 1000 entries of at most 7 days in a file, written in the background in order, so nothing of it stays in memory and no alarm waits for it.

- **Entries:** app starts, pushes with their decision and delay, alarm steps (received, ringing and how, screen shown, acknowledged, ended), every call to HA, self-test results, key renewals, crashes, and what `AppLog` logs.
- **Calls to HA** are written by `ReportInterceptor`, the plain client's first interceptor and so also the API client's: method, path, status or error type, duration, also for calls that fail before they are sent.

### Crashes

- **Recorded before the app ends:** `CrashRecorder` is installed first thing in `AvertlyApp` and writes the error's type, thread and frames, with its causes, to a file before Android ends the app as usual. The last 5 are kept.
- **At the next start** the app adds the crash to the history and sends it to HA once (`POST …/crash`, a repair issue for the admin), retried at the following start only if HA could not be reached.
- **A card on the home screen** asks to report it, never over or before an alarm; opening the report or _Not now_ closes it.
- **Readable traces:** the release keeps class and method names (`-dontobfuscate`, about 70 KB). **Why:** the source is public, so renaming hides nothing, and a trace in a report reads without a mapping file ([stack traces](#stack-traces)).
- **Testing it:** the dev menu's _Crash the app_ ([Run now](../development/dev-app.md#run-now)).

## In the integration

What happened lately, for the app's bug report and the diagnostics (`history.py`).

- **History per device:** pushes sent and whether they went out, fallback notifications, status reports (with seconds after the start), self-tests with their failed checks, silent tests, keys handed out, confirmed and asked for, and crashes the app reported.
- **In memory only:** the last 200 entries per device (about 20 KB each), gone with a restart. **Why:** no disk writes on every push, and it only has to cover the days before a report.
- **Integration errors:** a log handler on the root logger keeps the last 50 warnings and errors of the integration, also those HA logs for it (an error nothing caught in a task of ours, found by its traceback). A log call about one device tags it (`extra={INSTALLATION: installation_id}`), so it shows in that device's report; the rest only in the diagnostics.
- **No names:** entries name alarms by ID and the device not at all. Log messages are kept as their template with every value replaced by `…`, since values are often device or person names; an exception becomes its type and translation key, without its message, and a traceback its innermost 8 frames as file, line and function.
- **For the app:** `GET /installations/{id}/report` answers only the installation's own app (others get `404`), with its entries and the errors tagged with it, never those of other devices, even of the same user.
- **Log levels:** warnings say what an admin should know in HA's log, e.g. a push that failed; info the rare normal events (keys, replaced installations); debug the rest. HA's _Enable debug logging_ downloads HA's whole log, so it is for cases the report doesn't cover.

## Issue form

- **`.github/ISSUE_TEMPLATE/bug_report.yml`,** opened by the app with the summary filled in. `config.yml` turns off blank issues and links questions and ideas to Discussions. Gitea reads its own `.gitea/ISSUE_TEMPLATE/config.yml` first, which allows blank issues for the maintainer; it shows the bug form too, with a notice that it doesn't know the `upload` field.
- **Only the description is required,** so nobody is turned away. Optional: when it happened (empty means just now, the issue's own time), how often, the summary, and uploads for the report (`.txt`), screenshots and HA's diagnostics (`.json`).
- **Uploads** use GitHub's `upload` field, which takes only the listed file types.

## Stack traces

- **Read as they are:** the release is not renamed (`android/app/proguard-rules.pro`).
- **Where R8 merged a function into its caller,** a line points to the caller. The exact frames come from the mapping file, which the release workflow attaches to the Gitea release only (`avertly-<version>-mapping.txt.gz`):

  ```sh
  gunzip -c avertly-1.4.0-mapping.txt.gz > mapping.txt
  $ANDROID_HOME/cmdline-tools/latest/bin/retrace mapping.txt trace.txt
  ```
