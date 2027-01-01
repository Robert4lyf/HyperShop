# ADR 004 — Health Connect through the Jetpack client, with the write permission only

**Status:** accepted (Stage 4C)

## Context
Stage 4C writes logged meals to Health Connect for BangGym to read (`docs/design/health-connect.md`). Versions are
frozen (`android/gradle/libs.versions.toml`), the app has had no health permission, and only the launcher and share
activities are exported.

## Decision
- **One new dependency**, `androidx.health.connect:connect-client` 1.1.0 (the latest stable), in `:app` only. An
  addition, not a bump: nothing else in the catalogue moves. It brings Guava and a protobuf runtime; release builds
  are shrunk. `minSdk` is 34, so the platform's own `android.health.connect` classes would have done without it; the
  Jetpack client is what the official pages document and what a reader is likeliest to use, and it is coroutine-native.
  It is confined to one adapter (`HealthConnectStore`) behind `HealthStore`, so swapping it is one file.
- **One permission**, `android.permission.health.WRITE_NUTRITION`. No read permission, no background or history
  permission. HyperShop reads back only its own records (by data origin), which the write permission allows; where it
  is refused the sync falls back to not checking.
- **One more exported component**, the `ViewPermissionUsageActivity` alias Android 14 requires of any app that asks
  for a health permission. It is held to the system's `START_VIEW_PERMISSION_USAGE`, which `tools/check_manifest.py`
  already treats as not reachable by apps, and opens the page that says what is shared.
- **Sync state lives in Room** (`HealthSharing`, `HealthLedger`, schema v24), so a mark is written in the meal's own
  transaction. It is device state: not in a backup file, switched off by a restore, emptied when the database turns up
  on another install.
- **`connect-testing` is not used**: it is alpha only. The sync is tested against a fake of `HealthStore` that
  models both documented readings of a not-higher version, and the adapter's records are built with the real SDK
  classes so its ranges are checked by the SDK's own code.

## Consequences
- The merged manifest gains a permission and an alias; `CLAUDE.md` says so.
- What Health Connect really does (version ties, a delete of a missing id, reading back with write permission only)
  is unproven until the phone test (`docs/plans/stage-4c-phone-smoke.md`).
