# Requirements: recognise `deftest` as a named definition head

## Purpose

Task 009 established form identity with a closed set of recognised
head symbols (PD-02). Head sets outside core Clojure are not
recognised, so `(deftest my-test ...)` in a Midje test namespace is
reported as an unnamed `:deftest` entry: no name, and any docstring is
lost from the descriptive fields.

Users diffing real projects need test forms to appear as named entries,
the same as definitions: name present, type `:deftest`, doc string
claimed where one exists. This task extends head recognition to Midje's
`deftest` (and the related question of other common test heads — see
scope decisions D1/D2 below).

## Context

- PD-02 (task 009, closed) declares the recognised head-symbol set
  "fixed, closed" and states that extending it is a documentation-level
  change, not a schema change. This task exercises exactly that escape
  hatch: no output-schema change is required or allowed.
- PD-02 explicitly excluded only `declare`, `defmethod` and incubator
  variants, with reasons; Midje test heads were never considered (task
  009 predates any test-head discussion). No ruling conflicts.
- docs/architecture.md ("Form identity and labelling") restates the
  closed set and must be updated in step.
- Current behaviour (verified in src/structdelta/core.clj): naming is
  gated by membership in `named-heads`, the union of
  `value-binding-heads`, `docstring-definition-heads` (`defn`, `defn-`,
  `defmacro`) and `ns`. Doc claiming has two paths: post-name string for
  docstring-definition heads, and leading-string/`^{:doc}` conventions.

## Scope decisions (owner, 2026-12-16)

- D1. Recognise exactly `deftest`, as a **docstring-taking head**: the
  name is the first plain symbol after any metadata, and an optional
  post-name string docstring is claimed — Midje's `deftest` really takes
  `(deftest name "optional docstring" ...)`, mirroring `defn`. This is
  the only shape change: forms currently unnamed `:deftest` entries with
  a first-argument symbol become named.
- D2. Out of scope (separate tasks if wanted): other test heads such as
  `deftest-`, `letfn` test helpers, Expectation/kuadrant forms; any
  change to the output schema; cross-revision test identity/matching
  (task 009 PD-01 deferral stands).

## Requirements

### Naming and doc

- R1. A top-level form `(deftest name ...)` where `name` is a plain
  symbol after any metadata run produces an entry with:
  - name = `name`;
  - type `:deftest` (unchanged — head keyword typing already covers it);
  - doc = the post-name string if present, else explicit `^{:doc}`,
    else a legacy leading string, under exactly the same precedence and
    degradation rules as `defn` today.
- R2. A `(deftest ...)` form whose name position is not a plain symbol
  (malformed source) degrades to unnamed, consistent with every other
  recognised head. It must never be misnamed from later children.

### Failure semantics

- No new failure modes are introduced: the change is membership plus
  documentation. All existing never-throws and degrade-to-unnamed rules
  apply unchanged.
- Objective failure to note: if `deftest` were added as a non-docstring
  head, valid Midje docstrings would be silently unclaimed (contract
  violation of R4's "absent, never silently dropped"). D1 exists to rule
  this out; it is recorded so the requirement is not relitigated in
  design.

### Documentation

- R3. PD-02 and docs/architecture.md are updated to list `deftest` as a
  recognised docstring-taking head, with the Midje rationale. The Systura
  decisions model is updated via extract-task-decisions after review,
  per project protocol.

## Inputs

- One parsed Clojure source string (existing input type). No new input
  kinds. `deftest` forms: any cardinality, arbitrary depth of nesting
  inside the form (irrelevant — only top-level head recognition).

## Outputs

- Same EDN output shape as today; no schema change. Changed entries only
  in `:name` and `:doc` fields of `:deftest` forms. Collections are
  fully realised, as they are today.

## Acceptance criteria

- AC1 (R1): a `(deftest foo "doc" body)` entry reports name `foo`, type
  `:deftest`, doc `"doc"`. Verifies R1 and the Midje-position ruling D1.
- AC2 (R1): a `(deftest foo ^{:doc "d"} ...)` or leading-string form
  claims the doc under existing precedence; tests cover each source with
  at least one competing candidate where precedence is defined. Verifies
  doc-precedence reuse of `defn` rules.
- AC3 (R2): `(deftest [a b] ...)` and `(deftest "x" ...)` degrade to
  unnamed `:deftest` entries, claiming no doc. Verifies the never-misnamed
  rule.
- AC4 (R1/regression): existing diff behaviour for all previously
  recognised heads and for unknown heads is unchanged — the current test
  suite passes without edits except where fixtures intentionally relied
  on unnamed `deftest` entries. Verifies no schema or behaviour drift.
- AC5 (R3): docs/architecture.md head list includes `deftest`; project
  decisions record the extension with rationale.

## Review

- Normal operation covered by R1/R2 plus AC1–AC3; lifecycle: no new
  lifecycle, PD-02's "documentation-level change" clause is the required
  process and R3 enforces it.
- Adverse conditions: malformed name position (R2/AC3); doc precedence
  collisions (AC2). No unresolved adverse-condition requirements.
- Complexity: inherent — the closed-set contract means every extension
  needs a ruling and doc touch-points; incidental — none expected, this
  is a membership change in one set plus docs.

## Wider project constraints

- PD-02 (closed set, extension = documentation-level): this task is that
  documented extension; it must not drift into schema changes (R1 fixes
  the output shape).
- PD-03 / R5 of task 009 (metadata is content, doc never special-cased):
  `deftest` doc claiming must use the same conventions as `defn`, with no
  test-specific logic.
- Q2/QA6/QA7 of task 009: position and reader-conditional degrade rules
  apply unchanged to `deftest`.