# TV Guide

Arabic TV guide: an Android app (Kotlin / Jetpack Compose) and a Python pipeline that collects channel schedules every day.

## Layout

| Path | What it is |
|------|------------|
| `android/` | The Android app. |
| `generate_fresh_daily_schedules.py` | Daily pipeline: runs the collectors, merges, validates and writes `data/`. |
| `collectors/` | Schedule sources (elCinema, Rotana, OSN) and the channel catalog. |
| `classifier/` | Content type classification. |
| `scripts/` | Pipeline helpers: publishing, deltas, preloaded DB, release tooling. |
| `data/` | Generated schedules, metadata and deltas. |
| `tests/` | Python unit tests. |
| `backend/`, `supabase/`, `web/` | Older server / web code. The app does not use them. |
| `tools/archive/` | One-off investigation scripts, kept for reference. They may need path fixes to run. |

## Time zone

All schedule dates and times are **Africa/Cairo local time** (DST-aware). The app converts them to the time zone the user picks in `TimezoneHelper`.

## Secrets

Never commit keys. Provide them like this:

- Python: environment variable `TMDB_ACCESS_TOKEN`.
- Android: `android/local.properties` (git-ignored) or environment variables:
  ```properties
  TMDB_API_KEY=...
  RELEASE_STORE_FILE=release.jks        # path relative to android/
  RELEASE_STORE_PASSWORD=...
  RELEASE_KEY_ALIAS=...
  RELEASE_KEY_PASSWORD=...
  ```
- GitHub Actions secrets: `TMDB_ACCESS_TOKEN`, `TMDB_API_KEY`, `RELEASES_TOKEN`, and for signed releases `RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`.

Without a release keystore, the release build is signed with the debug key and Gradle prints a warning.

## Common tasks

Run the pipeline:
```bash
python generate_fresh_daily_schedules.py
```

Run the tests:
```bash
python -m unittest discover -s tests -t .
cd android && ./gradlew testDebugUnitTest
```

Build the app:
```bash
cd android && ./gradlew assembleRelease
```

## Releasing an app update

1. Bump `versionCode` / `versionName` in `android/app/build.gradle.kts`.
2. Build a signed release APK.
3. Update `version.json` (version, `apk_url`, notes), then stamp the APK hash:
   ```bash
   python scripts/stamp_apk_sha.py android/app/build/outputs/apk/release/app-release.apk
   ```
4. Upload the APK to the `tv-guide-releases` GitHub release, then publish `version.json`.

The app refuses to install a downloaded update whose SHA-256 does not match `version.json`.

## Automation

- `daily_schedule_sync.yml` runs right after Cairo midnight and retries every 3 hours until it publishes data for the current day. If it fails, it opens a GitHub issue.
- `build-apk.yml` runs the tests and builds the APK on every push and pull request.
