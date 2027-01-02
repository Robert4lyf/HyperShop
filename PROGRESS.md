# HyperShop — progress (Runs 1–3)

Legend: `[ ]` todo · `[x]` done · `[~]` stubbed · `[!]` blocked. Each item notes its check command.
Find a sub-step's commit with `git log --grep '^\[<id>\]'`.

## Step 0 — Toolchain and scaffolding
- [x] 0.1 Repo files (.gitignore, README, PROGRESS, HANDOFF, KNOWN_ISSUES) — check: `ls README.md PROGRESS.md docs/HANDOFF.md docs/KNOWN_ISSUES.md`
- [x] 0.2 Android SDK + SessionStart hook — check: `java -version; echo $ANDROID_HOME; sdkmanager --list_installed` (36 platform, build-tools 36.0.0, platform-tools installed). Note: `HYPERSHOP_ANTHROPIC_API_KEY` is absent in this container (see KNOWN_ISSUES #1)
- [x] 0.3 BangGym build setup copied (ADR 000, BangGym @6a4b9d1); modules :app :core :data :extract :claude; minSdk 34; debug keystore; watch UUID 41c79afd24ac47168df768ef92d1bac0 — check: `cd android && ./gradlew --max-workers=1 assembleDebug`
- [x] 0.4 HyperShop libraries + hello tests (JUnit5+kotest, Robolectric Compose semantics, Roborazzi NATIVE, AppContainer sdk 34+36, MockWebServer); versions frozen (ADR 000 addendum; Robolectric 4.16.1 for SDK 36) — check: `tools/gradle.sh test`
- [x] 0.5 tools/verify.sh (ktlint, all tests, assembleDebug, merged-manifest check, sk-ant- scan, golden CHECKSUM, parity + sync-model when present) + CI workflows (pushed OK in 0.3) — check: `tools/verify.sh` (cold build dirs: green)

**Step 0 check:** cold `tools/verify.sh` passes.

## Step 1 — Spec, enums, golden data, model, catalogue, sync codec
- [x] 1.1 docs/parser-spec.md (schema R1, QtyUnit R2, AisleCode R9, prep/identity R4, NYT mapping R10, scoring R11) — check: review the doc
- [x] 1.2 Golden data: 80 NYT lines (seed 20261017; 25/20/15/20 strata; 20 held out, listed in docs/golden-held-out.md; 25 overrides citing spec rules) + 25 UK lines; CHECKSUM + CHANGES.md — check: `python3 tools/pick-golden/pick_golden.py && python3 tools/nyt-to-golden/nyt_to_golden.py && git diff --exit-code testdata`; `sha256sum -c testdata/ingredients/CHECKSUM`
- [x] 1.3 :core model: Rational (exact), Dimension, QtyUnit (+ locale factors), UnitLocale, AisleCode, QtyBase (+ presence), ParsedIngredient, RecipeImport, Coverage (ADR 002) — check: `tools/gradle.sh :core:test`
- [x] 1.4a Top-400 NYT names script (tools/catalog/top_names.py → catalog/top-names.csv; prep/size stripped, salt/pepper folded, compounds split, plurals merged) — check: `python3 tools/catalog/top_names.py && git diff --exit-code catalog/top-names.csv`
- [x] 1.4b Catalogue CSV: catalog/ingredients.csv, 431 rows, 17 aisles, 5 staples (salt, black pepper, olive oil, vegetable oil, water), 20 pack notes, src=agent-estimate; covers 392/400 NYT top names (the 8 misses are non-names like "to taste") — check: validator in 1.4c
- [x] 1.4c Validator (tools/catalog/build_catalog.py + CatalogTest), generated catalog.tsv + lazy CatalogLoader, synonyms.csv, SOURCES.md, LICENSE-NYT, NOTICE-NYT, REVIEW.md generator — check: `python3 tools/catalog/build_catalog.py --check; tools/gradle.sh :core:test`
- [x] 1.5a Sync codec (:core sync/): WatchProtocol.kt (short keys, VERSION 1, WATCH_APP_ID), typed messages, untrusted-input decoder, PayloadSize estimator + PayloadCap (default 384 B × 16 pages), SnapshotPager (acks reserved, truncation order) — check: `tools/gradle.sh :core:test` (CodecTest, PagerTest incl. property test: every page under the cap)
- [x] 1.5b Protocol rules (PhoneSyncModel, WatchSyncModel; docs/garmin-protocol.md), 16 vectors in testdata/sync replayed through the real codec + pager (SyncVectorTest), tools/sync-model exhaustive checker (S1–S7 safety, C1 convergence; --small = 3 runs, ~113k states, 0 violations; mutation-checked) — check: `tools/gradle.sh :core:test`; `python3 tools/sync-model/model.py --small`. Design fixes found while writing vectors: ack-only replies set `helloDue` + acked-ok overlay (no flicker/stale view); a hello after epoch adoption voids discarded seqs so go-back-N has no gap

**Step 1 check:** model + catalogue validator unit tests, codec round-trips with every page under the cap, all listed sync vectors, model checker 0 violations.

## Step 2 — Rule parser
- [x] 2.1 Tokeniser: one pass, no regex (ints, decimals, 1,000, slash and unicode fractions, glued 1½, letter/digit split); 10 KB pathological lines < 50 ms — check: `tools/gradle.sh :core:test --tests "*TokeniserTest*"`
- [x] 2.2 Grammar: qty (mixed, ranges, number words), sizes, units (R2.1 T/t, fl oz, R2.4 other), alt amounts (parens, container, x, slash), name/note (prep vs identity backed by the catalogue, postnominal phrases), flags, section headers; check on R7 lines — check: `tools/gradle.sh :core:test --tests "*RuleParserTest*"`
- [x] 2.3 Normaliser (R5): catalogue lookup by name/plural/synonym, singular head noun when catalogued, `cat:<id>` or `name:<norm>` mergeKey; shared with Claude post-processing — check: `tools/gradle.sh :core:test --tests "*NormaliserTest*"`
- [x] 2 Check: GoldenScoreTest gate (simple + comments_parens, not held out, 35 lines): name 100%, qty 100%; held-out and info strata in docs/reports/parser-golden.md. Caveat: the parser was tuned while reading the 35 gate lines; the 20 held-out lines (also 100% on these strata) are the honest check — check: `tools/gradle.sh :core:test --tests "*GoldenScoreTest*"`

## Step 3 — Categoriser and merge
- [x] 3.1 Categoriser (override → identity words → catalogue → Claude suggestion → head noun → keywords → Other); 97% of the 105 golden names categorised (≥ 85%) — check: `tools/gradle.sh :core:test --tests "*CategoriserTest*"`
- [x] 3.2a Contributions: ShoppingList (items, uses, contributions, ticks, aliases, revs) + Merger.preview contribution building: servings scaling (range → upper bound), noScale, presence lines, "I have some" subtracted earliest line first, in-stock defaults (staples, optional, garnish), manual add / edit quantity, must-not-merge pairs — check: `tools/gradle.sh :core:test --tests "*ContributionsTest*"`
- [x] 3.2b Covered/DONE, tick (covers all uncovered), untick (exactly the last tick), finish shopping (soft delete + 7-day archive) with undo; property tests: a tick always makes DONE, a later recipe is uncovered, untick restores exactly — check: `tools/gradle.sh :core:test --tests "*Ticking*"`
- [x] 3.2c Display: counts round up (produce to ½), friendly mass/volume steps, ½ ⅓ ¼ glyphs, metric/imperial/as-written, gramsPerCup combining else compound amounts, plural names, pack-note sub-line, "1 more onion" / "2 already ticked" — check: `tools/gradle.sh :core:test --tests "*DisplayTest*"`
- [x] 3.3 Merger.preview (pure) + apply re-checks every shown rev (and that new items are still new) → Stale; property tests: add then remove a use is identity, preview+apply equals merging directly — check: `tools/gradle.sh :core:test --tests "*Preview*"`
- [x] 3.4 Catalogue re-key: name: → cat: keys; clashes merge into the lower id (survivor aisle/position win, rev = max + 1, contributions and ticks move, ItemAlias) — check: `tools/gradle.sh :core:test --tests "*RekeyTest*"`

**Step 3 check:** property tests (add/remove identity, tick → DONE, later recipe uncovered, untick restores, preview = direct merge), must-not-merge pairs, 97% golden names categorised — all in `tools/gradle.sh :core:test`.

## Step 4 — Claude client
- [x] 4.1 ADR 001: OkHttp + kotlinx.serialization, no SDK (docs/decisions/001-claude-http.md) — check: read the ADR
- [x] 4.2 Request builder: model ids + cost table (Haiku 5.5 default), effort "low" always, no thinking param, fallbacks "default" + beta header only for Sonnet/Opus 5.5, strict schema from QtyUnit/AisleCode (all required, nullable via anyOf), prompt rules, <untrusted_content> wrapping, ~30k cap — check: `tools/gradle.sh :claude:test --tests "*ClaudeRequestTest*"`
- [x] 4.3 Response handling: stop_reason first (refusal → Refused/rule parser, max_tokens → error), strict decode of the schema output (missing/extra fields rejected), Kotlin range checks (bad numbers dropped + check), verbatim https source_urls only, 401/403 bad key, 429/529 back-off ×2 honouring retry-after, 5xx retried once, IOException → offline, usage (incl. cache tokens) to a UsageSink, RingLog (500 lines) with key/header/query redaction, bodies never logged; GET /v1/models for Test key — check: `tools/gradle.sh :claude:test --tests "*ClaudeClientTest*"`
- [x] 4.4 Spend control: SpendGuard (monthly cap $2 incl. cache tokens and the next call's estimate, 50 calls/day), cost table per model (Haiku ≈ $0.001/import, Sonnet 20×, Opus 40×), unknown fallback models priced high, GuardedClaude wrapper — check: `tools/gradle.sh :claude:test --tests "*SpendGuardTest*"`
- [x] 4.5 Live smoke test: one call per model, all three parse the 4 sample lines; redacted results in testdata/claude/live-*.json. Found and fixed: OkHttp's default 10 s read timeout cut off non-streamed Opus/Sonnet replies (~14 s for 15 lines), so they failed as OFFLINE; `defaultHttp()` now reads for up to 60 s, with a test — check: `tools/eval-claude/run.sh`
- [x] 4.6 tools/eval-claude: report in docs/reports/eval-claude.md (frozen 80 + UK 25). The report now lists failed batches by reason, and `-Deval.models=opus` limits a run to some models. Haiku 5.5 lost one 15-line NYT batch to the 4000-token cap (it thought first); `max_tokens` is now 16000 with 180 s HTTP timeouts (KNOWN_ISSUES #8). A full run costs about $0.60 — check: `tools/eval-claude/run.sh`

**Step 4 check:** MockWebServer tests cover every stop_reason (end_turn, refusal, max_tokens, other) and every error (401, 403, 429, 529, 5xx, 4xx, offline, invalid/schema-violating output): pass. Live smoke test and eval report: done (above).

## Step 5 — Android app (phone only)
(5.2 check: an acceptance test per path; import + Undo leaves the database equal apart from revs — UsesTest.)
- [x] 5.1 :extract: SafeFetcher (https only, DNS filter for loopback/RFC1918/link-local/CGNAT/ULA/multicast, raw IPs and non-443 refused, manual redirects ≤5 re-checked, no cookies, 10 s/30 s, html or ld+json only, 3 MB after gunzip); Extractor (WPRM → Tasty → JSON-LD → microdata → heading → page text → manual) with every JSON-LD quirk tested; 12 live fixtures + 4 synthetic + 3 hostile (testdata/pages/SOURCES.md) — check: `tools/gradle.sh :extract:test`
- [x] 5.2a Schema v1 (§4, exported to android/data/schemas/1.json; enums by name; Meta.nextId added; mergeKey unique among live items via a partial index; RecipeUse CHECK via triggers), Callback.onCreate seeds aisles, store 1 + AisleOrder, 5 staples, Meta; EpochMarker (noBackupFilesDir) → new epoch + watch installs cleared on mismatch. The repository (ListRepository, one transaction per op over the pure ShoppingList) lands here too — check: `tools/gradle.sh :data:testDebugUnitTest --tests "*SchemaTest*"`
- [x] 5.2b Repository: apply preview (rev re-check → Stale, LineDecision rows), tick/untick, manual add (one MANUAL use), edit quantity, move aisle (+ "always" override), already-on-list — check: `tools/gradle.sh :data:testDebugUnitTest --tests "*RepositoryTest*"`
- [x] 5.2c Remove use, Undo of an import (database equal apart from revs, recipe removed when unused), rescale, finish shopping + undo, soft delete + undo + 7-day purge — check: `tools/gradle.sh :data:testDebugUnitTest --tests "*UsesTest*"`
- [x] 5.2d Catalogue re-key on version change (merge, ItemAlias, override precedence) and watch ops in one transaction (epoch, go-back-N, duplicates re-acked, alias, rejected, partial, untick own tick, WatchOpResult last 64) — check: `tools/gradle.sh :data:testDebugUnitTest --tests "*WatchAndRekeyTest*"`
- [x] 5.3 App shell: AppContainer (db, repository, Settings DataStore, key store interface, Claude client + GuardedClaude with caps from Settings, usage → ClaudeUsage, importer, jobs, ReviewGate); WorkManager Configuration.Provider with a factory from the container (InitializationProvider merge, WorkManagerInitializer removed); NavHost + 3 tabs + review route; theme (dynamic colour optional); edge-to-edge, predictive back; ImportWorker (Claude only while the review screen is visible); WatchLink + NoWatchLink + FakeWatchLink — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*ImportWorkerTest*"` (Robolectric sdk 34 + 36, SynchronousExecutor, test container)
- [x] 5.4 Review screen default view: title, servings stepper, "Add N items"; rows grouped by aisle in store order (name, one quantity, In stock box — one TalkBack node); staples/optional/garnish pre-ticked; in-stock rows greyed + struck through; aisle menu "mark in stock", "clear in stock"; confirm re-checks revs ("List changed — review updated"); 10 s "Added N items · Undo" snackbar; Cancel discards; "Parsed by Claude" / "Claude pending" + Retry; Claude runs only while the screen is STARTED — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*Review*"` (VM, semantics, Roborazzi light/dark)
- [x] 5.5 Review row sheet: what merging will do ("milk: +200 ml → 700 ml on list") + pack note, source line with live re-parse and "Use this line", A-or-B swap, "I have some" (subtracted, never stored), "Always in stock" (Staple), move aisle with "Always / Just this time" — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*Sheet*"`
- [x] 5.6a List: grouped by aisle in store order, DONE sinks within its aisle (dimmed, tick mark), half-filled icon for partly ticked ("1 more onion" / "2 already ticked"), tap to tick/untick with Undo, swipe delete + "Delete" accessibility action, one TalkBack node per row with state, "Finish shopping" and "Clear all" with Undo — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*.list.*"`
- [x] 5.6b List: "Add item" field (rule-parsed, Enter adds and keeps focus, multi-line paste adds one per line, autocomplete from recent items + catalogue, "+1?" when already listed), "N recipes ready to review" card, empty state with two-step picture + "Try a sample list", "Share list as text" (ACTION_SEND); "Paste link" button appears once 5.9 wires it — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*.list.*"`
- [x] 5.7 Item sheet (totals per dimension, contributing recipes, pack note, edit quantity → manual contribution, change aisle with "Always?") + Recipes tab (uses on the list, "Remove from list" after a confirm, "Add the in-stock items now" → review with full amounts and nothing pre-ticked) + "Already on your list — add again?" on re-import of the same URL — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*.list.*" --tests "*.recipes.*"`
- [x] 5.8 Settings: List (units, staples), Aisles (walking order), Watch (status, vibrate), Claude (privacy note; key as textPassword under FLAG_SECURE, no autofill; "Save and test"/"Test key" via GET /v1/models; "Remove key"; model picker, Haiku default; monthly/daily caps; cost counter), Advanced (debug log, debug tools link). Key: AES-GCM in the Android Keystore, ciphertext in datastore/claude_key.preferences_pb (excluded from backup); undecryptable → wiped + one-time notice; missing after restore → "enter it again" — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*Settings*" --tests "*KeystoreApiKeyStoreTest"`. The real Keystore path only runs on a device (Hand-off A).
- [x] 5.9 Share intent (ACTION_SEND text/plain on the singleTop MainActivity, onNewIntent; first https URL, utm_*/igsh stripped, EXTRA_SUBJECT as fallback title; queued as an ImportJob row, then the review screen), "Paste link" chip (clipboard description checked on resume, clip read only on tap), error states with "Select lines manually" (tick page lines or paste them) — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*SharedText*" --tests "*ImportShared*" --tests "*ManualLines*" --tests "*ReviewViewModelTest"`. Real-app payloads: KNOWN_ISSUES #5.
- [x] 5.10 Debug source set (Settings › Advanced › Debug tools): "Load sample list", "Sample recipe" (offline import → review), "Fake watch" (ticks through the same `applyWatch` transaction Run 2 uses), payload probe placeholder, log viewer; release source set has a null stub. Settings › Advanced "Show the debug log" shows the redacted in-memory log in any build. Backup rules exclude `datastore/claude_key.preferences_pb` (tested) — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*DebugToolsTest" :app:compileReleaseKotlin`
- [x] 5.11 `tools/contact-sheet`: every Roborazzi PNG in `docs/screenshots` → `docs/contact-sheet.png`, light/dark side by side (Pillow; ImageMagick `montage` fallback) — check: `tools/contact-sheet`

**Step 5 check:** `tools/verify.sh` green; the rolling-release APK link is in `docs/HANDOFF.md` (live once `main` exists).

## ⏸ Hand-off A — waiting on you
Run 1 stops here. The yes/no checks are in `docs/HANDOFF.md`. No PR: there is no `main` (PLAN §6 rule 4).
- [x] 5 Check: verify.sh green; APK link in HANDOFF.md
- [x] Hand-off A checklist written (docs/HANDOFF.md)

# Run 2 — Forerunner 245 app and sync

## Step 6 — Forerunner 245 app
- [x] 6.0 Toolchain: `tools/build_watch.sh` fetches SDK 9.2.0 + a throwaway key and the strict device-independent compile passes (launcher icon and strings added; the release job had been failing on the missing icon). `verify.sh` now runs the argument-limit check and both watch compiles (`HYPERSHOP_SKIP_WATCH=1` in android.yml; connectiq.yml compiles). connectiq.yml gains a device job (secrets only): definitions download, `tools/device_facts.py` (memory, glance) and `--build-stats 0` to the job summary, device test compile, `hypershop-fr245.prg` artifact. Facts in `garmin/README.md` — check: `tools/build_watch.sh && tools/build_watch.sh --test`
- [x] 6.1 `manifest.xml`: `fr245` + `fr245m`, minApiLevel 3.2.0, Communications only, app id `41c79afd…` (written in Run 1 step 0.3; nothing to change, now compiled) — check: `python3 tools/check_monkeyc_limits.py && python3 tools/check_protocol_parity.py` (parity from 6.2)
- [x] 6.2 Data layer: `Protocol.mc` (parity OK, 25 constants), `WatchSync.mc` (port of `WatchSyncModel`: nextSeq written before a batch, outbox before the tick shows, collapse of unsent ops, acks + `ax` results, page assembly per listRev with a 2-rev bound, stale/ack-only pages, epoch adoption, view = snapshot + settled + outbox; Storage keys `m`/`o`/`s`, every access in try/catch), `PhoneLink.mc` (one message in flight, 10 s reply timeout, back-off 5→15→60 s, hello on start/`helloDue`, bye + flush in `onStop`, version-mismatch flag, random install id) — check: `tools/build_watch.sh && python3 tools/check_protocol_parity.py`
- [x] 6.3 UI, buttons only (`Screens.mc`): aisle list (`Menu2`: status row — "Synced Nm ago" / "N unsynced" / "Waiting for phone" / "List empty" / "Update HyperShop on the phone and watch", latest notice as its sub-label; aisle rows "N left" or "N left (+M phone)"; Settings), one `CheckboxMenu` per aisle (700 ms debounce, ticked rows sink with focus kept on the next one, sub-label ≤ 18 chars or "1 more" after a partial), "<aisle> done" prompt with **Next: <aisle>** focused, "Undo <item>" and "All aisles", vibration (setting, `Attention has :vibrate`), "Sync with phone" message when the outbox is full. A single menu on the view stack (switchToView); updates from the phone refresh rows in place. Glance: the device job showed the 245 runs glances (32 KB), so `HyperShopGlance` shows "14 left · Produce next" from Storage `g`; the link now starts in `getInitialView`, never in a glance. Auto-advance (optional, off by default) not built — check: `tools/build_watch.sh`
- [x] 6.4 Debug build (`Debug.mc`, `(:debug)`; the `(:release)` twin is empty and `build_watch.sh` now compiles both): Settings › "Load sample (60)" — 12 aisles × 5 items, offline, in memory — and "Back to phone list"; "Payload probe" — asks for replies of 128…4096 B (phone → watch), then sends padding of the same sizes (watch → phone), two misses in a row end a direction, and shows the largest each way. New additive message `prb` (keys `n`, `sd`, `pd`) in both protocol files (parity 29) and docs/garmin-protocol.md; `WatchCodec.decodeProbe` / `encodeProbeReply` with tests (the phone answers in 7.2) — check: `tools/build_watch.sh && tools/gradle.sh :core:test --tests "*CodecTest*"`
- [x] 6.5 Monkey C tests: `SyncHarness` records every call into `WatchSyncModel` and the state after it; `WatchTraceTest` generates `garmin/test/SyncTraces.mc` (16 vectors, one `(:test)` each; fails when stale, `UPDATE_WATCH_TRACES=1` regenerates); `TraceReplay.mc` replays them through `WatchSync` comparing view, outbox seqs, ackedThrough, nextSeq, epoch, listRev, helloDue, notice and results at every step, plus a Storage reload after each. `SyncTest.mc`: malformed pages, nextSeq persisted before send, full outbox. The test build compiles here; running needs the simulator: `tools/run_watch_tests.sh`, and connectiq.yml's new `simulator` job (Ubuntu 22.04 + Xvfb, non-blocking until proven) — check: `tools/build_watch.sh --test && tools/gradle.sh :core:test --tests "*WatchTraceTest*"`

## Step 7 — Phone ↔ watch sync
- [x] 7.1 `ConnectIqWatchLink` (app/watch), modelled on BangGym's `ConnectIqGarminSync`: initialised on the main thread from `Application.onCreate` (via `AppContainer.startUp`), `autoUI = false` with the init error kept as words for Settings (`problem`), paired devices registered for events, the first connected one used, app events re-registered on every CONNECTED, one send in flight (mutex, 15 s bound, main thread), inbound maps handed on undecoded (WatchCodec validates in 7.2). `WIRELESS` in every build, not `TETHERED` in debug as PLAN said: the APK you install *is* the debug build. `<queries>` for Garmin Connect comes from the SDK's own manifest; its exported binding service was already allowed by `check_manifest.py` — check: `tools/gradle.sh :app:compileDebugKotlin`
- [x] 7.2 `WatchSyncCoordinator` (app/watch), modelled on `GarminSyncCoordinator`, built in `AppContainer` and started before the link: payloads decoded by `WatchCodec` (anything else dropped and logged), rate-capped (40 per 10 s, inbox 64), handled one at a time; `hello` and every batch answered — a full snapshot (`SnapshotPager`, per install, with the current aisle from that install's last watch tick) when the list changed or on hello, else an ack-only page (`SnapshotPager.ackOnly`, acks fitted to the cap); `bye` unanswered; ops applied by `applyWatch` (one transaction, clock offset from `wn`); re-sends on APP_READY and pushes on listRev change, but not a listRev already sent (`ListRepository.watchAck` carries unsettled results so a push never reads as ok). Probe answered. Rows: `Display.row` main as the name, pack note / "already ticked" as the sub-label; hidden aisles left out. Settings › Watch now shows the link state and Garmin Connect problems; the phone's "vibrate" switch (never sent to the watch) is gone — vibration is on the watch — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*WatchSyncCoordinatorTest*"`
- [x] 7.3 `DeviceSyncVectorTest` (app, Robolectric): every testdata/sync vector end to end — the watch is `WatchSyncModel` (the reference the Monkey C port's traces come from), the phone is the real `WatchSyncCoordinator` over `FakeWatchLink`, codec, pager and `ListRepository` on Room. Vector phone steps map to repository calls (`manualAdd`, `editQuantity` down, `tick`/`untick`/`softDelete`, `swapItem` for a re-key with alias, `checkEpoch` with a fresh marker); ids and epochs are mapped; a vector's byte cap grows by the real rows' extra size ("1 milk" + pack note vs "Milk"). 16/16 pass — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*DeviceSyncVectorTest*"`

**Step 7 check:** `tools/verify.sh` green (now including the watch compiles).

## ⏸ Hand-off B — waiting on you
Run 2 stops here. The yes/no checks (install, probe, sync, offline, memory, glance) are in `docs/HANDOFF.md`. The watch builds (`hypershop-fr245.prg`, `hypershop-fr245-debug.prg`) are attached to the rolling release once this run is merged.
- [x] Hand-off B checklist written (docs/HANDOFF.md)
- [x] Hand-off B checks on a real Forerunner 245: all pass; the glance is dropped (the 245 offers none for a watch app)

# Run 3 — Simplify (docs/design/simplify.md)

## Step 8 — Simpler to use, safer to keep
- [x] 8.1 Shop mode: `Settings.listMode` (PLAN / SHOP, survives a restart), `ListUi.shopping`, `ShopScreen` on the same `ListUi` and `ListActions` — a slim pinned bar ("5 left", "1 of 6 bought", progress, Plan), compact rows with a 52 dp tick and no chevron, bought rows under one "N bought" row per aisle, "Now" on the first aisle with anything left, "Next: <aisle>" that scrolls on, "Finish shopping"; the planning screen gains a white "Shop" pill — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*ShopScreenTest*" --tests "*ListViewModelTest*"`
- [x] 8.2 Words: "In stock" → "At home" on the review (pill, summary, aisle menu, "Clear \"at home\""), the list's section, recipe cards, the row sheet, Settings and the library ("Always at home"); counts say "bought" ("3 of 8 bought", "Finished: 3 bought items removed", "2 already bought"); the Recipes tab's toggle reads "On the list / Saved", removing from either side says what stays, "Add to list" on saved recipes, empty states name the next action — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*ReviewScreenTest*" --tests "*RecipesScreenTest*"`
- [x] 8.3 Hybrid extraction: `Uncertainty` (the parser's `check`, no name, a digit with no amount, a sentence-length name); `HybridGateTest` on the golden sets + 45 new held-out lines (`testdata/eval/held-out-2026.json`, outside the frozen data): the rule parser scores 98 % / 100 % on the lines it keeps (Haiku: 94 % / 96 %), so `Importer` asks Claude only for a flagged line, page text or a photo, or "Ask Claude" (`ImportResult.askClaude`); a clear recipe is "Parsed offline — every line was clear". The Claude reply is streamed (`stream: true`, SSE): usage is metered from `message_start` even when the connection drops or stalls (KNOWN_ISSUES #10), a stall is `TIMEOUT` ("Claude took too long"), not "Offline" — check: `tools/gradle.sh :core:test --tests "*HybridGateTest*" :claude:test :app:testDebugUnitTest --tests "*Import*"`; report in `docs/reports/hybrid-gate.md`
- [x] 8.7 Meals this week (`ui/meals`, from the Recipes tab's "This week" pill): the recipes on the list are the meals (no table of their own); picking a saved recipe puts it on the list at once through `ListRepository.addSavedRecipe` (a fresh copy, staples at home, Undo), servings rescale the use, Remove is "Remove from list" with Undo, a recipe already on the list asks before a second helping, and "Go to the list" leads on — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*Meals*"`
- [x] 8.5 Tests for what a user sees: `ScenariosTest` (a quick typed shop into shop mode and finished; fourteen taps on one tick land on the last one with no tick left behind; two saved recipes merge with "at home" honoured and "Need it"; a watch that ticked offline while a recipe was added on the phone reconciles to `partial` with "1 more onion" on both; a review left mid-way comes back as left after the process dies); shop-screen state survives recreation (`StateRestorationTester`); streamed, dropped and stalled Claude replies; backup round trip and every refusal; the hybrid gate's three cases — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*ScenariosTest*"`
- [x] 8.6 Density: the hero header is 8 dp shorter; recipe cards on the Recipes tab lose the "Open recipe" button (it is in the card's menu and its sheet) and 20 dp of band; screenshots re-recorded and looked at in both themes (`docs/contact-sheet.png`) — check: `tools/contact-sheet`
- [x] 8.8 Adversarial review (docs/design/simplify.md › Outcome): a finished trip now ends in planning (the next item typed no longer lands in the shop screen); "Next aisle" is a `derivedStateOf`; the meals screen pads for the keyboard; a Claude read clears the gate's flags; KNOWN_ISSUES 13–14 written; PLAN rev 6; Hand-off C checklist in docs/HANDOFF.md — check: `tools/verify.sh` (green: ktlint, every module's tests, assembleDebug, catalogue, manifest, secrets, golden, parity, sync model, both watch compiles)
- [x] 8.9 Bug hunt after the merge: a Claude stream event of the wrong shape (a null where an object is due) threw out of OkHttp's callback and left the review on "Reading with Claude…" for ever — now an unreadable reply, and the callback always resumes; a backup with duplicate usage, alias or aisle-order rows passed validation and crashed the restore (the validator checks every primary key, and `confirmRestore` turns a thrown restore into a message); "Next aisle" pointed at the aisle you were in when it was the only one left; the meals bar padded twice for the navigation bar; `openOutputStream(uri, "wt")` falls back to "w" for providers that refuse it; a failed marker write no longer fails a restore the database has already done — check: `tools/gradle.sh :claude:test :data:testDebugUnitTest --tests "*BackupTest*" :app:testDebugUnitTest --tests "*ShopScreenTest*"`
- [x] 8.10 From real use: a saved recipe showed "On your list" after its items had gone. Since #44 a recipe use stayed on the list whatever became of its items; now it stays only while it has live items or everything it added was bought ("All bought" as the week's reminder), so "Clear all", removing its last item by hand, or the 7-day purge take it off the Recipes tab and the library's "On your list" (Undo brings it back), and the purge archives a recipe left with nothing a week after it was added — check: `tools/gradle.sh :data:testDebugUnitTest --tests "*UsesTest*"`
- [x] 8.4 Backup and restore: `BackupData` (every user-data table, `@Serializable` entities) + `BackupValidator` (ids, references, enums, JSON, live keys, sizes) in `:data`; `ListRepository.exportBackup` / `restoreBackup` (one transaction, new list epoch and marker, watch installs and import jobs dropped, catalogue re-key after); `BackupManager` in `:app` (versioned `hypershop-backup` JSON with settings and ingredient edits, never the key, through the Storage Access Framework); Settings › Data: "Back up to a file", "Restore" with a confirmation that says what the file holds, and Undo after a restore — check: `tools/gradle.sh :data:testDebugUnitTest --tests "*BackupTest*" :app:testDebugUnitTest --tests "*Backup*" --tests "*SettingsViewModelTest*"`

# Run 4 — Fourth development pass: correctness, UX refinement and reliability

## Step 9
(Not built: a separate `PlannedMeal` table. The later brief asks for the simplest weekly plan, which Meals this week (8.7) already is: the recipes on the list are the meals. A second table mirroring the list would need its own sync, backup and Undo for no visible gain.)
- [x] 9.1 One account of a recipe's shopping: `ShoppingList.progress` → `UseProgress` (still needed, partly bought, bought, taken off) and `UseState` (Still needed / All bought / Nothing left to buy / Nothing to buy — all at home / Taken off the list). `allBought` said yes for a recipe that put nothing on the list; it is gone, and `UseSummary.progress` replaces the item count the Recipes tab, its sheet and Meals each read differently (one wording, `ui/common/Progress.kt`). Rescaling up after a purchase used to stretch the tick over the new amount; now what was bought stays bought and only the difference is still needed (back on the list if the trip was finished), and scaling down shrinks the open part first — check: `tools/gradle.sh :data:testDebugUnitTest --tests "*UseProgressTest*" --tests "*UsesTest*"`
- [x] 9.2 Crash-recoverable restore (KNOWN_ISSUES #14): `RestoreJournal` in `noBackupFilesDir` (the file and a copy of what was there, flushed, then the journal); `BackupManager` lives in the container, restores one at a time, writes the settings in one DataStore edit (`Settings.restore`), rolls back a failure part-way, and `recover()` runs first at start-up (finished / put back / stuck, as an app-wide notice). `RestoreOutcome` lets Settings say "nothing was changed" only when nothing was. `BackupFileValidator`: header, settings (enums, finite and ranged numbers; an unknown Claude model keeps the phone's), ingredient edits (ids, names, aisles, display policies, units, lengths, duplicates, names claimed twice, missing or circular replacements, missing swaps), plus the database's checks (usage counts, text lengths). The first file format still reads. The key and its flags are never touched — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*backup*" --tests "*SettingsViewModelTest*" :data:testDebugUnitTest --tests "*BackupTest*"`
- [x] 9.3 Shop mode walks the store's order even when planning groups by recipe (the plan keeps its grouping); "Now" is the aisle at the top of the screen while it has something left, read from the same scroll position as "Next" (`nowAisle` / `nextAisle`), and the pinned bar says "1 of 6 bought · Now: Produce" so the current aisle is visible with its header scrolled away; TalkBack reads "Bought / Partly bought / Still needed" and "Mark bought" on both list screens and the item sheet, and "Next aisle: Dairy & Eggs" on the jump — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*.list.*"`
- [x] 9.5 Servings on Meals: the stepper counts from the last tap, not the list's value a frame ago (four fast taps are four servings); a burst is one "Weeknight chilli serves 8" with one Undo back to where it began, sent once the taps stop; never below 1 or above 99; a meal removed meanwhile says so (`ListRepository.rescaleUse` now answers whether the use was there), and a removal waits for a servings change still in flight. Words: "Mark bought / Mark not bought" on the item sheet and as the tick's spoken action, "Or pick lines from the page" — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*Meals*"`
- [x] 9.6 `app/src/androidTest` (`DeviceScenariosTest`: A quick shop through the real composables, B weekly meals from saved recipes, C backup through a real file with Undo, D an interrupted restore finished at the next start, E shop-screen TalkBack and target sizes) on a throwaway container (`DeviceContainer`); `tools/verify.sh` compiles it (`:app:assembleDebugAndroidTest`), CI's new `device-tests` job runs it on an API 34 emulator, non-blocking (KNOWN_ISSUES #15). **Not run here** (no KVM). The simulator script now tells a hung `monkeydo` apart from a refused connection and prints both logs (#12 stays open). Hand-off D checklist in docs/HANDOFF.md — check: `tools/verify.sh`
- [x] 9.4 Extraction, measured again: `testdata/eval/held-out-2026b.json` (40 unseen lines, written before the parser saw them) joins the hybrid gate's report. The rule parser keeps 39 and reads 95% of them right, so the strategy stays rules-first; one real defect fixed (a pasted bullet or "- " hid the amount). Report and judgement calls in docs/reports/hybrid-gate.md — check: `tools/gradle.sh :core:test --tests "*HybridGateTest*" --tests "*RuleParserTest*"`
- [x] 9.7 Screenshots re-recorded and looked at in both themes (`docs/contact-sheet.png`): the shop screen's "Next" button squeezed its arrow to a dot when the aisle name was long; the label now gives way instead. README describes the app as it is now (rules-first reading, Shop, Meals, backup). Docs updated: KNOWN_ISSUES #12, #14, #15, HANDOFF (Hand-off D), hybrid-gate report — check: `tools/contact-sheet`
- [x] 9.8 Adversarial review (docs/design/fourth-pass.md: scenarios A, B, C, scores): a recipe's "(1 partly bought)" said the opposite for a recipe whose own share was unbought, so recipe labels say only "N still needed"; a servings tap followed at once by leaving Meals could be cancelled with the screen, so the write runs on `applicationScope` (undispatched, in tap order) and only the message is the screen's. The first emulator run of the device scenarios failed; the job now prints each failing test into the log — check: `tools/verify.sh`

# Release A — Verified and dependable (docs/design/release-a.md)

## Step A
- [x] A.1 `a_quickShop` (run 39631467809): the test tapped the next row before the last tap had landed, so it re-tapped a row that had not folded yet. Each tap now waits for its own effect; a transcript of the field and the list is printed on failure. Device tests are blocking (KNOWN_ISSUES #15).
- [x] A.2 Start-up barrier: `AppContainer.startup` (Starting → Recovering → Ready, or Stuck). Restore recovery, then the watch epoch, then the catalogue re-key; the watch coordinator, shares and the import worker `awaitReady()`; `StartupScreen` until Ready, and a restore that cannot finish asks.
- [x] A.3 Restore: `restore()` validates its input itself; the journal's directory is flushed after each rename and on end; provider tests through MediaStore; a real process death mid-restore on the emulator (`tools/device_process_death.sh`).
- [x] A.4 Meals headline counts each list row once (`rowsStillNeeded`); servings changed after a finished trip no longer revive the bought row; Undo of a removal after the shared row had gone (found by the invariant test) no longer crashes.
- [x] A.5 Watch: `WatchAcceptanceTest` (offline batch, re-sent batch, wrist undo of a phone purchase, ticks across a restore). The simulator hang is an "Error" dialog under Xvfb (KNOWN_ISSUES #12); the job stays non-blocking.
- [x] A.6 Performance probe at 20/60/150 items with budgets at about 3x the baseline (docs/reports/performance.md); CI artifacts kept 1–3 days, releases untouched.
- [x] A.7 Adversarial: `ListInvariantsTest` (seeded random weeks, sequential and four racing writers).

| Check | Where | Result | Blocking |
|---|---|---|---|
| `tools/verify.sh` (ktlint, unit tests in every module, assemble, androidTest compile, manifest, secrets) | container | green | yes |
| Device scenarios, `connectedDebugAndroidTest` | CI, API 34 emulator | 8 consecutive passes over 4 runs | yes (from this release) |
| Process death mid-restore, then recovery | CI, API 34 emulator | passed in 3 runs | yes |
| Performance probe | CI, API 34 emulator | within budget except the first 300-recipe search (budget then set from it, #16) | yes |
| Watch build (fr245) and Monkey C compile | CI | green | yes |
| Watch unit tests in the simulator | CI | not run: Error dialog (#12) | no |
| Real phone, cloud provider, real Forerunner 245 | you | Hand-off E | — |

# Release B — Make weekly shopping effortless (docs/design/release-b.md)

## Step B
- [x] B.1a The meal plan's data: `PlannedMeal` (week, library key, servings, link to its use), `Trip`/`TripItem` and `Regular` tables (schema 5, migration 4→5 plans every recipe still on the list in the week it was added, linked); `Week` (Monday start, by epoch day); `Planner` (plan, remove with Undo, servings through `rescaleUse`, repeat a week, preview and add a whole week in one transaction, idempotent). An import plans itself for this week; an edit, Remove from list and their Undo keep the link. `PlannerTest` (18), `WeekTest` (4), two new migration tests.
- [x] B.2a Shopping history and Buy again, data: Finish shopping keeps a trip (one row per item bought, `byHand` when any of it was added by hand), its Undo takes the trip back, 26 kept. `BuyAgain`: pinned, or bought by hand on 2 of the last 8 trips (recipe ingredients never count); an item on the list is shown there and never doubled; Add all in one write with an Undo that never takes back something bought since; Repeat last shop; pin, hide, clear history (pins stay). `ShoppingList.withdraw`. `BuyAgainTest` (8), `WithdrawTest` (2).
- [x] B.3a At home check, data: `HomeCheck`, one row per cupboard ingredient the list's recipes still need (or a staple put back on it), however many recipes share it; Have/Need in one transaction for any number, line-exact Undo; bought and hand-added amounts never move; staples unchanged. A recipe whose every line is at home keeps its lines in "At home". `HomeCheckTest` (4).
- [x] B.4a Backup: the plan, trips, trip items and regulars go in the file (`planVersion` 1), validated (ids, references, servings, weeks, aisles, amounts); a file from before the plan restores and plans its recipes on the list once. `BackupPlanTest` (3).
- [x] B.1b Plan this week's shop (the Meals screen, rebuilt): the week with ‹ › and Today, meal cards with their shopping state, servings and Remove (saying what comes off), Repeat the last planned week, saved recipes to plan (twice allowed), Buy again chips (Add all, the rest of last shop, long press to pin or hide), the At home check (Have it / Need it / Have all), and one primary action: Add N meals to the list (with what it will do), else Start shopping. The List tab's "Plan this week's shop" card for someone who has shopped before, and an empty list's "Plan this week" / "Last shop's N items". Settings › Data › Clear shopping history. `MealsViewModelTest` (6), `MealsScreenTest` (9).
- [x] B.4b Device scenarios A–F (`WeeklyShopScenariosTest`): a first list needs no planning; a returning weekly shop the quick way and item by item, each counting taps, typed entries and time (HyperShopEffort, printed by `tools/device_perf.sh`); a mixed list merging recipe, typed and regular; a part-bought shop surviving a restart and a servings change; next week planned without touching this shop; a backup carrying the plan and history. `PerformanceProbeTest.planningAndHistoryAtScale` (300 recipes, 12 weeks of plans, 26 trips of 60 items).
- [x] B.5a Adversarial, first findings: `PlanInvariantsTest` (8 seeds × 120 steps of planning, adding weeks twice, servings, ticks, finishes, clears, Buy again, At home and their Undo; links, no shared or dangling use, no requirement open twice, no week previewing meals with none waiting) found Undo of two deletions stamped in one millisecond reviving two rows with one key (a crash on the live-key index): `undoDelete` now brings back one row per key. The Plan screen lists the 8 latest recipes until a search or "Show all", so a long library never buries it.
- [x] B.5b Adversarial review findings, fixed with regression tests. (1) Removing a meal took its bought shares with it: now only what is still needed comes off (`ShoppingList.withdrawKeeping`/`reinstate`), Undo puts that back. (2) Undo of "Add to the list" after something was bought dropped the purchase: it now takes back only what is unbought. (3) A cupboard line set aside after the rest of its meal was bought and finished could not be put back: "At home" follows the Recipes tab's rule. (4) A line partly bought could be set aside and then not put back at the right amount: "Have it" leaves part-bought lines on the list. (5) A recipe item whose amount was raised counted as bought by hand: a trip item is by hand only when nothing but hands put it there. Also: Undo of Remove from list is refused, not doubled, once its meal went on again; a recipe already planned that goes on from elsewhere is that meal, not a second; trips are capped in a backup. On the device, the plan's snackbar covered its Add button (the tap landed on the snackbar): snackbars sit above the Plan screen's bottom bar, as on Review. The device job's scenario B drives the whole app through it (a JVM copy of that flow, `PlanFlowTest`, was dropped: an app hosted under Robolectric outlived its test and failed later ones).
- [x] B.5f Found by the device job's scenario B: Start shopping on the Plan screen set shop mode but stayed on the Plan screen (navigating to the List tab restored its saved stack, which held the Plan screen). It now pops back to the list.
- [x] B.5j Device job green on 988e3cf (scenarios A–F, process death, every performance budget). The weekly shop measured on the emulator: 6 taps and nothing typed the quick way, 15 taps and 7 typed item by item, against about 21 taps and 7 typed before Release B counted from main's code (docs/reports/release-b-effort.md).
- [x] B.6 Bug hunt after the merge (four read-only reviews over the data layer, the view models, backup and the watch, Claude and extraction; every fix with a regression test). Plan: a meal taken off unbought ("Clear all") and then added from the Recipes tab or a share planned a second meal, so "Add 1 meal" doubled it — one `pendingOn` rule for the planner and `apply`; Undo of an import that went on as a meal planned earlier deleted that meal (it is unlinked now), and took back what was bought meanwhile (now only what is still needed); "Remove from list" on the Recipes tab took bought shares with it (`ListRepository.removeFromList`: a purchase stays, the recipe stays as bought, Undo puts back what went); a servings increase kept the share's `createdListRev`, so a stale watch tick covered the extra (the grown share is a new requirement, as an edited amount is); the 7-day purge wrote without bumping `listRev`, so the Recipes tab kept stale progress until the next change; shop mode outlived a list emptied by hand or by a removed meal (the view model ends it whenever the list is empty); the List tab's "This week" card held the week it was created in; hiding a pinned Buy again chip lost the pin on Undo. Backup: a recipe serving 100 (which the extractors allow) made the app's own file fail validation, so a restore could not roll back and Undo refused; `{"format":{}}` crashed the inspection; a file before the plan carrying plan rows was planned twice, a meal could link to the hand-added use, a store list without store 1 broke the restore mid-transaction; restored trips are capped. Library: "use instead" could go round in a circle and a reset left dangling references (both refused by the backup validator); names and notes capped as the validator caps them. Claude: a call cancelled after `message_start` (Back, "Paste the ingredients") lost its usage; the reply has size caps; "Select lines manually" ran Claude in the screen's scope. Import: the review gate is read when Claude would be called, not when the share arrived (a 20 s fetch, the user gone). Extraction: a page declaring its charset only in `<meta>` was decoded as UTF-8. Left open, written up: KNOWN_ISSUES #20 (Edit replaces a use and so undoes its purchases), #21 (Undo of a restore), #22 (snapshot pages keyed by `listRev` alone) — check: `tools/verify.sh`
- [x] B.7 Known issues 20–22 closed. (#20) An edit no longer undoes a purchase: `ShoppingList.inheritPurchases` runs in `apply`'s transaction when a use is replaced — per ingredient what was bought stays bought on the row it was bought on (a finished row stays finished, its extra on the live row), the new amount is still needed only beyond it, fewer than were bought leaves the bought amount at the new one, and an ingredient the edit dropped keeps its bought share with no line; the meal follows the new use as before. (#21) Undo of a restore is refused once the list has moved on (`epochAndRev` differs), so a tick or a finished trip after a restore is never taken back. (#22) Every snapshot page names its build (`bn`, additive, no version bump; both protocol declarations, docs/garmin-protocol.md); the watch and its Kotlin model throw away the pages held for an `lr` when a page from another build of it arrives, so two builds are never assembled into one list. Not closable here, said so in the table: #5 and #7 need a real phone, #12 a desktop simulator, #19 real people; #13, #17, #18 are by design; #2–#4 are container workarounds — check: `tools/verify.sh`

# Release C — Exceptional polish and real-world quality (docs/design/release-c.md)

## Step C
- [x] C.0 Audit and baseline: five read-only reviews (extraction, UX and visuals, accessibility, performance, security) condensed into docs/design/release-c.md with a prioritised plan; an independent extraction set, `testdata/eval/release-c-2026.json` (285 lines: 267 read from 32 real recipe pages on 2026-10-22, provenance in `release-c-2026-SOURCES.md`, plus 18 clearly marked synthetic pasted-list lines), labelled by reading, never by a parser; `ReleaseCEvalTest` scores the whole pipeline field by field (name, amount, unit, catalogue match, aisle, optional, garnish, "A or B", the shown amount) and prints the gate's confusion table (incorrectly accepted against caught). Baseline frozen in docs/reports/release-c-extraction-baseline.md: 72 % right, 47 of 243 accepted lines wrong — check: `tools/gradle.sh :core:test --tests "*ReleaseCEvalTest*"`
- [x] C.1 Extraction, fixed where the rules were confidently wrong (audit X1–X14): an amount after the name ("Eggs 6", "baby marshmallows 2 handfuls", "Eggs - 6, large"), lengths ("2cm piece ginger" is one piece, the length a note), decilitres, "a drizzle of" and the other kitchen measures, a unit after a size in brackets ("1 (16-ounce) jar"), two lines sharing a head ("salt and black pepper" stays flagged; "chicken thighs or breasts" keeps the head), qualifiers only when the catalogue phrase ends the name, a counted "pepper" is a bell pepper, spaced dashes cut like commas, metric notes only when the whole note is one, hyphen-blind catalogue lookup, super- and subscript digits, forty prep words and the catalogue synonyms the set showed missing (black cardamom, dried fenugreek leaves and 15 synonyms). Six labels corrected after the baseline, each recorded in `release-c-2026-SOURCES.md`; nothing under `testdata/ingredients` touched. On the independent set: 72 % → 88 % right, incorrectly accepted 47 of 243 → 19 of 258 (the 19 are naming conventions, listed in docs/reports/release-c-extraction.md), flag rate 15 % → 9 %; frozen golden gate 100 %/100 % — check: `tools/gradle.sh :core:test --tests "*ReleaseCEvalTest*" --tests "*HybridGateTest*"`
- [x] C.2 Review corrections (audit R1–R6): what you fix on the review stands over "Ask Claude" (an edited, renamed or swapped line keeps your reading, matched by the line as written or by its place; a removed line stays removed; an edited line is what Claude reads); a swap or a rename settles the line's "check" flag; "Remove from recipe" is an error-coloured button with Undo that puts the line back where it was; every line on the sheet has an Amount field ("2", "500 g", "1 tbsp") starting from the amount as read; an aisle move asks "always or just this time" like the list's sheet and is announced with Undo; the parser's reasons are shown in plain words with what to do, and a flagged row shows the recipe's own line under the reason — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*Review*"`
- [x] C.3 Journeys (audit U1–U9): the shop screen's way back is "Edit list" ("Plan" is the week screen alone); a ticked row stays in place for 2.5 s with its tick filled, so a mis-tap is undone by tapping again and the tick animation plays; the list's hero keeps one mosaic instead of re-seeding on every tick; Clear all, Remove a meal, Remove from the list, Remove from saved recipes, and the library's Reset/Delete go straight through on their existing Undo (the review asks only before discarding edits to a saved recipe, which have no Undo); the Shop bar keeps Finish in place (disabled until something is bought) and the next-aisle label may wrap; the week screen lights the List tab; backup failures are said in plain words; "Onion is already on the list" is a message with "Add 1 more" (or the typed amount) one tap away instead of a dialog in the way of typing; "Add a meal" sits right under the meals; badges read "Read by Claude" / "Waiting for Claude" / "Read offline" — check: `tools/gradle.sh :app:testDebugUnitTest`
- [x] C.4a Accessibility, first pass (audit A2, A4–A6): the Shop screen's "N left" is a polite live region, so a tick is spoken although the bought row folds away; progress bars are not read out beside the text that already says it; screen titles, section labels and sheet headers are headings; regular chips, bought rows, the review's servings number, sheet switch rows and the library's switch are 48 dp targets; the nav bar grows at 200 % font scale instead of clipping; "More" buttons name their recipe; the library's save error and the key test's result are announced; the home-check rows and meal cards read as one node each; the review row's warning icon is not read twice — check: `tools/verify.sh`
- [x] C.6 Performance, measured first (docs/reports/release-c-performance.md): `QueryBudgetTest` counts the reads one tick costs with the list screen's flows collected as the route collects them; the plan card's flows are not collected while the shop screen is up (28 → 23 reads a tick), Buy again reads the list the repository's flow hands it instead of loading it again (37 → 32 while planning), the planner reads the week's recipes in one query instead of one per meal; the budgets are held by the test. Also: `voice-test.log` capped on disk, the camera's copy of a recipe photo deleted once stored. Left alone with reasons in the report (eager list flow, the meals screen's recomputes, archived uses, the device probe's clock) — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*QueryBudgetTest*"`
- [x] C.5 Visual pass: the re-recorded screenshots looked at in both themes (list, shop, review, review sheet, plan, recipes; docs/screenshots); the identity holds with the scrim; one thing seen and fixed: the review's plain-language reasons read as "Check: …: …" with two colons and said "on the sheet" while on the sheet, so they are one clause each ("the recipe offers a choice; the swap button takes the other") — check: the screenshots
- [x] C.7 Real-world scenarios D–F (`ReleaseCScenariosTest`, with A–C in `ScenariosTest`): D a week planned, shopped in part, a meal removed mid-shop (nothing bought is undone, Undo brings the meal back, Finish leaves the plan alone); E a corrected amount outlives Ask Claude, the recipe edited after a purchase keeps the bought 300 g and needs only the extra; F a page with no recipe fails without touching the list and is recovered by pasting the lines, merged with what is there. The manual acceptance checklist is Hand-off G in docs/HANDOFF.md (twelve checks: three real recipes, correcting a line, the one-handed shop, TalkBack, looks, edit after buying) — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*ScenariosTest*"`
- [x] C.8 Adversarial review of the whole diff (docs/reports/release-c-final.md § 8): two found and fixed with tests (a typed amount now settles an unknown-unit flag; a tick, untick, tick within the moment keeps the full moment), the rest traced and found clean — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*ReviewCorrectionsTest*" --tests "*ShopScreenTest*"`
- [x] C.9 Reports (release-c-final.md), KNOWN_ISSUES 23–25, HANDOFF (Hand-off G and the continuation note), PR; the device job on the PR then showed every full-app scenario timing out: C.4a had given the nav bar a minimum height in place of a fixed one, and since Scaffold offers the bar the whole screen as its maximum and the tabs fill the bar, the bar filled the screen on a device (Robolectric did not show it). The bar is now its tabs' intrinsic height, at least 60 dp; `NavBarTest` measures it inside a full-height parent ; the job then showed scenario A unticking the row it had just ticked ("the first tick" is the lingering row for 2.5 s), so the device scenarios and the probe tap the first tick still "Still needed", as a shopper does — check: `tools/verify.sh`, CI's device job green
- [x] C.4b Accessibility, second pass (audit A1, A3) and the tests: a scrim under the text on the bright half of every hero (list, review, recipe cards), so white 14 sp text clears 4.5:1 on all eight palettes (`ContrastTest` walks every palette across the width, worst case shading); the review's "Nothing to add" is said in the hero summary in full contrast, not only by the disabled button; the review title is a heading; semantics tests pin the Shop count as a polite live region and heading, 48 dp targets (regular chips, bought rows, servings, switch rows, the library's "Always at home"), screen titles as headings, and the nav bar's labels unclipped at 200 % font scale with the week screen lighting the List tab — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*ContrastTest*" --tests "*NavBarTest*"`


# Quality pass — final correction (docs/reports/quality-pass.md)

## Step Q
- [x] Q.1 Review corrections are filed by occurrence, not text: a recipe saying "100 g sugar" twice had an edit to one land on both after "Ask Claude", a removal take both, a reorder by Claude produce three, and reopening the review forget every correction (9 of 10 new tests failed on d680257). Each review line now has a `LineOrigin` (its source text and which occurrence of it), kept on the job with the corrections (`ImportResult.origins`/`corrections`, no migration); Claude's answer is lined up by `LineIdentity.reconcile` — text and occurrence, sections when both sides name them, position only for wholly unmatched (translated) lines when the counts agree — and anything it cannot line up is left as the review had it and marked to check, never moved onto another line. The source lines Claude reads no longer change on an edit or a removal. `LineIdentityTest` (14), `DuplicateLinesReviewTest` (10: edit either occurrence, both, remove either, Undo, a reorder, reopening, Cancel and its Undo, an edit after buying, the merged total) — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*LineIdentityTest*" --tests "*DuplicateLinesReviewTest*" --tests "*Review*"`
- [x] Q.2a A second held-out set, `testdata/eval/final-2026.json`: 137 real lines from ten recipe pages in no other set (BBC Good Food ×5, RecipeTin Eats ×3, Minimalist Baker, Love and Lemons; fetched 2026-10-23), labelled by reading and committed in this step, before any parser was run on them (provenance and conventions in `final-2026-SOURCES.md`) — check: the commit touches nothing but the labels
- [x] Q.2b The extraction evaluation is a gate, not only a report. `ExtractionEval` (shared by both sets) keeps every Release C metric and table; `EvalGate` holds each set to a recorded baseline line by line (`release-c-2026-baseline.json`, `final-2026-baseline.json`): a line that was right and is now wrong fails, a wrong line newly let through fails, an improvement fails until the baseline is updated in the same change, and the labels' checksum is recorded, so a label cannot be changed without a correction entered in its SOURCES file. `EvalFloors` keeps the totals (in lines) from going down. `CriticalLinesTest`: 40 lines where a mistake is the wrong product or amount (bicarb vs baking powder, self-raising vs plain, ground vs fresh ginger, tins, mince, tsp vs tbsp, ranges, US cups by weight), each pinned through parse, catalogue, aisle and the shown amount in metric and imperial. Measured on d680257: Release C set 251/285 right (88 %), name 88 %, quantity 284, unit 281, catalogue 249 (87 %), 19 of 258 accepted lines wrong — as reported; the new held-out set 107/137 right (78 %), 19 of 114 accepted lines wrong (17 %). Three deliberate local mutations (every "tablespoon" read as a teaspoon; "baking soda" filed as baking powder; "400g tin" no longer a container) each failed the gates (the old test passed all three); none was committed — check: `tools/gradle.sh :core:test --tests "*EvalTest*" --tests "*CriticalLinesTest*"`
- [x] Q.3 Product identity and practical amounts, from the errors both sets show (every rule only reaches an entry the catalogue has). Wrong product or shelf, fixed: tins of whole or plum tomatoes and "canned crushed tomato" were fresh produce (now tinned: `RuleParser.shelf`, "canned"/"tinned" are qualifiers, three tinned synonyms); "Beef (minced …)" and "pork (minced)" were a joint (now the mince); fresh egg lasagne sheets were dried pasta (now chilled fresh pasta); "1 recipe Italian Dressing" was an item called "recipe" (now the dressing, flagged as made from another recipe); braising steak and stewing beef are their own entry instead of generic beef. Amounts: Parmigiano Reggiano "PDO cheese" and "mascarpone cheese" are the catalogue's cheeses (`Normaliser`, cheese entries only, so cream cheese stays cream cheese) and so are weighed, not shown in ml; "flax seed/linseeds" and "cooking salt / kosher salt" take the side the catalogue knows; "long- or short-grain brown rice*" is brown rice (footnote mark dropped); semolina has an entry and a density (167 g a cup, so 2.1 cups is 360 g); a cup of something bought by weight or count with no known density shows the recipe's cups, never millilitres (a deliberate change to `DisplayTest`'s "240ml" of okra); "small bunch thyme" is one bunch; 998 g reads "1kg", not "1000g". Bacon lardons and beef bouillon cubes are synonyms. Two Release C labels named a tin by the fresh vegetable's name and were corrected (recorded in its SOURCES file). Release C set: 251 → 259 of 285 right (88 % → 91 %), incorrectly accepted 19 → 11. Held-out set: 107 → 115 of 137 (78 % → 84 %), incorrectly accepted 19 → 11; its first reading (78 %) is the independent figure, since its errors then guided some of these fixes. 22 more critical lines; `ShoppingOutcomeTest` takes a UK and a US recipe from line to list and watch text in metric and imperial through a servings change, a purchase and the At home check — check: `tools/gradle.sh :core:test :data:testDebugUnitTest --tests "*ShoppingOutcomeTest*"`
- [x] Q.4 One acceptance plan for the hardware this container does not have: Hand-off H in docs/HANDOFF.md (24 checks, each with what to expect and what to capture when it fails) replaces the unanswered Hand-offs E, F and G, adds the duplicate-line review check, the new product and unit readings, largest-font and daylight readability, the Plan screen's density, and the Garmin checks the brief lists (first sync, offline ticks and Undo, reconnection, rapid ticks, shared-ingredient and recipe changes while disconnected, restore and epoch change, restart, snapshot build identifiers on a long list, the Monkey C tests on a desktop). No phone or watch was reachable from here, so none of it has been done; no UX change was made without evidence of a problem — check: docs/HANDOFF.md
- [x] Q.5a CI that can be enforced: `connectiq.yml` now runs on every PR (a `changes` job decides whether the watch was touched; the compile runs only then) and ends in one `Connect IQ result` job that passes when the watch was untouched or compiled cleanly, so it can be a required check without blocking PRs it skips; the simulator job lost `continue-on-error`, so a failed run shows red (it stays on request only, never required). docs/github-protection.md says what main requires and why — check: the PR's checks
- [x] Q.6 Adversarial review (two independent reviewers, given the code and not my conclusions; docs/reports/quality-pass.md § 8), every confirmed finding fixed with a regression test. Review identity: a translated Ask Claude that could not be lined up added Claude's line beside the user's corrected one (400 g of flour) or brought back a removed line (now the review's lines stand, marked); the Claude call shared by a second Ask Claude after Stop was reconciled against the review as it was before the edit, and an answer saved by a call that outlived the screen overwrote edits made after Stop and was shown on reopening without the corrections over it (now reconciled after the answer arrives, against the review as it is then; the saved answer carries the job's current edits and the lines it replaced, `ReviewLines`, laid over on opening); a typed line counts as the user's; a late answer after Cancel brought the import back (`finishJob` skips DISCARDING); a split line was sent to Claude once per part (`LineIdentity.sourceLines`). Parser: a slash between two products silently kept one ("milk/dark chocolate" → milk, "salt/pepper" lost the pepper) — now only two names for one catalogue entry collapse, anything else is flagged as a choice ("cooking salt / kosher salt" is now flagged: one held-out line fewer right, 115 → 114); "canned"/"tinned" turned tinned salmon, peaches and crab into fresh ones — a tin the catalogue only knows fresh keeps the word; the tin and mince rules read the whole line ("4 ripe tomatoes (or 400g tinned)" became 4 tins, "lamb, tossed with ground cumin" lamb mince) — now only the name's own words and brackets; the footnote filter dropped "%" and "&". Re-key: an item keyed `cat:beef` named "stewing beef" would split from new braising steak (re-key now moves a `cat:` item whose name the catalogue files elsewhere, leaving overrides and staples on the old key). Gate: per-line fields and the flag are now held (`EvalGate` signatures), floors are exact, `HYPERSHOP_EVAL_UPDATE` fails its own run and `verify.sh` refuses it, and a label change after the gate needs its checksum under "Label corrections". Not fixed, recorded: KNOWN_ISSUES #29 (Claude's answers do not get the tin/mince readings) — check: `tools/verify.sh`
- [x] Q.7 Final verification and the report (docs/reports/quality-pass.md, sections 1–12): `tools/verify.sh` green on every step, CI on PR #60; what passed, what only compiled and what was not run are kept apart — check: the report § 9
- [x] Q.7b CI's device job on PR #60 failed in Release B's scenario B (item by item): "pick-add-…fish-tacos" was found, then gone when pressed — the Plan screen's picks re-sort after the previous one is planned. Nothing in this pass touches that screen; the scenario's tap now looks again until the press lands (as a person does), instead of finding once and pressing a node that may have just been laid out again — check: CI's device job

# Recipe notes — rating, cooking notes and a photo for saved recipes

## Step R
- [x] R.1 Data: `RecipeNote` (by library entry, so it outlives Edit and Add again: rating 1–5, cooking notes up to 4,000 characters, a photo file name and the page photo's address), schema 6 with migration 5→6 (a new table only), repository writes (`setRating`, `setCookingNotes`, `setRecipePhoto`, `offerRecipePhoto` that never replaces a chosen photo), kept when a recipe leaves the library so Undo brings it back; in the backup (older files restore without), validated (rating range, lengths, a photo is a bare file name of the app's own pattern, never a path). `RecipeNotesTest` (5), the migration chain tests take 5→6 — check: `tools/gradle.sh :data:testDebugUnitTest`
- [x] R.2 The recipe's photo. The extractor reads the page's own photo (JSON-LD `image` as a URL, a list or an ImageObject; microdata; then `og:image`), made absolute, http(s) only; `SafeFetcher.fetchImage` fetches it with the page's checks (https, public addresses, redirects re-checked, 30 s) but only JPEG, PNG or WebP up to 8 MB; `RecipePhotos` decodes, scales to at most 1280 px, re-encodes as a JPEG named by its hash in the app's own storage, and records it on the recipe's note. Offered when a recipe is added or saved from a page (in the app's scope, so leaving the review does not stop it), never over a photo already chosen; one chosen from the phone's photos (the system picker, no permission) replaces it; Remove deletes the file; a photo known but missing (after a restore onto another phone) is fetched again. `RecipePhotosTest` (4), `SafeFetcherTest` +1, `ExtractorTest` +1 — check: `tools/gradle.sh :extract:test :app:testDebugUnitTest --tests "*RecipePhotosTest*"`
- [x] R.3 Recipes tab: a saved recipe's card shows its photo (in place of the mosaic tile, decoded small) and "★ 4/5"; its sheet opens with the photo, then "Your rating" (five 48 dp stars read as one choice of five; the same star again clears it), "Cooking notes" (kept on Save, so a stray tap never changes them), and Choose a photo (the system picker, no permission) / Use the recipe's photo (fetches the page again for a recipe saved before photos were kept) / Remove photo. The sheet follows the library live. Photos known but missing are fetched once when the tab opens. `RecipeNotesViewModelTest` (3: a page's photo arrives after Add with no further tap, an older recipe gets its page's photo, stars toggle and notes outlive Add again), `RecipesScreenTest` +2; docs/screenshots/recipe-notes-light.png — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*Recipe*"`
- [x] R.3b `tools/verify.sh` on R.3 stopped at ktlint (one line over 140 characters in `RecipesViewModel`); wrapped — check: `tools/verify.sh`
- [x] R.4 Switching "On the list" / "Saved" moved both labels about 13 dp each way: Material's segmented button draws a checkmark beside the selected label and re-centres the pair. Every segmented control in the app (Recipes, Settings, the ingredient library, the voice test) now has no checkmark; the fill says which side is on. `RecipesScreenTest.switchingBetweenOnTheListAndSavedLeavesTheLabelsWhereTheyAre` measures the labels themselves (it fails without the change: 89 → 76 dp and 278 → 291 dp) — check: `tools/gradle.sh :app:testDebugUnitTest --tests "*RecipesScreenTest*"`
- [x] R.5 CI's device job on PR #61 (on R.3) failed in Release B's scenario B with "performMeasureAndLayout called during measure layout": the Q.7b retry pressed the control from inside `waitUntil`'s condition, which can run mid-frame. The scenario's tap now waits, presses outside the wait, and looks again only if the node had gone — check: CI's device job
- [x] R.6 CI's "Build and test" on PR #61 failed in `ReviewViewModelTest.stopWhileRetryingClearsTheSpinner` at `claude.shutdown()` (an IOException after the assertions had passed): the fake Claude held its reply 5 s, and MockWebServer's shutdown waits for a held reply only about that long. Held 2 s now, still in flight when Stop is tapped — check: the test, three runs
- [x] R.7 Brighter heroes, at the owner's request (accessibility is not a concern for a one-user app): Release C's black scrim over the right half of the mosaics is gone, headers run to the palette's brightest end (no `HEADER_END`), and every facet is lifted 8% toward white (`LIFT`). `ContrastTest` keeps only the pill ink check — check: screenshots re-recorded, app unit tests
- [x] R.8 A recipe's photo is its picture on every screen that shows it, at a size to know it by: `RecipeArt` (photo, else its mosaic) and `RecipeBackdrop` (photo shaded top and bottom under white text). A tall photo band on its card in On the list and Saved, behind the review header, at the head of the list-recipe sheet, 56 dp on the list's recipe cards, 72 dp on planned meals and 56 dp on recipes to plan (were 36–40 dp tiles). One `RecipePhotos.paths()` flow feeds every screen, by library key — check: screenshots, `aRecipesPhotoIsItsBandOnBothTabs`
- [x] R.9 CI's device job on PR #62 failed in scenario B: a pick, scrolled to, left the screen when the Plan list re-laid out, and `tap` waited 15 s for a node that was no longer composed. A tap on a row of that list now scrolls back to it each time it looks again (picks and the At home check) — check: CI's device job

## Step S — stability and data integrity

- [x] S.1 Scenario B's root cause, replacing R.9's re-scroll loop: planning a meal puts its card *above* the picks, and it arrives from Room through the screen's flow after the tap's `waitForIdle` has returned (Compose idling does not cover a flow on another dispatcher). The next `scrollTo` raced it; the late card pushed that pick out of the composition and the tap waited for a node that was gone. `planPick` now waits for the plan in the database *and* the screen's own "N meals" before the next scroll; the At home rows wait for the row to leave the screen too. Timeouts name what was awaited, the planner's meals, the summary and the tags on screen — check: CI's device job, repeated with `device_repeats`
- [x] S.2 Shared photos stay: photo files are named by their content, so two recipes with one picture share a file, and `replace` deleted it from under the other recipe. Ownership is now the database's: a file is deleted only after the write that stopped using it has committed, and only when `photoUses` is 0; every photo change, `sweep`, backup and restore runs under `RecipePhotos`' one lock (`exclusive`); `store` flushes and renames whole, and reports a failed rename instead of naming a missing file. What a failed or interrupted change leaves (an unnamed file, a `.part`) is swept at start-up, after any interrupted restore is resolved — check: `PhotoOwnershipTest` (shared remove/replace, last reference, concurrent changes, write never recorded, no sweep during a restore)
- [x] S.3 Backups carry the recipe photos: a zip (`BackupArchive`) of `manifest.json` (first: each photo's name, SHA-256 and size), `backup.json` (the plain backup, byte for byte, so it takes the same checks) and `photos/<name>` once per file. A plain JSON backup still restores. Read as hostile: only those entry shapes, each once, never used as paths; inflated bytes capped per entry and in total; a photo must hash to its name and its manifest entry and be a JPEG no larger than the app writes. Photos are staged in the cache at inspect, moved into the photo folder before the restore's journal is written (harmless if never used: swept), and a recipe whose photo will not be a file loses the name (keeping a page's address, to fetch again), so the database never names a missing file. Restore, recovery and backup hold the photo lock, so the sweep never runs mid-restore; the old photos stay until the next start's sweep, so Undo has them. "Backed up …" and the restore prompt say how many photos, and how many are missing — check: `PhotoBackupTest` (chosen, several, shared, page photo, none, old JSON, over existing photos with Undo, killed at every stage, damaged journal, failed restore, corrupt/missing/oversized/bombed/duplicate/traversal/truncated archives, newer version, provider stream), `DeviceBackupProviderTest.aChosenPhotoTravelsThroughAProvider`
- [x] S.4 Two identical lines side by side stay two: `sourceLines` dropped a line whose text matched the one before it, meant for a line Claude split ("salt and pepper" → salt, pepper), and so sent "100 g sugar" once for a recipe that says it twice. Lines now carry where they came from (`ParsedIngredient.sourceLine`, kept in the stored JSON, no migration): the rule parser numbers each line, Claude's reading is numbered against the lines it was sent (`LineIdentity.attach`: by text, one occurrence per ingredient, a name already seen in a run starting the next occurrence), a saved recipe's lines are renumbered with the text they are sent as (`reread`), and a line typed in review gets the next number. `sourceLines` groups by number; a line stored before numbers groups only with neighbours that share its text *and* name a different ingredient. Section headings go to Claude before their lines — check: `SourceLinesReviewTest` (adjacent both sent and both bought, split once, identical splits once each, sections, edit/remove/Undo of one adjacent occurrence through Ask Claude, a recipe stored before numbering), `LineIdentityTest`; the eight fail with the old rule put back
- [x] S.1b CI on S.1 timed out in `planPick` with the plan in place: its diagnostics showed the summary reads "19–25 Oct · 1 meal · …", and the wait looked for it to *start* with "1 meal". It now looks for that part of the summary — check: CI's device job, repeated
- [x] S.5a Docs: ADR 003 (the backup archive), Hand-off checks 25–28, `docs/github-protection.md` re-checked (main still unprotected; the session's proxy refuses ruleset writes, HTTP 403)
- [x] S.5b Adversarial review (an independent reviewer, then each finding reproduced): (1, high) an archive entry name that is not valid text threw `IllegalArgumentException` past every catch and crashed inspect — refused as damaged now; (2, medium) one damaged photo already on the phone went into the archive and made the whole backup unreadable — `BackupArchive.isIntact` checks each before it goes in, a bad one is counted missing and said; (3, 4, low) replacing a photo deleted its old file at once, which the other side of a restore left for the next start, or a restore's Undo, could still name — deletion is now only the start-up sweep, run before Ready (after recovery, so before any restore can start); (5) a damaged same-named file on the phone is replaced by the archive's checked copy; (6) a restore brings in only photos a recipe names, and leftover staging is cleared at start-up. (7, low, left) a line typed in review sits after the last section heading in the text Claude reads, so the rules would put it in that section on a re-read — KNOWN_ISSUES — check: six regression tests in `PhotoBackupTest`, ownership tests updated for deletion at the sweep
- [x] S.5c The report: docs/reports/stability-pass.md

## Step T — refinement

- [x] T.1 White text is readable on the bright heroes again, without darkening them: a soft, blurred shade is drawn behind each piece of white text or icon on a hero (`onBackdrop`, `TextBackdrop.kt`) and nowhere else. On a mosaic its strength follows how far across the hero the text sits (`mosaicShade`: none on the left fifth, rising to 0.55 at the bright end, measured from every palette's brightest rendered pixel per column); on a photo it is 0.58, enough for a white photo. The mosaic's facets are a plain function now (`lowPolyFacets`), so tests draw exactly what the app draws — check: `HeroContrastTest` (8 palettes × 12 recipes not used for tuning, every pixel under text ≥ 4.5:1 for white and the soft white of subtitles; a white photo; the shade leaves the mosaic alone away from text; the test fails without the shade), `HeroTextTest` (a long title at font scale 2 on a 320 dp phone wraps inside its shade), screenshots
- [x] T.2 Photo lifecycle. **Retention:** a removed recipe's note (stars, notes, photo) was kept for ever, and so its photo. Now a note is kept while anything names its key — a stored copy of the recipe (saved, removed but kept for Undo until the forgotten-copy purge, or on the list) or a planned meal — then marked (`RecipeNoteEntity.orphanedAt`, migration 6→7) and kept 30 days more (`NOTE_KEEP_MS`: saving the same page again brings it all back), then deleted at start-up, after recovery and before the photo sweep, which takes a photo nothing else shows. Any rating, note or photo change clears the mark. **Staging:** each inspection stages its photos in a folder of its own (`StagedPhotos.dir`); discarding or restoring one removes only that, a new inspection discards the one it replaces, start-up clears what a dead process left. **Integrity:** a staged photo is checked again as it goes in, and a photo already on the phone counts as there for a restore only if it is whole (`BackupArchive.isIntact`), never merely present — check: `PhotoRetentionTest` (Undo, restart in the Undo window, removal for good, re-saving in the month, a shared photo, a planned meal, the mark in a backup, a year of weekly recipes stays bounded), `PhotoBackupTest` (two inspections, a failing and a cancelled one, a stale confirmation after start-up, a staged photo changed, a damaged local photo, a backup and a restore at once), `RecipeNotesTest` (6→7)
- [x] T.3 Saved recipes are easier to find and reuse, in two chips under the search: **Sort** (Recently added — now newest first, Highest rated, Most planned, A–Z) and **4★ & up**. No separate Favourite: four and five stars are that, with nothing more to set or back up. "Most planned" counts planned meals (`observeTimesPlanned`); the app records no cooking, so it says "planned", never "cooked". One ordering (`LibraryOrder`) serves Saved and the planner, every order ending newest-added, then title, then key, so equal recipes never swap. Searching orders by match and keeps the filter. The planner offers "your usual" first (planned most in *other* weeks, then rated, then newest: planning one now does not move it under the thumb). A planned meal shows the recipe's cooking notes, and so does the On the list sheet; they are still written in one place, the saved recipe's sheet — check: `LibraryOrderTest` (each order, unrated last, ties, 2,000 recipes in any input order), `DiscoveryTest` (sort/filter/search through the view model change nothing planned or on the list; a rating change or removal re-sorts at once; ratings back from a restore; picks by other weeks; a meal's notes), `RecipesScreenTest`, `MealsScreenTest`, screenshots
- [x] T.4a Photo performance, measured before anything is changed: `PhotoDecodes` counts each photo decoded and the bitmap bytes it makes; `PerformanceProbeTest.recipePhotosAt20/100/300` (CI's device job, tools/device_perf.sh) opens Saved with that many photographed recipes and reports the first screen, a scroll to the end and back, leaving and coming back, opening a recipe: time, photos decoded, bitmap bytes, memory — check: CI's device job log (HyperShopPerf)
- [x] T.4b The gate rejected T.4a, which had been pushed before its result was read: ktlint could not parse PerformanceProbeTest (a line left behind by an edit), the probe used Espresso, which is not on the device classpath (Back is a key event now), a migration test line was too long, and T.2's 6→7 migration test named a database it never declared (the data module's tests did not compile). Fixed; the gate is run to the end, and read, before every push
- [x] T.4c The emulator's first measurement (CI, 20 photos; the 100 and 300 runs failed in the probe, which clicked Saved before the library had loaded — fixed) showed every photo on screen decoded again on each return to it: scrolling back 2 photos / 9.4 MB of bitmap, leaving the tab and coming back 2 / 9.4 MB, opening and closing a recipe 1 / 4.7 MB. A bounded cache (`PhotoCache`: by file and size, at most an eighth of the heap or 32 MB, least recently used out) draws a photo seen lately at once. Safe without invalidation because a photo's file is named by its contents. Found while testing it: a size change kept showing the smaller bitmap (now fixed and tested) — check: `PhotoCacheTest`, CI's device job (after numbers in T.4d)
- [x] T.6 Hand-off kept current and short: Step T's own six checks (29–34) at the top of docs/HANDOFF.md, each saying what it needs your eyes for, with what was run on the JVM and CI's emulator and what on no real device; KNOWN_ISSUES #32 (no hardware), #33 (what T.4 did not measure), #34 (the "plus" lines still not added), #26 and #29 closed
- [x] T.7 Adversarial review (an independent agent, read-only, on `ce2524e..HEAD`): five findings, all fixed. (1) A summed "plus" kept the metric amount written for the first part, so "2 tbsp (30g) butter, plus 1 tbsp" shopped 30 g: the alternative now grows with the sum. (2) "200g plain flour, plus 2 tbsp for dusting" was flagged as another ingredient: what an extra is *for* no longer counts as a different thing. (3) A restore hashed every photo on the main thread: `BackupManager.restore` runs on IO. (4) A restore can rewrite a damaged photo under its own name: `PhotoCache` is cleared after one. (5) "Your usual" could read -1 for a frame while two flows caught up: clamped at zero. Found sound: retention, staging, parser bookkeeping, `Shelf`, ordering, the backdrop — check: `RuleParserTest.r36ASum…`, every `*EvalTest` gate (unchanged), the backup and planner tests
- [x] T.4d After, on CI's emulator (94c8ea5): returning to what was shown decodes nothing (scroll back 2 → 0, tab return 2 → 0, recipe close 1 → 0, at 20, 100 and 300 photos), about 23 MB of bitmap allocation less per round trip at 20; times are within the emulator's noise and are reported as such, not as a speed-up (docs/reports/refinement-pass.md §5) — check: CI's device job log (HyperShopPerf)
- [x] T.8 Verification and report: `verify.sh` green on every pushed head, both blocking CI jobs green; docs/reports/refinement-pass.md (ten sections, ratings), ADR 003 updated for staging, integrity and retention — check: CI on the PR head, the report
- [x] T.5a A fresh held-out set before any parser change: `testdata/eval/t-2026.json`, 135 real lines (58 UK, 77 US) from ten recipe pages in no other set, labelled from the lines alone and committed before a parser was run on them (`t-2026-SOURCES.md`). Seven lines carry "plus" — one added amount, five unquantified extras, one across two units
- [x] T.5b The fresh set's baseline, recorded on the parser as it stood, before any change: 112 of 135 right (83%), 16 accepted wrong, 7 of the 23 wrong lines flagged (`TEvalTest`, `t-2026-baseline.json`, `EvalFloors.T`; labels gated at checksum `c296b1273101`) — check: `TEvalTest`
- [x] T.5c "Plus" adds up (KNOWN_ISSUES #26, spec R3.6 changed): a second amount in the same unit, of the same thing — nothing but prep words after it, or the catalogue's same item ("1 large egg, plus 1 egg yolk") — is added, both ends of a range, and shown as the sum; "plus" an amount of something else is flagged and not added; another unit, or an extra in brackets, is left as it was. Measured: final set 114 → 115 right (fq-016), accepted-wrong 11 → 10; T set 112 → 113 (tq-047), 16 → 15; Release C, the first held-out sets and the golden data unchanged — check: `RuleParserTest.r36…`, every `*EvalTest` gate
- [x] T.5d Claude's answers are shelved by the rule parser's own rule (KNOWN_ISSUES #29): the tin and mince readings moved out of the parser into `Shelf` in `:core`, which both use. A Claude name with a unit of tins and only a fresh catalogue entry becomes its tinned item; a leading "canned"/"minced"/"ground" is read as the parser reads it; a name the catalogue already files, or one the rule cannot improve, stays as Claude wrote it. No eval moved (the rule parser's reading is unchanged); no Claude call was made — check: `PostProcessTest` (and that a Claude name and the parser's reading of the same line agree), every `*EvalTest` gate
- [x] T.5e Catalogue fixes, only for gaps the sets already tuned on show (the T set is left as an honest measure): "crushed red pepper flakes" is chilli flakes (rc-191); a new entry, chilli garlic sauce, with the US "chili"/"chile" spellings (rc-266). Release C 259 → 261 right, accepted-wrong 11 → 9; every other set unchanged, the T set included. Not done, and why: "vegetarian mature cheddar" (vegetarian is something a buyer chooses), "lean minced beef" (#25, by design), the Nordic and branded lines (no entry worth adding for one line) — check: `ReleaseCEvalTest`, `build_catalog.py --check`

## Step U — raising the ratings

- [x] U.1 Claude, measured: one live run of Claude Haiku 5.5 (the app's default) over the three labelled sets, each page sent as one import (53 calls, 557 lines, about $0.06), recorded in `testdata/claude/eval-haiku-*.json` and scored offline by the same rules as the parser (`ClaudeSetEvalTest`; `ExtractionEval` takes another reader). Claude read more lines right than the rules on the two fresh sets (T 122 vs 113, final 118 vs 115) and fewer on Release C (251 vs 261), and flagged none of its mistakes. Where the two differed only in convention, Claude's answer is now brought to the spec (`ClaudeAlignment`, used by `PostProcess`): a metric amount before a tin or pack is that tin's size (R3.4), a bare pinch is 1, "lemon" by the spoon is lemon juice, and the T.5d shelf rule — Claude 126, 122, 257 right. The tin/mince rule checked live: 21 of Claude's readings on the sets are a tin or mince, and all but one (rc-184, a brand name kept in it) are filed as the label's item — check: `ClaudeSetEvalTest`, `PostProcessTest`
- [x] U.2 More mistakes flagged: a Claude reading whose amount the rule parser reads differently is flagged ("the amount was read two ways"). Measured before building it: about a third of Claude's wrong lines caught, 3 right ones flagged in 540; comparing the item instead flagged 47 right lines and was dropped. Claude's accepted-and-wrong lines: T 13 → 7, final 19 → 10, Release C 34 → 17; gated exactly (`ClaudeSetEvalTest.claudeTotalsHold`) — check: `ClaudeSetEvalTest`, `PostProcessTest.anAmountTheRuleParserReadsDifferentlyIsFlagged`
- [x] U.3 Catalogue coverage from 18 fresh recipe pages (9 UK, 9 US; none in any labelled set, the sets not read; proposals by a separate agent, reviewed here): 30 synonym groups on existing items (the bare word "chilli", which was no key at all, and the chili/chile spellings; natural and Greek "yoghurt"; light and dark muscovado; raw/cooked prawns; salted/roasted nuts; minute and hanger steak; Thai fish sauce; chicken tenderloins; golden caster sugar; the low-sodium and reduced-salt forms; …) and six new items (paneer, ras el hanout, dried chillies — which were filed with dried fruit — lime leaves, gochugaru, vegetable stock cubes). Two lookup fixes: a catalogue name written in the plural is found in the singular ("140g beansprout"), and "-ies" words whose singular is not "-y" ("chillies" was made "chilly"). Rule parser on every set: unchanged. Claude on the recorded sets: final 122 → 123, Release C 257 → 259 right. Not done: fresh oregano is still filed as dried (it is a synonym of dried oregano; splitting it is a question of its own) — check: `CatalogTest`, `build_catalog.py --check`, `ClaudeSetEvalTest`, every `*EvalTest` gate
- [x] U.4a What T.4 did not measure, now probed on the installed app itself (emulator only, run by tools/device_perf.sh): cold start (`am start -W`, three runs each) with no data and with 300 photographed recipes, and Saved surviving a rotation (`StartupProbeTest`: back on Saved?, time, photos decoded). The photo seeding moved to `DeviceContainer.kt`, shared with T.4's probe. Process recreation with Saved open is still not measured: it needs navigating in one process and timing in another — check: CI's device job log (HyperShopPerf), numbers in U.4b
- [x] U.4b The numbers (CI's emulator, PR #64's device job): cold start 1806, 1894, 1877 ms with no data and 1918, 1861, 1857 ms with 300 photographed recipes — the photos cost start-up nothing measurable (the sweep and the note retirement run before Ready either way); a rotation on Saved with 300 photos comes back to Saved in 394 ms with no photo decoded (T.4's cache). Process recreation with Saved open still not measured (KNOWN_ISSUES #33) — check: the device job log

## Step V — from real use

- [x] V.1 "100g (4oz) soft pitted black olives" (Happy Foodie, reported from the phone) was read as "soft", the olives sent to the note: a prep word after the first word of a name ended it. Now prep words *before* the noun let the name go on when what follows them is a catalogue item and what came before is not ("black olives", note "soft pitted"); after the noun they still end it ("onion finely chopped"). Release C 261 → 262 right (rc-170); every other set unchanged — check: `RuleParserTest.prepWordsBeforeTheNounDoNotEndTheName`, every `*EvalTest` gate
- [x] V.2 Lemon and lime juice go on the list as the fruit (asked from the phone: "Lime juice +1 bottle"). `Merger.incoming` turns a juice line into whole fruit — a lemon gives about 3 tbsp (45 ml), a lime about 2 tbsp (30 ml), each line rounded up with 15% slack for fruit that vary ("2 tbsp lime juice" is 1 lime, ¼ cup 2 limes, 100 ml 4) — noted "for 2 tbsp juice", on the same row as the recipe's whole lemons. Not when the recipe says it is bought as juice ("bottled", "from a bottle", "concentrate"…), nor fruit already counted ("juice of 2 lemons"), nor wedges with no amount. The recipe's own line is unchanged, so every evaluation set is too; a juice typed by hand stays juice — check: `JuiceAsFruitTest`
- [x] V.3 No more dark shadows behind hero text (asked from the phone: they read as smudges). `TextBackdrop` is gone; instead the mosaic palettes are darker and richer: saturation ×1.25, value ×0.88 at the dark end running to ×0.64 at the bright end, and no lift toward white. Measured on every palette (12 recipes each, every pixel): white at least 3:1 anywhere on the hero (large text and icons) and at least 6.4:1 on the left half where the small text sits (soft white of subtitles at least 4.5:1). Photos keep their own even top-and-bottom shade — check: `HeroContrastTest`, screenshots
- [x] V.4 Recipe weights the page hides behind its unit switch (asked from the phone: RecipeTin Eats' "2 tomatoes" is 560 g on its Metric view, "2 cucumbers" 300 g). The WP Recipe Maker extractor reads the site's own data (`window.wprm_recipes`, capped and depth-checked like JSON-LD) and, for a line with no metric figure of its own, writes it after the amount: "2 (560g) tomatoes, diced"; matched to its line by name, never position alone. The list still counts what the recipe counts (tomatoes are bought by the each as often as by weight, as the user pointed out); the weight is kept with the line, one tap away — check: `ExtractorTest.aWprm…`, `RecipeWeightTest`
- [x] V.5 The mosaics lighter again (asked from the phone: "still too dark"), without the shadows coming back: every palette colour is now as light as white text allows and no darker. Saturation ×1.25, value raised by up to ×1.6, then each colour brought down only as far as its luminance ceiling: 0.13 for the stops that can lie under the left half's small text (white and the soft white of subtitles 4.5:1, with room for the facets' own shading), 0.26 for the bright end (3:1, large text and icons). The dark ends lift the most; the bright end stays as V.3 had it — check: `HeroContrastTest` (every pixel of 12 recipes per palette; every colour under its ceiling), screenshots
- [x] V.6 One thing written two ways adds up (both from the phone). Olives: "100g" from one recipe and "½ cup" sliced from another showed "100g + 120ml"; the catalogue now knows olives (black, green, Kalamata) at 135 g a cup, so the list shows one weight. Celery: "2 stalks" and "2 sticks" were two count units on one row; celery and rhubarb now count in sticks, the British word, whichever the recipe says (a stick of butter or cinnamon is left alone) — check: `SameThingTest`

## Step W — from "parsed right" to "bought right" (plan: docs/plans/step-w.md)

- [x] W.0a The list measured, not the parse: `testdata/eval/basket-2026.json`, 15 real recipes (8 UK, 7 US/AU; 182 basket entries) from pages in no other set, each labelled as a UK shopper would buy it — the item, the ways it is normally bought (each / weight / jar / tin / pack / bottle / bunch / presence) and an acceptable range — by a separate agent from the pages alone, before any W change, with its guide and every judgement call in `basket-2026-SOURCES.md`
- [x] W.0b `BasketEvalTest` runs each basket recipe through the app's own pipeline (rule parser → `Merger.incoming` → list → `Display.row`) and scores every required entry on four counts, held exactly: on the list 165/165, named as the label 143, bought the right way 136, right (way and amount) **121 of 165**. The report (build/reports/basket-eval.md) lists every miss: garlic in cloves, half an onion, onions and apples by weight, yoghurt and jars in ml or tbsp, herbs with no amount, and the naming gaps W.3 is for
- [x] W.1 Claude reads every new recipe when a key is set (Settings › "Read every recipe with Claude", on by default; off is the old "only when the offline reading is unsure"). Measured in U.1: Claude Haiku read 126 of 135 fresh lines right against the rules' 113, at about $0.001 a recipe. What stays true: the rules read first and are the offline/no-key fallback and the cross-check; Claude is still called only from the review in the foreground (a share in the background is left pending, nothing spent); the spend guard applies — check: `ImporterTest.byDefaultClaudeReadsEveryRecipeButOnlyInTheForeground`, `…withNoKey…`, the gate tests set to "only when unsure"
- [x] W.2 Each list row in the way the thing is bought (`Display.buy`; the catalogue's existing `shoppingUnit` is the "buy as", plus a new `gramsEach` column for 34 produce and meat items, each marked `agent-estimate` until W.3 sources them). Garlic in bulbs (about ten cloves, or by weight); things bought by the each counted whole from a count, a weight or a cup — half an onion is one onion, 450 g of onions three — never fewer than needed, with "450g in the recipe" beside it; things in a pot, jar or pack counted from the pack note's size ("2 pots double cream", "500ml needed") or one; herbs with no amount one pack; a line already counted in a bunch, tin or packet keeps that count; things sold in packs of no fixed number ("2 chicken breasts") and staples unchanged; "as written" unchanged. Display only: nothing stored changes, so no migration, and the ticks, counts and Buy again read the list, not the text. The watch already receives the row text and its pager already shortens long names. Basket set, required entries: bought the right way 136 → 154, right **121 → 152 of 165** — check: `DisplayBuyTest`, `BasketEvalTest.totalsHold`
- [x] W.3 Catalogue data from sources, not the eval sets: a separate agent (no `testdata/` read) took UK pack sizes from trolley.co.uk's copies of Tesco/Sainsbury's/Asda listings and weights from USDA FoodData Central, plus names from 20 recipe pages published 5–23 Oct 2026 (links: catalog/SOURCES.md › W.3). Applied by rules set before scoring: 164 pack notes, only on things bought in a container (where they size the count; the 15–30 cap was for hand-written notes); USDA "medium" weights on 23 things bought by the each, where the row is sourced (onion 110 g, carrot 61 g, pepper 119 g, lemon 84 g, …); US sizes that do not fit UK produce stay estimates; 7 unit fixes (potato by the bag, hoisin a bottle, salt a tub, …), bacon 10 rashers, spaghetti 1 kg; 24 synonym entries ("garlic granules", "onion granules", "cooking salt", "tikka masala paste", "scotch bonnet", …) and 10 new rows; new `src=sourced`. Measured: final set rules 115 → 116 right and Claude 123 → 124 ("cooking salt" now known); basket **152 → 149** right of 165 — USDA's medium carrot and onion are smaller than UK ones, so 600 g of carrots is now 10 rather than 8 (never short, but more than needed; kept rather than tuned after seeing the score, and put to the user) — check: `CatalogTest`, `build_catalog.py --check`, every `*EvalTest`, `BasketEvalTest`
- [x] W.4 "This is wrong" at the foot of the review row sheet and the list item sheet: asks what you expected, then saves the recipe line(s), how each was read, what the screen showed, the catalogue version and the time as plain text (`WrongReport`) to `files/reports/wrong.txt` (capped at 200 KB, oldest dropped). It is in none of the backup rules' folders, so nothing sends it: "Save and share" opens the share sheet, and Settings › Data shares or deletes all of them — check: `WrongReportTest`, `WrongNotesTest`
- [x] W.5a Independent adversarial review (a separate agent, the diff only; probes against the real catalogue). Fixed: a container could be counted short when the recipe and the pack note measure differently ("700ml passata" was 1 × 500 g carton) — now counted only through the catalogue's density, or as one pack when the amount fits it even at an extreme density (0.5–1.5 g/ml), else shown as written; presence items (herbs, spirits, pastes) stay one pack with the amount beside it; a whole chicken was offered for "500g chicken" (weight dropped from the whole bird); container rows name the plural ("1 punnet cherry tomatoes"); "2 sprigs rosemary" keeps its count; garlic's sub-line says "in the recipe"; the notes file is capped at 50 KB (one share intent carries it), trimmed at a note's own header (a recipe's "--- For the sauce ---" line no longer splits one), and a failed write or share is logged, never a crash. Checked and fine: Claude still only from the foreground review, the spend guard, backup rules, partial ticks, imperial, staples, synonym clashes, pack-size parsing. Not changed: "2 sachets yeast" reads 2 packets (over, never short). Basket 149 → **146** right of 165: three rows now say what the recipe says rather than a pack count that could be short — check: `DisplayBuyTest`, `WrongNotesTest`, `BasketEvalTest`

## Step X — from real use, again

- [x] X.1 Units checked against how things are bought. Nutella had no catalogue row, so it kept the recipe's cups as ml: new `chocolate_spread` (Nutella, chocolate hazelnut spread; by weight, 1 × 400 g jar, 296 g a cup from the label's 2 tbsp = 37 g), so "½ cup Nutella" reads 160 g (spoons stay spoons, as everywhere). Jam was a count, unlike honey and peanut butter: now one jar with the amount beside it. The review rows and the "at home" rows used the old amount while the list used W.2's buying unit, so "200g bananas" read 200 g on review and 2 on the list: both now go through `Display.brief`, the list row's own answer. Audit of the rest: every thing bought by the each is a count; the volume rows are milks, creams, stocks and juices. Saved recipes show their lines as written, by design — check: `DisplayBuyTest`, `ReviewRowSheetTest`
- [x] X.2 A recipe without a photo has a band as tall as one with (its mosaic), on Your list and Saved, so the cards line up — check: `RecipesScreenTest.aRecipeWithoutAPhotoHasABandAsTallAsOneWith`. Lime juice typed into the list by hand ("4 tbsp lime juice") went on as a bottle: a typed line now goes through the same juice-as-fruit step as a recipe's (2 limes; "bottled" still a bottle) — check: `ListViewModelTest.limeJuiceTypedInIsLimesUnlessItSaysBottled`. A lime juice row already on a list, or in Buy again's history from before V.2, stays as it is until it is added again
- [x] X.3 Only your staples start "At home" on a review. A line the recipe calls optional or a garnish was pre-ticked too, which read as random rows marked at home (more of them since Claude reads every recipe): it is now added like anything else, its row saying "optional" so it is one tap to leave out. Meat and fish keep their weight on the list ("800g chicken breast", not "3 packs"): packs come in too many sizes for a count to help; a counted line ("2 chicken breasts") stays as written. Basket 146 → 148 — check: `ContributionsTest.inStockAndDefaults`, `ReviewViewModelTest`, `DisplayBuyTest.meatAndFishKeepTheirWeight`
- [x] X.4 Changing a recipe while adding it: the review says "Tap an ingredient to change its amount, swap it or rename it", and the row's sheet now offers the catalogue's usual swaps as one-tap chips (dried herbs, red wine/stock, balsamic/red wine vinegar added to the groups); a swap renames the line for this recipe only. "Sweet hungarian paprika" is paprika and dried dill has its own row (one jar). Snackbars no longer queue: the newest replaces the one showing, even one still waiting its turn, and they stay 5 s with Undo (was 10) and 3 s without (was 4) — check: `ReviewRowSheetTest.aSwapIsOneTapBeforeAnythingIsBought`, `SnackbarReplaceTest` (fails with the old queue)
- [x] X.5 No millilitres for things that are not liquids. Audited every recipe line on file (889) through the list: rows showing ml were herbs and pastes measured in cups ("1 pack coriander · 130ml needed"; tomato purée "320ml needed" against one 200 g tube, which was short) and liquids (wine, oil, vinegar, coconut milk — right as ml). Cup weights for coriander, parsley, dill, basil, spring onions and tomato purée (USDA standard portions, noted in SOURCES as remembered, not re-fetched), so cups are weighed: "1 pack coriander · 15g needed", "2 tubes tomato purée"; a herb, spice or paste allows 10% over a pack before a second (half a cup of parsley is one 30 g pack); counted things mixed with a measure ("2 + 1 cup" spring onions) are weighed together into bunches; tins are counted like other containers ("1 tin chopped tomatoes · 200g needed"). Basket 148 → 150. One eval row moved: "1 cup mixed basil and mint leaves" was labelled basil, which now shows in grams, while the reading keeps the unknown mixed name (unchanged) — final set "shown" floor 134 → 133, baseline updated with this reason. `show()` takes a scope too, so its test needs no container — check: `DisplayBuyTest.aCupOfHerbsIsWeighedNotMillilitres`, every `*EvalTest`
- [x] X.6 UK sizes and names. Item weights are now UK ones as sold (Waitrose/M&S typical weights, WRAP, the British Egg Information Service), replacing USDA "medium": onion 110 → 150 g, carrot 61 → 100, pepper 119 → 160, banana 118 → 180, egg 58 → 68 (UK large), and 25 more; estimates marked as such in SOURCES. 450 g of onions is 3, a kilo 7. The X.5 cup weights were checked against USDA's SR Legacy portions: all six stand. Names from 30 fresh recipe pages (none in an evaluation set): 32 synonyms (Maris Piper, echalion shallots, stock pots, sea salt flakes, lighter crème fraîche, …) and 12 rows (garlic purée, 00 flour, tinned potatoes, udon, massaman paste, chilli oil and crisp, kefir, mooli, …). "Dried spaghetti" and the like are the thing itself when the catalogue has no "dried …" of its own — never for produce (dried mint is not fresh mint) or a tin (dried chickpeas are not tinned). Measured: basket 150 → 152 of 165; rule parser T set 113 → 114, Release C 262 → 263; Claude T 126 → 127, final 124 → 125, Release C 259 → 260 — check: `UkNamesTest`, `DisplayBuyTest`, every `*EvalTest`
- [x] X.7 Test isolation: `TestContainer.create` winds down the previous test's container (cancels and joins its scope) before building the next, so cleanup a cleared view model starts — discarding an import, which cancels WorkManager work — cannot land in the next test's freshly reset WorkManager database ("Illegal connection pointer" in whichever test ran next). The emulator crash seen once on CI is KNOWN_ISSUES 36 — check: `:app:testDebugUnitTest` (404 tests)
- [x] X.8 "Not available" in shop mode: each unbought row has a not-on-the-shelf button that sets it aside for this trip (`ShoppingList.markUnavailable`, `Item.unavailableAt`, migration 7→8). It moves to a "Not available today" group at the end, is not counted as left, is skipped by Next and left off the watch; "Found it" or a tick brings it back. Finish shopping keeps it on the list, no longer set aside, for the next trip (Undo of that finish does not set it aside again) — check: `NotAvailableTest`, `ShopScreenTest`, `MigrationTest`
- [x] X.9 Item order within an aisle: groups keep together in every view (the herbs, the salad), in the catalogue's order. ⋮ › Arrange items puts arrows on every row and group label; a row moves within its group, a group moves whole. The arrangement is kept for every trip (`ShelfOrder`, `ShelfRank` table, migration 8→9, in the backup), held in the repository so a tick reads nothing more, and the watch lists things in the same order — check: `ShelfOrderTest`, `ListViewModelTest`, `ListScreenTest`, `BackupTest`
- [x] X.10 Navigation: four tabs in the order of the week — This week · Shopping · Recipes · Settings. This week is a tab (no back arrow) and the app opens there when there is nothing to buy, otherwise on Shopping. This week has "New recipe: link, typed or photo" (`NewRecipe`, shared with Recipes), and the review returns to it — check: `NavBarTest`, `StartupTest`, `MealsScreenTest`; device scenarios start from the Shopping tab
- [x] X.11 Review › "Save for later": a new recipe goes into Saved recipes without being planned or put on the shopping list (`saveToLibrary`) — check: `ReviewViewModelTest.saveForLaterKeepsTheRecipeWithoutPlanningOrAddingIt`
- [x] X.12 Language: "list" means the shopping list only. Recipes opens on "Saved recipes" (the other view is "In this shop"), "Add to list" is "Plan", and the review, This week and Recipes messages say "shopping list". The Recipes hero's "Plan the week" went (This week is a tab) — check: `RecipesScreenTest`, `RecipesViewModelTest`, `ReviewScreenTest`
- [x] X.13 A finished week no longer contradicts itself: once a meal's shopping is done, its at-home lines leave the shopping list's "At home" section and This week's "Already at home?" (`inStockOnList(stillShopping = true)`; Undo and Need it still read every line). An empty list whose week is all bought says "This week's shopping is done" with "See this week", not "Plan this week" — check: `HomeCheckTest`, `ListScreenTest`

# Step Y — the review of 2026-10-27 (two parts: usefulness and UX; a deep bug hunt), implemented

- [x] Y.1 Edit inheritance (review A.1, A.3, A.4) and the wrist tick (A.5): `inheritPurchases` now works per ingredient, not per old row, so a purchase that sits on two rows (a finished row and the live row its extra went on) reduces the edit's new shares once ("3 onions" bought on two rows and asked for again: nothing still needed, not "2 more"); a live row the inheritance leaves with nothing on it goes, with its tick (no ghost row that cannot be ticked and never finishes); a bought share for an ingredient the edit dropped is `noScale`, so a servings change no longer puts the dropped ingredient back; `watchTick` clears "Not available" as a phone tick does. `ListInvariantsTest` now runs edits (`apply(replacing)`) among its random steps — check: `tools/gradle.sh :core:test --tests "*RegressionTest*"`, `:data:testDebugUnitTest --tests "*InvariantsTest*"`

- [x] Y.2 Backup and repository (review A.2, A.6, A.8, A.9, D.36): `purgeDeleted` and the paths that drop a row for good (undelete, alias cleanup) now prune `DeletedItem` and alias rows that point at nothing, and the export leaves out any that still do, so a backup of a long-lived list validates and restores; a swap or a catalogue re-key that changes an item's key carries its shelf rank with it (`ShelfOrder.renamed`, `renameShelfRanks`); Arrange items reads and writes the order in one transaction (`arrangeWith`), so two quick moves cannot lose one; the backup validator caps `nextId`/`listRev` at `Int.MAX_VALUE`, requires a deleted row to be a deleted item, a contribution's tick to be on its own item and `createdListRev ≤ listRev`; `BackupManager` decodes the header once and bounds the JSON at 16 MB — check: `:core:test --tests "*ShelfOrder*"`, `:data:testDebugUnitTest --tests "*BackupTest*" --tests "*RepositoryTest*"`, `:app:testDebugUnitTest --tests "*ListViewModelTest*" --tests "*Backup*"`
- [x] Y.3 Watch acks (review D.34): an ack-only page whose `at` is a seq the watch never issued (`at ≥ nextSeq`: another install's, after a reinstall, or stale) settles nothing and sets `helloDue`, in `WatchSync.mc`, `WatchSyncModel` and the model checker alike; the phone's unsolicited push to an install that has not spoken since the process started carries `at = 0` and no `ax` (`WatchSyncCoordinator.spoken`); a hello's `at` is clamped below `Int.MAX_VALUE` so `lastSeq + 1` cannot overflow, and rows whose id or rev do not fit 32 bits are left off the wire. Vector `ack-foreign-install.json` (new harness step `phone.foreignAck`), `SyncTraces.mc` regenerated, `docs/garmin-protocol.md` rule 1 — check: `:core:test --tests "*Sync*"`, `:app:testDebugUnitTest --tests "*WatchSyncCoordinator*"`, `python3 tools/sync-model/model.py --small`
- [x] Y.4 Parser and Claude client (review C.21–C.23, C.26–C.33): a pasted list marker is blanked, not cut, so the notes, "(optional)" and a spaced dash are read from the line as written ("- 1 egg (optional)" is optional, "• 1 onion, finely chopped" keeps its note); "1-inch piece ginger" is one piece; "juice from 1 lemon" is the lemon; a zero amount is flagged and never divided by ("0 cups (0g) plus 1 cup" crashed the review); a bare number after words the catalogue does not know is flagged ("Serves 4", "Preheat oven to 200"); "pkg" is a packet and "lean" a qualifier ("500g lean minced beef" is beef mince); "7g fresh yeast" is its own chilled item and "1 tin beans" tinned beans (`Shelf.of` re-shelves dried pulses for a tin as it does produce); a count from a typical weight gets a tenth of slack (910 g is six onions, as `Catalog.gramsEach`'s note says); an SSE `error` after `message_start` and a whole answer that lands after the caller left are both metered. The three labelled sets read exactly as before (baselines unchanged under `HYPERSHOP_EVAL_UPDATE=1`) — check: `:core:test --tests "*RuleParserTest*" --tests "*CriticalLines*" --tests "*DisplayBuy*" --tests "*EvalTest*"`, `:claude:test`
- [x] Y.5 Display (review C.24, C.25): the review's brief for a presence item says what the list row will — a counted thing ("10 basil leaves", "2 bay leaves") is the name alone, not "10 packs", and so is an amount [buy] could not fit into a pack of known size; "one jar" of a presence item is only said while the pack's size is unknown, so two cups of honey against a 454 g jar (no density to say) stay as written rather than "1 jar" — check: `:core:test --tests "*DisplayBuy*" --tests "*BasketEval*"`
- [x] Y.6 Review and UI bugs (review B.10–B.20): a Claude answer that lands after "Stop" is laid over the review (one payment, `pendingAnswer`); system Back on an edit with changes asks first; "This week" moves on with the clock (`MealsViewModel.refreshWeek`, on resume and re-subscription); a library "Plan" asks once, in the review, and dismissing it drops the throwaway job; Finish shopping ends shop mode whatever is left; the row sheet's editors are keyed by the line's origin, so an edit elsewhere keeps a draft; Undo of an aisle-at-home or clear-all puts back only the rows it changed; typed adds run one at a time against the list as it is; a review opened from Settings › Library returns there; the aisle pill counts by state; "Try again" opens the new job only while the review is on screen — check: `:app:testDebugUnitTest --tests "*ReviewViewModelTest*" --tests "*MealsViewModelTest*" --tests "*ListViewModelTest*" --tests "*RecipesScreenTest*"`
- [x] Y.7a UX, the small ones (review Part 1, improvements 3, 4, 5, 7, 9, 10, 11, 15, 16, 19, 21, 24; cuts 3, 4, 6b): a first run opens on Shopping (This week only for someone with saved recipes or a finished trip); the review's summary says "Planned for this week"; "Waiting for Claude" only while a call is in flight, otherwise "Read offline" with the reason and Ask Claude; Finish says what is still needed ("Finished: 2 bought items removed · 3 still needed"); a row's capital is at its start only ("2 tins chopped tomatoes"); hero titles stop at three lines (the whole title to TalkBack); Buy again says "Hold one to pin it or hide it"; "Remove from your recipes" is last on the sheet, not under Plan; the pack note drops its "1 ×"; a hint under Always at home says where one is set; "added Nov 14, 2023" keeps its month; the shop's exit is "Done"; the voice test is a debug-build harness (`onVoiceTest` null in release); the model choice sits under Advanced with its cost note; the dead `watchVibrate` setting is gone — check: `:app:testDebugUnitTest --tests "*ListScreenTest*" --tests "*ListViewModelTest*" --tests "*ReviewViewModelTest*" --tests "*Settings*" --tests "*StartupTest*"`, `:core:test --tests "*Display*"`
- [x] Y.7b UX, the review (improvements 1, 6, 18, 20; cut 6a): a shared recipe shows the rules' reading at once with "Asking Claude…" and Stop in the hero, Claude's reading laid over when it lands (`askClaude`; Stop keeps the import as read offline; a photo still waits, having nothing to show); the row sheet runs in the order corrections are made — amount, swap, at home, then the line's words and name behind "Edit the line" (one place for both), the aisle, Always at home, Remove; the top-left is "Later" (the import stays on the card) with "Discard import" in the menu, Cancel only on an edit; the "tap an ingredient" hint stops after three sheet openings unless a line needs checking (`Settings.reviewSheetOpens`) — check: `:app:testDebugUnitTest --tests "*Review*"`
- [x] Y.7c UX, the shop (improvements 2, 23; missing 1, 3, 6): the whole row ticks in the shop, details on a long press (the tick stays a 52 dp target); the header says "Watch synced", "Watch updating…" or "Watch not connected" from the link's state and the listRev last sent (`WatchSyncCoordinator.sent`); the screen stays on while the shop screen shows (`keepScreenOn`); after a finish with rows unbought a prompt asks once whether to keep them for the next trip or remove them (`ListViewModel.carryOver`); a find field (the magnifier in the header) narrows the list across aisles — check: `:app:testDebugUnitTest --tests "*ShopScreenTest*" --tests "*ListViewModelTest*"`
- [x] Y.7d UX, the lists and recipes (improvements 12, 13, 14, 17, 22; cuts 1, 2, 5): the Recipes tab is the recipe book alone — "In this shop" went, and a recipe's own actions (Show ingredients, Edit, Rename, Remove from list) are on its card in the Shopping tab's recipe view, through one `UseActions` shared with the Recipes model; the "Plan this week's shop" card above the list went (This week is a tab); saved recipe cards have a compact 96 dp band; Arrange items has "Move to top/bottom" on every row (`ShelfOrder.movedItemToEnd`) and a fuller hint; the walking order is its own screen (Settings › Aisles › Walking order, `AislesRoute`); the "Group by type" view went — the store order labels an aisle's groups whenever it has more than one (`ListView` is STORE or RECIPE; an old "TYPE" setting reads as STORE) — check: `:app:testDebugUnitTest --tests "*Recipes*" --tests "*ListScreenTest*" --tests "*ListViewModelTest*" --tests "*Settings*"`, `:core:test --tests "*ShelfOrder*"`
- [x] Y.8 Cuts (review Part 1 "Cut or simplify" 1–6): done across Y.7a (3 voice test debug-only, 4 model choice under Advanced rather than removed — the choice costs nothing to keep and some pages need it; 6 the dead `watchVibrate` plumbing), Y.7b (6 four ways to change a line → one "Edit the line") and Y.7d (1 Recipes › "In this shop", 2 the plan card, 5 the "Group by type" view). Nothing in this step is its own commit.
- [x] Y.9 Additions (review Part 1 "What's missing" 2, 4, 5, 7, 8; 1, 3 and 6 are in Y.7c; UX improvements 8 and 25): "Cooked it" on a meal (`RecipeNote.timesCooked`/`lastCookedAt`, migration 9→10, Undo on the message; "your usual" sorts by it first, the card says "cooked 3 times"); a second store's walking order (Settings › Aisles › Walking order picks the store to edit; once the second store's order exists, "Shop" asks which store, and the list and the watch follow `Settings.activeStore`; the backup already carries both stores); "Ran out" on an Always-at-home chip puts the staple on the list once; a launcher shortcut opens Shopping with the Add field focused (`res/xml/shortcuts.xml`, `AppContainer.addRequests`); the first recipe read offline with no key says once what a key would do, with "Settings" on the message; "Added 2 meals · 2 items" now adds "· N to check at home"; a soft shade sits under the title on every mosaic (the review's check 29 wanted the brightest facets covered) — check: `:data:testDebugUnitTest --tests "*MigrationTest*" --tests "*RepositoryTest*"`, `:app:testDebugUnitTest --tests "*Meals*" --tests "*ListViewModelTest*" --tests "*Settings*"`
- [x] Y.2b The 7-day purge (review A.7): a bought row of a use still being shopped for (its rescaled extra on a live row) waits, since purging it took the use's bought share out of its progress; it goes once nothing of the use is needed, when the use is archived — check: `:data:testDebugUnitTest --tests "*UseProgressTest*"`
- [x] Y.10 Report and hand-off: docs/reports/review-2026-10-27.md (the review as delivered) and docs/reports/review-2026-10-27-implementation.md (every item's verdict, the judgement calls, what only a phone can tell); KNOWN_ISSUES 37–40; docs/HANDOFF.md › Step Y with checks 35–43; CLAUDE.md's voice-test line. Pushed as one PR.
- [x] Y.11 Device scenarios after Y.7d: the emulator suite (not in the gate) still tapped the list's plan card to reach This week and the Recipes tab's "Saved" toggle; the four scenarios go there by `tab-meals`, and the two on-request probes wait for the newest card instead of a toggle that no longer exists — check: CI's "Device scenarios (emulator)" job on the PR. The recipes screenshot the gate records (`docs/screenshots/recipe-notes-light.png`) is refreshed for Y.7d's compact cards
- [x] Y.12 "Cooked it" shows on the meal (owner: "doesn't seem to do anything"): the tap only counted on the recipe, so the card never changed and a second tap counted twice. It is now a toggle on the meal (`PlannedMeal.cookedAt`, migration 10→11, `Planner.setCooked` writes it and the recipe's count in one transaction and refuses a repeat): the button fills with a tick, the card says "Cooked", a second tap takes both back — check: `:app:testDebugUnitTest --tests "*MealsViewModelTest*"`, `:data:testDebugUnitTest --tests "*MigrationTest*"`
- [x] Y.13 "On the shopping list" on a saved recipe only while something of it is still to buy (owner: it stayed after the meal was removed). A bought recipe stays a use for the week (the 7-day archive), and the badge and "Plan again" read every use; they now read `STILL_NEEDED` uses only — check: `:app:testDebugUnitTest --tests "*RecipesViewModelTest*"`
- [x] Y.14 Garmin sign-in for the watch builds survives two-step verification: `tools/garmin_token.sh` (run on your own computer) signs in through Garmin's page and saves it as the `GARMIN_TOKEN` secret; `tools/garmin_devices.sh` (both workflows) uses it, else the username and password, and every watch build says how long it has left (a warning three weeks ahead). The device definitions are cached by the manifest, so most builds never sign in — check: CI's watch jobs; `bash -n tools/garmin_*.sh`
- [x] Y.15 Release APK › Run workflow has "Download the device definitions afresh" (`fresh_devices`), which skips the device cache so the Garmin sign-in is exercised on demand — check: run it and read the watch job's "Download the device definitions" step
- [x] Y.16 The row sheet's "Set" and "Rename" say what they did (owner: neither "appeared to do anything"). An amount in a unit with no unit of its own ("1 jar") reads back as typed, not "1 other", and "Set to 1 jar" shows under the field; a name the catalogue reads as the row's own item ("Salted butter" on butter) says "That is butter already, so the list keeps calling it that" and offers no Rename that would change nothing — check: `:app:testDebugUnitTest --tests "*AmountAndRenameTest*" --tests "*ReviewRowSheet*"`
- [x] Y.17 Salted and unsalted butter are two items (owner). `butter` keeps its id and is named "unsalted butter", so plain "butter" in a recipe is unsalted; `salted_butter` is new ("salted butter", "table butter", "lightly salted butter"), in butter's swap group. The catalogue re-key moves lists that already had salted butter under butter. The basket eval's "named as the label" floor is one fewer (165, 142, 154, 152): one label says "butter" for "3 tablespoons salted butter", from before the split, and stands — check: `:core:test --tests "*ButterTest*" --tests "*BasketEval*"`
- [x] Y.18 "jar" is a unit (`QtyUnit.JAR`, owner), counted like a tin: "1 jar pesto" reads "1 jar", not "1 other", and Claude's unit list carries it. Basket floors rise to (165, 143, 155, 153). Release C's rc-165 "1 (16-ounce) jar prepared salsa" is labelled "1.0 other" from when jar was an "other" word and now reads "1 jar" unflagged, so its unit and shown floors are one fewer and accepted-wrong one more (baseline re-recorded with HYPERSHOP_EVAL_UPDATE=1; the label stands) — check: `:core:test --tests "*JarUnitTest*" --tests "*EvalTest*" --tests "*BasketEval*"`
- [x] Y.19 The cupboard check weighs what is at home against every recipe together (owner: 300 g may not cover the week). This week's "Already at home?" shows each item's combined need ("300g for Chilli, Soup") and has "Some": the amount at home goes on the item (`ListItem.onHand`, migration 11→12) and only the shortfall is bought (`ShoppingList.toBuy`; the row says "100g at home"); as much as is needed is "Have it", and "Need all" takes it back — check: `:data:testDebugUnitTest --tests "*HomeCheckTest*"`
- [x] Y.20 Review no longer asks about the cupboard row by row: a row shows "At home" only when it already is (an always-at-home staple), and a line says to add everything, then check the cupboard on This week; a row's sheet keeps the switch — check: `:app:testDebugUnitTest --tests "*ReviewScreenTest*"`
- [x] Y.21 Miscellaneous: what no recipe needs (household things) is the hand-added group, now called "Miscellaneous" (renamable as before), with a section on This week to type items into and see what is on the list — check: `:app:testDebugUnitTest --tests "*MealsViewModelTest*"`
- [x] Y.22 Edit an item in one place: the item sheet's edit section takes the name, the amount with unit chips (each, g, kg, ml, l, tin, jar, packet, bunch), the aisle (with "Always put it here", on by default) and the category (the aisle's own, None, or a new one, kept in the ingredient library) under one Save. The separate amount field and aisle dialog are gone — check: `:app:testDebugUnitTest --tests "*ItemSheetTest*" --tests "*ItemEditTest*" --tests "*ListViewModelTest*"`


## November 2026 — dependable shopping (`codex/dependable-shopping`)

The requirement-by-requirement implementation and acceptance limits are recorded in `docs/reports/2026-11-improvements.md`. This branch preserves the installed debug identity and watch protocol; it does not authorize a merge or release.

- [x] N.1 Safe release promotion: exact successful main-push run, required Android/watch jobs, verified APK bytes, immutable historical releases, draft-before-promotion and final stale-main recheck; debug-only voice harness and optional private release signing.
- [x] N.2 Item editing: pinned Save, exact compatible conversion, explicit incompatible-measure confirmation, saved drafts, compound repository edit with revision guard, durable library outbox. Keyboard/name and cleared-quantity validation corrected during final review.
- [x] N.3 Food at home: full-food view, combined requirements, editable partial amounts, inline rejection and retry, purchased/home provenance retained, manual extras protected.
- [x] N.4 Shopping: shared store-aware start, named stores and store-specific arrangements, finish/navigation clarity, optional pack suggestions and unchanged watch protocol.
- [x] N.5 Imports: compatible compound amounts, unresolved extras flagged with source retained, synthetic prelabelled November evaluation and separately documented historical label corrections. Live assistance/timing not measured.
- [x] N.6 Weekly UX/accessibility: wrapping home controls, progressive item preferences, labelled unavailable action, duplicate tick semantics removed; phone/TalkBack acceptance pending.
- [x] N.7 Convenience: Android widget, aisle-grouped text sharing, successful manual-backup health, saved-text cooking view with lifecycle-aware screen-awake handling.
- [x] N.8 Final verification and draft-PR handoff: restored the runtime toolchain without changing frozen dependencies; fixed the partial-home dialog layout loop and tested invalid input, visible rejection and retry through This week; full gate and Android lint pass (918 JVM tests passed, three live-Claude checks skipped), with debug/test/unsigned-release APKs, native screenshots, release guards, sync models and device-independent watch builds. Reference-label corrections are isolated in a `golden-fix:` commit. The implementation, requirement matrix, exact validation ledger and device checklist are prepared on the review branch. Hardware, private signing and live-Claude checks remain explicitly unverified; no merge or release is authorized.
- [x] N.9 Follow up PR #89's emulator failures: the single spoken shopping row now has an explicit checkbox role and checked/partial state; device and performance selectors use that named row; the compact cupboard scenario follows its visible food filter. CI annotations retain escaped failure details after temporary reports expire. All 919 JVM tests pass (three credential-gated checks skipped), including 428 app tests; Android lint and the full gate pass with debug/test/unsigned-release APKs and device-independent watch debug/release/test builds. GitHub retries ended in startup_failure (an unexpected service error); emulator execution, the separate Forerunner definition-download failure and physical acceptance remain open.
- [x] Y.23 Garmin sign-in: when Garmin refuses the saved access token (401) although GARMIN_TOKEN's refresh token is still good, `tools/garmin_devices.sh` marks the access token run out so the CLI renews it, and tries the download once more; if that is refused too, it says to run `tools/garmin_token.sh` again — check: `bash -n tools/garmin_devices.sh`; the Connect IQ device build

## Step P — dependable editing, entry points and review meaning (`claude/zealous-heisenberg-lahdb1`)

Follows the review of 34898f0 (build 308). Report: `docs/reports/2026-11-step-p.md`. No merge or release is authorised by this branch.

- [x] P.1 Recipe readings that lose meaning are flagged: an egg part beside whole eggs ("1 large egg plus 1 egg yolk") still counts one egg to buy per part, as the T set's label has it, but keeps "plus 1 egg yolk" in its note and is flagged; a heaped, heaping, rounded or generous spoon or cup keeps the level amount and its qualifier and is flagged, with no conversion invented. Level, scant and same-measure arithmetic stay unflagged. Claude's readings keep these flags (`ClaudeAlignment`). The review says why in plain words and an amount correction settles the flag for that occurrence only. The November report adds ingredient-part and qualifier losses as their own columns. Recorded-reading baselines gain a flag on exactly fq-069, rc-115, tq-017 and tq-047 (amounts unchanged, floors unchanged); Claude's right-but-flagged totals rise by one per set — check: `:core:test`, `ReviewViewModelTest`
- [x] P.2 A unit with no conversion asks for the amount: g → kg and ml → l still convert exactly, but g → ml or a count → kg opens "Change to ml" with an empty amount field beside the unit, a one-line reason, an inline error that keeps what was typed (blank, zero, negative, not a number), and Use enabled only for a positive amount ("Use 300 ml"). Fractions stay as typed ("1/3 kg"). Cancel changes nothing; Use changes the draft only and Save keeps it. The question and the typed amount survive recreation. The editor shows the current unit, its exact alternatives and a count, with the rest behind "More units"; its explanatory copy is shorter. The dialog follows N.8's full-width pattern, which a platform-width dialog with a field needs to settle — check: `UnitChangeTest`, `ItemSheetTest`, screenshots `unit-change-*`, `item-editor-dark-large`
- [x] P.3 Discarding edits finishes what was asked: with unsaved edits, Mark bought, Mark not bought, Remove and Swap each ask "Discard edits and mark bought" (… mark not bought, … remove, … swap for shallot) and then do exactly that once; Back or a swipe asks "Discard changes" and only closes. Keep editing or dismissing the question runs nothing and keeps the draft, and nothing backed out of runs later. The request is kept as a saved description (`PendingSheetAction`), not a callback: after recreation the question is shown again and acts only when confirmed; an unreadable saved value restores as nothing pending. Taps within a second act once, nothing runs while saving, and a tick already made elsewhere is not undone — check: `ItemSheetHostTest` (the real `ItemSheetHost` with list-like actions)
- [x] P.4 The widget's preview opens the list and only Add item opens the Add field: two PendingIntents with their own actions and request codes (`EntryRequest.ACTION_OPEN_LIST`, `ACTION_ADD`, unchanged for the launcher shortcut). Both are held as an `EntryRequest` until the app shell, composed only once start-up is ready, takes it; a list request never focuses the field and drops a focus still waiting, and a focus request is used once (the field no longer refocuses when it scrolls back in or the tab is revisited) and brings the list to its top. An entry request keeps a returning user's empty list from switching to This week. Two defects found on the way: a request waiting at a cold start navigated before NavHost had its graph (a crash, the launcher shortcut included), and Add resumed off the main thread after writing the list mode; both now wait for the graph on the main thread. Accessible descriptions name each tap — check: `EntryPointsTest` (PendingIntents, `MainActivity` cold start, new intent, Recents), `EntryNavigationTest` (real `HyperShopApp` navigation), `StartupTest`. Launcher and on-device widget taps are not run here
- [x] P.5 This week's bottom action follows the week: Add N meals while meals wait; Start shopping with "N items to buy" once they are on; Continue shopping with "N left to buy" (or "Everything is ticked · finish on the list") while a shop is under way, opening the list without asking for the store again (`MealsUi.listLeft`, `shopping`). With nothing planned, the header says the next step ("choose meals below", or "add a recipe to start"). Picks, New recipe, Buy again and the At home check are where they were. The cooking view says what it holds (the saved ingredients and your notes, no method) and where the method is: the original as a button, or the book and page — check: `MealsScreenTest`, `MealsViewModelTest`, `RecipesScreenTest`, screenshot `cooking-view-link-light`
- [x] P.6 Verification and hand-off: the report (`docs/reports/2026-11-step-p.md`) separates regression, held-out and unmeasured results and sets out the corrections-per-recipe and time-to-usable-list protocol (pending, not collected). `tools/verify.sh` passes in full: ktlint; 961 JVM tests with no failures (core 269, extract 35, claude 49 with the three credential-gated checks skipped, data 147, app 461); debug, test and unsigned release APKs; 7 release-promotion guard tests; catalogue; merged manifests; secrets scan; golden checksum; protocol parity; sync model; watch argument limits, strict and test compiles. `:app:lintDebug` passes. Screenshots re-rendered by the gate are committed. Launcher/widget taps on a device, TalkBack, emulator scenarios, Forerunner hardware, live Claude and the user measurements were not run — check: `tools/verify.sh`, `:app:lintDebug`

## Step Q — simpler everyday use (`claude/zealous-heisenberg-lahdb1`, from 93d99fa)

Feedback: "confusing, convoluted and not effortless". States, actions and vocabulary: `docs/design/simple-ux.md`. Journeys are counted by `JourneyTest` through the real app shell (build/reports/journeys.txt). No merge or release is authorised by this branch.

- [x] Q.0 The state/action map, and the journey counter measured on 93d99fa before any change: quick shopping (first run, type milk and bread, tick both, finish) 7 taps, 2 typed, 0 scrolls, 0 screen changes; meal-based shopping (three saved recipes, one served to 5, put on the list, rice partly at home, then shop) 9 taps, 1 typed, 5 scrolls, 2 screen changes, all on one long This week screen — check: `JourneyTest`
- [x] Q.1 Three main destinations: Meals, Shopping list and Recipes. Settings is a gear at the top of each, opening a screen of its own with a back arrow (its Library, Aisles, Debug and Voice test routes unchanged); the tab bar shows only on the three. The app opens where it was last left (`Settings.lastTab`), the list on a first run; an empty list no longer moves it to Meals (X.10 retired), and a share, the widget or the shortcut still come first. The list's header says "Shopping list" when empty and "N to buy" otherwise; "Shop" is "Shopping view" — check: `EntryNavigationTest`, `NavBarTest` (labels whole at 200 %), `ListScreenTest`, `StartupTest`
- [x] Q.2 Meals is the week, its meals and one next step. Add meal opens a sheet of the saved recipes (search; Add, or Add another when the week has it; stays open for several; New recipe at its end). The bottom action follows the week: Add meal with none; Make shopping list while any wait (a later week's says it adds to your current list); View shopping list once all are on; none for a past week. Make shopping list ends on the list with "List ready: N things to buy · N meals added" and its Undo. Buy again, Miscellaneous, the home checklist and the recipe catalogue are gone from the screen. Meal rows read "Not on your list yet" / "On your list…", with servings and a labelled Cooked toggle (was a bare fork icon) on one wrapping line. Servings changed after Make shopping list still rescale the list in the same transaction (`Planner.setServings`). X.10's Buy again/home sections and "Plan"/"Again"/"Plan again" labels retired — check: `MealsScreenTest`, `MealsViewModelTest`, screenshots `meals-*`
- [x] Q.3 Check food at home is a focused screen of its own (`HomeCheckRoute`, its own `MealsViewModel` on the current week), reached from Meals and from the list: one row per ingredient the week's meals need together ("Need 500 g for 2 meals"), Need it / Have some / Have enough, the result on the row ("300 g at home → buy 200 g"), and the same preview in the amount dialog before Set. Fresh, chilled and frozen food behind a labelled switch. Leaving changes nothing; `HomeCheck` still touches only unbought recipe shares. The snackbar sits above its Done button (the journey test caught it covering it) — check: `MealsScreenTest.theHomeCheck…`, `…aRejectedHomeAmount…`, `JourneyTest`, screenshot `home-check-light`
- [x] Q.4 The list is the everyday centre: Buy again (your usual things and last shop) is a chip opening a sheet, and Check food at home a chip while this week's meals have ingredients to ask about; household extras are typed into the same Add field. Shopping view uses the remembered store at once and offers "Change store" when there are two (`ShopStart.request`/`change`). In Shopping view, "Can't find it" is in each row's menu (no "Unavailable" beside every row, no extra dialog; Undo on the message) and the state reads "Set aside for this trip". Finish says "Shopping finished: N bought · N still on your list". Journeys measured (`JourneyTest`): quick shopping 7 taps, 2 typed, 0 screen changes (unchanged); meal-based 13 taps, 1 typed, 5 scrolls, 6 screen changes (was 9 taps, 2 screen changes on one long screen) — check: `ShopScreenTest`, `ListViewModelTest`, `JourneyTest`, full app suite (466 tests)
- [x] Q.5 The item sheet opens on what to buy and what it is for: the name, "Buy 1" (`ListUi`'s new `ItemSheet.toBuy`, from `ShoppingList.toBuy`: the requirement less what is bought and at home), "For Weeknight chilli, …", Mark bought, Change amount and More details. Change amount opens the editor as P.2/P.3 left it (it still edits the total needed, labelled so, with Save pinned and action-aware discard); More details shows the required/home/bought/buy breakdown, sources, the usual pack, swaps, Remove and "This is wrong". A pack suggestion stays a suggestion. Editing the amount still to buy is not offered: it needs a repository operation that maps a buying amount through covered contributions, home allocations and mixed measures, not a subtraction — check: `ItemSheetTest.theSheetOpensOnWhatToBuy…`, `ItemSheetHostTest`, `UnitChangeTest`, screenshot `item-summary-light`
- [x] Q.6 Recipes and review in the same words: Recipes' Add meal (was "Plan"/"Plan again", which reopened the import review) adds the saved, corrected recipe to this week as it is, with Undo (`RecipesViewModel.addMeal`); Edit stays the way to change ingredients. The review's buttons read Save recipe and Save and add meal ("N items to your list"). Planning messages say "Added …". Food at home has "Have all N" again for the cupboard rows shown, and the Buy again sheet a Done. The emulator scenarios follow the new flow; scenario B's quick way is budgeted at 10 taps (was 6 on one long screen), the cost of the sheet and screen the brief asked for — check: `RecipesViewModelTest.addMealPlans…`, `ReviewScreenTest`, `MealsViewModelTest`; `WeeklyShopScenariosTest` runs in CI only
- [x] Q.7 Verification and hand-off: `tools/verify.sh` passes in full; on the final tree ktlint, all 468 app unit tests, the emulator-test compile and `:app:lintDebug` pass. The review's cupboard hint now points to Check food at home on the list. Report: `docs/reports/2026-11-step-q.md` (before/after journeys, the ten journeys and what checks each, what was not done and why). Not run here: emulator scenarios (CI), launcher/widget on a device, TalkBack, Forerunner hardware, any human usability test — check: `tools/verify.sh`, `:app:lintDebug`
- [x] Q.8 CI on #92 caught `ListViewModelTest.theLastItemOpenedWinsAndCloseStaysClosed` showing the first row's sheet after a second row was tapped. Root cause: `openItem` cancels the previous load, but cancellation only lands at a suspension point; a load already past its last one still set its sheet (Q.5's `toBuy` work widened that window). A load now shows its sheet only if its row is still the latest request (`savedState["openItem"]`, cleared by close), so quick taps and a close while loading are honoured — check: `ListViewModelTest`, `ItemSheet*`, `StartupTest` (three runs)
- [x] Q.9 CI's emulator run caught the launch restoring the last destination *after* the list had been drawn (a visible jump from the list to Meals, exactly what Q.1 was meant to remove). The destination is now read before the app shell is drawn and used as NavHost's start; tab switches pop to the graph's start, and a review opened over another start goes to the list by navigating there. A waiting widget or shortcut request starts on the list — check: `EntryNavigationTest.theNextLaunchRestores…` (Meals is the start and the list never opened), full app suite, emulator-test compile
- [x] Q.10 Diagnostics for two failures CI shows and this container cannot reproduce: emulator scenario B timing out waiting for "3 onions" on the list (a Robolectric copy at 360×640 dp finds it), and `JourneyTest` timing out on a slow 2-CPU run. Their waits now say what they waited for and list the texts and tags on screen (scenario B) or the route (journeys), so the next run names the cause. No assertion or timeout changed — check: `JourneyTest`, emulator-test compile
- [x] Q.11 The emulator's diagnostics (Q.10) showed the cause: on a small screen the Buy again / Check food at home chips above the items wrapped and pushed every item below the fold, so the list opened looking empty. The chips now come after the items (and both are in the list's ⋮ menu); the list keeps 96 dp at its end so they scroll clear of a snackbar (the journey test found "List ready" covering them). The tests reach them by swiping, as a person would (`performScrollToNode` does not find that last lazy item). Meal journey: 13 taps, 1 typed, 6 scrolls, 6 screen changes — check: full app suite, `JourneyTest`, emulator-test compile
- [x] Q.12 `ListViewModelTest.theLastItemOpenedWinsAndCloseStaysClosed` kept failing on CI runners (three of four runs): with the test database's queries on the calling thread, a sheet load started inline on the main thread could finish inside the tap, so the first row tapped showed before the one tapped after it. `openItem` now yields once before loading, so a tap or close landing with it comes first and the earlier row never shows; the test is unchanged — check: full app suite, ktlint
- [x] Q.13 The emulator's diagnostics showed the Buy again sheet still empty after 15 s: it built a whole `MealsViewModel` (the week, its previews, the recipe library) before showing anything, and showed an empty section meanwhile. The sheet and Food at home now use a light `PrepViewModel` (Buy again, this week's home check, the list); the actions are shared with `MealsViewModel` through `ShopPrepActions`, not copied. New `BuyAgainSheetTest` takes the real path: two finished trips, the list's chip, Add all, the items on the list — check: full app suite, emulator-test compile, ktlint
- [x] Q.14 Emulator scenario B (two saved recipes, one onion row): on the CI emulator's small screen the list's header leaves room for little more than the first aisle's heading, so the "3 onions" row sat just below the fold. The scenario now scrolls the list to the row, as a thumb would, and still requires the merged row. Noted as a limit: on very small screens the first items sit lower than before Q (the list header is taller there) — check: emulator-test compile, ktlint
- [x] Q.15 BuyAgainSheetTest failed once on CI ("Add all" never appeared). The test now swipes the chip fully into view, asserts it is displayed and waits for the sheet and its contents separately. Correction (Q.16): the local runs recorded here never ran (a duplicated `--max-workers` made Gradle print its usage and stop), and the guess that the tap missed the chip was wrong; the sheet opened and stayed empty. The real cause and fix are Q.16
- [x] Q.16 Buy again sheet stuck on loading, about one run in three (found once the test really ran). Traced: `PrepViewModel` produced the data, the sheet's collector received it, but the state was read for the first time inside the ModalBottomSheet's own window composition, whose first pass read the old value and was never invalidated. `BuyAgainSheet` now reads the state in the host composition and hands the sheet the value (`AddMealSheet` already did). BuyAgainSheetTest: 0 failures in 20 runs after, against 2 in 5 before; its timeout message now lists what is on screen. The emulator crash on a4467fc (scenario B, `performMeasureAndLayout called during measure layout`) came in the same Buy again step; whether this fixes it is for the next device run to show — check: the test 20×, the app suite (469), ktlint

## Step Z — fewer concepts (`claude/step-z-fewer-concepts-rvynea`, from b5a49da)

Feedback, again: "confusing and complicated". A review found the cause is the number of concepts, not the layout; Step Q rearranged screens and its own journey count went up (meal-based shopping 9 taps / 2 screen changes before Q, 13 / 6 after). This step removes things. It overrides Step Q.1/Q.2's three-tab design (Z.3). Vocabulary: `docs/design/simple-ux.md`. Report: `docs/reports/step-z.md`. No Room schema, watch protocol, golden data, version or `:core` merge/tick change.

- [x] Z.0 Baseline on b5a49da, counted by `JourneyTest` through the real app shell: quick shopping 7 taps, 2 typed, 0 scrolls, 0 screen changes; meal-based shopping 13 taps, 1 typed, 6 scrolls, 6 screen changes (Q.11's numbers, confirmed). New journey for the core job (`coreShareToFinish`): a recipe link shared (an offline page served on this machine, no Claude key; queued as `importShared` queues a link), the review accepted as it is, every item ticked, Finish: 6 taps, 0 typed, 0 scrolls, 2 screen changes. It found that the review's "Added" snackbar sits over the list's Finish bar for its 5 s (the journey waits it out; not a tap) — check: `JourneyTest`
- [x] Z.1 "Add to list" means one thing. Verified first: Recipes' "Add meal" called `Planner.plan` only (the meal then read "Not on your list yet" until Make shopping list on Meals), while the review's "Save and add meal" put the items on through `apply`. Now every way of adding a saved recipe (Recipes' card and sheet, Meals' picker) calls `Planner.addToList`, which is `ListRepository.addSavedRecipe` with `plan = true`: the review's own `apply`, planning and linking the meal in its transaction. The message says "Added Weeknight chilli · 6 to buy"; its Undo is `Planner.takeBack`: the meal leaves the plan through `unplan`, which removes the use only when nothing of it is bought and otherwise withdraws only the unbought shares (`withdrawKeeping`). Make shopping list, its preview line, "Not on your list yet" and the Meals bottom-action state machine are gone (one button: Add to list). The review's button reads "Add to list". `Planner.addWeekToList`/`previewWeek`/`undoAddWeek` stay in `:data` with their tests; nothing in the app calls them now — check: `RecipesViewModelTest.addToListPutsTheSavedRecipeOnTheList…` (a purchase survives Undo), `MealsViewModelTest`, `PlannerTest`, `JourneyTest`
- [x] Z.2 One list screen. Verified: Shopping view (`ListMode.SHOP`, `ShopScreen`) drew the same rows with its own tick, Finish, a bought fold, "Can't find it", "Next: aisle" and a search; `ShopStart.request` only set the active store and the mode. `ListMode` (and its setting, which a restore no longer resets), `ShopScreen`, Shopping view, Back to list, "Next: <aisle>" and the in-shop search are gone. The list now folds each aisle's bought rows under one "N bought" row (open on tap; a row just ticked stays in place for 2.5 s, so a second tap undoes it), shows "N set aside" and the watch's state in its subtitle, keeps the screen awake while anything is ticked, and has "Can't find it" / "Found it" on the item's sheet (set aside for this trip, with Undo; the row reads "Set aside for this trip"). With two or more stores the ⋮ menu offers "Change store (My store)"; with one, nothing. Store order / Group by recipe and Arrange items stay in the menu. The widget and shortcut still land on the list (`EntryNavigationTest`). `QueryBudgetTest` keeps the planning screen's budget for a tick (34; the shop screen's own budget of 24 went with it) — check: `ListScreenTest` (fold, linger, Change store), `ListViewModelTest` (ticks and Finish, Can't find it), `QueryBudgetTest`, `ScenariosTest`, `EntryNavigationTest`
- [x] Z.3 No Meals tab. This overrides Step Q.1/Q.2's three destinations: two tabs remain, Shopping list and Recipes. The Meals route, the week pager, Repeat the week, the "Cooked" toggle, the per-meal notes, the Add-meal sheet and the list's "Plan this week" / "See this week" buttons are gone (`MealsRoute`, `MealsViewModel` and their tests deleted; Buy again and the food-at-home check, which shared their state, keep a slim `PrepUi`). A recipe's card on the list (Group by recipe) has **Servings (N)** in its ⋮ menu (`Planner.setUseServings`: the meal and its items in one transaction, bought stays bought; Undo on the message) next to Remove from list (`removeFromList`: unbought shares only once anything is bought). PlannedMeal rows are written exactly as before (the review's `apply` plans itself, an edit relinks, Add to list plans), so backups and the CLAUDE.md invariants hold; they have no screen of their own. A remembered `lastTab` of "meals" opens the list. The list's plan card no longer reads the week, so a tick reads fewer statements (28 reads measured, budget 34 unchanged, `QueryBudgetTest`). Emulator scenarios: Step Z's flow (Add to list from Recipes, servings on the card); "plan next week" is deleted with the week it planned for — check: `EntryNavigationTest` (a "meals" tab opens the list), `NavBarTest`, `ReleaseCScenariosTest.scenarioD…`, `PrepScreenTest`, `PrepViewModelTest`, `JourneyTest`, emulator-test compile
- [x] Z.4 "At home" in one place: the review row's toggle, with Settings › Always at home setting its default. Verified first, and two claims were not as stated: the review row sheet had an "At home" switch and an "Always at home" button (no "I have some"), and the item sheet had no at-home control, only "At home 0" in its breakdown. Since Y.20 the row's pill showed only on rows already at home, so the sheet's switch was the only way to mark one; the pill is now on every row (on or off), the one place, and the sheet's switch and "Always at home" are gone (a staple is still set in Settings › Ingredient library). Removed: Check food at home (`HomeCheckScreen`, its route, the list's chip and ⋮ entry, the home-check half of `ShopPrep`/`PrepViewModel`, "Have some" and its dialog), the list's "At home" section with "Need it" (Edit on the recipe's card reopens the review, where the toggle is), and the review's paragraph pointing to Check food at home. The breakdown shows "At home" only for an amount recorded before. Buy again keeps its sheet, now `ui/list/BuyAgain.kt`; `HomeCheck` and `needAfterAll` stay in `:data`, unused by the app. Meal journey: rice partly at home is now a changed amount on its sheet — check: `ReviewScreenTest.everyRowHasTheAtHomeToggle…`, `ReviewRowSheetTest`, `ScenariosTest.scenarioB…`, `BuyAgainSectionTest`, `BuyAgainViewModelTest`, `JourneyTest`
- [x] Z.5 Lighter review. One primary button, "Add to list · N items" ("Save changes" for an edit, "Nothing to add" when there is none); "Save recipe only" moved to the ⋮ menu (with Add an ingredient and Discard). Claude's status shows only when it failed or was skipped: its note, with "Retry with Claude" beside it; the "Read by Claude", "Read offline" and "Waiting for Claude" badges and the offline explanation dialog are gone, and a running retry is a spinner with Stop. Both help paragraphs are gone (the cupboard one in Z.4; "Tap an ingredient…" here, with its open counter in Settings). The summary reads "N to add · N at home" (no "Planned for this week", no "to check": a line to check is marked on its row). In the row sheet the 17 aisle chips are behind a "Change aisle" row showing the current aisle; amount, swap and "Edit the line" stay — check: `ReviewScreenTest.headerAndActions`, `…servingsUnknown…`, `…noticeShows…`, `ReviewRowSheetTest.actions`, `ReviewViewModelTest`
- [x] Z.6 No instructions on screens. Removed: Arrange items' paragraph (the arrows, "⋮ Move to top/bottom" and "Done arranging" say it), Settings' staples paragraph (which also pointed at controls Z.4 removed), its two backup paragraphs, the Buy again history note and the model note; the Claude switch keeps only "About $0.001 a recipe." when on; Walking order's second-store paragraph (it described "Shop" asking, which Z.2 removed); the cooking view's "Shows the saved ingredients…" line (Open original recipe is there when there is one); the item editor's "Edits the total needed…" (the field is labelled "Total needed") and the usual-pack note; the rename dialog says "If it is already on the list, the two become one row."; Buy again's empty sheet says "Nothing to buy again yet." Kept: confirmations before a destructive step (restore, clear history), errors, and the start-up recovery screen — check: `ListScreenTest.arranging…`, `RecipesScreenTest.cookingViewOffersTheOriginalOnlyWithALink`, `SettingsScreenTest`
- [x] Z.7 One word per idea, written into `docs/design/simple-ux.md` (rewritten for Step Z: structure, the words, what each action changes) and applied to strings, content descriptions and tests: the count of unbought items is always "N to buy" (aisle and recipe pills, a recipe's progress, Finish's message "Shopping finished: 2 bought · 1 to buy"; a row's spoken state "To buy"); done is "bought" ("Bought ✓", "All bought"); taking a recipe's items off is "Remove from list" (its message "Removed … from the list"); deleting a saved recipe is "Delete recipe" ("Deleted …"). Meal rows with a bare ✕ went with the Meals tab (Z.3); the recipe card's Remove from list is labelled. On the review, lines not yet on the list stay "N to add", as Z.5 asks; they are "to buy" once on the list — check: `ListScreenTest`, `ListViewModelTest`, `RecipesViewModelTest`, `ReleaseCScenariosTest`, emulator-test compile
- [x] Z.8 Recipes without clutter. The sort control and the "4★ & up" filter show only from 10 saved recipes (`SORT_FROM`; `RecipesUi.savedCount` counts every saved recipe whatever the search shows), or while the filter is on so it can be turned off. The recipe's sheet starts with its name and the ingredients, then Add to list (with Open recipe and Cooking view), then your rating, notes and photo, and Delete recipe last. Rating, notes and photo still belong to the library entry (`RecipeNote` by `LibraryRecipe.key`) — check: `RecipesScreenTest.sortAndTheHighlyRatedChipWaitForTenRecipes…`, `RecipesScreenTest`, `RecipeNotesViewModelTest`, `DiscoveryTest`
- [x] Z.9 Verify and report. Every Roborazzi screenshot re-recorded (37, each made by a test; the `shop-*`, `meals-*` and home-check ones deleted with their screens) and `tools/contact-sheet` rebuilt. Journeys after Z (`JourneyTest`): core job 6 taps, 0 typed, 0 scrolls, 2 screen changes (unchanged); quick shopping 7, 2, 0, 0 (unchanged); meal-based 15, 1, 4, 4 — not at Q.0's 9 taps and 2 screen changes: Servings on a recipe's card costs 6 taps (Group by recipe, the card's menu, the dialog) and a partial amount at home 4 (the item's sheet); adding the three recipes is 5 taps and 2 screen changes. The report says which taps cannot go without putting a removed concept back. CLAUDE.md's data rules now name Add to list, `Planner.takeBack` and Remove from list (no rule weakened); KNOWN_ISSUES #46–48 (data with no screen, unused `:data` functions kept, the meal journey, nothing run on a device). The "Added" snackbar over the Finish bar (found in Z.0) is recorded, not fixed: lifting it covered the last rows. Report: `docs/reports/step-z.md` — check: `tools/verify.sh`
- [x] Z.10 CI's emulator run on #93 failed `DeviceScenariosTest.a_quickShop`: no open tick was found after typing four items. Traced: with no Shopping view to switch to (Z.2), the Add field keeps focus and the keyboard stays up, so on the CI emulator's small screen the rows sit outside the list's composed window; a Robolectric copy (no keyboard) finds all four ticks. The scenario now scrolls the list to the next open tick before each tap, as a person scrolls or closes the keyboard; it still requires every tick, "N of 4 bought" and Finish. The tick's spoken state is "To buy" (Z.7) — check: emulator-test compile, `tools/verify.sh`
- [x] Z.11 The next emulator run (on Z.10) got past the ticks and then waited for "4 of 4 bought": the old shop screen's wording. The one list's subtitle says "N of 4 bought" until the last, then "All bought" (Z.2); the scenario now expects that, and says what was on screen if it times out. The whole loop (type four, scroll to and tick each, Finish, Undo offered) passes in a Robolectric copy at 360×640 dp — check: emulator-test compile, `tools/verify.sh`
- [x] Z.12 With the scenarios green (Z.11), CI's performance probe failed: `theListAt150ItemsOnTheMainThread` found no open tick after two taps. Reproduced in Robolectric at 360×640 dp: the one list's rows are taller than the old shop screen's, so only two of the 150 were on screen, and once both lingered as bought there was none. The probe now scrolls the list to the next open tick before each timed tap (the scroll is outside the timing); the tap-to-"N of 150 bought" budget is unchanged — check: the Robolectric copy (10 ticks), emulator-test compile, `tools/verify.sh`
- [x] Z.13 The emulator run on Z.12 crashed with "performMeasureAndLayout called during measure layout" (KNOWN_ISSUES #36; the report names no test). The scroll added in Z.10/Z.12, like two older ones (scenario B's "3 onions", the weekly scenarios' `scrollTo`, which Step Z's Add to list from Recipes now calls for every recipe), ran inside `waitUntil`'s condition, which the weekly scenarios' own comment warns can land in the middle of a frame's layout. Every such scroll in the emulator tests now goes through `scrollListTo`: wait for idle, then scroll, retrying for up to 15 s between frames. No assertion or timeout was loosened. The gate for this commit then failed once in `EntryNavigationTest` with "Illegal connection pointer" before a test started (KNOWN_ISSUES #35): the Z.3 test `aRememberedMealsTabFromBeforeOpensTheList` ended after 0.12 s, while its list was still loading. It now waits for the list and the remembered destination before it ends (3 runs of the class, then the gate, green) — check: emulator-test compile, `EntryNavigationTest` ×3, `tools/verify.sh`

## Step AA — everyday polish (`claude/step-z-fewer-concepts-rvynea`, from e293db6)

A follow-up review of Step Z found the remaining friction in a few places, and the meal-based journey longer than before (15 taps; 6 to change servings, 4 for a partial amount). This step fixes those places without adding tabs, modes, settings or help paragraphs. Words: `docs/design/simple-ux.md`. Report: `docs/reports/step-aa.md`. No Room schema, watch protocol, golden data, version or `:core` merge/tick change.

- [x] AA.0 Baseline on e293db6 (`JourneyTest`, taps · typed · scrolls · screen changes): core job 6 · 0 · 0 · 2; quick shopping 7 · 2 · 0 · 0; meal-based 15 · 1 · 4 · 4 (as Z.9 recorded) — check: `JourneyTest`
- [x] AA.1 Servings and state on the Recipes card. Verified: the card showed "On the shopping list" beside an "Add to list" that added the recipe a second time. Now a recipe on the list shows "− Serves N +" in place of Add to list, on its card and in its sheet (`ServingsStepper`, shared); each press calls `Planner.setUseServings` (bought stays bought) and says nothing, the number being on screen. Its ⋮ gains "Remove from list" (`removeFromList` for each time it is on the list, one Undo). The list's recipe card has the same stepper in its ⋮ menu; the Servings dialog and its Done are gone. On the list more than once (a share added again): the stepper shows and changes the latest, the card says "on the list twice", and Group by recipe has a card for each. A recipe that does not say how many it serves shows "On the shopping list" and no stepper. Meal journey: 15 → 10 taps, 4 → 3 screen changes (servings is one tap on the card just added); it now waits out the "Added" snackbar over the rice row, which AA.4 fixes — check: `RecipesScreenTest.onTheListTheCardShowsServings…`, `RecipesViewModelTest.onTheListTheCardsServings…` (a purchase survives Remove from list), `ListScreenTest.byRecipe…`, `JourneyTest`
- [x] AA.2 Review rows use a checkbox. The "At home" pill became a leading checkbox (ticked = add); an unticked row is
  greyed and reads "At home · needs N". The decision underneath is still `inStock`; staples start unticked because
  `defaultDecisions` already marks them in stock (claim checked). The box is hidden from TalkBack; the row is one node
  with the name, the amount, a state ("Will be added" / "At home, not added") and a custom action that toggles it. The
  summary and the button count already followed `addCount`.
- [x] AA.3 Review wording. An "A or B" line shows its two options as buttons on the row and in its sheet (the one it
  reads now selected; the other is `swap`, a second swap goes back) and is no longer "to check". Amounts lose the "+";
  an item on the list already reads "200ml · 700ml with what's on your list" (exact amounts, as a pack count may not
  change), on the row and in the sheet. "Edit the line" → **Fix the recipe's text**; "This is wrong" → **Report a wrong
  reading** (on the item sheet too, one word per idea; the saved note's own "--- This is wrong" header is data and
  stays). Claims checked: "Check: has 'or'" was never on screen (only in a test's sample); the app said "Check: the
  recipe offers a choice; …", now gone. The sheet's amount field sets the recipe line's own amount (servings scale it),
  not an amount to buy, so it is labelled **Amount in the recipe**, not "Amount to buy".
- [x] AA.4 Snackbars never cover the bottom action. Done once rather than per screen: `BottomActionBar` (the list's
  Finish shopping and Done arranging, the review's Add to list; the only pinned bottom actions) reports its measured
  height to `SnackbarLift`, and the app's one `SnackbarHost` sits that far up. The review's guessed 80 dp lift (a bar
  of 81 dp, more at a large font) is gone. The list's end padding (96 dp) already let the last rows scroll clear of
  a message; the bar is below the list's box, so it needs none. `SnackbarPlacementTest` fails if a message overlaps
  the bar: the list at 1× and 2× font, and the review. Not done as worded: the list does not keep a host of its own;
  one measured lift covers it and the review alike. A message can still sit over list rows for its seconds:
  JourneyTest waits it out only when the row it taps is under one (core: the last row; meal: the rice), not counted.
- [x] AA.5 Compact list header. With items, the list's top is one row ("5 to buy · 2 bought", a 6 dp progress bar, the
  gear, ⋮); the mosaic banner only on the empty list and while loading. The Add item field is pinned under it
  (`ListAddField`, out of the lazy header). `CompactHeaderTest` at 360×640 dp through the app shell (tab bar
  included): the first aisle heading and three items on screen without scrolling, the field above the list; its
  screenshot is `docs/screenshots/list-360x640.png`. Recipes' banner (about 100 dp) became the same one row once
  there are recipes. The emulator scenario and the performance probe read the new count; the probe keeps its metric's
  name so `docs/reports/performance.md` still lines up. Fixed in AA.7's commit: the top showed the banner while loading and
  jumped to the row (EntryNavigationTest's gear tap landed mid-swap); both tabs now show the compact row while
  loading, the banner only once loaded and empty.
- [x] AA.6 Recipes ordered by use. "Most used" is the default and the first sort: added to the list most often, then
  most lately, then newest saved. Derived from `PlannedMeal` (a new read-only query, `observeMealUse`: count and
  latest `addedAt` per library key; no column, no migration): since Step Z every Add to list, and every import put
  on the list, plans one meal, so meals are the history of adds (before Z a meal could be planned without being
  added; counted as used). No meal sorts as never used. `Recipe.lastAddedAt` is not "last added to the list" (Save
  recipe only sets it too), so it stays the "saved" date. "Your usual" (cooked, then planned) went: "Cooked it" has
  no screen since Step Z, and Most used covers it; "Recently added" is now "Recently saved". The control still shows
  from 10 recipes. The card line is "Serves 4 · last added 3 days ago" with the source and stars; the ingredient
  count, "planned N times" and "cooked N times" went.
- [x] AA.7 One message for several adds. An Add to list made while the previous add's message is still the latest the
  screen took, and within its seconds, joins it: "3 recipes added · 12 to buy"; its one Undo runs `Planner.takeBack`
  for each, latest first (only unbought shares leave; a bought item stays bought, tested). Another message in
  between, or the seconds over, starts a new one. `putRecipeOnList` split from `addRecipeToList` (kept for the
  scenarios).
- [x] AA.8 Remove what Step Z left unused. Deleted (each grepped for callers in every module's main source,
  backup/restore, workers, widget and watch coordinator first; none had one): `Planner.addWeekToList`, `previewWeek`,
  `undoAddWeek`, `repeatWeek`, `previousPlannedWeek`, `unplanNew`, `setCooked`, `observeWeek` (and `WeekAdded`,
  `WeekPreview`), `HomeCheck` (file) and `AppContainer.homeCheck`, `ListRepository.needAfterAll`, `needLines`,
  `inStockOnList`, `cooked`/`uncooked`, DAO `observePlannedMeals`, `latestWeekBefore`, `setMealCooked`, `KeyCount`;
  in `:app` `HeroButton`, `Brand.Citrus`, `RowSheet.isStaple`, `ReviewUi.checkCount`, `addRecipeToList`. 132+ / 965−.
  Backups unchanged: no entity, serializer or backup DAO call touched; `BackupPlanTest` now fills the plan with
  `addToList`/`plan` and still round-trips `PlannedMeal` and its `useId` (no backup test ever filled `cookedAt`,
  `timesCooked` or `onHand`). Tests that only tested deleted code went (`HomeCheckTest`, two PlannerTest cases, one
  CompoundItemEditTest case, the cooked half of a RepositoryTest case, one plan invariant); tests that used it as
  setup were rewritten to live calls with the same assertions. The performance probe's "6 meals onto the list"
  budget now times six Add to list (same 1300 ms); the week-preview and at-home-check budgets went with their code.
  KNOWN_ISSUES #46 updated.
- [x] AA.9 Verify and report. "Change amount" opens the editor on the amount, focused and selected (the meal
  journey's last spare tap). Journeys: core 6·0·0·2 and quick 7·2·0·0 (as AA.0), meal 9·1·3·3 (AA.0: 15·1·4·4):
  every target met. Screenshots re-recorded, `tools/contact-sheet` run, CLAUDE.md's plan rule notes that Most used
  reads the meals. Report: `docs/reports/step-aa.md`. Seen once and not reproduced in two full runs: StartupTest
  failing on an exception leaked by an earlier test (in the report).


## Step AB — adding by hand (`claude/step-z-fewer-concepts-rvynea`, from 31ba91e)

The pinned Add item field becomes the one place to add anything that is not a recipe: no new button, screen, tab,
setting or help text.

- [x] AB.0 Baseline. `JourneyTest.addingByHand`: a list with milk, bread and eggs, two finished trips on which
  toothpaste and kitchen roll were bought by hand; then bin bags typed in full and the two regulars added the fastest
  way the app has (list ⋮ › Buy again › each chip › Done): **7 taps · 1 typed · 0 scrolls · 1 screen change**.
  `HandAisleTest` writes where things typed into Add item land (`build/reports/hand-aisles.txt`): bin bags, kitchen
  roll, washing-up liquid and foil are already HOUSEHOLD (catalogue entries); batteries, toothpaste, cat food and
  shampoo are OTHER. Claims checked: Enter adds and keeps the keyboard up, a multi-line paste adds one item per line
  (true); but a single typed item already on the list is not added again (review B.17): it says "Milk is already on
  the list" with "Add 1 more", so AB.3's "now 2 on your list" is said after Add 1 more, not instead of the guard.
- [x] AB.1 Usual items on focus. While the Add field is focused and empty, chips under it (`UsualItems`, from
  `BuyAgain.observe`, the data Buy again already used): the regulars not on the list, pinned first then most trips,
  eight at most with "Last shop's N items" last when last shop has hand-added items not on the list. A chip adds at
  its usual amount through `BuyAgain.add` (never doubled; Undo `BuyAgain.undo`, unbought only), never takes focus
  (`focusProperties`), and the next regular takes its place as the list changes. Typing hands over to the typed
  suggestions. Long press or TalkBack's custom action: "Don't suggest" (`BuyAgain.hide`, Undo restores a pin or the
  plain rules); the chips stay up while its menu has focus and the field is focused again after. No history: no
  chips, no text. Tests: `AddFieldChipsTest` (screen; screenshots light, dark, 200 %), `AddByHandTest` (view model).
  The adding-by-hand journey now uses the chips: 4 · 1 · 0 · 0.
- [x] AB.2 Remove the separate Buy again surfaces. Deleted the chip below the items (`listFooter`,
  `ListShortcuts`), the list ⋮ "Buy again" entry, the sheet (`BuyAgainSheet`), and `ui/list/BuyAgain.kt`
  (`BuyAgainViewModel`, `BuyAgainSection`, its chips), with `BuyAgainSheetTest`, `BuyAgainSectionTest` and
  `BuyAgainViewModelTest`. Behaviour that stays is tested on the Add field (`AddByHandTest`): what is suggested,
  Don't suggest, last shop's items in one go with one Undo, nothing doubled, nothing bought undone. The emulator
  scenarios use the chips (quick weekly shop: 8 taps, was 9). Data kept, nothing dropped: trips, `Regular` rows and
  `BuyAgain` in `:data` are unchanged; a pin the owner set is still offered first. What went with the sheet: setting
  a new pin ("Always offer") and un-hiding one item (Settings › Clear shopping history still clears every hidden one;
  its dialog no longer names Buy again). The empty list's "Last shop's N items" button stays. "Buy again" left the
  vocabulary table.
- [x] AB.3 Say where it went. Every hand add (typed, picked suggestion, chip) says "Added to <aisle>" with Undo; a
  paste and last shop's items say "Added N items" with one Undo. `ListRepository.addByHand` returns the item, the new
  contribution (Undo: `takeBackHandAdds`, i.e. `withdraw`, unbought only) and its aisle. The row is lit for 1.5 s
  (`ListViewModel.flash`, an animated background, not announced); the list is not scrolled. Already on the list: the
  B.17 guard stays, worded "Milk is already on your list" with Add 1 more, after which "Milk: now 2 on your list"
  (with Undo) says what happened. One message per add, so TalkBack hears one announcement (the snackbar); a paste is
  one. Placement: the AA.4 lift now counts from where the bar's top is (not its height) and also clears the keyboard
  (edge-to-edge: the Scaffold put messages on the tab bar, under the keyboard, so they were hidden while typing);
  with the keyboard up the chips are one row that scrolls sideways, so a message fits between them and the keyboard.
  `SnackbarPlacementTest` checks a message clears the field, the chips and Finish shopping; the keyboard itself
  cannot be raised in Robolectric (in the report).
- [x] AB.4 Non-food items land in Household. In `Categoriser`, below overrides, catalogue matches, the identity
  words and Claude's suggestion: (a) `HOUSEHOLD_PHRASES`, unmistakable non-food phrases ("washing powder",
  "dishwasher", "tea towel", "sun cream", "dog biscuit", "cat food"…) checked before the head-noun stage, which read
  "dishwasher salt" as salt and "sun cream" as cream; (b) `HOUSEHOLD_WORDS` (bleach, shampoo, toothpaste, battery,
  nappy, wipe, deodorant…) checked after every food keyword, so a single word only turns an Other into Household.
  Words that can name food are left out (bulb, sponge, polish, dog, spray, paper, liquid, bag). Tests: 38 household
  items, 16 near-misses (soup, fennel bulb, sponge cake, hot dog, rice paper, tea bags…; baking paper stays
  Household from the catalogue), and a guard that no golden name is moved to Household by a keyword; the golden
  coverage threshold passes, golden data untouched. AB.0's eight all land in Household now (`HandAisleTest` asserts
  it). Items already on a list keep the aisle they were given.
- [x] AB.5 Remember an aisle correction. Claim checked: on the list there was no "Always / Just this time" question
  (that is the review's); the item sheet's editor had an "Always put X in Y" checkbox, ticked by default. Now an item
  only added by hand (`ItemSheet.byHand`: every contribution from the MANUAL use) shows no checkbox; a move to
  another aisle (name unchanged) sets the user override in `editItem`'s transaction and says "Moved to Household.
  HyperShop will remember." Undo (`ListRepository.undoRememberedMove`) moves it back and puts the override row back
  as it was (or deletes it) in one transaction (the move bumps `Item.rev`). A recipe's item keeps the checkbox.
  Tests (`AddByHandTest`, `ItemSheetTest`): the message, Undo forgetting, the name typed again after finish shopping
  lands in the remembered aisle, the override survives a backup restored on another container.
- [x] AB.6 Verify and report. Screenshots re-recorded (new: `add-chips-light`, `add-chips-dark`, `add-chips-large`
  at 200 %), `tools/contact-sheet` run (41). Journeys: adding by hand 4 · 1 · 0 · 0 (AB.0: 7 · 1 · 0 · 1; target ≤ 5
  taps, 1 typed, no screen change: met), core 6 · 0 · 0 · 2 and quick 7 · 2 · 0 · 0 (as in step-aa.md). Report:
  `docs/reports/step-ab.md`. CI's first emulator run (PR #95) caught two test errors of this step: the quick weekly shop
  counted 8 taps against a limit of 7 (the Recipes tab forgotten; 8 is right), and `a_quickShop` ticked a row that
  the last add's new message covered (keyboard up, message above it); it now waits the message out, uncounted. CI's unit run also timed out in `JourneyTest.mealBasedShopping` scrolling Recipes:
  `scrollTo` polled inside `waitUntil`, which does not run Robolectric's main looper, so a list still loading never
  arrived (only on CI's slower machine); it now idles the looper between tries, as `waitFor` does. A third CI run failed `CompactHeaderTest` with CalledFromWrongThread:
  recomposition ran on a worker because `RecipesViewModel` and `LibraryViewModel` read Compose state through
  `snapshotFlow` on `Dispatchers.Default`, and a snapshot taken there can advance the global one; those reads now run
  on the main thread (the rest of each flow stays on Default).

## Step AC — clear screens, walking order (`claude/step-z-fewer-concepts-rvynea`, from b42be93)

No tabs, modes, settings or help text: plain compact tops, sub-group order in Walking order, smaller forms, plainer
words.

- [x] AC.0 Baseline. JourneyTest on b42be93: adding by hand 4 · 1 · 0 · 0, core 6 · 0 · 0 · 2, meal-based
  9 · 1 · 3 · 3, quick 7 · 2 · 0 · 0. Where the low-poly mosaic (or another hero gradient) is drawn:
  `ScreenHeader` (mosaic + dark shade) on the empty list, empty Recipes, Settings and its sub-screens
  (`SettingsRoute`), Aisles (`AislesRoute`); the review's `Hero` (`RecipeBackdrop`: the recipe's photo, or its
  mosaic, under a shade, behind title, servings and Claude's note); each Recipes card's full-width band
  (`RecipeBackdrop`); the list's recipe card (`RecipeArt`, already a 56 dp square); the "N recipes ready to review"
  card (`Brand.WarmCall` gradient + `heroGlow`). `heroBrush` has no user. Claims checked: `EmptyHero` draws no
  mosaic (plain text, it is the empty states' headline); the cooking view and the recipe sheet draw none (the sheet
  and the list's recipe sheet show a real photo when there is one).
- [x] AC.1 No large geometric header anywhere. `ScreenHeader` is one plain bar (back arrow at the start where there
  is one, title, one-line subtitle, actions at the end, an optional line below): the empty list, empty Recipes,
  Settings, Aisles and the ingredient library use it (Settings' and Aisles' back arrows moved from the right to the
  start). The review's `Hero` is plain: title + pencil, "N to add · N at home", the servings stepper (secondary
  container colours, was white on the mosaic), the site; Claude's note is one line with Retry and ✕. A
  `w360dp-h640dp` test shows the first ingredient row above the Add bar without scrolling. "N recipes ready to
  review" is a card in `secondaryContainer`. Recipes cards: a real photo keeps its band; without one, the art is a
  56 dp square beside the title. Deleted: the mosaic `ScreenHeader`, `Brand.WarmCall`, `heroGlow`, `heroBrush`,
  `RecipeBackdrop`'s mosaic branch and shade, `HERO_INK`, `ScreenHeader`'s `seed`/`overline`, `HeroTextTest` and its
  `hero-large-font-light.png` (replaced by `ScreenHeaderTest`), `HeroContrastTest` (white text on every mosaic
  palette: no text sits on a mosaic now), `Brand.OnHeroSoft` and two unused composables (`Meta`, `Fact`). `lowPoly` stays: it draws `RecipeArt`'s squares.
  Found on the way: `EntryNavigationTest` depended on test order. Robolectric's window never enters touch mode, so
  Android re-focused it whenever a focused node went, and which control won depended on layout; the test now puts
  the window in touch mode, as a phone's is (on a phone, in touch mode, Android 9+ does not re-focus).
- [x] AC.2 Reorder sub-groups in Walking order. Found: the group order is already stored, per store, as `ShelfRank`
  rows keyed by aisle and group (`ShelfOrder.groupKey`), written by the list's Arrange items through
  `ListRepository.arrangeWith`, which bumps listRev in the same transaction. Settings › Aisles now opens an aisle
  (⌄) to show every group it can have (`Catalog.groupsIn`, whether or not on the list) plus "Everything else" (things
  in no group: last until moved), each with the aisles' arrows and ⋮ Move to top / bottom; `SettingsViewModel.
  moveGroup` writes with the same `movedGroup` through `arrangeWith` for the store being edited. No schema or
  protocol change. Already following the order: the list and the watch snapshot (`WatchSyncCoordinator` sorts by
  `groupSort`; a listRev bump re-sends, as an aisle reorder does). Not following it before, now fixed through
  `ShelfOrder.walking` / `ListRepository.inWalkingOrder`: "Share shopping list" (`shoppingText`, sorted by add order
  within an aisle) and the widget (its first four by storage order, not even by aisle). Tests:
  `WalkingOrderGroupsTest` (Salad above Vegetables on the list, the shared text and the widget's order; through
  finish shopping, a restart and a backup restore; the watch snapshot) and `WalkingOrderScreenTest`.
- [x] AC.3 Item editor is one small form. Change amount draws only the name, the amount (its unit chips kept: they
  are how the amount changes unit) and the aisle (one "Aisle: …" button with a menu, was 17 chips behind a toggle),
  with Save; the second title, Mark bought, totals, sources, pack note, swaps, Remove and "This is wrong" it used to
  repeat below the form are only on the summary and More details. Category and usual pack (the form's old hidden part)
  are a second small form from More details. The amount opens filled: for "2 + 200 g", `ItemEdit.buyBy` picks the
  part bought by (a count, else weight, else volume), the field says "Also 200g on the list, kept as it is", and
  `saveItem` keeps that part (before, the field opened empty). Tests updated; seven `ItemSheetHostTest` cases went:
  they asked "Discard edits and mark bought / remove / swap" with the form and the item's actions on screen together,
  which cannot happen now (the confirmation code stays, harmless; Back on a dirty form still asks).
- [x] AC.4 A recipe on the list says so. Its Recipes card shows a ticked "On your list" (one merged TalkBack node)
  in the card's text, beside the "− Serves N +" stepper; the sheet shows the same beside its stepper. Off the list:
  "Add to list" and "Serves N" as plain text in the card line (unchanged). "On the shopping list" (shown only when
  the servings were unknown) is gone. `RecipesScreenTest` checks both states.
- [x] AC.5 Review warnings in plain words. "Check: …" is gone: every reason the rule parser, `Uncertainty`, Claude's
  post-processing, `Meaning`, `ClaudeAlignment` and `LineIdentity` can raise (19, listed in simple-ux.md with its
  sentence) has one plain sentence in `ReviewViewModel.plainReason`, in the normal grey; the warning icon alone marks
  the row (the name is no longer tinted). A backwards range reads "3 cloves · recipe says 3–2" with a button per
  reading (the existing `setAmount`; the two numbers come from the recipe's text, as the parser keeps only the
  first). An unreadable or zero amount reads "No amount found" with **Set amount** (the row's sheet, amount field
  first). The recipe's text is quoted only where it helps choose (`quoteHelps`). The sheet's banner drops "Check:".
- [x] AC.6 Always at home chips. Each staple is one chip with its name only (the cart and × icons inside it went);
  a tap opens a menu: "Add to list once" (the existing `ranOut`) and "Remove" (`removeStaple`). 48 dp targets kept.
- [x] AC.7 "Don't suggest" can be undone. Claim checked and wrong: Step AB.1 already shows "Won't suggest shampoo"
  with Undo after Don't suggest (`ListViewModel.dontSuggest`; Undo puts back a pin or the plain rules), placed by the
  AB.3 rule, and `AddByHandTest.dontSuggestHidesItAndUndoBringsItBack` tests it. Nothing to change; Settings › Clear
  shopping history was already not the only way back.
- [x] AC.8 Denser list. Aisle headings are one 48 dp row in the card's colour (24 dp icon, name, "N to buy" as plain
  text, collapse arrow; was a tall tinted block with a 36 dp badge and a count pill). Group labels show only when the
  aisle has six or more items on the list (`GROUP_LABELS_FROM`), and always while arranging (they carry the group
  move controls); the group order applies either way. Rows' minimum height 64 → 56 dp (touch targets stay ≥ 48 dp).
  `CompactHeaderTest` at 360×640 now needs five items on screen under the top row and the Add field (it shows five;
  screenshot `list-360x640.png`).
- [x] AC.9 Small words. The review's back button reads "Review later" (was "Later"; an edit's still reads
  "Cancel"). Checked the two tabs, Settings and the review for labels whose meaning moved in Steps Z to AB: Settings ›
  Walking order's line now names the groups ("The aisles, and the groups in them, in the order you walk the store");
  the rest still fit (the review aisle menu's "Mark this aisle as at home" matches the AA.2 checkbox, "Always at home"
  in Settings and the ingredient library is the same staples, "Arrange items", "Clear shopping history").
- [x] AC.10 Verify and report. Screenshots re-recorded, `tools/contact-sheet` run. Journeys: adding by hand
  4 · 1 · 0 · 0, core 6 · 0 · 0 · 2, quick 7 · 2 · 0 · 0, meal-based 9 · 1 · 3 · 3 (none longer than step-ab.md);
  new `saladBeforeVegetables` (Settings › Walking order › Produce › Salad ↑, back to the list) 6 · 0 · 1 · 4. Report:
  `docs/reports/step-ac.md`.

## Step AD — consistency and the weekly loop (`claude/step-z-fewer-concepts-rvynea`, from 8b125ab)

The last structural pass before real use: one style across screens, leaner rows, and three small gaps in the weekly
loop. No tabs, modes, settings or help text; no schema, protocol, golden-data or dependency change.

- [x] AD.0 Baseline. JourneyTest on 8b125ab: adding by hand 4 · 1 · 0 · 0, core 6 · 0 · 0 · 2, meal-based
  9 · 1 · 3 · 3, quick 7 · 2 · 0 · 0, salad before vegetables 6 · 0 · 1 · 4 (taps · typed · scrolls · screens).
- [x] AD.1 Walking order: drag to reorder. Settings › Aisles: every aisle row and every group row has a drag handle
  (≡) at its end; holding it moves the row within its own level (a group stays in its aisle), its neighbours making
  room as it passes, and the move is written once on release (`moveAisleTo`; groups `moveGroupTo` → `arrangeWith`,
  listRev bumped as before; `ShelfRank` per store unchanged). Held within 56 dp of the screen's top or bottom, the page
  scrolls and the row stays under the finger. The ↑ ↓ buttons and ⋮ Move to top / bottom went from the rows; each row
  carries them as TalkBack actions (Move up / down / to top / to bottom, only those that move it). Keyboard: before,
  only by tabbing to the arrow buttons; now Ctrl or Alt + ↑ / ↓ on a focused handle. The ⌄ that opens an aisle's
  groups moved to the row's start, beside the badge and name. Built on Compose foundation alone
  (`ui/common/DragReorder.kt`: `detectDragGestures` on the handle, `graphicsLayer` offset, `scrollBy`); no new
  dependency. Walking order is now Settings' first card (it was third, below a scroll at 411×891), so Salad goes above
  Vegetables in 4 gestures from the list: the gear, Walking order, ⌄ Produce, drag Salad (the journey counts to the
  stored change). The list's Arrange items keeps its arrows: it is a `LazyColumn`, where the same handle is not a
  small change (a dragged row can leave composition when scrolled). Tests: `WalkingOrderScreenTest` (drag a group up,
  a group dragged far stays in its aisle, drag an aisle down, held at the bottom edge the screen scrolls, TalkBack's
  moves and which are offered), `SettingsScreenTest` (moves through TalkBack's actions), `JourneyTest`.
- [x] AD.2 Store name: a pencil on each store tab. The "Store name" field and "Save store name" at the top of Aisles
  went; each of the two store tabs ("My store", "Second store", or their names) has a ✎ ("Rename <name>") that opens a
  small dialog (Store name, Save / Cancel; Save off while blank). It renames that tab's store, not the one being
  edited (`renameStore(store, name)`, was the edited store only). Claim checked: there is no adding or removing of
  stores (two fixed profiles); nothing to keep. Test: `StoreRenameTest` (at Robolectric's default size: with the
  `w411dp-h891dp-xxhdpi` qualifiers any dialog holding a text field never lets Compose go idle, a bare `AlertDialog`
  too; noted in the report), `WalkingOrderScreenTest` (no field, a pencil per tab).
- [x] AD.3 Review matches the list. The review's aisle headings are the list's slim row, one shared composable
  (`ui/common/AisleHeading.kt`: 24 dp icon, name, count in words; the list adds its collapse arrow), in the card's own
  colour, not the tall coloured block (36 dp badge, a count pill); 40 dp on the review, where it is not tapped. The
  count is what the aisle adds ("2 to add", "All at home", "Nothing to add"; a saved recipe being edited: "3 items"),
  was a bare number. Found: the heading's "Mark this aisle as at home" menu could not be reached (its callback was
  always null since Y.20) and went with the block. To fit four ingredients at 360×640 dp the header also lost a line
  (the servings stepper sits beside "4 to add · 1 at home") and review rows are 56 dp like the list's (were 64). The
  test's sample (three aisles, a range row with its two readings) shows four rows wholly above the Add bar when
  Claude read the recipe; with Claude's failure note under the title it shows three and the top of the fourth.
  `ReviewScreenTest.onASmallPhoneTheIngredientsStartOnTheFirstScreen` checks four, and a heading ≤ 56 dp. Found on
  the way: the gate failed once in `StoreRenameTest` with "uncaught exceptions before the test started" (Room's
  refresh of the previous test's database, "Illegal connection pointer"). `TestContainer` only wound the last
  container down when the next test built one. A test that builds none (`StoreRenameTest`) now calls
  `TestContainer.windDown()` (the scope stopped and the database closed) from a rule ordered before its compose rule.
- [x] AD.4 A chosen reading looks chosen. One composable (`Readings`) draws every choice of reading on the review:
  a backwards range's readings ("3 cloves" / "2 cloves", were two outlined buttons with neither marked) and an
  "A or B" line's two options (were filter chips). The one in use is a selected chip with a check, the same in both;
  TalkBack reads each as a radio button, "Selected" or "Not selected"; choosing the selected one does nothing. For a
  range, the one in use is the line's own amount (`RangeChoice.chosen`, matched against the recipe's two numbers; the
  parser takes the first). Tests: `ReviewScreenTest` (both kinds look and read alike; the second reading selected when
  the line uses it).
- [x] AD.5 One recipe card shape. Every card on Recipes is the same compact card: a 48 dp square thumbnail (its
  photo cropped, else its art), the title on one line, one status line that never wraps (the site, else the book,
  else "Serves N"; "Uses …" while a search is on, as before), then "Add to list", or "✓ On your list" (and "twice"
  when it is on the list twice, which the status line used to say) with the "− Serves N +" stepper; ⋮ beside the
  title. No photo band on cards: the photo stays on the recipe's page. "last added …" moved to the page's top line;
  the "★ 4/5" on the card went (the stars are on the page). Tests: `RecipesScreenTest` (status line, the page's "last
  added", same shape and thumbnail for photo and no photo, no rating on the card), `RecipesCompactTest` (through the
  app shell at 360×640: at least four recipes' titles on screen above the tab bar, the fourth card's button just
  above it; cards 8 dp apart, were 12; screenshot `recipes-360x640.png`). Deleted with the band: `RecipeBackdrop`, its shade,
  `LIBRARY_BAND` and `Brand.OnHero`.
- [x] AD.6 Leaner list rows. In store order a row is its amount and name, with a second line only when it adds
  something: the usual pack when it differs from the amount (`leanSub`: "500g beef mince" over "500g pack" loses
  the pack line; "700ml milk" over "4 pint bottle" keeps it), the partly-bought state, what a pack count stands for
  ("150ml needed") and an amount at home. The recipe's name is not drawn in store order (it was a line of its own, or
  joined the bought count); it stays in Group by recipe (and the shared card's titles) and on the item's sheet, and
  TalkBack reads it in store order too ("700 ml milk, for Weeknight chilli"). The watch's rows are unchanged
  (`Display.row` is shared; only the phone's list drops the line). Tests: `ListScreenTest` (store order hides the
  recipe but says it to TalkBack; `subLines` with and without it; `leanSub`'s cases).
- [x] AD.7 Quiet watch status. Claim checked: the header's "N bought" is in its title ("3 to buy · 2 bought"), not
  the subtitle; the subtitle held "1 set aside" and the watch's word. That word is now only "Watch not connected"
  (the watch app installed but out of reach); "Watch updating…" and "Watch synced" are no longer shown there.
  Settings › Watch keeps the full status. Test: `ListScreenTest.theWatchIsMentionedOnlyWhenItNeedsAttention`.
- [x] AD.8 The amount form opens filled. Found: the app is right, the screenshot was wrong. `ListViewModel.openItem`
  builds the sheet with `amount = "2"` and `amountRest = "200g"` for "2 onions" + "200 g onions" (Step AC), so Change
  amount opens on "2" and says "Also 200g on the list, kept as it is". `ItemSheetTest`'s fixture predates that and
  left both out, so `item-sheet-light.png` showed an empty field. The fixture now carries them (re-recorded), and
  `ItemSheetTest.theAmountFieldOpensFilledForAnItemWithAnAmount` renders the form from the sheet the view model itself
  builds and fails if the field opens empty.
- [x] AD.9 A link in Add item starts an import. A line typed or pasted into Add item that `SharedText.parse` reads
  as a link (the share's rule: https, http tried as https, tracking parameters stripped) is queued with
  `importShared` and its review opens, as "Paste a link" does; no item is named after a URL. Pasted text with a link
  among other lines adds the other lines as before and queues the link. Claude is called only once that review is on
  screen (the import path is unchanged). Test: `ListViewModelTest.aLinkInAddItemIsImportedNeverAddedAsAnItem`.
- [x] AD.10 Swipe to remove is obvious and safe. Claims checked: list rows could not be swiped at all, and had no
  "Delete"/"Remove" accessibility action (Delete is on the item's sheet, which soft-deletes the whole row). Now a row
  still to buy can be swiped either way (Material 3 `SwipeToDismissBox`, already in the build); while it moves (and only
  then, so TalkBack finds no hidden label at rest), a "Remove" label with a bin shows under it in the error-container
  colour. A swipe, or TalkBack's new "Remove" action on
  the row, calls `ListRepository.removeUnbought`: only the row's unbought shares come off (`withdrawKeeping`, in one
  write that bumps the row and the list's revision); a row with nothing bought goes, "Removed Carrot"; a partly bought
  row stays as what was bought, "Onion: the rest taken off, what's bought stays". Undo puts the shares back
  (`reinstate`). A bought row isn't swiped. The sheet's Delete is unchanged. Tests: `ListViewModelTest` (partly
  bought keeps the bought, listRev bumped, Undo; unbought goes), `ListScreenTest` (swipe left and right, "Remove"
  while moving, none on a bought row, TalkBack's action).
- [x] AD.11 After a shop, the next step. The empty list for someone who has shopped before shows "Last shop's N
  items" (when there are any) and "Add recipes", which opens the Recipes tab. The first-run empty list (Try a sample
  list, Paste a link) is unchanged. Tests: `ListScreenTest` (both buttons; Add recipes alone with no last shop; the
  first run unchanged), `AfterAShopTest` (after a finished trip, through the app shell, Add recipes opens the Recipes
  tab).
- [x] AD.12 Verify and report. Screenshots re-recorded by the gate (all unchanged since their sub-steps),
  `tools/contact-sheet` run (45). Journeys: adding by hand 4 · 1 · 0 · 0, core 6 · 0 · 0 · 2, quick 7 · 2 · 0 · 0,
  meal-based 9 · 1 · 3 · 3 (none longer than step-ac.md), salad before vegetables 4 · 0 · 0 · 2 (AD.1's target: at
  most 4; counted to the stored change, the two backs uncounted). Report, with what to try on a phone (dragging,
  swiping, a pasted link): `docs/reports/step-ad.md`.

## Fix — device tests off the main thread (`claude/step-z-fewer-concepts-rvynea`, from 8bfd1e4)

No release since build-371 (Step AB): `release.yml` promotes only a main commit whose Android run passed both jobs, and
the emulator job failed on main after the AC and AD merges (and once on PR #97), each time differently:
`CalledFromWrongThreadException` from `UiApplier.insertBottomUp`, "performMeasureAndLayout called during measure
layout", "No compose hierarchies found", and a `PerformanceProbeTest` timeout.

- [x] The UI collects on the main thread. The two thread traces show a frame run on a `DefaultDispatcher` worker: a
  view model's `combine(...).flowOn(Dispatchers.Default).stateIn(viewModelScope)` fuses, so `stateIn` sets its value
  on that worker (the container's own flows are set from `applicationScope`, on `Default`, too), and Compose's test
  clock resumes the waiting collector there and runs the frame on it. On a phone the composition's dispatcher brings
  it back to the main thread, so the app was not affected; the tests were. `ui/util/OnMain.kt`: every
  `collectAsState`/`collectAsStateWithLifecycle` is now `collectAlwaysOnMain()` / `collectOnMain()` (the same,
  collected with `Dispatchers.Main.immediate`); effects that wait on background work (`vm.events`, the container's
  share, notice and review queue, settings reads, a photo's decode in `produceState`) run their body in `onMain { }`;
  coroutine scopes that call the repository are `rememberMainScope()`. The list's linger timer keeps the
  composition's own scope (its `delay` must follow the test clock). `tools/verify.sh` refuses a plain
  `collectAsState` in the app. Not proven on the emulator from here: CI shows it.
- [x] Found on the way: `SnackbarReplaceTest` failed locally with the Room leak AD.3 met in `StoreRenameTest`
  ("Illegal connection pointer" from the previous test's database). The rule that winds the last container down is
  now `testutil/quietStart()`, used by both.
- **Gate not green (the owner chose to commit and let CI judge).** Since this container restarted, the local
  Robolectric suite loses one test per full run to the same leak (or a timeout), on plain main (8bfd1e4) too: two runs
  of main without this change each failed one test (`SnackbarReplaceTest`, `StartupTest`). With the change, the gate
  failed only on that (`AfterAShopTest`, "uncaught exceptions before the test started", "Illegal connection
  pointer"); every other check passed. GitHub's Build and test job has passed on main each time. Tried and dropped:
  winding containers down from `TestApplication.onTerminate` (cancelling a container's imports then writes
  WorkManager's database after the reset, which made `StartupTest` fail every run); closing their databases (fails a
  transaction still running); `kotlinx.coroutines.test.catchNonTestRelatedExceptions=false` (Compose's test runner
  still reports them). Fixing the leak at its sources (work a test leaves running in WorkManager, Room and view
  models) is still to do.
- Not explained: the `PerformanceProbeTest` timeout (a tick whose "· N bought" did not appear in 10 s); it passed on
  both PR re-runs. If it comes back after this fix, it needs its own look.

## Fix — the test suite's database leak (`ccr-3554796e-4mfgym`, from fa1edb3)

Asked to check for flakiness, then to fix the leak found. Measured first on plain main: 8 full runs of the app's 472
JVM tests, 1 failed (`EntryNavigationTest`, "uncaught exceptions before the test started … Illegal connection
pointer"). The trace named two reads still inside the app's database when Robolectric reset SQLite at the end of the
test before: `ListRepository.snapshot` from the shared list flow, and `observeRecipeNotes` in a view model's coroutine
that had been cancelled but not waited for. KNOWN_ISSUES #49.

- [x] [fix] Every test's containers are wound down after it, before the reset, with nobody having to ask:
  `TestApplication` is Robolectric's `TestLifecycleApplication` and calls `TestContainer.windDown()` in `afterTest`.
  Scopes are cancelled and waited for with the main looper kept turning; then each test database's executor
  (`GatedExecutor`, in place of `{ it.run() }`) waits for whatever is inside on any thread and turns away what comes
  later. `quietStart()` (opt-in, two tests) is gone, and so is `StartupTest`'s own `db.close()`, which left readers
  parked on a closed pool and cost 5 to 10 s. `-Phs.stress=3` delays each background database step by 3 ms to make
  the race likely — check: `tools/gradle.sh :app:testDebugUnitTest -Phs.stress=3`
  - Under stress, a UI subset (EntryNavigation, AfterAShop, SnackbarReplace, StoreRename, Journey, ListScreen):
    without the fix 2 of 3 runs failed on the leak; with it 6 of 6 passed.
  - Full app suite with the final code: 3 of 3 stressed and 2 of 2 plain runs passed; 4 of 4 stressed runs passed on
    the version before the `StartupTest` change. No "still busy" message in the final five. A plain run takes about
    2 m 50 s against 3 m 35 s before.
  - Still open: WorkManager's own database is not behind the gate. `ImportWorkerTest` (and once `ImportSharedTest`)
    still log the same exception from `androidx.work.impl.Schedulers.schedule` after a worker outlives its test; no
    test failed from it in these runs. The emulator suite could not be run (no Actions minutes): whether #98 cured
    its failures is still unknown.
  - Local runs used a Gradle init script outside the repository that points at Google's mirror of Maven Central
    (this container's Maven Central answered 429 for hours); nothing of it is committed. For the same reason the
    gate's Gradle steps were run by hand with that script (`tools/verify.sh` itself cannot take it); its other
    steps ran as written.

## Fix — the code review of 2026-11-23, A to G (`ccr-3554796e-4mfgym`, from 56ec18f)

Three read-only reviews (data and merge rules; screens and view models; untrusted input) found about twenty issues;
the owner asked for the seven most likely to be met. The rest are KNOWN_ISSUES #50.

- [x] [fix] B and C, in `:core` and `:data`. **B:** the hand-added group is never archived (`removeFromList`,
  `finishShopping`), and one archived by an older version comes back on the next hand add (`manualUse`). **C:**
  servings down past what was bought and back up asked for the difference again; the part of a purchase a smaller
  servings count no longer needs is now kept beside its line as a covered share that does not scale, and more
  servings draw on it first (ADR 002). Two `UseProgressTest` expectations that pinned "the bought amount shrinks"
  now expect the purchase whole — check: `RegressionTest.servingsDownAndBackUp…`,
  `UsesTest.theHandAddedGroupIsNeverArchived`, `UseProgressTest`
- [x] [fix] D and E, backups. **D:** a backup or restore runs in the app's own scope, so leaving Settings cannot
  stop it between stages; what it has to say is shown by the app if the screen has gone. **E:** a recipe's title is
  cut, and a link dropped, at the 2,000 characters a backup accepts, on the way in and in the export — check:
  `SettingsViewModelTest.leavingSettingsDuringARestoreLetsItFinish`,
  `BackupTest.aPageWithAnEndlessTitleStillBacksUpAndRestores`
- [x] [fix] A and F, the review. **A:** the Claude call no longer holds the review's lock, so rows and servings
  answer while it reads; the answer is laid over the review as it is when it lands. **F:** a page that arrived
  with the review not in front is read by Claude when the review is next in front — check:
  `ReviewViewModelTest.theReviewAnswersTapsWhileClaudeIsStillReading`, `…aPageThatArrivedInTheBackground…`
- [x] [fix] G, double taps. Add to list holds a recipe's key while its add is under way and a moment after; Finish
  shopping runs once at a time and says nothing when nothing was ticked; an Undo runs in a job of its own, so the
  next message cannot cut it off — check: `RecipesViewModelTest.aDoubleTapOnAddToListAddsTheRecipeOnce`. The Finish
  and Undo guards have no test of their own: both need two taps inside one frame.
- Nothing here was run on a phone or the emulator. Local Gradle runs used the mirror script described under the
  leak fix; the gate's steps were run by hand for the same reason.

## Fix — Robolectric's runtimes come through Gradle (`ccr-3554796e-4mfgym`)

- [x] [fix] CI's "Build and test" failed on #100, twice, before any test ran: all 17 classes of
  `:data:testDebugUnitTest` with `AssertionError at MavenArtifactFetcher` (the same as the 61-second failure on the
  Step AD PR). Robolectric downloads its Android runtime jars itself at test time, outside Gradle, so nothing in CI
  caches them and a run fails whenever Maven Central does not answer. The owner chose: Gradle resolves the two
  runtimes (SDK 34 and 36, the names that belong to Robolectric 4.16.1) as dependencies, each in a configuration of
  its own, copies them to `build/robolectric-runtime`, and the tests run with `robolectric.offline=true`
  (`android/build.gradle.kts`). After a Robolectric bump the names there must follow — check: with
  `~/.m2/repository/org/robolectric/android-all-instrumented` moved aside, `:data:testDebugUnitTest` and
  `:app:testDebugUnitTest` pass and the folder is not downloaded again

## Fix — the rest of the code review of 2026-11-23, KNOWN_ISSUES #50 (`ccr-3554796e-4mfgym`, from b249bd3)

- [x] [fix] Behaviour, in `:core`, `:data` and `:app`:
  - Undo of Add to list takes back a recipe that put nothing on the list (every line at home): `Planner.takeBack`
    removes a use left with nothing bought and no meal — check: `PlannerTest.undoOfAddToListTakesBackARecipeThat…`
  - Cancel while a page is being fetched, then Undo, fetches it again (`ImportJobs.discarding` remembers the job was
    cut short; `restore` queues it again) where it reopened as "No ingredient list found". No test of its own.
  - Add item: only a line that is nothing but a link is a recipe to import; a link inside a line is dropped and the
    rest is the item; a line that reads as nothing says so — check: `AddByHandTest.aLineWithALinkInIt…`
  - An import never confirmed (its review open when the process died) is purged after a week
    (`deleteUnconfirmedRecipes`) — check: `UsesTest.anImportNeverConfirmedIsPurgedAfterAWeek`
  - Undo of Finish shopping sets aside again what "Can't find it" had set aside (`ListRepository.undoFinish`) —
    check: `UsesTest.undoOfFinishSetsAsideAgainWhatWasSetAside`
  - A bare number for a bought item counted in one unit ("3" for "2 cloves") is read as that unit before it is
    compared with what was bought (`ShoppingList.typedTotal`) — check: `RegressionTest.aBareNumberForAnItem…`
  - A share that comes back onto another live row (Undo of Remove from list, Undo of a withdrawal) is stamped with
    the new list revision, so a watch tick made before it came back does not cover it. Two rows becoming one (a
    swap, a re-key) is left as the protocol has it: stamping there was tried and failed sync vector
    `ids-alias-redirect`, which expects a tick through the old id to answer ok.
- [x] [fix] Hardening:
  - `BackupValidator`: every amount (a contribution's, its home part, a trip item's, an item's amount at home) must
    use slots the app knows and numbers within bounds, and an item's amounts must add up; at most 100 stores —
    check: `BackupTest.amountsTheAppCouldNotShowAndTooManyStoresAreRefused`
  - The page title goes to Claude inside `<untrusted_content>` with the page's text; a photo's title is said to be
    data — check: `ClaudeRequestTest.thePageTitleIsInsideTheUntrustedBlock`. Not checked against the live model
    (no key here): the eval in `tools/eval-claude` was not re-run.
  - The WPRM extractor takes each line once and stops at `MAX_LINES` — check:
    `ExtractorTest.nestedRecipePluginGroupsGiveEachLineOnce…`
- Nothing here was run on a phone, the emulator or a watch.

## Feature — a saved recipe keeps its method (`ccr-3554796e-4mfgym`, from 8953af2)

The owner's pick from a list of possible improvements: the app kept a recipe's ingredients and linked out for the
steps, so a recipe was half gone when its page changed or went.

- [x] [method] The method is read at import, kept with the recipe's library entry, and shown on the recipe's page
  and in the cooking view — check: `ExtractorTest.theMethodIsRead…` (two), `RecipeNotesTest.theMethodIsKept…`,
  `RecipeNotesViewModelTest.aPagesMethodIsKept…`, `RecipesScreenTest.recipeDetailShowsTheKeptMethod…`, `MigrationTest`
  - `:extract`: `Extraction.steps`, from JSON-LD `recipeInstructions` (a string, a list, `HowToStep`,
    `HowToSection`), else the WPRM or Tasty plugin's markup, else microdata; at most 100 steps of 2,000 characters;
    never from page text alone.
  - `:data`: schema v17, `RecipeNote.method` (`MIGRATION_16_17`, one added column); `offerRecipeMethod` (the latest
    import that found one wins; one that found none leaves what is kept); in backups, with a length check.
  - `:app`: `ImportResult.steps` goes to the library entry when the recipe is saved, beside its photo; "Method" with
    numbered steps under its headings (`MethodSteps.kt`), one TalkBack item a step.
  - The text is the page's own: shown as plain text, never sent to Claude.
  - Limits and what was not checked: KNOWN_ISSUES #51.

## Feature — "Pick for me" on saved recipes (`ccr-631a18c2-5jloip`, from bb20578)

The owner's idea, narrowed: a dice on the Recipes tab offers one saved recipe at a time; "No" offers another,
"Yes" puts it on the list. From the saved recipes only: pulling random ones from recipe sites would mean crawling
them, most picks would be "no", and each new one would need Claude.

- [x] [dice] The dice in the Recipes header (from 2 saved recipes) opens a sheet with one recipe: its photo or art,
  title, site, servings, stars, when it was last added, your notes; "No" and "Yes, add to list" — check:
  `RecipeDiceTest` (four), `RecipesViewModelTest.theDice…` (two), `RecipesScreenTest.pickForMe…`,
  `RecipesScreenTest.theDice…` (two)
  - `RecipeDice.pick`: from the recipes shown (a search or "4★ & up" narrows it), never one on the list now. 5★ comes
    up 8 times as often as 1★, 4★ 5 times, unrated or 3★ 3 times; one put on the list in the last 14 days a third as
    often. Seeded in tests; the order shown does not change the pick.
  - "No" is remembered while the tab's view model lives, also with the sheet closed; once every recipe shown has had
    one, "That's every recipe" and "Start again".
  - "Yes" is the card's own Add to list (`putRecipeOnList` → `Planner.addToList`): planned for this week, one
    message with Undo, which takes back only what is unbought. Nothing is stored for the dice itself.
  - Run here: compile (main and tests) and ktlint. Not run here: the tests themselves — Maven Central answered this
    container with HTTP 429 for Robolectric's runtimes for over an hour; CI's `tools/verify.sh` on the PR runs them.
    Nothing here was run on a phone or the emulator.
- [x] [fix] From the phone: a two-line title and facts line put "No" and "Yes" under the screen's edge. The sheet
  opened half up, as a sheet does unless told not to (the other sheets are), so it now opens all the way
  (`skipPartiallyExpanded`); and the picture gives way first (full width, 16:9 when there is room, shorter when not),
  the title capped at 3 lines and the facts at 2 — check: `RecipesScreenTest.onAShortScreenThePictureGivesWay…`.
  Compiled and ktlint-clean here; the test runs in CI (Maven Central still answers 429 for Robolectric's runtimes).

## Fix — a cookbook photo said "No ingredient list found on that page" (`ccr-631a18c2-5jloip`, from 2e8a7d2)

- [x] [fix] From the phone: a photo of a recipe came back as "No ingredient list found on that page", every time, with
  nothing to say why and no way to try again — check: `ReviewViewModelTest.aPhotoOpenedJustBeforeItsReviewIsInFront…`,
  `…aPhotoClaudeCouldNotReadSaysWhyAndTryAgainAsksAgain`, `…aPhotoWithNoIngredientListSaysPhotoNotPage`
  - Claude is asked only while the review is in front ([ReviewGate]); the screen can open a moment before it counts
    as in front, and a photo, with nothing to show until Claude reads it, failed at once without asking. It now waits
    for the screen, as a page's review already did.
  - When Claude is asked and fails (busy, offline, the key, the monthly cap), the screen says so — "Couldn't read the
    photo: Claude is busy." — and "Try again" asks again with the same photo (kept until read). A page hid the same
    failures behind the offline reading; a photo has none.
  - A photo with no list says "in that photo", not "on that page".
  - Not known: which of these the phone hit. The real cause is on the screen from now on.
  - Compiled and ktlint-clean here; the tests run in CI (Maven Central answers 429 for Robolectric's runtimes).
    Nothing here was run on a phone.

## Fix — amounts from the phone: spoons read as ml, eggs as "1 + 1" (`ccr-631a18c2-5jloip`, from 7c52c99)

- [x] [fix] From the phone: a review row read "Garlic 15ml · 4 cloves + 15ml with what's on your list" for "1 tbsp"
  of garlic (and ginger in ml); the list itself said "1tbsp". The "with what's on your list" amounts, on the row and
  its sheet, were shown with no unit hint, so spoons became ml. `PreviewRow.listHints` now carries the units of the
  list's own contributions, and the review shows each amount as its list row will — check:
  `PreviewTest.aRowCarriesTheUnitsOfWhatIsOnTheListAlready`, `ReviewRowSheetViewModelTest.spoonsStaySpoonsBeside…`
- [x] [fix] From the phone: "1 + 1 egg" for two recipes' eggs. One was read with unit "other" (a unit word the app has
  no name for), which is shown as a bare number and was kept apart from a plain count. `Display.shown` counts it with
  plain ones, on the list row, the review and the item sheet's totals: "2 eggs". Only the display; what is stored
  keeps its slot — check: `DisplayTest.aCountInAnUnnamedUnitIsCountedWithPlainOnes`
  - Run here: ktlint, all `:core` tests, the app compile (main and tests). Not run here: the Robolectric test (Maven
    Central still answers 429); CI runs it. Nothing here was run on a phone.
- [x] [fix] From the phone: the item sheet should show the recipe's own line, and "Required as shown above · Bought 0
  · Buy 0 / see requirement" meant nothing. Each "From" row now shows the recipe's lines for the item word for word
  ("300g mushrooms, sliced"), read by id from `RecipeLine.raw` (`ListRepository.rawLines`); none for one added by
  hand. The breakdown shows only once something is bought or at home, as "Needed 3 · Bought 2"; the heading's
  "Buy …" says the rest — check: `ListViewModelTest.theSheetShowsEachRecipesOwnLineAndABreakdownOnly…`,
  `ItemSheetTest.theSheetOpensOnWhatToBuy…`
  - Run here: ktlint, the app compile (main and tests). The tests run in CI (Maven Central 429s here).

## Fix — editing an item's name and amount; "Last shop's N items" goes (`ccr-631a18c2-5jloip`, from 9850a9d)

- [x] [fix] From the phone: an item filed as "stock cubes" could not be called what it was. Renaming went through the
  catalogue: a name filed under the same entry ("chicken stock cubes") changed nothing, and any other showed the
  catalogue's name, not the one typed. A rename now keeps the name as typed (`ShoppingList.renamed`, rev bumped);
  the catalogue still files it (key, aisle, what it merges with). Its row and sheet say that name, not the
  catalogue's plural. The sheet's button is "Edit name or amount" (it was "Change amount"), and a rename is asked
  about only when it would merge two rows ("Merge with carrot?"), not every time — check:
  `DisplayTest.aRenamedRowSaysItsOwnNameNotTheCataloguePlural`, `ListViewModelTest.aRenameKeepsTheNameTypedWhere…`,
  `ItemSheetTest.aRenameThatWouldMergeTwoRowsIsAskedFirst`, `…theSummaryOffersToEditTheNameOrAmount`
  - Typing "chicken stock" in the Add field already gives "chicken stock"; "chicken stock cubes" or "chicken stock
    pot" are filed as stock cubes, which is likely what the phone saw.
- [x] [fix] "Last shop's N items" (the Add field's chip and the empty list's button) is gone, as not useful, with
  `BuyAgainView.lastShop`. The usual-item chips stay, eight at most.
  - Run here: ktlint, all `:core` tests, the app compile (main, unit tests, device tests). Not run here: the
    Robolectric and data tests (Maven Central 429s); CI runs them. Nothing here was run on a phone.
- [x] [feature] From the phone: Recipes can be sorted "Recently added to list" — last put on the list first (this
  week's recipes at the top), never put on it last — by the latest planned meal's time (`MAX(PlannedMeal.addedAt)`,
  what Add to list writes). The sort picked is now kept between visits (`Settings.librarySort`), so it stays chosen;
  "Most used" is still the default — check: `LibraryOrderTest.recentlyAddedToListIsLatestFirstAndNeverAddedLast`,
  `DiscoveryTest.theSortPickedIsKeptForNextTime`
  - Run here: ktlint and the app compile. The tests run in CI (Maven Central 429s here).

## Fix — a rename into another row moved that row to the renamed item's aisle (review branch `claude/charming-dijkstra-ap3xc1`, from c816a80)

- [x] [fix] Renaming an item from its sheet to the name of a row already on the list merges the two. The save then
  filed the surviving row in the aisle the *merged-away* item had (`editItem` used the source's aisle whenever the form's
  aisle was untouched), so with milk (Dairy) and coconut milk (Tins) on the list, renaming the tin to "milk" moved the
  milk to Tins. The surviving row now stays where it was; an aisle picked on the form is still laid over it, and a
  rename to a name not on the list still keeps the aisle the form showed (`ShoppingList.aisleAfterEdit`) — check:
  `EditAisleTest` (`:core`; fails with the old rule, mutation-checked), `RenameMergeTest` (`:data`, Robolectric)
  - Run here: ktlint, all `:core` tests, compiles of `:data`/`:app` main, unit-test and device-test sources. Not run:
    `RenameMergeTest` and the other Robolectric tests (Maven Central answers 429 for Robolectric's runtime jar). Nothing
    here was run on a phone, an emulator or a watch.

## Fix — a typed add that failed to save lost what was typed (review branch `claude/charming-dijkstra-ap3xc1`, from 98c2edb)

- [x] [fix] The Add field empties as soon as Enter is pressed, and `ListViewModel.addTyped` ran its writes in a bare
  `viewModelScope.launch`: a write that threw (the database refused it) was uncaught, so the screen crashed, and what
  was typed was gone. A paste of several lines wrote one line at a time, so a failure part-way left some on the list and
  a retry of the whole paste would have added those again. Now a failed write is caught (cancellation is not), logged,
  and said in a message naming the line — "Couldn't add “2 lemons”", or "Added 1. Couldn't add “milk” and 1 more" — whose
  "Try again" adds the lines still left, once (`addEach`/`AddRun`: the failed line and the rest; each hand add is one
  transaction, so a failed line wrote nothing). Lines already added stay and are lit. The "already on your list" check
  is guarded the same way — check: `AddEachTest` (`:core`, mutation-checked), `ListViewModelTest.aFailedAddKeepsWhat…`,
  `…aPasteThatFailsPartwayKeepsTheRest…` (Robolectric; a SQLite trigger refuses the share's insert once)
  - Not changed: ticking, removing, deleting and Finish are still bare launches (a failed write there still crashes);
    the sheet's Save already keeps its draft and says so.
  - Run here: ktlint, all `:core` tests, the app/data compiles, assembleDebug, manifest and parity checks. Not run: the
    two ListViewModel tests (Maven Central 429 for Robolectric's runtime jar). Nothing was run on an emulator, a phone
    or a watch.


## Fix — "1 tin chipotle paste", whatever it was called (`claude/dreamy-fermat-li4g2o`, from 3d16c12)

- [x] [fix] From the phone: a row went on saying "1 tin" after its name was changed. The container is the catalogue
  entry's word, not the name's, and "chipotle paste" was only another word for chipotle in adobo (a tin).
  - Catalogue: `chipotle_paste` (jar) and `instant_coffee` (jar; it was another word for coffee, a pack) are entries of
    their own, and golden syrup is a bottle (it said "1 tin" over "680g squeezy bottle"). A test holds every entry's
    container to the one its pack note names. The containers of the two new rows are `agent-estimate`.
  - A row already on the list moves by the re-key, by the name it was given on its sheet when it has one
    (`Rekey`), else by the recipe's; a moved row no longer keeps its old entry's name.
  - "Sold in: tin" on "Edit name or amount", shown when the container is the catalogue's word: picking another keeps it in
    the ingredient library, for next time too. The amount needed is untouched. In the library, a "Usually sold as" note
    naming another container changes the row's word as well.
  - Found on the way: a library edit lost what one of a thing weighs (450 g of onions stopped being three), and an older
    edit still holding a word the catalogue has since given its own entry would have had its backup refused
    (`IngredientLibrary.withoutSplitNames`).
  - Check: `DisplayBuyTest`, `RekeyTest`, `CatalogTest` (`:core`); `ItemSheetTest.whatItIsSoldIn…`,
    `ListViewModelTest.whatAnItemIsSoldIn…`, `IngredientLibraryTest`, `LibraryViewModelTest.aPackNoteIn…` (`:app`)
  - Run here: ktlint, all `:core` tests, the app/data compiles (main, unit and device tests), assembleDebug, the manifest,
    catalogue, parity, sync-model and Monkey C limit checks. Not run: the `:app` and `:data` tests (Maven Central answers
    429 for Robolectric's runtime jar) and the watch compile; CI runs them. Nothing was run on a phone or a watch.
- [x] [fix] The other option of an "A or B" line brings its own amount: "3 tbsp chipotle in adobo or 1 tsp chipotle paste"
  kept the 3 tbsp when the paste was chosen. `Alternatives` (`:core`) reads the other side from the line (Claude's note
  names it without its amount) or the note, and keeps A's amount in the note, so a second swap goes back. One amount for
  both ("1 lemon or lime") stays. The button shows the name alone; "or 1 tsp dried" is dried thyme; "or to taste" is not
  an option.
  - Check: `AlternativesTest` (`:core`), `ReviewRowSheetTest.aSwapTakes…` (`:app`)
  - Run here: ktlint, all `:core` tests (296), the app's main and unit-test compiles, assembleDebug. The `:app` tests run
    in CI (429 here, as above).

## Feature — collections of saved recipes (`claude/dreamy-fermat-li4g2o`, from 0985d4b)

The owner's idea: group saved recipes by ingredient, season, how well they batch cook, and so on.

- [x] [collections] A collection has a name, a tick per saved recipe, and optionally the ingredients that fill it — check:
  `CollectionRuleTest` (`:core`), `CollectionsTest` (`:data`), `CollectionsViewModelTest`, `CollectionsScreenTest`,
  `CollectionsRouteTest` (`:app`)
  - Recipes: a chip per collection under Search narrows Saved (and search, "4★ & up" and Pick for me with it); a pencil
    in the title row edits the one shown. A recipe's page has every collection as a chip, in or out, and "New
    collection", which starts with that recipe. With none yet, nothing is added to the tab until ten recipes are saved.
  - "Add every recipe with: chicken, tofu" matches ingredients as the recipe search does (whole words, plurals, the
    catalogue's other names), any one being enough, never titles. A stock, broth or gravy made of the thing doesn't
    count. It is worked out when read, so a recipe saved or corrected later moves by itself; a tick changed by hand
    stands over it.
  - Seasons and batch cooking are names offered, not worked out: nothing in a recipe says so reliably.
  - `:data`: schema v18, `RecipeCollection` and `CollectionRecipe` (`MIGRATION_17_18`, two new tables). Not the list: no
    rev moves. A deleted recipe keeps its place for Undo; the start-up tidy drops rows nothing names. In backups, and
    checked on the way in; a file from before restores with none. An older app version reading a new file leaves them out.
  - Run here: ktlint, every unit test of every module (1,051; the 3 live Claude checks skipped), the debug and release
    builds and manifests, and the catalogue, parity, golden, sync-model and Monkey C limit checks. Robolectric's runtimes
    came from Google's mirror of Maven Central (an init script outside the repo; Central itself still answers 429). Not
    run here: the emulator scenarios and the watch compile (CI), and anything on a phone.

## Feature — batch cooking: amounts for the size shopped for, and a freezer (`claude/dreamy-fermat-li4g2o`, from a7a4a68)

The two ideas the owner picked from the batch-cooking discussion. (Not built, on purpose: a combined cooking timeline
written by Claude, and guesses at what freezes well or when to use it by.)

- [x] [cooking] The cooking view has "− Cooking for N +", and its ingredients are the recipe's own words with the amounts
  for N — check: `LineScalerTest` (`:core`), `RecipesViewModelTest.theSizeShoppedForOutlivesTheShopForAFortnight`,
  `RecipesScreenTest.cookingViewShowsTheAmountsForTheSizeShoppedFor` (`:app`)
  - It opens at the size the recipe last went on the list for, for two weeks after (the plan keeps the servings when the
    trip is over), else at the recipe's own. It changes what is shown and nothing else: not the list, not the recipe.
  - `LineScaler` rewrites every amount on a line ("400g/14oz", "3 tbsp … or 1 tsp …", "(from 1 lemon)") and leaves sizes
    ("2 x 400g tins", "250g each", "2cm cubes", "93% lean"). The result is read back by `RuleParser` and must be exactly
    the old amount times the factor; otherwise the line stays and says "As written, for 4". So do the lines the list never
    scales ("for frying", "to taste"), and the steps: their amounts are never touched, and a note says so.
  - Tried on the lines of the page fixtures, golden and evaluation data (830): of those with an amount, about 96% are
    rewritten and the rest say they are as written. Every rewrite of a line with a second number in it was read by hand;
    the mistakes found ("4 (6-oz.) fillets" doubling the 6, "250g/8oz each" half changed) are tests now.
- [x] [freezer] The freezer: portions of a saved recipe, or of anything typed, and the day they were frozen — check:
  `FreezerTest` (`:data`), `FreezerScreenTest`, `FreezerRouteTest`,
  `RecipesScreenTest.aRecipePutsItsPortionsInTheFreezerFromItsPageAndAfterCooking` (`:app`)
  - Its own screen, from a snowflake in the Recipes title row: oldest first, "Frozen 4 Dec · 3 weeks ago", "− 4 portions +".
    The last one out takes the line with it, with Undo. + adds something typed; a saved recipe's title is that recipe.
  - "Put in the freezer" on a recipe's page and at the end of its cooking view. It offers what was cooked beyond the
    recipe's own servings (8 of a recipe for 4: 4). The page and the card say what is in there.
  - It says when a thing was frozen, never when to use it by or what freezes well: the app doesn't know.
  - It is not the list and not stock: nothing in it counts as "in stock" on a review.
  - `:data`: schema v19, `FreezerEntry` (`MIGRATION_18_19`, one new table). No rev moves. A recipe's portions follow its
    title and stay when it is deleted, under its last one. In backups, and checked on the way in; a file from before
    restores with none.
  - A message now stays clear of this screen's + (`Modifier.liftsMessages`, taken out of `BottomActionBar`).
  - Run here, for both: ktlint, every unit test of every module (1,078; the 3 live Claude checks skipped), the debug and
    release builds and manifests, and the catalogue, parity, golden, sync-model and Monkey C limit checks (Robolectric's
    runtimes from Google's mirror, as above). Not run here: the emulator scenarios and the watch compile (CI), and
    anything on a phone.

## Fix — a recipe's page repeated a line read as several ingredients (`claude/dreamy-fermat-li4g2o`, from 2638b6d)

- [x] [fix] "1 pinch Salt and pepper" showed twice, and a line of six things to serve with six times: a recipe's page and
  its cooking view had a line per ingredient, where Claude reads one line as several. They show the recipe's lines now
  (`LineIdentity.written`, by the source line each ingredient already carries), so recipes saved before are right too. A
  line the recipe really has twice is still there twice. The shopping list was never wrong: each part is its own item.
  - The page of a recipe on the list had it too. There a line partly in stock now says which part: "At home: salt".
  - "12 ingredients" still counts what there is to buy, so salt and pepper are two.
  - Check: `LineIdentityTest.theRecipeAsWritten…`, `RecipesViewModelTest.aLineReadAsSeveral…`,
    `RecipesScreenTest.aRecipeOnTheListShowsItsInStockLines` (`:app`)
  - Run here: ktlint, every unit test of every module (1,080; the 3 live Claude checks skipped), the debug and release builds
    and manifests, and the catalogue, parity, golden, sync-model and Monkey C limit checks. Not run here: the emulator
    scenarios (CI), and anything on a phone.

## Catalogue — pack sizes for the rest of the dried pastas (`claude/dreamy-fermat-li4g2o`)

- [x] [catalogue] "Penne · 1kg bag" beside "Farfalle" alone: 13 pasta shapes and gluten-free pasta had no pack size. All
  are "1 × 500 g bag" now, each from a UK supermarket listing (`catalog/SOURCES.md`, December 2026).
  - Shown only: a recipe's "300g farfalle" stays 300g, with "500g bag" under it, as penne's does.
  - Not done: 291 other things sold in packs still have no size (the owner asked for the pastas).
  - Check: `CatalogTest.everyDriedPastaHasAPackSize`, `DisplayBuyTest.everyPastaShapeReadsLikePenne` (`:core`)

## Servings — a recipe that doesn't say how many it serves (`claude/dreamy-fermat-li4g2o`, from 3389b05)

- [x] [servings] A recipe saved without servings (a photo of a cookbook page) could never be given any, so neither the
  list nor "Cooking for N" could scale it, and its card was squashed: "On your list" sat against the photo.
  - Its card and page say **Set servings** where "− Serves N +" goes, and take the number there. Edit has it too, as
    "Serves N" once there is one, to correct. Every card is as tall now.
  - The cause was the review: "Serves ?" took a number, scaled nothing by it, and dropped it on saving. It is kept with
    the recipe now. Typed there, it stands over the number Claude reads later; not typed, Claude's is shown.
  - The number is what the recipe serves as written, so no amount changes. What is on the list went on as written, so it
    is relabelled, not rescaled (`relabelUse`): a recipe corrected from 4 to 2 said "Serves 4" over amounts for two, and
    stepping it down to 2 would have bought half. An Edit that changes the amounts as well leaves the list as it was.
  - No schema change.
  - Check: `RecipeServingsTest`, `PlanInvariantsTest` (`:data`), `ReviewViewModelTest.servingsTyped…`,
    `SourceLinesReviewTest.claudeSaysWhatARecipeServes…`, `ReviewScreenTest.aSavedRecipe…`,
    `RecipesViewModelTest.aRecipeThatDoesNotSay…`, `RecipesScreenTest.onTheListWithoutServings…` (`:app`)
  - Run here: ktlint, every unit test of every module (1,094; the 3 live Claude checks skipped), the debug and release builds
    and manifests, and the catalogue, parity, golden, sync-model and Monkey C limit checks. Not run here: the emulator
    scenarios (CI), and anything on a phone.

## Mixed amounts, and what goes well together (`claude/dreamy-fermat-li4g2o`, from 6fa1bba)

- [x] [amounts] "1 + 350g + 500ml passata" was left to be added up in the shop. It is "3 cartons passata" now, over
  "1 carton + 880g needed".
  - The catalogue had no cup weight for any liquid. 21 have one, with tinned coconut milk and tomatoes, from USDA's own files
    (`catalog/SOURCES.md`, December 2026). 500 ml of passata (521 g) is still one 500 g carton: a cup weight is not exact
    to the gram, so up to a twentieth of a pack over is let go. An amount in the pack's own unit is counted strictly.
  - A count of a thing's own packs beside a measure ("1 tin" and "300g") is counted in packs, and so is a bare count of a
    liquid, or of halloumi, tofu, pastry and tinned beans. "1 jar" of what is sold in cartons, or "6" lasagne sheets, stay
    as written: nothing says how much that is.
  - An edit made in the ingredient library before an entry had a cup weight takes the catalogue's.
  - Not done: things shown by weight keep a bare count beside it ("1 + 200g spinach"), as the count may be leaves.
  - Check: `DisplayBuyTest`, `IngredientLibraryTest.anEditKeepsWhatOneWeighs`
- [x] [goes-well] "Goes well with": saved recipes worth cooking from the same shop, for batch cooking.
  - Under the card of a recipe just put on the list from Recipes, up to two others with why ("1 tin of coconut milk does
    both · shares coriander") and Add to list; on any recipe's page, up to three, those on the list first.
  - A pack that does both is counted as the list counts packs, at the servings each is on the list for. What isn't known is
    only "shares". Everyday and long-keeping things, staples, and meat alone are no reason.
  - A card stays where it is when it is put on the list: "Most used" moved it away as it was tapped, taking its servings
    with it. The order settles when the tab is left or another sort is picked.
  - Nothing is stored; no schema change. Not after adding from the review: that goes to the list, not to Recipes.
  - Check: `GoesWellTest` (`:core`), `RecipesViewModelTest.aRecipePutOnTheListNames…`, `…whatGoesWellWithARecipe…`,
    `…aRecipeTakenBackOff…`, `RecipesScreenTest.whatGoesWellWith…`, `…aRecipesPageNames…` (`:app`)

## Bug hunt with adversarial review (`claude/dreamy-fermat-li4g2o`)

Five reviewers, each given one part to break: `:core`, `:data`, the app's screens, everything that touches the outside
(pages, backups' files, the watch, photos), and the two steps above. 56 findings; each traced or run before it was fixed.

- [x] [hunt-1] The two steps above.
  - A tin or bottle of another size than the catalogue's pack counted as one of it: "1 x 800g tin" was one 400 g tin. It is
    what it holds now (`Merger.bought`), and what is on the list already is counted again with the new catalogue.
  - "1 splash" beside "500ml", or a pinch beside a sachet, never made a pack more. "1 carton passata" now adds up too.
  - A pack over was let go for more than the converted part: 510 g of passata read as one 500 g carton once anything was
    added to it.
  - "Goes well with" said two whole heads of broccoli went further together. It rearranged itself as a recipe was added from
    it; the rows stay put now and the added one says "On your list".
  - A cup weight cleared by hand in the ingredient library came back; an edited pack note kept the old weight of one.
  - Check: `DisplayBuyTest`, `GoesWellTest`, `BasketEvalTest` (`:core`), `WatchAndRekeyTest.aNewCatalogueCounts…` (`:data`),
    `RecipesViewModelTest`, `IngredientLibraryTest` (`:app`)
- [x] [hunt-2] Reading and scaling lines (`:core`). Of 824 lines in the test data, only the seven with "plus more to taste"
  or "plus extra for frying" now read or scale differently.
  - The cooking view, for twice as many: "water (about 40C)" became 80C, "steaks, each about 200g" 400g, "2.5cm/1in cubes"
    2in, "two x 150g fillets" 300g, and "75g per person" 150g. All of these stay now. "one x 1 tin" crashed the page.
  - "400g/14oz tin chopped tomatoes" is one tin, not 400 g of "tin chopped tomatoes"; twice that is "2 x 400g/14oz tins".
  - "300g flour, plus extra for dusting" was never scaled, on the list or in the cooking view.
  - "(1,000ml)" after a name was 1 ml. "cl", "dessertspoon", "tblsp", "floz" and "pouch" were read as part of the name.
  - Lemon juice is scaled before it is rounded up to whole lemons; a squeeze stays one lemon.
  - "2 celery sticks" were two whole celeries. "400g tin cherry tomatoes" was filed with the fresh ones.
  - A pint typed by hand is a British pint. "two to three tbsp" is a range. "1 red, 1 yellow and 1 green pepper" is flagged.
  - Searching "cookie" finds Chocolate Chip Cookies.
  - Check: `LineScalerTest`, `RuleParserTest`, `ShopAmountTest`, `JuiceAsFruitTest`, `SameThingTest`, `ShelfAndSlashTest`,
    `RecipeSearchTest` (`:core`)
- [x] [hunt-3] Data, backup and start-up.
  - Start-up could stick at "Couldn't open your list" for good: an ingredient's category edit whose name had since become
    another ingredient's was replayed and refused at every start. It is dropped and said. A re-key of a row already merged
    into another crashed the same way.
  - A backup said "Backed up" and could never be restored: a second store arranged before its aisles were ordered, an
    ingredient of yours the catalogue has since gained, or a name over about 95 letters. Each now writes and reads; a backup
    that still wouldn't restore is refused with the reason. "Read every recipe with Claude" and the store being walked are in it.
  - A review left open across a restore could delete one of the restored recipes; it closes. A restored recipe with no link
    could hand its number, and so its stars and portions, to the next one saved.
  - A recipe that never said what it serves, rewritten for fewer, relabelled the old amounts on the list.
  - A deleted ingredient's row goes back to its name; "Always at home" and Buy again follow a name the catalogue learns; the
    watch's number for a row merged twice still finds it.
  - Check: `BugHuntDataTest`, `RecipeServingsTest` (`:data`), `RekeyTest` (`:core`), `LibraryOutboxTest`, `BackupManagerTest`,
    `BackupFileValidatorTest`, `ReviewViewModelTest` (`:app`)
- [x] [hunt-4] The app's screens.
  - The list closed the app at every open: items moved to an aisle that isn't their category's (chickpeas, tomatoes and
    beans put under Pasta) were sorted into each other, and a category label came twice. Categories keep together there too.
  - "Salt and pepper" was bought once Claude had read it as two; a row put "At home" by hand came back under Claude's name.
  - Ingredients pasted for a page that couldn't be had were lost on "Review later"; now they wait on the ready card, and an
    answer that lands after leaving is kept. Cancel closes at once while Claude reads them.
  - Moving an item to another aisle took its category away for good. It keeps it.
  - A row swiped away and put back could stay hidden. "All bought" with everything set aside is "Nothing left to buy".
  - A photo taken holding the phone upright is kept upright; one chosen while Android had closed the app is kept too.
  - Cooking notes typed and left without Save are kept. The next add after an Undo speaks for itself only.
  - Check: `ListLabelsTest`, `ReviewLeavingTest`, `RecipePhotosTest`, `RecipesViewModelTest`, `RecipesScreenTest` (`:app`)
- [x] [hunt-5] Reading recipe pages, and the watch's Undo.
  - A page with no recipe data could give the method's steps as its ingredients, and only its first list ("For the icing"
    was lost). Every list under "Ingredients" is read, up to the method; with none, the page's text is read instead.
  - Steps and ingredients in nested lists came twice, and steps written as loose text, `<br>` lines or nested directions
    were lost.
  - "1 loaf" and "9x13 inch pan" are not servings; the review asks. "12 muffins" and "1 cake (12 slices)" still are.
  - A recipe gets its own photo, not a related recipe's, and an old http address is fetched over https.
  - With two recipe cards on a page, the first keeps its own name, servings and steps, and the review says there are more.
  - Pages labelled ISO-8859-1 keep their dashes ("1–2 tbsp"), as in a browser.
  - Changing the servings on the list rounds lemon juice to whole lemons afresh: 1 tbsp for 2 is two lemons for 8, not four.
  - Watch: "Undo <item>" shows and works only while the item is still ticked. It could mark an unticked item as bought.
  - Check: `ExtractorTest`, `SafeFetcherTest` (`:extract`), `JuiceAsFruitTest` (`:core`), `RecipeServingsTest` (`:data`),
    `ReviewLeavingTest` (`:app`)
- [x] [hunt-6] What a second review found in the fixes themselves.
  - "8 servings (1 cup each)" was read as serving 1, and "1 cake to serve 8" must not be; a yield full of spaces could keep an
    import busy for good.
  - A "Usually sold as" of "1,000 g" was read as nothing, divided by, and locked the app at start-up. It is a kilo; and a
    line that can't be counted again is left as it was.
  - "8 rashers (200g) bacon" as Claude reads it was 1.6 kg, and "3 tins (240g drained)" two tins. What a line counts and the
    sizes it says are now read together (`CountedLine`): a size is of each only when it stands before what is counted, says
    "each", or what is counted is a container. Two tins of drained beans stay two, whatever the bracket weighs. "(800g each)"
    and "(2 x 150g)" after the name are read, and a pack up to a fifth bigger than the usual one is still one. Compared with
    the build before over 6,000 made-up lines: the differences read through were all for the better.
  - An ingredient typed on the review that is always at home went "At home" when the review was opened again.
  - Under "Ingredients", steps ("Make the dough"), nutrition, tags, buttons and links are not more of them; a second column, a
    list in a form and one after "Preparation: 10 mins" are. Tried on the saved pages with their recipe data taken out: every
    line of the five that have the heading. A Tasty card's own title is not a section called "Ingredients".
  - "1 x 400g/14oz tin" and "1 x 75cl bottle" are read; "1 orange, cut into 8 wedges" is not flagged; "6 sheets filo (about
    270g)" doubles both, and "4 x 115g/4oz chicken breasts" only the four; "a dash of lime juice" is one lime for however many; a pint typed on the item sheet is 568 ml.
  - A backup of a second store without a row of its own keeps its order. An amount corrected by hand is not counted afresh.
    Turning the phone doesn't save half-typed cooking notes.
  - Tests: WorkManager's executor goes through the test database's gate too (KNOWN_ISSUES 49), which had failed a full run.
  - Check: `ExtractorTest` (`:extract`), `DisplayBuyTest`, `JuiceAsFruitTest`, `RuleParserTest`, `LineScalerTest`,
    `QuantityInputTest` (`:core`), `WatchAndRekeyTest` (`:data`), `ReviewLeavingTest`, `CookingNotesTurnTest`,
    `BackupManagerTest` (`:app`)
- [x] [hunt-7] `FreezerRouteTest` failed on `main` after #113 (it had passed on the PR): it went to Recipes before the app had
  read where to open, when there is no navigation yet. It waits for the list now. A recipe already waiting for its review when
  the screens are made waits for navigation too, as a widget's request does.
  - Check: `FreezerRouteTest`, `EntryNavigationTest` (`:app`)

### A second bug hunt (2026-12-30)

Five reviewers read the app afresh, four others tried to disprove each of their 55 findings, and what stood was fixed.

- [x] [hunt-8] The watch, and choices that should last.
  - The watch's open list went on showing "2 onions" after the phone made it 8, and a tick then bought all 8 (`Screens.mc`):
    a snapshot with the same items now brings their names and each aisle's "N left" too. An item moved to another aisle, or
    the aisles put in another order, rebuilds the list. "1 more on phone" goes with the next tick, and "Synced just now" is
    kept true. Read and compiled only: the screens have no tests (KNOWN_ISSUES 53).
  - Three "Always" swaps could go round in a circle, and every backup after that failed. The newest wish wins now. Swapping
    to an ingredient that is itself "always" swapped gives that ingredient, where it did nothing.
  - "Just this time" took the old item's place on the shelf for good, and gave its usual pack to the new one. It keeps both.
  - An aisle, shelf place or usual pack chosen for something the catalogue didn't know follows it when the catalogue learns
    the name, on the list or not.
  - Restoring a backup forgot what Claude had cost since, and the limits started again: the larger figure stands. A backup
    with a date that is none is refused; it locked Settings.
  - Check: `ChoicesKeptTest` (`:data`), `SwapAlwaysTest`, `UsageRestoreTest` (`:app`)
- [x] [hunt-9] Imports: Claude is asked once.
  - A photo, or a page of nothing but text, was read by Claude twice, and paid for twice; if the second call failed, the
    first reading was thrown away.
  - The import worker no longer calls Claude: the review does. The rules' reading shows as soon as the page is here (it said
    "Fetching the page…" until Claude had answered), and an import cancelled meanwhile costs nothing.
  - An answer that lands while "Import discarded · Undo" shows is kept, so Undo brings it back; a photo was lost. A photo
    Claude couldn't be reached for stays on the ready card.
  - A page of text that arrives while the app is away is read when the review is back in front. When Claude fails on one, the
    review says why and has "Try again".
  - An answer with no ingredients no longer empties the review. Lines with an amount that Claude left out are named on it.
  - A page with a title megabytes long made an import too big to read back, and the app closed at every start. Titles are cut,
    and an import that big is let go at start-up.
  - The launcher's "Add item" opens the published build (its package has a suffix). Styled text shared from another app is
    read. A link that redirects to a UK site is read in UK measures.
  - Check: `AskedOnceTest`, `OversizeImportTest`, `EntryPointsTest`, `ImporterTest`, `ImportWorkerTest`, `ImportJobsTest`
- [x] [hunt-10] Recipe text: things read, or shown, as something else.
  - On a page without recipe data, a second list ("Buttercream", "Raita") was dropped without a word. A list of amounts under
    any heading is now kept while the method is still to come; "Archives", "Macros" and links to other recipes are not.
  - Ingredients parted by `<br>`, or in a table, reach Claude and the pick-lines screen (they were sent only the title).
  - Green chillies, smoked haddock, flaked almonds and cooking apples are items of their own: the list turned them into red
    chillies, haddock, almonds and apples. Wine has its bottle size, so "1.5 litres red wine" is 2 bottles, not 1.
  - "1 bag potatoes" was "1 potato", and "2 boxes eggs" "2 eggs". A pack of the usual size is what it holds, and a container
    nothing gives the size of ("1 bag apples") is flagged on Claude's readings too. "60g + 1 bunch coriander" says 3 packs.
  - "Olive oil or melted butter" keeps the oil (it bought the butter). Several things on one line are flagged: "1 tsp each
    oregano, basil and thyme" bought only oregano. rc-242 in the release C set is such a line; its baseline is re-recorded.
  - "juice ½ lemon", "5cm/2in piece ginger", "2 × 400g tins" and "Makes 12 (serves 6)" are read.
  - Check: `ReadAsWrittenTest`, `WholePageTest`, `EvalTest`s
- [x] [hunt-11] The review, and editing a recipe.
  - Leaving a review while Claude read, then Claude failing, lost every edit made on it. They stand now, and so do a name, a
    book and a page typed while it reads. The book of a photo that couldn't be read goes with the lines pasted.
  - A bare number typed as an amount is of what was counted: "4" over "2 garlic cloves" is 4 cloves (it was 4 bulbs), and "2"
    over the lemon of "2 tbsp lemon juice" is 2 lemons (it was 2 bottles of juice). "3 cups" over "2 cups (250g)" isn't 250 g.
  - Edit on the list's card put an older copy back over a recipe corrected in Recipes since; and it brought back what had
    been swiped off the list, which now opens as At home.
  - Search finds a renamed recipe by its new name. Choosing the side of "A or B" that is always at home starts it there.
  - At larger text both sides of "A or B" can be read (one had no width left), and the summary no longer runs down the side.
  - Check: `EditsKeptTest`, `ReviewLargeTextTest`
- [x] [hunt-12] The shopping list.
  - Edit on "Added by hand" read its amounts back from their words: a pint of milk bought was partly to buy again, and of
    "2 onions" and "200 g" one was lost. Each amount goes to the review exactly as it is on the list.
  - A suggestion tapped for "1 loaf bre" added "other bread", and for "16 fl oz" an item called "fl oz …". What was typed
    stands, with the name completed.
  - "Mark bought" on a sheet the watch had ticked under it unticked the item. It does what it says.
  - Undo of a recipe taken off added a row deleted before that to one asked for since.
  - "3" typed over 2 tins and 200 g made it 3 more things beside the tins. It is 3 tins.
  - The card of a recipe taken off with some of it bought has no menu: nothing on it worked.
  - "Reset to default" didn't bring back the aisle: the library kept it as an "always" too, and no longer does.
  - Bought in two goes and then edited, an item took two taps to untick.
  - The widget has the list's units, says "All bought" where it said the list was empty, and leaves out what couldn't be found.
  - An ingredient of yours deleted while always at home stays so by its name (Settings showed "user_…").
  - A recipe that gives no servings isn't "Serves 1", and a knob of ginger isn't "1 other" on its sheet.
  - A deleted item's sheet came back after a restart. "Can't find it" outlives an Edit, and goes once the rest is bought.
  - Finish can be undone after its question is answered; Undo after "Remove" takes back both.
  - Left: an Edit counts what was bought up to the new amount, so more bought than that isn't remembered as spare.
  - Check: `ListStandsTest`, `WidgetSaysTest`, `RestoreUseTest`, `TickingTest`
- [x] [hunt-13] What a second reading of `[hunt-8]` to `[hunt-12]` found: three fresh reviewers, each fix tried against the old code.
  - After Finish, Edit on a recipe opened what had been bought as "At home", so raising the servings later never asked for more
    of it (new in hunt-11). Bought is bought, on a finished trip too.
  - Edit on "Added by hand" took last trip's milk off this week's. The hand-added group stands for months: only what is bought on
    rows still on the list counts, and finished rows stay as they were.
  - "4" typed over "2 tins (800g)" bought eight: what a line says of all its tins is of its own two (new in hunt-10).
  - Without recipe data a page's equipment list, tags, comments, "per serving" and the ingredients again in cups were bought too
    (new in hunt-10). So is an amount on a line of its own kept with its name, and a long paragraph read to its end.
  - "1 onion or 2 chopped shallots" was shallots. The first is kept, and the line is flagged, also when the second has an amount.
  - "1 bag potatoes" typed in Add was one potato, "2 boxes eggs" two eggs. A typed line is bought as a recipe's is.
  - A teaspoon of vanilla beside a bottle of it was a second bottle. Up to 3 tbsp comes out of the bottle bought.
  - A bottle of lemon juice added by hand became lemons on Edit, and stalks of celery lost their amount.
  - Asking Claude while editing a saved recipe, and no answer: the corrected amounts went back to the page's. They stay.
  - An answer from Claude landing as its review reopens is used, not asked (and paid) for again, nor written over.
  - "Claude left out…" named lines corrected or taken off by hand.
  - Three "Always" swaps in a ring from an older version, or a spending row with no real date, stopped every backup. The ring is
    opened when read, the row left out.
  - More of something set aside and since bought is looked for again; the watch and the phone agree on it.
  - Undo of deleting your own ingredient brings back its "always in" aisle. Sliced almonds have a cup weight again.
- [x] [hunt-14] A fourth reviewer on `[hunt-13]`, whose rules for a page's other lists went too far; and a clear-out.
  - A second sponge with the first one's ingredients, "For the icing you will need", "Filling (metric)" and all after them were
    left out. Only headings that say what they are ("Special equipment", "Per serving", "For 8 people") end the ingredients now.
  - "Plain flour | 200g | Butter | 50g" in one row became "200g Butter". An amount is joined to a name only where the row says whose
    it is, and a page made to be slow to read (a million digits in one paragraph) isn't.
  - Vodka and others with no known bottle size lost their bottles beside a measure, "2 x 25ml vodka" was two bottles, and 60 ml
    of ketchup asked for a second one. "2 lemon juice" is not bottles.
  - Undo of a recipe taken off the list brings back "Can't find it" too.
  - What was left of "Last shop's items" (the chip itself went on 2026-12-07) is gone: the date of the last trip that nothing read,
    three pictures that still showed it, and its rows in `docs/design/simple-ux.md`.
- [x] [lemon-1] Lemon juice is never a bottle (asked for: "I only ever use a fresh lemon to get lemon juice").
  - "Bottled lemon juice" is out of the catalogue, so it can't be suggested, picked, swapped to or landed on. Whatever a recipe or
    the Add field says ("bottled", "from concentrate", "1 bottle"), it is lemons: about 45 ml each, and 250 ml in a bottle.
  - `Retired` maps the old ingredient: a row of it on the list becomes lemons in Fruit & veg, and library edits, swaps and
    backups that name it mean lemons. That it was always at home, or had an aisle of its own, isn't said of lemons.
  - Found on the way: a size in brackets after a bag, bottle or box ("1 bag (200g) spinach") hid the ingredient, "bag spinach".
  - Check: `JuiceAsFruitTest`, `RekeyTest`, `ReadAsWrittenTest` (`:core`), `ChoicesKeptTest` (`:data`), `IngredientLibraryTest`,
    `ListStandsTest`, `ListViewModelTest` (`:app`).
- [x] [lime-1] The same for lime juice (asked for): limes, about 30 ml each, whatever the recipe says it comes in.
  - "Bottled lime juice" is out of the catalogue too, and an old row, edit or backup of it means limes.
  - Check: as for `[lemon-1]`.
- [x] [hunt-15] A third bug hunt (five finders, each finding handed to someone else to disprove): what recipes say.
  - Lemons by weight were squeezed: "1kg lemons" was 23, and is 8. "8 lemon wedges" were 8 lemons, and are one.
  - "Juice of 2–3 limes" was 23 limes. "Zest of 2 lemons, juice of 1" was one lemon short.
  - "500g peeled, diced butternut squash", "500ml hot chicken or vegetable stock" and "500g - 1lb pork mince" lost what they were
    an amount of. "150g-200g spinach" is a range.
  - "2 handfuls of spinach" were two spinaches. Unwaxed lemons, long red chillies, skinless boneless chicken and mint or thyme
    sprigs are the ordinary thing, on its row.
  - White wine vinegar swapped for lemon on the list says "1 lemon", not "2 tbsp lemon". A bottle of juice bought before
    `[lemon-1]` is the fruit too, so more of its recipe goes to the same row.
  - Four pints of milk were two bottles: the label's "2.27 l" is two millilitres short of them. A recipe in grams with a pint in
    it means a British one, as one typed in does.
  - Check: `ReadAsWrittenTest`, `JuiceAsFruitTest`, `RekeyTest`, `DisplayBuyTest`. Four more lines of the labelled sets are right, so
    their floors and recorded readings went up.
- [x] [hunt-16] The same hunt: the watch, and arranging items.
  - Ticks were ignored for as long as the watch had been on for 25 days: its timer goes negative then, and every press looked like a
    double one.
  - A list that didn't get through to the watch is sent again after 5, 15 and 60 seconds; it waited for the next change.
  - After a restore, a lost hello left ticks unsent until the watch app was opened again. The watch now notices from the phone's
    answer and says hello again (vector `epoch-hello-lost`).
  - "All done" goes when something bought is to be got again. "Undo 2 x 400g tins chopped tomatoes" keeps its "Undo".
  - Arrange items with something in the group already bought saved an order that wasn't the one shown. Bought rows stay in their
    places while arranging, and sink again on Done.
  - Check: `WatchSyncCoordinatorTest`, `ListViewModelTest`, `SyncVectorTest`, the sync model. The watch's screens are compiled in CI
    only.
- [x] [hunt-17] The same hunt: bringing recipes in.
  - A share left while its page loaded vanished if the page could not be had. It waits on the "ready to review" card, says why, and
    can be tried again. A failure that has been seen is still done with by Back.
  - A recipe shared as text with a link in it lost its text when the link gave nothing. The lines are offered to pick from.
  - A photo of a recipe waiting for Claude was deleted after a week, with the card still offering it.
  - Typed, pasted and photographed recipes are read with British pints unless they talk of cups, sticks or quarts, and lines pasted
    for a page that couldn't be read with that page's.
  - The same page with "#recipe" on its link, or by a short link, is asked about ("Already on your shopping list"); a page of nothing but
    text is asked about before Claude is paid to read it.
  - The daily limit on Claude calls said "Monthly cap reached".
  - Ingredients given as one piece of HTML were one ingredient. A photo of your own may be over 50 megapixels. A page's photo with a
    space in its address, or sent as `image/jpg`, is fetched.
  - Check: `ReviewLeavingTest`, `AskedOnceTest`, `PhotoRetentionTest`, `LocaleForTest`, `ExtractorTest`, `RepositoryTest`.
- [x] [bought-1] What is bought goes to one "Bought" section below everything still to buy (owner: "in the way").
  - Each aisle had its own "N bought" row, and an aisle that was done stayed as "Bought ✓": 43 bought hid the 1 to buy. An aisle (or,
    in Group by recipe, a recipe) with nothing left to buy now goes. "Bought · 43 items" is shut until tapped, in walking order.
  - A ticked row moved to the end of its group at once, from under the finger that might untick it. It stays put for its 2.5 seconds.
  - Arrange items still shows everything in its aisle.
  - A recipe's name in Group by recipe has the count under it where there is no room beside ("Creamy chicken and leek pie" was "Cre").
  - Check: `ListScreenTest`, `ListViewModelTest`, `docs/screenshots/list-bought-light.png`.
- [x] [hunt-18] The same hunt: the screens.
  - "Remove" on what a finished shop left took off everything on the list, with whatever was added while the question waited. It takes
    what the shop left, and only that.
  - After the phone was turned, or Android closed the app in the background, the first tap on the other tab did nothing.
  - An ingredient typed on the review without tapping its own Add was dropped by "Add to list". It goes with the recipe; one that
    can't be read ("250g") stays in the field and is said.
  - A recipe or an ingredient being typed in was lost by a swipe or Back. The sheet asks first, and the form's own arrow keeps it.
  - "2 x 250 g" typed over mince was two of something, and is 500 g; two chicken breasts of 150 g are still two.
  - A double tap on a back arrow left a blank screen.
  - An edit open when Android closed the app came back without asking on Cancel, and what was changed next was not kept.
  - Cooking notes are saved when another app is opened over them.
  - "400g tin", "1kg bag" and "2 x 400 g" are read as a usual pack, and what can't be read is said under its field.
  - Large text: Back up and Restore, Share and Delete notes, and the key's buttons go on two lines rather than off the edge. A
    recipe's name in Group by recipe always has the count under it.
  - Check: `ListStandsTest`, `EntryNavigationTest`, `ReviewScreenTest`, `AmountAndRenameTest`, `EditsKeptTest`, `LibraryScreenTest`,
    `CookingNotesTurnTest`, `ItemEditTest`, `DisplayBuyTest`.
- [x] [ready-1] "Ready to cook": which recipes have been shopped for (owner: "I need this to be able to remember which recipes I have
    purchased ingredients for").
  - Finish shopping marks every saved recipe it bought for that has nothing left to buy, and says so: "43 bought · 3 recipes ready to
    cook". One still waiting for something is marked by the shop that gets it, or when what is left is taken off. Undo takes it back.
  - They are at the top of Recipes, the one bought for longest ago first. "Mark as cooked" is on the card, on the recipe's page and
    at the end of the cooking view, each with Undo. ⋮ › "Mark ready to cook" does it by hand (all of it at home, say).
  - It is kept with the recipe's stars and notes (`RecipeNote.readySince`, database version 20), so an edit, a new week or a backup
    keeps it. A recipe cooked before the shop was finished isn't marked by finishing it.
  - Pick for me and "Goes well with" don't offer what is bought for already.
  - Check: `ReadyToCookTest`, `ListStandsTest`, `RecipesViewModelTest`, `RecipesScreenTest`, `docs/screenshots/recipes-ready-light.png`.
- [x] [hunt-19] The third bug hunt, the list: what is unticked, edited or moved goes back to what is needed.
  - Unticked after the servings were lowered: what the recipe asks for now, not the larger amount from before (phone and watch).
  - Unticked after one of its recipes was taken off the list: only the other's share is needed. Undo of the removal brings it back.
  - "Swap for onion", just this time, outlives an Edit of the recipe: shallots bought as onions were asked for again.
  - One ingredient on two lines ("200g butter", "100g butter"), bought, then edited: each line has its part of the purchase, so a
    change of servings doesn't ask for it again. The same where it was bought on two trips.
  - "Butter, for greasing" above "100g butter" no longer stops more servings asking for more butter after an Edit.
  - Undo of "Moved to Frozen" puts the item back in its place, not last in its aisle.
  - Left as they are: KNOWN_ISSUES 58 and 59.
  - Check: `TickingTest`, `RegressionTest`, `UsesTest`, `ListStandsTest`.
- [x] [hunt-20] The third hunt's fixes reviewed by three others: what those to recipes, imports and the watch got wrong.
  - "4 large (800g) tomatoes" was forty: a size in brackets may be of them all. Only a written "2 x 250g" is multiplied.
  - "Zest of 1 lemon and juice of 2 limes" lost the limes; both stay in the name. "… and juice of 2" is two lemons.
  - "800g-1kg beef mince" bought 800 g without a word, and "800g to 1kg" kept its second half in the name. Both are up to 1 kg.
    "500g-600g pack" was 600 packs.
  - "Strong white or wholemeal flour" was plain flour, "dried black or kidney beans" a tin, "gluten-free plain or …" not. The words
    that say which one it is stay; "hot" and "good" still go.
  - After exactly four changes that didn't reach the watch, the list was not sent again. Each change starts the tries again.
  - A recipe shared as text with a link to a log-in page: its own lines are offered first, and Claude isn't paid to read the form.
  - Sticks of celery don't make a typed recipe American, and a quart in a recipe in grams is an American one.
  - Left as it is: KNOWN_ISSUES 60.
  - Check: `ReadAsWrittenTest`, `DisplayBuyTest`, `WatchSyncCoordinatorTest`, `ReviewLeavingTest`, `LocaleForTest`, `ModelTest`.
- [x] [hunt-21] The rest of what the reviewers found: "Ready to cook", "Bought", and two screens.
  - "Save recipe only" straight after typing an ingredient said the recipe was saved, and it wasn't.
  - Back on a form, then "Keep editing": the form stayed off the screen. It comes back.
  - "Ready to cook" looked only at what the last shop bought. Now a recipe is ready whichever shops its things came from, and when
    the last thing it waited for is swiped off, deleted or cleared after one. Undo takes the mark back.
  - Cooked while next week's shopping for it was already on the list: the next shop still makes it ready.
  - Deleting a recipe clears the mark. A double tap on "Mark as cooked" no longer loses its Undo.
  - Everything ticked, and before Finish, Recipes offered to add the whole recipe again. It is on the list until Finish, so
    "− Serves N +" asks for only the extra.
  - A slip under "Bought": the row waits there a moment too, to be tapped again.
  - An aisle shut, all bought, and something added to it from another tab: it opens.
  - A usual pack of "1/2 kg" was 2 kg, and "1½ l bottle" nothing. "100-150 g" is asked about.
  - An ingredient typed and not added goes with a recipe left for later; leaving an edit asks first.
  - Left as it is: KNOWN_ISSUES 61.
  - Check: `ReadyToCookTest`, `ReviewLeavingTest`, `ReviewScreenTest`, `LibraryScreenTest`, `ListScreenTest`, `RecipesViewModelTest`,
    `ItemEditTest`, `RationalTest`.
- [x] [hunt-22] A last look at [hunt-20] and [hunt-21]: "Ready to cook" marked too much.
  - After this update, the first Finish or swipe would have marked every recipe of the last week, eaten or not. It looks only at
    what that shop, or what was just taken off, is about.
  - "Clear all" with one of four things ticked called the recipe ready. In the shop it is Finish that says so.
  - A recipe made without the carrots, and cooked, came back when the carrots were bought the week after.
  - "10 minute noodles" and "5 ingredients" in a caption were taken for the recipe's lines, and Claude was not asked.
  - Left as it is: KNOWN_ISSUES 62.
  - Check: `ReadyToCookTest`, `ReviewLeavingTest`, `RationalTest`.

### A fourth bug hunt (2026-12-30)

Seven finders, one to a part (the list's data, backup and start-up, the watch, bringing recipes in, reading lines, the
recipe screens, the list's screens), each told what three hunts had fixed. 53 findings, none of them the app closing or a
list lost. Each was run as a failing test before it was fixed, or left with its reason.

- [x] [hunt-23] The list, saved recipes and what lines say.
  - More servings that used up exactly what an edit had set aside as spare left a row with nothing on it, that could not be
    ticked or swiped. What is drawn on stays on the row it was bought on.
  - Bought by the piece, then the line edited to a weight ("2 onions" made "600g onions"): the two bought lost their amount and
    none of the 600 g was asked for, at any servings. The two stay bought and the weight is asked for.
  - A swipe, more servings, then Undo: the old amount came back under the new number. It comes back as that number takes
    (lemons for juice counted afresh).
  - Finish, then "Remove", with a row partly bought: the row stayed as "Bought · 1 item" and took a second Finish. It goes with
    the shop it was bought in, and the one Undo brings it back.
  - Something bought and not yet finished is out of sight under "Bought": typed again it said "already on your list". It is to
    buy again.
  - Undo of "Add to list" (or of an import) after one thing of it was ticked left the recipe "On your list", and Finish called
    it ready to cook. It is off the list, as "Remove from list" leaves one; what was bought stays bought.
  - "Clear all" or a swipe in the shop marked a recipe ready when its ticked row was wanted by another recipe too.
  - An edit that corrects "Serves N" and also adds or takes out a line is still a correction: the list's copy is for that many
    too (it stayed on the old number, and the cooking view then scaled what was bought).
  - "Delete recipe", then Edit on its shopping still on the list, put the recipe back in Recipes. A second tap on "Delete
    recipe" or on "Remove from list" took the place of the Undo that worked with one that did nothing.
  - A recipe put on the list again moved to the top of "Recently saved". Undo of a second "Add to list" forgot the first in
    "Most used": the meal the first add planned stays planned (`RecipesViewModelTest`'s Undo test said it went, and now says this).
  - Arrange items came back by itself after a look at Group by recipe, and every shut aisle opened after one. A save whose
    ingredient file couldn't be written made the next save of that item say "Saved" and save nothing.
  - "2 bunches coriander" and a tablespoon more showed as "coriander", and one was bought; so did "1 bunch" with "1 pack".
  - Cooking view: "2 tins (800g)" for half was "1 tin (800g)". A size after several of a thing stays as written.
  - "600ml hot vegetable stock" and "300ml lukewarm water" were things to buy of their own. "Peas in the pod" were frozen peas
    and "beef for braising" plain beef: rc-034 of the release C set reads right now, so its floors and recorded reading went up,
    and the basket's "named as the label" with them.
  - Search: "banana" found every shallot recipe (a shallot is also a "banana shallot") and "orange" every pepper; "tomatoe" on
    the way to "tomatoes" lost the dish, and "turkeys" never found a turkey. A collection of chicken took in chicken gravy.
  - "Juice of ½ a lemon" was an item called "a lemon". Imperial: 450 g read "16oz" and 454 g "1¼lb"; both are 1lb.
  - Left as they are: KNOWN_ISSUES 63 to 68.
  - Check: `RegressionTest`, `DisplayBuyTest`, `DisplayTest`, `LineScalerTest`, `ReadAsWrittenTest`, `RecipeSearchTest`,
    `CollectionRuleTest` (`:core`), `RecipeServingsTest`, `ReadyToCookTest`, `PlannerTest` (`:data`), `ListStandsTest`,
    `ListScreenTest`, `ListViewModelTest`, `RecipesViewModelTest` (`:app`).
- [x] [hunt-24] The same hunt: backups, your own ingredients, and the link to the watch.
  - A backup made by an older version while the list was "Group by type" was refused as damaged, and so was one holding a
    row of an item long gone or a page title over 2,000 letters. Each is read as today's version would have written it.
  - A file made by hand could hold megabytes in a store's name, an ingredient id or a recipe's book: it restored, and the list
    could not be read again. Every text a backup holds has a length now.
  - "Restore this backup? 4 recipes" counted every copy an Edit or "Add again" had made. It counts recipes.
  - After a restore that changed the units or the store being walked, the watch and the widget went on showing the old ones
    until the next change. The list's revs move once more when the settings are in.
  - Undo of deleting an ingredient of yours brought back the ingredient, and not the "always use instead" and swaps that other
    ingredients had for it.
  - "Grams per cup" of 0.0004 was kept as nothing and divided by: the list closed the app at every draw. It is refused where
    it is typed and in a backup, and one already kept is taken as none given.
  - The watch was sent every row on the list, the bought ones too: a few hundred, where its app has 128 KB for everything. It
    gets 120 at most (an estimate, not measured on a watch); old bought rows go first, and "+N on phone" counts the rest.
  - If Garmin Connect never said whether the watch app was there, Settings said "Watch connected" for good, with nothing to
    tap. After ten seconds it says "The watch app didn't answer" with "Try again", and coming back to the app asks once more.
  - A list sent to the watch could carry acknowledgements newer than itself: a tick was settled and then shown undone. The
    two are read together.
  - Not run against Garmin Connect or on a watch: KNOWN_ISSUES 69.
  - Check: `BackupManagerTest`, `BackupFileValidatorTest`, `IngredientLibraryTest`, `LibraryViewModelTest`,
    `ConnectIqWatchLinkTest`, `SettingsScreenTest`, `WatchSyncCoordinatorTest` (`:app`), `BackupTest` (`:data`), `PagerTest` in
    `CodecTest.kt` (`:core`), the sync model.
- [x] [hunt-25] The same hunt: bringing recipes in, and the review.
  - On the review, something put "At home", its line then removed, and the ingredient typed in again started "At home": it
    was never bought. What was decided for a row goes with its last line, and comes back with that line's Undo.
  - A recipe in another language, corrected while Claude read it: when Claude's lines were as many as the page's but not the
    same ones (one read as two, one left out), each correction went over its neighbour. An ingredient was lost and another
    bought twice. Lines are paired by their place only where every pair says the same figures.
  - A line put "At home" that Claude read as two things ("ginger and garlic") kept only the first of them at home.
  - A line break inside one ingredient of a page's data ("1 1/2 cups", then "plain flour") made two ingredients of it.
  - A soft hyphen, a zero-width space or an accent written apart, inside a word, made an ingredient nobody knew that looked
    right on the screen ("but-ter"). They are taken out of what a page, a share, a paste or the keyboard gives.
  - A page that starts with a byte order mark lost its title; one that calls itself UTF-16 in plain letters was read as
    nonsense; a page address with a "|" in it lost the recipe's photo; an empty `recipeIngredient` hid the older `ingredients`.
  - A very long page or paste made an import too big to read back, and the next start let it go without a word. Pasted and
    typed lines are capped as shared ones are (300 lines of 500 letters), and an import is never kept bigger than can be read:
    its method goes first, then lines from the end.
  - Left as they are: KNOWN_ISSUES 70.
  - Check: `ExtractorTest`, `SafeFetcherTest` (`:extract`), `TokeniserTest` (`:core`), `LineIdentityTest`, `ImportJobsTest`,
    `SharedTextTest`, `OversizeImportTest`, `ReviewLeavingTest` (`:app`).

## Stage 4A: recipe nutrition, the foundation (`claude/trusting-archimedes-tt94gv`, from 719a535)

Asked for by the owner: an honest estimate of what is in a portion of a saved recipe, as the first reviewable slice of
Stage 4 (later: portions eaten, Health Connect, BangGym, the watch). Design and the seams for 4B to 4D:
`docs/design/nutrition.md`. What was run and what was not: `docs/reports/stage-4a.md`. Not started: 4B, 4C, 4D.

- [x] [4A-1] A food table from CoFID 2021, apart from the shopping catalogue: 199 foods by code and name, 400 names for
  them, each figure the workbook's own cell.
  - `nutrition/foods.csv`, `names.csv`, `densities.csv` are curated; `tools/nutrition/build_reference.py` writes
    `reference.tsv` from the published workbook (SHA-256 pinned) and refuses a code whose food name is not the one
    given. `verify_reference.py` reads the workbook a second way (its XML) and compares all 1,592 figures:
    `docs/reports/stage-4a-reference.md`. Sources, licence (OGL v3.0) and the judgements made: `nutrition/SOURCES.md`.
  - "Tr", "N" and an empty cell are kept as they are and are never a zero. The workbook gives one code (13-669) to two
    foods, so a row is its code and its name.
  - Two densities are not CoFID's: liquid oils (0.92) and whole and skimmed milk (1.03), from the FAO/INFOODS density
    database, whose licence is not an open one. For the owner to decide: KNOWN_ISSUES 71.
  - Check: `NutritionReferenceTest` (`:core`), `tools/nutrition/build_reference.py --check` (in `verify.sh`).
- [x] [4A-2] The calculator: one saved recipe as written and what was said about it in, an estimate out. Pure Kotlin in
  `:core`, exact fractions, nothing rounded until shown.
  - A line is read for its food and its state (raw, cooked, dried, tinned and drained), and for an amount the recipe
    itself gives: a weight, its own metric figure once, a volume by a measured density of that food, a tin whose size
    is on the line. So many of something is not weighed. A range is counted half way. What can't be read is a gap, and
    the total says "at least".
  - Left out and said so, not gaps: optional, "to serve" with no amount, seasonings not given by weight, a pinch, salt
    and water.
  - Corrections (food, weight eaten, not eaten, a pack's label per 100 g or per portion, portions made) are known by
    what the line says, which of the lines saying it, and how many there were: they follow a copy that says the same,
    and not a line that changed.
  - It has no input the shopping list could reach it by, and does not read the catalogue.
  - On fifteen real recipes, unaided: 36 lines counted, 63 left out, 87 asked, none complete. Counts are most of what
    is asked (KNOWN_ISSUES 72): `docs/reports/stage-4a-coverage.md`.
  - Check: `NutritionCalculatorTest`, `NutritionCoverageTest` (`:core`).
- [x] [4A-3] What you said is kept with the recipe's library entry: `RecipeNote.nutrition` (schema v21), corrections
  only. It goes through "Add to list", Edit, a delete and its Undo, and a backup; a backup with one that can't be read is
  refused; an older backup restores with nothing said.
  - Check: `NutritionStoreTest` (`:data`), which also takes a recipe through a whole shop (staples at home, servings
    doubled, ticks, a finished trip, on the list twice, off again) with its estimate the same at every step.
- [x] [4A-4] A saved recipe's page has a small card: "About 477 kcal · 37 g protein" per portion, "At least" while
  something isn't counted, "Not worked out yet" and never 0; fat, carbohydrate and fibre behind "Details"; "Review N
  ingredients" only while there are any. The review lists every line and what was made of it; a line is corrected in
  place. Nothing in Shopping, the widget or the watch changes; no permission, notification or log is added.
  - Check: `NutritionCardTest` (also at 320 dp wide with text at 200%), `NutritionJourneyTest` through the app's own
    shell (`:app`). Screenshots: `docs/screenshots/nutrition-*.png`, `recipe-nutrition-*.png`.
  - Not run on a phone: KNOWN_ISSUES 73.
- [x] [4A-5] After the owner's review of 7e46f38 (0 of 15 recipes complete and 87 of 186 lines asked about was too much to
  ask): fewer questions, honest words, and like added to like.
  - **What one of something weighs** comes from USDA FoodData Central (public domain, CC0): 102 portions of 53 foods in
    `nutrition/portions.csv`, each by its FDC id and its own wording, for the same food in the same state as the CoFID
    row; generated and verified like the food table (2,110 figures and 102 portion weights, each the same as its
    source). An onion, a medium carrot, a garlic clove, a cup of flour, 100 ml of olive oil. A weight in the recipe
    still wins; a size on the line is matched to that size only; an American cup is USDA's cup and a metric one goes
    by its millilitres; a typical weight is the edible part already and nothing is taken off it again; egg sizes are
    US grades, for American recipes only. No weight for a chicken breast, a potato, or a cup of something chopped.
    Marked "typical weight", shown with its FDC source, and overruled by your own.
  - The FAO/INFOODS densities are gone, and their licence question with them (KNOWN_ISSUES 71, closed).
  - **Carbohydrate is by weight.** CoFID's is "as monosaccharide" (sugar is 105 g per 100 g); it was being added to a
    label's as it stood. Now starch ÷ 1.10 and the rest ÷ 1.05, the CoFID user guide's factors, before anything is
    added; a total with no starch figure is unknown. The source cells are kept beside it.
  - **Fibre is AOAC only.** A food with only CoFID's older NSP figure has no fibre figure; it is no longer added in.
  - **"At least" is gone.** A range counted half way is not a floor. A figure short of a line is a "Partial estimate";
    one nobody has is "not known" and never 0; a trace is "a trace".
  - **What the app leaves out is not called complete.** Optional lines, "to serve", seasonings with no weight and
    pinches are listed under "Left out", and the estimate is "Estimated so far" until they are agreed to: one tap for
    all of them, for the recipe as it is (`NutritionEdits.omitted`), never one by one. What you said isn't eaten, and
    salt and water, are settled and listed apart. A seasoning that is weighed is counted, and a figure the table lacks
    for it is unknown, not skipped.
  - Twelve more CoFID rows and 25 more names for what recipes say (jam, marmalade, semolina, split peas, flaked
    almonds, rocket, raisins; "plain Greek yogurt", "celery sticks"). Each a verified row; nothing else.
  - The same fifteen recipes, unaided: **78 lines counted (was 36), 41 left out and listed, 10 with nothing in them,
    57 asked about (was 87)**. Weights needed fell from 40 to 15. Still no recipe with nothing asked: each has an
    "A or B", an amount not given, or a food the table doesn't have (`docs/reports/stage-4a-coverage.md`).
  - Not done, and said: remembering a weight you give for a food and size across recipes (KNOWN_ISSUES 72).
  - Check: `NutritionReferenceTest`, `NutritionCalculatorTest`, `NutritionCoverageTest` (`:core`), `NutritionStoreTest`
    (`:data`), `NutritionCardTest`, `NutritionJourneyTest` (`:app`).
- [x] [4A-6] A last correctness pass, after the review of 566708c. No new feature.
  - **An agreement to what is left out is to that exact list.** It was kept against the recipe alone, so a line that
    came to be left out afterwards (a "not eaten" taken back, a table that reads a line another way) was settled by
    an agreement it was never in. It is now `RecipeIdentity.omittedHash`: the recipe, the food table's version, and
    each left-out line with its reason. Any other list is shown to be agreed again, whole. A tap on a list that
    changed underneath keeps nothing and says so. The button is under the lines it is about.
  - **A trace is not a nought.** The headline said "0 kcal" or "0 g protein" where only traces were known: "a trace
    of protein". With neither energy nor protein known, what is known of fat, carbohydrate and fibre is still shown.
  - **A seasoning the recipe weighs is read like any other line.** "10g paprika or cayenne" and "10g mustard" are
    asked, not counted as the first or dropped; a guessed amount says so. With no weight, still left out and listed.
  - The fifteen recipes are unchanged: 78 counted, 41 left out, 10 nothing in it, 57 asked.
  - Check: `NutritionCalculatorTest` (38), `NutritionTextTest` (4, new), `NutritionCardTest` (15),
    `NutritionJourneyTest`, `NutritionStoreTest`.

## Stage 4A follow-up: remembered ingredient corrections (`claude/relaxed-allen-xbo2ev`, from 5cfed0f)

Asked for by the owner after the review of Stage 4A (merged as 5cfed0f): fewer repeated questions before any meal is
logged, without guessing. Design: `docs/design/nutrition.md`, "Remembered for other recipes". What was run and what was
not: `docs/reports/stage-4a-remembered.md`. Not started: 4B, 4C, 4D. Nothing of the shopping parser, the catalogue, the
watch, the protocol, Health Connect or BangGym is touched.

- [x] [4A-7] A correction can be remembered for other recipes, only when "Remember for other recipes" is ticked on it
  (off each time): which food a name means, or what one of something weighs.
  - **What is kept** (`UsualEntry`, `core/nutrition/Usual.kt`): "“milk” is Milk, whole, pasteurised, average"; "1 medium
    egg = 58 g", the edible part of one, looked at in a field of its own. Never a recipe's total, a label, portions, an
    exclusion or the agreement to what is left out.
  - **Where it applies** (`Said`, `LineReader.said`): a line with the same name, the same other words (every word not on
    a short list of words that say nothing: "mini", "oat", "cooked", "skin" each make another line), the same region;
    for a weight also the same food (id, CoFID row, state), unit, size, and for a cup or spoon the same cut. Nothing
    nearly. After a weight in the recipe and after what was said about that recipe; before a typical weight.
  - **Where it never does**: optional, a pinch, "A or B"; tins, jars, packets; with bone, skin, shell or peel;
    seasonings, salt, water. A range or a guessed amount is counted half way and marked, and nothing is learnt from
    it. A line the reader flagged, or one with a weight of its own that can't be used ("2 chicken breasts (about
    300g)"), is offered it with one tap and is still asked.
  - **Said to be yours**: "your usual weight" on the line, "Your usual weight: 1 medium egg = 58 g. Not weighed for this
    recipe." on its page, with "Change for every recipe" beside the field that changes this recipe only.
  - **Kept** in `NutritionUsual` (schema v22, a new table and nothing else; at most 500), saved with its correction in
    one transaction or not at all. Every saved recipe is worked out with it the next time it is read. Changed,
    forgotten (with Undo) and reset in Settings › Ingredients › Your usual foods; a screen that is behind changes
    nothing and says so. Forgetting leaves each recipe's own corrections as they were.
  - **Stale**: an entry for a food a later table drops or re-points is not used. The agreement to what is left out
    is to the list as it is: a line that joins it by something remembered makes it another list, asked again.
  - **Backup**: `BackupData.nutritionUsual`; a file with one that can't be read, is impossible, is under another's key,
    is there twice, or with more than 500, is refused before a row is written. An older file restores with none.
  - **The fifteen recipes**, unaided: unchanged (78 counted, 41 left out, 10 nothing in it, 57 asked). With eight
    simulated answers ticked: 49 asked, every one of the eight on the line it was given on; **repeat questions
    avoided among the fifteen: 0**, because no two of them say the same thing the same way. Seven lines written for the
    test that say the same things in other amounts: 7 of 7 answered; thirteen that only look the same: none touched
    (`docs/reports/stage-4a-remembered-coverage.md`). It is the next recipe that gains, not these.
  - Check: `NutritionUsualTest` (17), `NutritionCoverageTest` (2) (`:core`); `NutritionUsualStoreTest` (7),
    `MigrationTest` (`:data`); `NutritionRememberTest` (11, also at 320 dp wide with text at 200%, and dark),
    `NutritionUsualJourneyTest` (2, through the app's own shell) (`:app`). Screenshots: `docs/screenshots/nutrition-remember-*.png`,
    `nutrition-usual-line-light.png`, `recipe-nutrition-usual-light.png`, `settings-usual-row-light.png`,
    `usual-foods-*.png`.
  - Not run on a phone, and limits: KNOWN_ISSUES 76. Maven Central refusing this container: KNOWN_ISSUES 77.
- [x] [4A-8] The review of `fb330f6`: four gaps, each reproduced by a failing test first. No new feature.
  - **A save is of what its page showed, in one transaction.** The view model read, checked, read again and wrote;
    another screen's correction in between was lost, and a remembered value could be written over unseen. Now
    `ListRepository.changeNutrition` reads, decides and writes together, against what the page showed (`LineSaid`: the
    recipe, what was kept about the line, and for each thing ticked what was remembered for the same thing, or that
    nothing was). Anything else, and nothing is written, the correction included: "That has changed since. Look again."
    Ticking over something remembered says "In place of 1 medium egg = 61 g" first.
  - **A page is of what it was opened on.** The page for one remembered thing found its entry by key each time it was
    drawn; changed underneath, Save and Forget named the new one. It now holds the entry it opened on, "Forget all"
    the list it was asked about, and a line's page the line and what was kept about it (and closes if the line goes).
  - **What is offered is one food's.** "Use your usual" is not shown with another food chosen on the page, and a
    weight it put in goes when the food does.
  - **So many parts are not so many whole ones.** "2 chicken breasts (halves)", "4 pieces": no scope at all. Another
    amount on the line ("3 if small") is a doubt. Real fractions ("½", "half a", "half a dozen"), things cut afterwards
    ("halved", "cut into 8 strips") and a part in the name ("chicken breast halves") are as they were.
  - The fifteen recipes are unchanged, and so is "0 repeat questions avoided among them"; one line ("¾ cup … (from 1
    small yellow onion)") is now in doubt, and moved between two groups of what is still asked.
  - Check: `NutritionUsualTest` (18), `NutritionUsualStoreTest` (9), `NutritionRememberTest` (18),
    `NutritionUsualJourneyTest` (2). What was found and how each was reproduced: `docs/reports/stage-4a-remembered.md`.

## Stage 4B: the meal log (`claude/jolly-euler-tymog6`, from d775437)

Saying what you ate, from the recipes, the week's meals and the freezer already there. Android only. Design, flows and
invariants: `docs/design/meal-log.md`. What was run and what was not: `docs/reports/stage-4b.md`. Not started: 4C, 4D.
Nothing of the shopping parser, the catalogue, the list's meaning, the watch, the protocol, Health Connect or BangGym is
touched; no permission, dependency or network call is added.

- [x] [4B-1] What a logged meal is, and where it is kept.
  - **Pure** (`core/nutrition/MealLog.kt`): `MealSnapshot` (one portion: five nutrients, each an amount or nothing,
    with its `Coverage`, where it came from, and provenance), `PortionCount` (an exact fraction, 0 < n ≤ 20),
    `EatenAt` (local day, minute, zone, offset), `DayLog` (a day's sums, with what is partial or not known).
  - **Kept** (schema v23, additive): table `MealLog`; `FreezerEntry.batch`, a snapshot taken when a saved recipe's
    portions are frozen. Nothing there before is changed; what was already frozen has no batch figures.
  - **The store** (`data/MealLog.kt`): `log` (once per id; refused unless it is what the review showed), `edit` and
    `delete` (of the version the screen saw), `restore`, `undo` (with the freezer portion, when one left).
  - **Backup**: `BackupData.mealLog` and the batch; a file with a meal that could not have been logged is refused whole.
  - Check: `MealLogTest` (16, `:core`); `MealLogStoreTest` (24), `MigrationTest` (+1, v1 all the way to v23) (`:data`).
- [x] [4B-2] The screens.
  - **"Log meal"** on a recipe's page, at the end of the cooking view and on a freezer line: the review (when, how many
    portions, what will be logged), then "Log", with Undo.
  - **Meal log**, from the knife and fork on the Recipes tab: a day's "Logged" figures and meals; "+" offers this
    week's meals, the freezer, saved recipes and "Something else"; a meal opens to be changed or deleted.
  - Check: `MealLogScreenTest` (22, also at 320 dp wide with text at 200%, and dark), `MealLogJourneyTest` (5, through
    the app's own shell), `MealLogBackupFileTest` (2) (`:app`). Screenshots: `docs/screenshots/meal-log-*.png`,
    `log-meal-*.png`, `freezer-log-meal-light.png`.
  - Not run on a phone, and limits: KNOWN_ISSUES 78 to 80.
- [x] [4B-3] The review of `36fde40`: five findings, each reproduced by a failing test first. No new feature.
  - **A log that is not written changes nothing.** `log` took portions out of the freezer and could then still refuse
    the meal. Every check now comes before the first write; portions leave only as the whole portions eaten, from the
    stock the review showed.
  - **A meal is of the very thing reviewed.** Only the figures were compared, so another freezer line under the same
    id, or a recipe renamed, was logged under the old review. Now the kind, name, recipe, figures, freezer line and
    batch are (`MealPreview.isWhatWasShown`).
  - **Undo is whole or nothing, and says which.** It deleted the meal and then could fail to return the portion, or
    return it to another line. Now `UndoResult`: undone; or nothing changed because the meal changed, the line is
    another line, there is no room, or a backup was restored since.
  - **A meal's page is of the version it opened on.** It followed the live meal with its old fields; changed
    elsewhere, it now closes and says so.
  - **Nothing is eaten at a time still to come**, to the minute, in the store and said in the review. The review shows
    the time that will be logged (02:30 for a skipped 01:30), and a time not changed keeps its moment.
  - Check: `MealLogReviewTest` (12, `:data`; 9 failed before the fix); `MealLogScreenTest` (+7), `MealLogJourneyTest`
    (+3) (`:app`). What was found and how each was reproduced: `docs/reports/stage-4b.md`.

## Stage 4C: meals to Health Connect (`claude/sleepy-carson-v2tej9`, from 097d9ac)

What was logged as eaten, written to Health Connect for BangGym to read. HyperShop is the writer only. Off until turned
on. Design and invariants: `docs/design/health-connect.md`. The reader's contract: `docs/health-connect-contract.md`.
Why the dependency, the permission and the alias: `docs/decisions/004-health-connect.md`. Not started: 4D, and the
BangGym reader (another task, against the contract). Nothing of the watch, the protocol, Claude, the list or the meal
log's own screens is touched.

- [x] [4C-1] The design, the reader's contract and the decision record, before any code.
- [x] [4C-2] Sharing logged meals with Health Connect, as the design says.
  - **Pure** (`core/health/`): `HealthContract` (the id prefix, the minute, the range, the version),
    `HealthMapper` (a meal to a record, or why it has none), `HealthPlanner` (what to do about one marked meal, and what
    became of it). No SDK.
  - **Kept** (schema v24, additive): `HealthSharing` (the switch, one row) and `HealthLedger` (a row per marked meal).
    Neither is in a backup file. `MealLog.log`, `edit`, `delete`, `restore` and `undo` mark in their own transaction;
    a restore turns sharing off in its own; `checkEpoch` empties the ledger of a database from another install.
  - **The sync** (`data/HealthShare.kt`): one pass at a time, from the meal as it is; looks, decides, notes the attempt,
    calls, looks again, confirms; batches of 50, ten a pass; a failure waits (1 min to 12 h) and is not tried before
    its time except by "Sync now". Behind `HealthStore`; `NoHealthStore` where none is wired.
  - **The app**: `HealthConnectStore` (the only file that knows the SDK: `connect-client` 1.1.0), started by
    `AppContainer` once start-up is ready, on a mark or on coming to the foreground. Settings › Health Connect
    (`HealthRoute`): what is shared, the switch (the only thing that asks for the permission), how things stand,
    "Sync now", "Allow again", "Share earlier meals" (7, 30 or 90 days), "Remove from Health Connect" (confirmed),
    "Open Health Connect". The manifest: `WRITE_NUTRITION`, the Android 14 alias, and the library's own exported
    service taken out. `check_manifest.py` allows no other health permission.
  - Found on the way, each by a test or the gate before it was fixed: after a restore the same version number is
    another state of the meal, and the ledger took a changed meal for already shared; the SDK refuses a record that
    starts in the future (not on the official pages); the library merges an unguarded exported service; the page's
    buttons were 40 dp high; a look that is allowed and shows nothing would have read as every record removed; the
    sync could wake itself without end in two ways.
  - Check: `HealthMapperTest` (16), `HealthPlannerTest` (15) (`:core`); `HealthShareTest` (44), `MigrationTest` (+1,
    v23 to v24, and v1 all the way to v24) (`:data`); `HealthConnectStoreTest` (10, the SDK's own classes and checks),
    `HealthScreenTest` (14, also at 320 dp wide with text at 200%, and dark), `HealthJourneyTest` (8, through the app's
    own shell) (`:app`). Screenshots: `docs/screenshots/health-*.png`.
  - Not run on a phone: KNOWN_ISSUES 83; limits: 84. The phone test owed: `docs/plans/stage-4c-phone-smoke.md`.
- [x] [4C-3] What was run and what was not: `docs/reports/stage-4c.md`. JVM evidence and phone evidence kept apart;
  seventeen deliberate breakages, each caught; the gate on this tree. Stopped here for review: a draft pull request,
  not merged. Next, by someone with a phone: `docs/plans/stage-4c-phone-smoke.md`.
- [x] [4C-4] The review of `75d623a`: four findings, each reproduced by a failing test first (18 of 20 written against
  it failed there). No new feature; contract 1 as it was.
  - **Every call is let through on its own.** A pass checked consent and the foreground once. Now `admit`, before each
    delete, each write and each record sent singly: foreground, permission, and in one transaction the switch, the
    log's `generation` and each meal still exactly the row read, with the attempt noted there. A restore makes it
    another log; what Health Connect had already taken is noted as taken.
  - **Only this install's own last write is written over or deleted.** Any other record under a meal's id is left and
    counted on the page (`CONFLICT`), never gone above; a write not taken is not called done; no version wraps. A meal
    logged here with sharing on is `owned`; any other is written only after a look over everything shows nothing
    there, and is held back where that cannot be seen (`UNVERIFIED`) until a look has shown a record of ours.
  - **"Remove" forgets only what it saw go**: found and known ids together; a refused delete or a record still seen is
    kept; complete only on a look it can believe, and the page says when it could not check.
  - **An id is the prefix and a UUID, and nothing else is one** (`HealthContract.isMealId`). The contract names both
    data origins (release, and the debug build Obtainium installs) and tells a reader to count an id once.
  - Schema still v24 (unreleased): `HealthSharing.generation`, `HealthLedger.owned`.
  - Check: `HealthShareReviewTest` (29), `HealthPlannerTest` (21, rewritten), `HealthShareTest` (42), `HealthMapperTest`
    (18); `HealthScreenTest` (16), `HealthJourneyTest` (8), `HealthConnectStoreTest` (11). Twenty-one deliberate
    breakages of the fixes, each caught. What was found, how each was reproduced, and what it costs:
    `docs/reports/stage-4c.md`, "The review of 75d623a". Limits: KNOWN_ISSUES 86. Still not run on a phone.
- [x] [4C-5] The review of `6e62c6d`: one finding, reproduced by five failing tests first. No new feature, no change
  to the contract.
  - **"Remove" lets each of its calls through too.** A batch was checked before it was sent; the single calls after a
    refused batch, and the look at the end, were not. Now `admitRemoval` before every one: foreground, Health Connect
    there, permission held. Stopped part-way, what was taken is noted, the rest is kept, sharing stays off and nothing
    is called complete.
  - Check: `HealthShareReviewTest` (34). `docs/reports/stage-4c.md`, "The review of 6e62c6d". Still not run on a phone.

## Stage 4E: a wider food table, and one of two (`claude/sharp-keller-uk5hkw`, from 546885f)

Done for one recipe and the kind of recipe it is: a four-portion pulled chicken and black bean chilli of which four of
seventeen lines were counted, with the chicken, the beans and the passata all asked about. More of what recipes say is
now a food with a source, a measured seasoning is counted, and a line that gives a choice is chosen, never added up and
never guessed. Design: `docs/design/nutrition.md`, "Stage 4E". Sources: `nutrition/SOURCES.md`. What was run and what it
did to the counts: `docs/reports/stage-4e.md`. No schema change, no migration, nothing of the meal log, Health Connect,
the watch or the list. Not started: 4D.

- [x] [4E-1] The table, the calculator, the review, and what they were tested with.
  - **The table** (`nutrition/`, `tools/nutrition/`): 450 CoFID foods chosen for what recipes say (211 before), 933
    names; 53 foods of USDA FoodData Central where CoFID has no such food or no energy figure for it (passata, black
    beans, soured cream, fish sauce, most dried herbs and spices), each by dataset, id and description
    (`foods_fdc.csv`); 205 FoodData Central portion weights, a spice's by what the spoon was of (`form`); 13 weights
    measured in UK shops, each a quoted line of a government sampling report (`weights_uk.csv`); and the other 2,407
    rows of CoFID, to be found by name and chosen by hand, never what a line is read as. Every id of the old table is
    still the food it was.
  - **Read by its own source's rules** (`Food.source`): FoodData Central's carbohydrate is by difference with the fibre
    taken out, no CoFID factor; its energy and fibre are its own; a figure it does not give is missing, not nought.
  - **One of two** (`LineOptions.kt`, `LineEdit.option`, `Gap.ALTERNATIVE` with its sides): each side with its own
    amount; unchosen, neither is in the sum; chosen in one tap, it is that side alone. A food or weight said before
    there was a choice stands. Not a choice: how it was cut, a range, "or to taste", "or another like it", two sides
    that come to the same thing.
  - **Tins, spoons, pieces**: a weight with "drained" after it is not drained again; a can with no sourced proportion
    asks for the label's drained weight; a spoon of a spice is weighed as the source weighed it or not at all; a stock
    cube is a seasoning; an American bird's weight is for an American recipe only.
  - **The review** (`Nutrition.kt`, `NutritionText.kt`): "Which one?" with the sides, and nothing else until one is
    tapped; "Drained weight, g · From the tin's label"; a food that is not CoFID's says "(USDA)", and a line's page
    whose figures and which row; a UK weight says what was measured and by whom.
  - Found on the way: the second reading (`verify_reference.py`) had been skipping the first two rows of CoFID's
    sheet 1.2; FoodData Central prints figures to eight places, which the table's reader took for unreadable
    (`Exact.parseCell`); two names that keyed the same (caught by a new check in the build).
  - Check: `NutritionWiderTableTest` (11), `HealthUnchangedByTheTableTest` (3), `NutritionHeldOutTest` (1),
    `NutritionReferenceTest`, `NutritionCalculatorTest`, `NutritionCoverageTest` (re-pinned) (`:core`);
    `NutritionChilliJourneyTest` (2: the recipe through the app's own shell, and at 320 dp with text at 200%),
    `NutritionTextTest` (+1) (`:app`). The reference against its sources, cell for cell:
    `docs/reports/stage-4e-reference.md`, `stage-4e-reference-search.md`. Screenshots:
    `docs/screenshots/recipe-nutrition-chilli-*.png`, `recipe-nutrition-choice-*.png`, `recipe-nutrition-drained-*.png`.
  - Counts, unaided (lines counted / left out and listed / asked): the fifteen recipes of Stage 4A's audit 78 / 41 / 57
    of 186 before, 100 / 28 / 48 now; eighteen held-out UK batch-cooking recipes, frozen before any of this was
    written, 87 / 45 / 71 of 203 before, 105 / 39 / 59 now (104 / 39 / 60 after [4E-2]). The chilli's ten visible
    lines: 4 counted before, 6 now, and the four still asked each take one answer.
  - Limits: KNOWN_ISSUES 87 to 89. Not run on a phone.
- [x] [4E-2] The held-out recipes read, after the freeze, and one wrong reading put right.
  - Read only once `[4E-1]` was committed with its counts pinned. No food or name was added for any line of them.
  - **A side is completed, never replaced.** "500g pearl onions or small shallots, peeled" was counted as 500 g of
    shallots: "pearl onions", which the table does not know, had been given the other side's words until it read as a
    food. A side borrows from the other only where its own words are still what is named (`OptionReader.keeps`). The
    line is asked again, with both sides. One fewer line counted: 104 / 39 / 60.
  - No line counted before Stage 4E is asked or left out after it: the two runs compared line by line.
  - What is still asked, by kind, and the cheap gains not taken so that the set stays held out:
    `docs/reports/stage-4e.md`, "What is still asked".
  - Check: `NutritionWiderTableTest.oneOfTwoIsChosenNeverAddedAndNeverGuessed` (the pearl onions),
    `NutritionHeldOutTest` (re-pinned). The gate on this tree.
- [x] [4E-3] The review of `a055065`: one finding, and five more like it; UK eggs; a tin remembered. No schema change.
  - **What is said of a chosen side is of that side** (`NutritionCalculator.line`, rewritten; `LineEditor`): a label per
    100 g went by the first side's grams. A choice the line no longer has now takes nothing with it to another side
    (`LineNutrition.choiceGone`); an optional line stays optional once a side is chosen; choosing settles no other
    doubt; a label kept with no side is asked where its weight would be the first side's. "500ml chicken or vegetable
    stock" offers chicken stock, as the line was read, and not 500 ml of chicken.
  - **UK medium and large eggs** (59.2 g and 66.3 g, 0.87 eaten; Department of Health, 2012). "2 eggs" is still asked. The
    second reading now checks each against its size's band.
  - **A tin's drained weight, remembered if ticked** (`UsualEntry.tin`): for that food and size of tin, offered on another
    recipe and never used by itself. The same table and backup as the rest.
  - Six names and two rules (celery sticks, plum tomatoes in a tin, fresh egg lasagne sheets, lardons, mixed peppers, a
    cinnamon stick, chicken tikka masala paste). The eighteen recipes are no longer held out; their last held-out
    report is kept as it was.
  - "Coffee, Irish" out of the rows to search (per 100 ml). "US figures: a UK product may differ" on a line's page.
  - Check: `NutritionChoiceTest` (9), `NutritionTinTest` (6) (`:core`); `NutritionStoreTest` (+1: a side with its label, and
    a tin, through a backup) (`:data`); `NutritionChoiceJourneyTest` (4, one at 320 dp with text at 200%) (`:app`). The
    remembered-weight tests use eggs of no stated or a small size where they need something that is asked.
  - Counts: the fifteen 102 / 28 / 46; the eighteen 108 / 40 / 55. Limits: KNOWN_ISSUES 91. Not run on a phone.
- [x] [4E-4] A pack's figures are never multiplied by a drained tin. One fix, no schema change.
  - A label per 100 g on "400g can black beans drained but not rinsed" went by 400 g. `writtenGrams` no longer gives a tin's
    weight where the line says "drained", the food's figures are for it drained, or the table doesn't know the food;
    `LineNutrition.tinDrained` has the page ask for "Drained weight, g". A drained weight in the recipe is used as it is; a
    tin of chopped tomatoes keeps its own. No ratio is applied to a label.
  - "400g black beans, 240g drained" took the 400 g for the drained weight (since [4E-1]): only the amount it is said of.
  - Check: `NutritionTinLabelTest` (6) (`:core`); `NutritionStoreTest` (+1, through a backup), `MealLogStoreTest` (+1, a
    logged meal is left as it was) (`:data`); `NutritionChoiceJourneyTest` (+2) (`:app`). Counts as in [4E-3].

## Stage 4F: cooked batches (`claude/optimistic-volta-k6y5q2`, from 546885f)

Asked for by the owner: a recipe that serves four could be logged as eaten for ever. Design and rules:
`docs/design/meal-log.md`, "Batches". What was run and what was not: `docs/reports/stage-4f.md`. Separate from 4E
(ingredient coverage, #121), whose files it doesn't touch. Nothing of the shopping list, the food table, the watch, the
protocol, the Health Connect contract or any dependency or permission changes.

- [x] [4F-1] A portion of a saved recipe is a portion of a batch, and never more than is left of it.
  - **Reproduced first** on 546885f, from the saved recipe's own page: five portions logged of a recipe that serves four.
  - **Pure** (`core/nutrition/CookedBatch.kt`): `CookedBatch`, `NewBatch`, `BatchPortions` (exact fractions, up to 99).
  - **Kept** (schema v25, additive): table `CookedBatch`; `MealLog.batchId`. Meals from before are of no batch and stay so.
  - **The store**: `CookedBatches` (begin one, undo that, put right what is left); `MealLog.log`, `edit`, `restore` hold to
    what is left in the transaction that writes; `undo` takes a batch its meal began; `putInFreezer(from)` moves portions.
  - **Backup**: `cookedBatches`; a file whose batch was eaten more than it made is refused whole; an older file has none.
  - **The screens**: "Portions made" in the first review; "3 of 4 left" and "Start new batch" in the review and on the
    recipe's page; the same batch from the cooking view and "+"; "From the batch" when freezing.
  - Check: `CookedBatchTest` (7, `:core`); `CookedBatchStoreTest` (27), `MigrationTest` (+1, v24 to v25, and v1 all the
    way) (`:data`); `CookedBatchJourneyTest` (13, through the app's own shell; one at 320 dp wide with text at 200%)
    (`:app`). Nine deliberate breakages, each caught. Screenshots: `docs/screenshots/*batch*.png`,
    `log-meal-none-left-light.png`.
  - Not run on a phone, and limits: KNOWN_ISSUES 93.
- [x] [4F-2] The review of `bc1bee0`: one finding, in moving portions from a batch to the freezer and its Undo. Reproduced
  by six failing tests first. No new feature, no change to a screen.
  - **A move is a line of its own.** Portions of two batches, or of a batch and put in on their own, joined one line when
    the recipe, day and figures were the same. Now `FreezerEntry.batchId` (in v25, not released) says which batch, and
    nothing joins that line. In the backup, and checked there.
  - **Undo goes by a receipt**: the line, its batch's row and the epoch, just as they were, or nothing moves and it says
    why. The same for taking a line of a batch out of the freezer and for a meal eaten from one; a batch with a line in
    the freezer is not undone.
  - **"Frozen lately"** counts only what went in on its own since the batch, whatever the figures or the clock.
  - Check: `CookedBatchStoreTest` (34), `MigrationTest`, `CookedBatchJourneyTest` (14). `FreezerTest` passes as it was.
    `docs/reports/stage-4f.md`, "The review of bc1bee0".
- [x] [4F-3] 4E (#121 at `e7cccb0`) merged in, for one release. Nothing of either is changed: `PROGRESS.md` and
  `docs/KNOWN_ISSUES.md` were the only conflicts (both kept; 4F's known issue is 93, 4E's is 92).
  - Check: `ChilliBatchJourneyTest` (1, through the app's own shell): a recipe answered by a side, a label, a tin's drained
    weight and a weight of your own, eaten from its batch and the freezer until there is none, each portion in Health
    Connect as the batch was cooked, and a backup with both. An install and a backup written by the code of `546885f`
    (v24) were opened by this one, once, by hand: every meal, freezer line, ledger row and note as it was.
