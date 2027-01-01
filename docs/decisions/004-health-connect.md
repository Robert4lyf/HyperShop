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
  permission. HyperShop reads back only its own records (by data origin), which the write permission is understood to
  allow. Where that is refused, or shows nothing, a meal logged now is still shared (nothing can be under an id made a
  moment ago) and everything else is withheld: restored meals, earlier meals, anything that could land on a record it
  cannot see. "Read nutrition" would settle it and is not asked for: Health Connect has no read permission narrower
  than every app's nutrition, and that is too much to hold for the sake of checking our own.
- **Two data origins.** A release build is `com.robert4lyf.hypershop`; a debug build, which is what Obtainium installs
  from `assembleDebug`, is `com.robert4lyf.hypershop.debug`. Each writes, reads and deletes only under its own
  (Health Connect allows nothing else). The contract names both and tells a reader to count an id once.
- **One more exported component**, the `ViewPermissionUsageActivity` alias Android 14 requires of any app that asks
  for a health permission. It is held to the system's `START_VIEW_PERMISSION_USAGE`, which `tools/check_manifest.py`
  already treats as not reachable by apps, and opens the page that says what is shared.
- **The library's own exported service is removed** (`tools:node="remove"` on
  `androidx.health.platform.client.impl.sdkservice.HealthDataSdkService`). It is exported with no permission, for the
  separate Health Connect app of Android 13 and earlier to bind to. With `minSdk` 34 the client talks to the platform
  and nothing binds to it. Found by `tools/check_manifest.py`, not by reading the library.
- **Sync state lives in Room** (`HealthSharing`, `HealthLedger`, schema v24), so a mark is written in the meal's own
  transaction. It is device state: not in a backup file, switched off by a restore, emptied when the database turns up
  on another install.
- **`connect-testing` is not used**: it is alpha only. The sync is tested against a fake of `HealthStore` that
  models both documented readings of a not-higher version, and the adapter's records are built with the real SDK
  classes so its ranges are checked by the SDK's own code.

## Consequences
- The merged manifest gains a permission and an alias; `CLAUDE.md` says so. `tools/check_manifest.py` now also fails
  on any health permission but the one to write nutrition.
- If `minSdk` ever drops below 34, the removed service has to come back, and with it a decision about an unguarded
  exported component.
- What Health Connect really does (version ties, a delete of a missing id, reading back with write permission only)
  is unproven until the phone test (`docs/plans/stage-4c-phone-smoke.md`).
