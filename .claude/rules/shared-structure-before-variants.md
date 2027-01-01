# Extract the shared structure before the Nth variant

Before an **additional variant** of an already multiply-existing building block is added — a
fourth reader, a third source, a fifth dialog, another viewer — **first check what the existing
variants share**, and whether that shared part already lives in *one* place or is scattered across
the variants as duplicates. If it is scattered, the shared layer is **extracted before** the new
variant is built — not after.

This is **planning** work, not an afterthought: whoever plans an Nth variant makes the extraction
an **explicit task in the plan** that comes *before* the new variant.

## Why

If the Nth variant is placed next to N-1 slightly different copies, they drift apart. In this
project that is not just style: tap zones, overlays and **refresh logic** wired slightly
differently four times leads to **visibly inconsistent refresh behavior** on E-Ink (ghosting,
wrong partial/full promotion). The seam architecture (`architecture-seams.md`) encapsulates the
*variability* behind interfaces — this rule complements it in the other direction: the *shared*
part likewise belongs in exactly one place.

## Approach when planning

1. **Inventory:** Which variants already exist? What do they all do the same (state, mechanics,
   lifecycle, UI scaffold)?
2. **Where does the shared part live?** In one place (good) or copied N times (debt)? Partially
   shared (one composable shared, but not the state) is also debt.
3. **Extract a thin layer — first:** a shared interface for the shared state/contract **and/or** a
   base composable/scaffold for the shared scaffold. Behavior-preserving refactor with the existing
   tests as a safety net.
4. **Then** build the new variant *on* this layer — not as a parallel line.

## Keep it proportionate (YAGNI)

The layer stays **thin**: only extract what is really shared. No speculative base class for
hypothetical future, no deep inheritance — prefer composition/delegation (see the global
`functional-programming` and `clean-code` rules, DRY + Beck's Simple Design). Three honestly
different lines are better than a forced abstraction. But the same logic N times *identically* is
duplication and gets extracted.

## Symptoms (triggers)

- "Every X screen/handler wires up Y itself."
- A VM breaks out of the shared base (own VM without a shared interface).
- Copy-pasting the (N-1)th variant as the start of the Nth.
- Shared composable, but every caller rebuilds state/lifecycle around it.

## References

Complements `architecture-seams.md` (encapsulate variability) with the opposite direction
(centralize the shared part). Belongs to [[project-komga-eink-reader]].
Reference occasion: reader chrome unification (`ReaderChromeState` +
`ReaderScaffold`) before the fourth reader (NOVEL), see plan
`docs/superpowers/plans/2026-06-07-novel-reflow-reader.md` phase 3.5.
