# Device Verification Ledger

Single source of truth for **"built but not yet verified on real hardware"**. Many features ship as
"built, runtime verification device-bound (Soll)" because the crengine/MuPDF `.so` is arm64-only and
Onyx behaviour (E-Ink refresh, screensaver, hardware buttons, proprietary gestures) only exists on a
real Boox. Each such claim is individually legitimate — this ledger keeps the **sum** visible so
"built ≠ works" cannot accumulate invisibly, and so a device session has a checklist.

Target device: **Onyx Boox Go Color 7 Gen2** (arm64, colour E-Ink Kaleido). Emulator note: the
`arm_test` AVD (api-30 x86_64 with ARM translation) **can** load the arm64 crengine `.so`, so some
"arm64-only" paths are now partially verifiable off-device — see [[crengine-emulator-arm-translation]].
That covers JNI *loading/round-trips*, not real E-Ink refresh, gestures, or the Onyx system surfaces.

## Rule (`docs-match-code`)

Whenever a rule/commit adds a "device-bound open / gerätegebunden offen / noch nicht auf echter Boox
verifiziert" claim, **add or update a row here in the same change**. When a device session verifies a
row, move it to *Verified* with the date and the evidence (adb command / screenshot / logcat tag).

## Open — unverified on device

| Feature | What exactly is unverified | How to verify | Since |
|---|---|---|---|
| Wide-panel novel settings sheet | Per-bookmark marker style + colour (`EinkColorPicker`), `EinkSliderRow` typography controls, floating-card expanded sheet — the redesigned layout renders/behaves correctly on the 7" panel. Word-tap bookmark set/marker itself **was** verified on Boox 2026-06-16 (only this redesign is open). | Open a novel (crengine), open the bottom sheet → Bookmarks tab; set a word bookmark, change its colour/marker, confirm the marker draws in the chosen style/colour. `arm_test` covers the JNI; the E-Ink look needs the device. | 2026-06-16 |
| Novel reader bottom-sheet swipe | The upward swipe-to-open gesture + peek bar + scrim, and crengine novel reflow, on real E-Ink (instant open/close, no ghosting). | Novel reader → swipe up from bottom edge; verify peek→expanded is instant on E-Ink and page taps still page. | 2026-06-15 |
| Whole-file comic/webtoon mode dispatch | A local/downloaded (whole-file) comic or webtoon opens in the **resolved** viewer (MuPDF render + panel detection on rendered pages), not always paged. Unit + `arm_test` cover the dispatch; final render/panel correctness is arm64 MuPDF/crengine. | Download a comic + a webtoon, open offline; confirm comic → guided/paged and webtoon → strip, panels detected on rendered pages. | 2026-06-17 |
| External book "Open with" handler | (1) The app is actually listed as a handler for `.epub/.cbz/.cbr/.pdf` in the **Boox file manager**; (2) an EPUB opens ephemerally (crengine `.so`, arm64). Build + unit + DAO androidTest green. | On Boox, long-press a book file → "Open with" → pick InkLeaf; verify EPUB opens and (per setting) import/read-only/ask prompt works. | 2026-06-15 |
| Offline collections full E2E | With Wi-Fi off and a collection containing downloads: collection detail shows only locally-available members, mixed-source sources hide only their unreachable members. Build + unit green, Hilt graph OK on Boox. | On Boox: download members of a collection, turn Wi-Fi off, open the collection; verify only downloaded members show and the offline hint appears otherwise. | 2026-06-23 |
| Screensaver orientation frame on a landscape device | The orientation setting (PORTRAIT/LANDSCAPE/AUTO) now picks a fit frame inside the always device-sized canvas (previously a swapped canvas was silently rejected by the Onyx standby — #58). Unit tests cover the math; the on-device standby showing a centered, uncropped portrait cover in landscape is not yet seen. | On Boox in landscape: Settings → screensaver orientation = PORTRAIT, toggle fill/crop; `adb logcat -s ScreenSaverManager OnyxEinkController`; standby shows the cover centered in portrait, no crop. | 2026-12-31 |

## Verified on device (recent, for reference)

- **Screensaver / standby image** (2026-06-16, PoC + physical Boox) — `ScreenSaverManager` end-to-end
  (`adb logcat -s ScreenSaverManager OnyxEinkController`); not visually adb-capturable (Onyx standby is
  a Daydream overlay SurfaceFlinger doesn't see).
- **Hardware buttons + manual GC refresh** (2026-06-16, Boox, `adb logcat -s OnyxEinkController HwButtons`)
  — double-press shortcuts (the firmware collapses long-press to an instant tap), `RefreshMode.FULL`.
- **Novel word-bookmark tap + marker draw** (2026-06-16, Boox) — the coordinate-space + marker-rect
  fixes (`adb logcat -s cr3bridge`); only the wide-panel redesign above remains.
- **Streaming download OOM fix** (2026-06-24, Boox) — 4 parallel ~58 MB CBZ no longer OOM the ~256 MB heap.
- **Plugin `ConfigField` binary-compat** (2026-06-22, Boox) — old Kavita/Calibre APKs instantiate without
  `NoSuchMethodError`.

---

_Last full revision: 2026-07-03 (R6). Maintain per the rule above; history in git log / the dated "Ist"
entries in `.claude/rules/architecture-seams.md` + `roadmap-and-invariants.md`._
