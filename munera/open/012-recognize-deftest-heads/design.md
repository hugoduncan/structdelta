# Design: recognise `deftest` as a named definition head

> **Superseded by PD-06/TD-11 (2026-12-17).** The original D1 premise
> was invalidated: clojure.test's `deftest` has no docstring position
> and Midje defines no deftest. The implemented design classifies
> `deftest` as a **plain definition head** (`plain-definition-heads`):
> it is named, strings anywhere are tolerated but never claimed, and
> only pre-name `^{:doc}` supplies a doc. The sections below record the
> original docstring-head design for traceability; where they conflict
> with PD-06/TD-11, the ruling prevails.

## Chosen design (original — superseded)

Add `deftest` to the `docstring-definition-heads` set in
`src/structdelta/core.clj`. This is the single code change required.

The existing naming and doc-claiming machinery already routes all
`docstring-definition-heads` through:

1. **Name extraction** — first plain symbol after any metadata run.
2. **Doc claiming** — post-name string (wins), then explicit
   `^{:doc}`, then legacy leading string.

No new functions, no new paths, no schema changes.

## What changes in code

- `src/structdelta/core.clj`: change `'#{defn defn- defmacro}` to
  `'#{defn defn- defmacro deftest}` in the `docstring-definition-heads`
  definition. The `named-heads` union derives from this set, so it
  picks up `deftest` automatically.

## What does not change

- Output schema (unchanged).
- Comparison / matching logic (unchanged; naming feeds into existing
  identity labels).
- Any other head set (`value-binding-heads`, `ns`).
- Tests for existing heads (no behavioural drift expected; AC4
  regression).

## Documentation changes

- `docs/architecture.md`: add `deftest` to the docstring definition
  heads list in the "Form identity and labelling" section, with a
  brief Midje rationale.
- `munera/open/012-.../project-decisions.md`: record this as an
  extension of PD-02's closed head set.
- `munera/open/012-.../task-decisions.md`: record internal execution
  choices.

## Test changes

Add tests covering:

- AC1: `(deftest foo "doc" body)` → name `foo`, type `:deftest`,
  doc `"doc"`.
- AC2: `^{:doc}` and leading-string variants with precedence checks.
- AC3: malformed name position (`(deftest [a b] ...)` → unnamed).

Existing tests are not modified unless they intentionally relied on
unnamed `deftest` entries (AC4).

## Rejected alternatives

- Adding `deftest` to a new set or as a separate special case: rejected
  because it duplicates existing logic and violates PD-03 / task 009
  R5 (no test-specific doc logic).
- Adding other test heads (`deftest-`, etc.): out of scope per D2.