# Tasks: db rename `komga-reader.db` → `inkleaf.db` (branch `pr/db-rename`)

Source of truth: `docs/superpowers/plans/2026-12-30-db-rename-inkleaf.md` (confirmed).
Worktree: `/var/home/leonor/Projects/.worktrees/build-warnings` (branch `pr/db-rename`).
Repo rules: English-only in code/docs/comments; CodeGraph first for code questions; minimal diffs;
UI text via i18n; `BaseDialog` for dialogs (E-Ink design language).

# 01 test-writer: data-layer migration + schema-check tests

**Depends on:** none
**Status:** Done (commit 3da3dd57 — red-only tests verified)

## Goal
Write the unit tests for the new data-layer helpers before any implementation exists.

## Scope
- New test file(s) under `data/src/test/kotlin/com/inkleaf/data/db/` (JUnit, `@TempDir`). Test code
  only — no production code.
- Contracts under test (from the plan doc, treat as the spec). All helpers are pure
  `java.io.File`-based:
  1. `LegacyDbFileMigration.migrate(databasesDir: File): MigrationResult` with sealed result
     (`NotNeeded`, `Migrated`, `AlreadyMigrated`, `Failed(reason)`):
     - new db absent + legacy absent → `NotNeeded`, nothing created;
     - new absent + legacy present → copy `komga-reader.db` plus existing `-wal`/`-shm`/`-journal`
       sidecars to `inkleaf.db*`, write marker `inkleaf.db.migrated`, delete legacy files → `Migrated`;
     - both present + marker → delete legacy files → `AlreadyMigrated`;
     - both present + no marker → keep legacy files, failure flag → `Failed`;
     - copy error → keep legacy files, failure flag → `Failed`.
  2. Schema pre-check classification (pure Java, reads the SQLite header: magic
     `SQLite format 3\0`, `user_version` at byte offset 60) against the expected version:
     `Ok` for any version ≤ expected (older versions are migrated by Room, NOT flagged),
     `Downgrade` for version > expected, `Corrupt` for bad magic or unreadable file.
     Test with minimal 100-byte headers (v20 → Ok, v22 → Ok, v23 → Downgrade, bad magic → Corrupt).
  3. `backupAndClear(databasesDir: File, timestamp: …)`: copy `inkleaf.db*` to
     `inkleaf.db.bak-<ts>*` then delete the originals; backup must exist even if the delete
     partially fails. Plus `restoreFromBackup(databasesDir, backupDir/File)`: delete stale
     `inkleaf.db*` sidecars, copy the backup back to `inkleaf.db*`.
  4. IO-error mapping: pure function `resultCode: Int → message key` (SQLITE_FULL=13 → "disk
     full", SQLITE_IOERR=10, SQLITE_PERM=3, SQLITE_READONLY=8, SQLITE_CANTOPEN=14, …; unknown →
     generic with the numeric code).

## Acceptance criteria
1. Tests exist for all branches above and are red only because the classes do not exist yet.
2. `./gradlew :data:testDebugUnitTest` compiles the test source set.

## Out of scope
- Any production code, DataModule wiring, UI.

# 02 implementer: data-layer migration + DataModule wiring

**Depends on:** 01
**Status:** In progress

## Goal
Implement the helpers from task 01 and wire them into `DataModule` so its tests pass.

## Scope
- `data/src/main/kotlin/com/inkleaf/data/db/LegacyDbFileMigration.kt` (new; includes the schema
  pre-check and backup-and-clear as pure `File` functions).
- `data/src/main/kotlin/com/inkleaf/data/di/DataModule.kt`: run the migration + pre-check before
  `Room.databaseBuilder(...)`; remove `.fallbackToDestructiveMigration()`, keep
  `.fallbackToDestructiveMigrationOnDowngrade()` as safety net; expose the startup state
  (migration result, pre-check classification, failure flag) via a `@Singleton` holder for
  the app UI. Expected schema version read from `AppDatabase`'s `@Database` annotation, not
  hardcoded. Force-open the built db once in a try/catch and classify per the plan:
  `HashMismatch` is rethrown (hard fail, dev error — never routed to a dialog); `Corrupt` →
  restore-from-backup-or-flag; `IoError(code)` → flag with the result code; `Downgrade` →
  backup + flag.

## Acceptance criteria
1. All tests from task 01 pass: `./gradlew :data:testDebugUnitTest`.
2. `./gradlew :app:assembleDebug` succeeds.
3. Migrations 1→22 and `SEED_CALLBACK` untouched; db name stays `inkleaf.db`.

## Out of scope
- Secrets prefs rename, UI dialog/notification, androidTest comment.

# 03 test-writer: secrets-prefs migration tests

**Depends on:** none
**Status:** Done (commit a3dcd260 — red-only tests verified)

## Goal
Write unit tests for the legacy secrets-prefs file migration before implementation.

## Scope
- Test file(s) under `data/src/test/...` covering the pure file-copy part of the prefs rename:
  `shared_prefs/komga-reader-secrets.xml` → `shared_prefs/inkleaf-secrets.xml`
  (copy → verify → delete old; failure keeps old and reports failure; absent legacy → no-op;
  new already present → keep old, no-op). Test code only.

## Acceptance criteria
1. Tests cover the branches above and are red only because the implementation is missing.
2. `./gradlew :data:testDebugUnitTest` compiles.

## Out of scope
- Production code, EncryptedSharedPreferences behavior itself.

# 04 implementer: secrets prefs rename

**Depends on:** 03
**Status:** In progress

## Goal
Rename the EncryptedSharedPreferences file to `inkleaf-secrets` with copy-migrate-delete.

## Scope
- `data/src/main/kotlin/com/inkleaf/data/security/EncryptedCredentialStore.kt`: default
  `prefsFileName = "inkleaf-secrets"`; before opening prefs, migrate the old
  `shared_prefs/komga-reader-secrets.xml` to the new name (copy, verify, delete old; on failure
  keep the old file and let the store's existing fallback apply). Master key stays in the Android
  Keystore, so the copied file still decrypts.

## Acceptance criteria
1. Tests from task 03 pass: `./gradlew :data:testDebugUnitTest`.
2. `./gradlew :data:assembleDebug` succeeds.

## Out of scope
- Room db migration, UI.

# 05 implementer: app UI — downgrade dialog + error dialogs + failure notification

**Depends on:** 02
**Status:** On hold — fallback UI details still under discussion with the user (plan Open question Q3: scheduled backups)

## Goal
Surface (a) a forced-choice dialog when the db schema does not match and (b) a one-time
notification when the legacy db could not be migrated.

## Scope
- `app` module only. Gate the main UI on the startup state from task 02's holder
  (RoomDatabase opens lazily on first DAO access, so gating the UI is sufficient):
  - schema mismatch → forced-choice `BaseDialog`, no cancel: "Close app" (exit process) or
    "Clear database" (call the data-layer backup-and-clear; backup already exists from the
    pre-check). UI text via i18n.
  - migration failure flag → one-time snackbar/dialog at startup, then clear the flag.
- Cosmetic: `app/src/androidTest/kotlin/com/inkleaf/app/ci/ui/TestDataModule.kt:42` comment
  references `komga-reader.db` in German → update to English with the new name.

## Acceptance criteria
1. `./gradlew :app:assembleDebug` succeeds.
2. Dialog shows only on schema mismatch, has exactly the two choices, and clearing leaves a
   fresh seeded db (manual/emulator check per plan).
3. `TestDataModule.kt` comment is English and references `inkleaf.db`.

## Out of scope
- Data-layer migration logic.
