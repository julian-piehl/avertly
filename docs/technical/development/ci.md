# CI and dependencies

Where CI runs and what it checks, and how dependencies stay up to date and verified. How a release is published is in [Releases and versions](releases.md#releases).

## Workflows

Development and all CI run on a private Gitea instance with its own runner (act_runner, `ubuntu-latest`). GitHub only runs the Marketplace's checks: `.github/workflows/validate.yaml` runs its HACS check and hassfest on pushes to `main` and by hand, since the pull request to the Marketplace's default list links passing runs of both. Gitea reads only `.gitea/workflows`, so it never runs that file.

- **Four check workflows** in `.gitea/workflows/`, on pull requests only, two of them only when their part changed, and by hand on any branch regardless of paths. A new commit cancels the run of the one before.

  | Workflow           | Runs                                                                             | When these change                                                                         |
  | ------------------ | -------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------- |
  | `lint.yaml`        | pre-commit, and its commit-msg hooks for every commit of the pull request        | anything                                                                                  |
  | `integration.yaml` | the Python tests, and hassfest through `dev/dev.py hassfest` (needs Docker)      | anything: the tests also check the blueprints and the links from every file into the docs |
  | `site-check.yaml`  | the documentation site's build, which fails on broken links and diagrams         | `site/`, `docs/`                                                                          |
  | `android.yaml`     | Android lint and unit tests, with one worker and tight JVM limits (about 3.3 GB) | `android/`, `spec/`                                                                       |

- **A check, not a build,** for Android, to spare the runner: APKs are built by the release workflow, and `dev/dev.py check` builds both locally. JDK and SDK are installed per job.
- **Android lint fails on warnings too;** intentional ones are suppressed in place with the reason.
- **Branch protection on `main`:** changes only through pull requests that are up to date with `main`, merged by fast-forward, so `main` gets the commits already checked. Required jobs: `lint`, `pytest`, `hassfest`, `android` and `site`; a workflow that didn't run because of its paths reports them as skipped (Gitea 1.27+), which doesn't block the merge.
- **`release.yaml`** runs on pushes to `main` and only continues for a version without a GitHub release, asked with `GH_RELEASE_TOKEN`, so a private test repository works too; any answer but found or not found stops it. It is safe to run again by hand; done steps are skipped.
  - Needs the repository variable `PUBLIC_REPO` (`julian-piehl/avertly`; Gitea refuses names starting with `GITHUB_` or `GITEA_`) and the secrets `ANDROID_KEYSTORE` (base64), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_PASSWORD` (the key's alias, `avertly`, is in the workflow: not secret, and as a secret Gitea would hide every "avertly" in the logs), `GH_RELEASE_TOKEN` (fine-grained, "Contents: read and write" on the GitHub repository only), and `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID`, which it passes on to the site's deployment.
  - Uses `gt` from the runner image and installs `gh` in a pinned version, checked against the release's checksums.
- **`site-deploy.yaml`** publishes the [documentation site](site.md#deployment), after a final release and by hand.
- **`upstream.yaml`** runs weekly and checks what may change without a change here: hassfest against HA's newest development state, and `dev/upstream.py` with one function per check. A failed run opens a Gitea issue assigned to `peace`, or comments on the open one, so every failure notifies.

## Dependencies

- **Renovate** (`renovate.json`) keeps dependencies up to date without flooding the repository:
  - on Monday mornings, minor and patch updates grouped into one pull request per area (Android, integration, CI and tools, dev stack, site with its npm packages and the Node version in `site/.nvmrc`), plus the lock files (uv, npm);
  - major updates only once ticked in its Dependency Dashboard issue; releases only once they are 3 days old;
  - also the actions' commit hashes with their version comments, the pre-commit hooks, pre-commit itself in CI and ktfmt.
  - Android updates get their checksums written as in the dependency verification below: Renovate's own run (`gradlew --write-verification-metadata sha256 dependencies`) resolves only configurations, so it misses files that tasks fetch while running, and the pull request would fail in CI. After its run, the Android group runs the full command once per branch (`postUpgradeTasks`) and commits only `verification-metadata.xml`; it takes several minutes, on Monday mornings and in that group only.
  - The self-hosted instance needs `allowedUnsafeExecutions: ["gradleWrapper"]`, Java 21 and the Android SDK, so it can update the Gradle wrapper and the dependency checksums itself, `allowedCommands` with exactly that command (`renovate.json`), as a regular expression from `^` to `$`, and a `GITHUB_COM_TOKEN` against GitHub's rate limits.
- **Dependency verification:** after adding or updating an Android dependency or plugin, the checksums are written anew for every task CI and `dev.py` run, then checked in the diff; Renovate runs the same command from the repository root (`renovate.json`), so the two stay alike:

  ```sh
  ./gradlew --write-verification-metadata sha256 --refresh-dependencies assembleDebug assembleRelease -Pavertly.debugSigned testDebugUnitTest lintDebug assembleDebugAndroidTest deviceTestTools
  ```

  **Why** `--refresh-dependencies`: it makes Gradle read all metadata from the repositories, as CI does with its empty cache; from the local cache it skips metadata files CI reads, which then lack checksums. The tasks catch what is only resolved while they run.
