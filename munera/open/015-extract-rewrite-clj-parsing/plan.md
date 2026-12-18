# Plan: Extract rewrite-clj parsing from structdelta.core

## Overview

Three slices, ordered so each can be verified independently.
Slice 1 creates the new namespace and moves code; slice 2 rewires core
and updates tests; slice 3 records systura decisions.

## Slice 1: Create `structdelta.parse` and move parsing code (PD-015.01, TD-015.01–05)

Create `src/structdelta/parse.clj` with namespace alias `parse`.
Move the following functions and definitions from `structdelta.core`
(lines ~9–520):

- **Moved (private in parse):** `one-line`, `parse-root`,
  `filtered-children`, `form-value`, `top-level-reader-conditional?`,
  `token-sexpr`, `safe-sexpr`, `doc-from-map-sexpr`,
  `scan-meta-node-for-doc`, `meta-region-tail`, `read-meta-region`,
  `pre-name-walk`, `pre-name-region`, `explicit-meta-doc`,
  `post-name-docstring`, `describe-node`, `form-location`,
  `describe-top-level-forms`.
- **Moved (private data):** `tagged-literal-discriminator` (update to
  use explicit `:structdelta/tagged-literal` instead of `::tagged-literal`
  per PD-015.02), `reader-conditional-markers`, `value-binding-heads`,
  `plain-definition-heads`, `docstring-definition-heads`, `named-heads`.
- **Moved (public in parse):** `parse-or-error`, `ns-context`.
- **Newly public:** `top-level-forms` — promote from private; it wraps
  `describe-top-level-forms` and is the second seam function.

Move `rewrite-clj.node` and `rewrite-clj.parser` requires to the new
namespace. The move must be mechanical: no logic changes, only namespace
qualification of inter-references within the moved set.

**Prerequisites:** none.
**Artifacts:** `src/structdelta/parse.clj` (new).
**Constraints:** TD-015.02 (three public functions only), TD-015.03
(duplicate `one-line`, do not export), PD-015.02 (keyword rename in
discriminator set and all conversion keywords).
**Verification:** namespace compiles; `rg -l rewrite-clj src` still
shows core.clj (not yet removed) — expected at this stage.

## Slice 2: Rewire `structdelta.core`, update tests, verify both runtimes (AC 1–4)

### 2a. Rewire core

In `src/structdelta/core.clj`:

- Remove all moved functions and data definitions.
- Remove `rewrite-clj.node` and `rewrite-clj.parser` requires.
- Add `(require [structdelta.parse :as parse])`.
- Keep private `one-line` (TD-015.03 duplication).
- In `compare-top-level-forms`: replace direct calls to
  `parse-or-error`, `top-level-forms`, and `ns-context` with
  `parse/parse-or-error`, `parse/top-level-forms`, `parse/ns-context`.

**Verification:** AC 1 — `rg -l rewrite-clj src` lists only
`structdelta.parse`. AC 2 — four public functions remain in core.

### 2b. Update test keyword references and var lookups

In `test/structdelta/core_test.clj`:

- Replace `#'structdelta.core/parse-root` → `#'structdelta.parse/parse-root`;
  replace direct calls to `structdelta.core/top-level-forms` → `structdelta.parse/top-level-forms` (public, no var dereference).
- Replace conversion keywords in assertions: `:structdelta.core/meta` →
  `:structdelta/meta`, `:structdelta.core/fn` → `:structdelta/fn`,
  `:structdelta.core/syntax-quote` → `:structdelta/syntax-quote`,
  `:structdelta.core/eval` → `:structdelta/eval`, and
  `structdelta.core/tagged-literal` → `structdelta/tagged-literal`
  in fixture source strings (lines ~603, 611, 723–735).

**Prerequisites:** Slice 1.
**Artifacts:** `src/structdelta/core.clj`, `test/structdelta/core_test.clj`.
**Verification:** AC 3 — full test suite passes on Clojure
(`clojure -M:test`) and Babashka (`bb test`). AC 4 — CLI smoke check
on the structdelta repository itself, comparing two existing commits
that contain Clojure changes (e.g. `bb diff HEAD~1 HEAD`); confirm
equal output before/after.

## Slice 3: Systura entity and decisions (AC 5, PD-015.03)

- Create `SD-parse` entity file at
  `systura/entities/structdelta/entities/SD-parse.md` following the
  existing entity template (Definition, Boundary, Identity rationale,
  Kind labels, Source locators, Relationships).
- Update `systura/entities/structdelta/entities-index.tsv` with the
  new row.
- Record extraction decision in `project-decisions.md`.
- Validate: run Systura entities validation checks and
  `systura.py decisions review validate`.

**Prerequisites:** Slice 1–2 (entity reflects delivered state).
**Artifacts:** systura entity files, `project-decisions.md`.
**Verification:** AC 5 — entities validation passes; four Entities CLI
reads confirm placement.

## Verification coverage

| Acceptance criterion | Slice(s) |
|----------------------|----------|
| AC 1 (rewrite-clj in one namespace) | 2a |
| AC 2 (core keeps four public functions) | 2a |
| AC 3 (tests pass on both runtimes) | 2b |
| AC 4 (CLI smoke equal results) | 2b |
| AC 5 (systura entity + decisions) | 3 |

## Decisions made

- **Namespace alias:** `parse` (from `[structdelta.parse :as parse]`).
- **Slice granularity:** three slices — move, rewire+test, systura.
  Slices 1–2 are coupled at the commit level (both must land together
  for tests to pass) but logically separable for review.

## Ambiguities noted (not blocking)

- **`top-level-forms` promotion:** design.md lists it as public but
  does not say whether it was previously private in core or newly created
  at the seam. Checking the source confirms it exists as a private
  function in core; the plan promotes it to public in parse and removes
  the private version from core. No ambiguity about behaviour — the
  body moves unchanged.
- **Test fixture strings with keyword names:** lines 603 and 611 of
  core_test.clj embed `structdelta.core/tagged-literal` inside source
  strings used as test input (not assertions on output). These need
  updating because the discriminator set changes, but care is needed to
  distinguish fixture-purpose keyword text from assertion-purpose
  keyword checks. Low risk — all occurrences are identifiable by grep.