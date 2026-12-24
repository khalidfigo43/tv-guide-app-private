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
  ADMOB_APP_ID=...                      # optional: all three turn ads on in release
  ADMOB_BANNER_ID=...
  ADMOB_INTERSTITIAL_ID=...
  ```
- GitHub Actions secrets: `TMDB_ACCESS_TOKEN`, `TMDB_API_KEY`, `RELEASES_TOKEN`, and for signed releases `RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`; optional `ADMOB_APP_ID`, `ADMOB_BANNER_ID`, `ADMOB_INTERSTITIAL_ID`.

Without a release keystore, the release build is signed with the debug key and Gradle prints a warning.
Without AdMob IDs, ads stay off; debug builds always use Google's test IDs.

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

## How the app gets fresh data

- On launch, every 12 hours in the background (WorkManager), and on manual refresh, the app reads `metadata.json` from the releases repo.
- If a newer version exists it downloads `channels.json` (stored in app files, so new channels need no app update), then applies a delta or the full `schedules.json` snapshot.
- Each delta is computed against the committed `data/schedules.json`, so the daily workflow must push its data commit. If that push fails, the job fails and opens an issue.
- "Now" and "next" lists refresh every minute while the app is visible.

## Automation

- `daily_schedule_sync.yml` runs right after Cairo midnight and retries every 3 hours until it publishes data for the current day. If it fails, it opens a GitHub issue.
- `build-apk.yml` runs the tests and builds the APK on every push and pull request.
