# Plan: Rename app database `komga-reader.db` → `inkleaf.db` with data-preserving migration

Branch: `pr/db-rename` (worktree `.worktrees/build-warnings`, already contains `origin/main`).
Prior commit on branch: `8c2d6245` renamed the Room database name in `DataModule` only —
without a file migration, existing installs get a fresh empty DB and the old file is orphaned.
This plan completes that rename.

Status: rename core (file carry-over, prefs rename) in implementation; fallback UI details
still under discussion (see Open questions).

## Goal

1. Rename the Room database file from `komga-reader.db` to `inkleaf.db`.
2. Preserve user data across the app update: on first launch of the new version, carry the
   old database file over to the new name before Room opens it.
3. Delete the old `komga-reader.db` (+ SQLite sidecars) after a verified migration so it does
   not waste space on devices.
4. Also rename the EncryptedSharedPreferences file `komga-reader-secrets` → `inkleaf-secrets`
   with the same copy-migrate-delete treatment (master key lives in the Android Keystore, so a
   copied prefs file still decrypts).
5. If the old database cannot be carried over, tell the user (one-time UI notification).
6. If the new database cannot be opened, handle it per the decided fallback policy below
   (downgrade → user choice; corrupt → restore from scheduled backup if available; IO error →
   specific error message; hash mismatch → hard fail, it's a dev error).

## Scope

### In scope
- `data/.../db/LegacyDbFileMigration.kt` (new): one-time, idempotent file migration + schema
  pre-check + backup/restore helpers, all pure `java.io.File`-based so they are unit-testable
  on the JVM. Executed before `Room.databaseBuilder(...)` in `DataModule.database()`
  (`data/.../di/DataModule.kt:68`), at which point no DAO has the file open.
- Schema pre-check: read the SQLite header directly (magic `SQLite format 3\0`, `user_version`
  at byte offset 60) and compare against the `@Database` version of `AppDatabase` (via annotation
  reflection, not hardcoded). No Android SQLite APIs in the pre-check itself → plain JUnit tests.
  Plus a one-time forced open of the built db in a try/catch as catch-all for what the header
  check cannot see.
- IO-error mapping: pure function `resultCode: Int → message key` so the exact SQLite error
  (`SQLiteException.resultCode`: SQLITE_FULL=13, SQLITE_IOERR=10, SQLITE_PERM=3,
  SQLITE_READONLY=8, SQLITE_CANTOPEN=14, …) is shown to the user. Unit-testable.
- DB name `inkleaf.db` (already in `DataModule.kt:69` from `8c2d6245`). Builder: drop
  `.fallbackToDestructiveMigration()`, keep `.fallbackToDestructiveMigrationOnDowngrade()` only
  as a safety net (see design).
- Secrets prefs rename in `EncryptedCredentialStore` (`data/.../security/EncryptedCredentialStore.kt:21`):
  default `prefsFileName = "inkleaf-secrets"`, file migration of
  `shared_prefs/komga-reader-secrets.xml` → `shared_prefs/inkleaf-secrets.xml` before prefs open.
- App UI: forced-choice dialog for downgrade; error dialogs for corrupt-without-backup and IO
  errors (with the specific cause); one-time notification on migration failure. UI text via
  i18n; `BaseDialog` per the E-Ink design language.
- Unit tests in `data/src/test` (temp dirs).
- Cosmetic: `app/src/androidTest/.../TestDataModule.kt:42` comment still references
  `komga-reader.db` (and is German — repo rule is English-only) → update.

### Out of scope
- `data/src/test/.../AppUpdateParsingTest.kt:43` fixture string `komga-reader-0.1.1.apk` — it
  tests parsing of an arbitrary release-asset name, unrelated to the local db name.
- Any schema change. `AppDatabase` stays at version 22; the copied file opens as-is, and the
  registered migrations 1→22 still apply if an older install left the file at an older version.
- Scheduled database backups (needed for the corrupt-restore path) — see Open questions.

## Migration design (decided)

Run at every startup, before Room opens the database; only acts when needed:

1. **File rename carry-over.** If `databases/inkleaf.db` is absent and `databases/komga-reader.db`
   exists: copy the old file plus existing `-wal` / `-shm` / `-journal` sidecars (Room uses WAL;
   the main file alone can miss recent writes) to the new `inkleaf.db*` names. Verify copy
   (non-empty, size match), write marker `inkleaf.db.migrated`, then delete `komga-reader.db`
   and its sidecars.
2. **Both files exist:** delete the old one only when `inkleaf.db.migrated` is present (proves the
   new db is the migrated copy). Without the marker the old data was never carried over (a
   previous attempt failed) → keep the old file, record a migration-failed flag, notify the user.
3. **Copy failure (IO error, disk full):** log details, leave the old file untouched, record a
   migration-failed flag, let Room create a fresh `inkleaf.db`. The app is never blocked; the
   idempotent check retries on the next launch while `inkleaf.db` is absent.
4. **Schema pre-check + forced open, classified:** after the file step, read `inkleaf.db`'s
   header (pure Java: magic + `user_version` at offset 60) and then force-open the built db
   once in a try/catch. Classification:
   - version ≤ expected and opens fine → `Ok` (registered migrations 1→22 run, or opens as-is at v22);
   - version > expected (db from a newer build = downgrade) → `Downgrade`;
   - bad magic, unreadable, `SQLITE_CORRUPT`/`SQLITE_NOTADB` → `Corrupt`;
   - other `SQLiteException` (FULL, IOERR, PERM, READONLY, CANTOPEN, …) → `IoError(resultCode)`;
   - same version but identity-hash mismatch → `HashMismatch`.
5. **Handling per classification:**
   - `Downgrade` → back up `inkleaf.db*` to `inkleaf.db.bak-<timestamp>` first, then a
     forced-choice dialog (no cancel) at startup: **Close app** (exit process, backup stays) or
     **Clear database** (delete originals, backup already exists; Room creates a fresh seeded db).
     The main UI is gated on this state — sufficient because `RoomDatabase` opens lazily on first
     DAO access. `.fallbackToDestructiveMigrationOnDowngrade()` stays as a race safety net; the
     backup already protects the data if it fires.
   - `Corrupt` → if a scheduled db backup exists, restore the newest one over `inkleaf.db*`
     (delete stale sidecars first); if none exists, show an error dialog — nothing else we can
     do without a backup. Never offer "clear" without a backup.
   - `IoError(code)` → show an error dialog naming the exact cause (mapped from the result code,
     e.g. "disk full" for SQLITE_FULL). No destructive action.
   - `HashMismatch` → hard fail: rethrow, app does not open. This is a dev error (schema changed
     without a version bump) and must be fixed by us, not by making the user lose data.
6. **Secrets prefs:** same copy-verify-delete policy for
   `shared_prefs/komga-reader-secrets.xml` → `inkleaf-secrets.xml` before
   `EncryptedCredentialStore` opens prefs. On failure the store's existing fallback applies
   (fresh prefs → re-login, or in-memory if the keyset is corrupt); the old file is kept.
7. **User notification:** whenever the legacy db exists but was not carried over (case 2 without
   marker, or case 3 failure), the app shows a one-time message at startup — old database could not
   be migrated, a fresh one was started, the old file was kept on disk — then clears the flag.
   Technical details go to the log.

### Accepted trade-off
Once the old file is deleted, downgrading to a pre-rename app version finds no
`komga-reader.db` and starts empty. Accepted, because keeping the old file was explicitly ruled
out (space on users' devices).

## Decisions

- **Downgrade (db newer than app) → forced-choice dialog, user decides** (user, 2026-12-30):
  "close app" or "clear the db"; **a backup copy of the db is made before clearing**
  (`inkleaf.db.bak-<ts>`). `.fallbackToDestructiveMigration()` removed;
  `.fallbackToDestructiveMigrationOnDowngrade()` kept only as a safety net.
- **Corrupt/unreadable file → restore from a scheduled backup if one exists, else error message**
  (user, 2026-12-30): "unreadable/corrupt file there isn't much we can do, if we do a scheduled
  backup then we could try to restore an older version." Never clear without a backup.
- **Same version, different identity hash → hard fail, no dialog** (user, 2026-12-30): "that is
  on the dev and it should be fixed by us, not fair to make the user lose data over it."
- **IO error → error dialog with the exact cause** (user, 2026-12-30): "IO Error should display a
  proper error to the user, tell them what is happening. Can we know which exact error is
  happening?" — yes, via `SQLiteException.resultCode` (mapped to a message) resp. the
  `IOException` message for file-level errors.
- **File-level fallback policy: marker + retry** (user-confirmed 2026-12-30). Rejected
  alternatives: unconditional delete of the old file (a failed first-launch copy would
  permanently lose the old data); keep the old file forever (downgrade-proof, but violates the
  space requirement).
- **Migration failure is user-visible** (user, 2026-12-30): one-time notification at app startup
  whenever the old db could not be migrated; never only a log line.
- **Secrets prefs file renamed too** (`komga-reader-secrets` → `inkleaf-secrets`), not just the
  Room db (user-confirmed Q1, 2026-12-30).
- Copy + verify + delete (not rename/move): the original stays intact until the copy is
  verified; data safety wins over the temporary double storage during the one-time migration.

## Open questions

- **Q3:** Scheduled database backups do not exist yet (only a screensaver `WorkManager` worker).
  Build the scheduled backup in this branch, or as a follow-up? The corrupt-restore path
  (decision above) depends on it; until it exists, `Corrupt` falls back to the error dialog.

## Verification

- `data` module unit tests for all branches pass (`./gradlew :data:testDebugUnitTest`): file
  migration, marker rules, copy failure, schema pre-check classification (v≤22 → Ok, v>22 →
  Downgrade, bad magic → Corrupt), IO-error mapping, backup/restore.
- Full assemble of `:app` on `pr/db-rename` succeeds.
- Manual/emulator check: install a pre-rename build, note data, install the new build, confirm
  data present under `inkleaf.db` and `komga-reader.db` gone.
- Manual/emulator check: simulate a failed copy → one-time notification appears at startup, old
  file still present, app otherwise works.
- Manual/emulator check: wrong-version (newer) `inkleaf.db` → forced-choice dialog; "clear database"
  leaves `inkleaf.db.bak-*` on disk and starts a fresh seeded db; "close app" exits.
- Manual/emulator check: corrupt `inkleaf.db` with a scheduled backup present → restored; without
  backup → error dialog. IO error (e.g. disk full) → dialog names the cause.
