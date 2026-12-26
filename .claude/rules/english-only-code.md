# English-only code

This rule applies **across the entire codebase**, with the **sole exception of localization files** (`app/src/main/kotlin/com/inkleaf/app/i18n/Strings.kt`, `app/src/main/res/values-*`, etc.).

## What must be English

- **Identifiers**: variable names, constants, properties, parameters, function/method names (including test names), class/type names, enum values, annotation targets, imported symbols, receiver references (e.g. `this@MyClass` literal in call-sites when required for disambiguation).
- **Comments and KDoc**: every explanation above, beside or below the code.
- **Assertion and log-message strings**: user-facing or diagnostic messages in assertions, logs, exceptions thrown for direct user observation, and test failure messages.
- **Back-tick test names in Kotlin**: the text inside back-ticks is part of the public test surface and therefore must be English (e.g., `fun `HTTP 200 response is parsed correctly`()`).

The rule applies **regardless of where the code originated or who wrote it**; if you touch a file for any reason, translate or rename everything in it to English before you finish the change, leaving no foreign-language word behind.

## Boy-Scout policy

Editing a file is a privilege: **before you commit your work, leave every line in the file English**. When you open a file for a bug-fix, refactor, feature or translation sweep: make **everything English**, not just the lines you touched. Exceptions are:
- local variables whose name would cause a compiler/runtime error that can’t be easily corrected (e.g. `it` in lambdas, very short loop counters).
- comments found only in vendor, generated or dependency code you are not allowed to modify (leave them untouched).
- quotes of natural text found inside strings intended for user-visible output or for external services (`Strings.kt`, etc.).

Any violation discovered later while editing the same file is grounds for a follow-up commit in the same PR/branch to clean the entire file.

## Examples of non-compliance

All of these fail code review when the boy-scout policy is enforced:

- Bad: an identifier named with a foreign word (e.g. a property named after the German word for "height")
- Bad: a foreign-language assertion message passed as the third argument of `assertEquals`/`assertTrue`
- Bad: a foreign-language sentence inside a back-tick test name
- Bad: a foreign-language `//` or KDoc comment

Describe violations in English in review comments; quote the offending text only if it is required to identify it.

## Inherited invariants

1. **Localization files** (`app/src/main/kotlin/com/inkleaf/app/i18n/*`, `app/src/main/res/values-*`) remain language-specific (e.g. German strings in de-r folders); they are **not authored by the team** and therefore **outside the scope** of this rule.
2. **User communications** remain in the target language; localization is handled through the i18n pipeline.
3. **Conversation with the user** stays in the user's language per project convention.

## Enforcement checklist (use during code review)

- [ ] `git grep -nP '[^\x00-\x7F]' -- '*.kt' ':!*i18n*'` finds no non-ASCII characters outside localization files, and a spot-check for transliterated foreign words (umlauts written as ae/oe/ue/ss) in identifiers, comments and assertion messages of the changed files comes back clean.
- [ ] All back-tick test names are English phrases.
- [ ] Compile; run the affected tests; ensure assertions, log statements, and exception messages are English.
- [ ] Run quick-start CI or local test suites that cover the files changed.

If a violation is found:
- Reject the PR and request a clean-up commit targeting the same PR/branch; the Boy-Scout clause allows no exception.
- For discovered historical violations, open a separate low-risk PR/branch branch to correct the entire file only when **that file is already being edited for other reasons**; do not embark on repository-wide sweeps outside your active changeset.
