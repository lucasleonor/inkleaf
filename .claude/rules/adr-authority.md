# ADR authority: the user decides what is ADR-worthy

An Architecture Decision Record is only written **after the user explicitly approves it**.

## Rule

- When a decision looks ADR-worthy (hard to reverse, affects multiple modules, genuinely
  contested alternatives, cross-cutting convention, security/data handling), **propose it in
  the plan doc's Decisions/Open-questions section and ask the user**. Do not write the ADR
  file first.
- Only after the user says "write the ADR" (or equivalent) may an ADR file be created,
  following `docs/adr/` conventions (sequential numbering, Draft → Accepted, Mermaid for
  multi-part decisions, every rejected option recorded).
- Accepted ADRs are immutable; supersede with a new ADR linking back.

## Why

An ADR was once written unilaterally (ADR-0001's "parents are doc-only" clause) and had to be
superseded by user decision (ADR-0002). Decision authority belongs to the repo owner.
