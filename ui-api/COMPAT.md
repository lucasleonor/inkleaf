# `:ui-api` compatibility & growth rules

`:ui-api` carries the capability-surface contracts for the modular UI (region slots, shell, theme,
icon stacks). This file states how those surfaces may grow **without** breaking consumers, and when
they must be frozen. It is the UI counterpart of `plugin-api`'s ABI discipline.

## Who links `:ui-api` today

- **`:app` only** — in-process. The default renderers (`DefaultSlots`, `DeclarativeShell`, …) and the
  host build against the current source; a source-level change recompiles them.
- **External data-only UI packs (L2)** link **nothing** here — they ship a JSON `ui_pack.json`
  (`shell.navStyle` / `icons` / `theme`), parsed by `:data`/`:app`. The contract they depend on is the
  **JSON schema**, not these Kotlin types.

So there is **no external binary consumer of `:ui-api` yet**. That is exactly why the contract is not
frozen (YAGNI) — and exactly why the cheap hardening below matters: the first external **code** pack
will link these types, and by then an accidental signature break is expensive (`plugin-api` already
lived this: growing `ConfigField`'s constructor threw `NoSuchMethodError` in shipped plugin APKs
despite the integer ABI gate — the gate cannot see JVM-signature breaks).

## Growth rule (additive only)

When a surface must grow (a 9th region slot, a new `ReaderScaffoldState` capability, …):

1. **Append** the new parameter at the **end** of the primary constructor. Never insert or reorder.
2. Give it a **default** (`= null` for optional slots/capabilities, a neutral value otherwise) so
   every existing construction site keeps compiling and every existing binary caller keeps resolving.
3. **Never remove or rename** a parameter, and never drop a default. Removing = a breaking change =
   requires a freeze bump (below), not an additive edit.
4. Update `ContractGrowthGuardTest` (add the new param to the full-named construction) **and** this
   file in the **same** change (`docs-match-code`). The guard is a source-level tripwire: a
   remove/reorder/rename breaks its compilation loudly, a plain addition-without-default breaks the
   all-defaults construction assertion.

## Freeze trigger

Freeze the contract when the **first external code UI pack** (an APK that links `:ui-api` and provides
Compose renderers, not a data-only JSON pack) is introduced. Freezing means, at that point:

- add an integer ABI gate (`UiApiAbi.VERSION` / `MIN_SUPPORTED`, mirroring `PluginAbi`), and
- add `ConfigField`-style **reflection** binary-compat guards for the growth-prone surfaces
  (`UiSlotPack`, `ResolvedSlots`, `ReaderScaffoldState`, `AppShellState`) — reflection, not
  source-level, because only reflection reproduces a binary `NoSuchMethodError` against an old APK.

Until that trigger, the source-level guard + this rule are sufficient and the reflection guards would
be ceremony (nothing external links these types to break).

_Last revision: 2026-07-03 (R7)._
