# Requirements: recognise `deftest` as a named definition head

## Purpose

Task 009 established form identity with a closed set of recognised
head symbols (PD-02). Head sets outside core Clojure are not
recognised, so `(deftest my-test ...)` in a test namespace is reported
as an unnamed `:deftest` entry: no name is present.

Users diffing real projects need test forms to appear as named entries,
the same as definitions: name present, type `:deftest`, and doc claimed
where a valid one exists. This task extends head recognition to
`deftest` (and the related question of other common test heads — see
scope decisions D1/D2 below). The original purpose wording assumed a
Midje docstring-carrying deftest; verification voided that premise
(see D1) but the naming goal stands.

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

## Scope decisions (owner, 2026-12-16; D1 reopened and superseded 2026-12-17)

- D1 (SUPERSEDED by PD-06/TD-11, 2026-12-17). Original wording:
  recognise exactly `deftest` as a **docstring-taking head**, on the
  premise that "Midje's `deftest` really takes `(deftest name
  "optional docstring" ...)`, mirroring `defn`". Empirical verification
  invalidated both halves of the premise: clojure.test's deftest has no
  docstring position (the string becomes description metadata), and
  Midje defines no deftest at all. Amended ruling: `deftest` is
  recognised as a **named head that claims no string doc** — strings
  anywhere are tolerated but never claimed; only pre-name `^{:doc}`
  supplies a doc. The original shape-change goal stands: forms currently
  unnamed `:deftest` entries with a first-argument symbol become named.
  See project-decisions.md PD-06 for evidence and consequences.
- D2. Out of scope (separate tasks if wanted): other test heads such as
  `deftest-`, `letfn` test helpers, Expectation/kuadrant forms; any
  change to the output schema; cross-revision test identity/matching
  (task 009 PD-01 deferral stands).

## Requirements

### Naming and doc

- R1 (amended per PD-06). A top-level form `(deftest name ...)` where
  `name` is a plain symbol after any metadata run produces an entry with:
  - name = `name`;
  - type `:deftest` (unchanged — head keyword typing already covers it);
  - doc = explicit pre-name `^{:doc}` if present, else nil. Strings in
    the leading or post-name position are tolerated but never claimed:
    no valid string-doc form exists for this head (PD-06 evidence).
- R2. A `(deftest ...)` form whose name position is not a plain symbol
  (malformed source) degrades to unnamed, consistent with every other
  recognised head. It must never be misnamed from later children.

### Failure semantics

- No new failure modes are introduced: the change is head-set membership
  plus documentation. All existing never-throws and degrade-to-unnamed
  rules apply unchanged.
- Note (amended per PD-06): the original non-docstring-treatment worry —
  that valid Midje docstrings would be silently unclaimed — was voided
  by verification: no valid string-doc `deftest` form exists in
  clojure.test or Midje. Nothing valid is dropped; strings are tolerated
  and skipped, never silently misclaimed.

### Documentation

- R3 (amended per PD-06). PD-02 and docs/architecture.md are updated to
  list `deftest` as a recognised head — a plain definition head, per
  PD-06, not a docstring-taking head. The Systura decisions model is
  updated via extract-task-decisions after review, per project protocol.

## Inputs

- One parsed Clojure source string (existing input type). No new input
  kinds. `deftest` forms: any cardinality, arbitrary depth of nesting
  inside the form (irrelevant — only top-level head recognition).

## Outputs

- Same EDN output shape as today; no schema change. Changed entries only
  in `:name` and `:doc` fields of `:deftest` forms. Collections are
  fully realised, as they are today.

## Acceptance criteria

- AC1 (R1, amended per PD-06): a `(deftest foo "doc" body)` entry reports
  name `foo`, type `:deftest`, doc nil — the string is description
  metadata in real Clojure and is never claimed. Verifies named-head
  status under the reopened D1.
- AC2 (R1, amended per PD-06): a `(deftest ^{:doc "m"} foo ...)` form
  claims doc `"m"`; every string position (leading, post-name, with or
  without `^{:doc}`) is tested and never claims a doc. There is no
  string-doc precedence to reuse for this head; the competing-candidate
  rule applies only where strings are claimable (defn-class heads).
- AC3 (R2): `(deftest [a b] ...)` and `(deftest "x" ...)` degrade to
  unnamed `:deftest` entries, claiming no doc. Verifies the never-misnamed
  rule.
- AC4 (R1/regression): existing diff behaviour for all previously
  recognised heads and for unknown heads is unchanged — the current test
  suite passes without edits except where fixtures intentionally relied
  on unnamed `deftest` entries. Verifies no schema or behaviour drift.
- AC5 (R3): docs/architecture.md head list includes `deftest` as a plain
  definition head; project decisions record the extension with the
  PD-06 evidence-based rationale.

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