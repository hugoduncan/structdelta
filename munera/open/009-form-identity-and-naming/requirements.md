# Requirements: Form identity and naming in diff output

## Purpose

The structural diff currently reports whole form values under
`:added` and `:removed`. As a user of structdelta, I need to know, for
each changed top-level form:

- the namespace it appears in;
- its name, where one exists (for example `foo` from `(defn foo ...)`);
- its type (`defn`, `def`, `ns`, ...), and a clear signal when the
  form is unnamed;
- potentially its doc string;
- the source line range the form occupies.

This task designs and implements form identity: a stable, deterministic
way to identify each top-level form so the output can carry names and
metadata instead of (or in addition to) full form text. It resolves the
deferred "Form identity and matching rules" decision listed in
docs/architecture.md.

## Context

- Task 001 established `compare-top-level-forms`: a multiset diff over
  whole converted forms, keyed by structural equality. Its requirements
  deliberately deferred form identity: "An updated form is initially
  represented as one removal and one addition."
- docs/architecture.md still lists "Form identity and matching rules"
  under Deferred decisions. This task promotes that decision into the
  Systura model.
- Project requirements (docs/requirements.md) already require: all top
  level forms including unnamed ones; source locations in versioned EDN
  output; deterministic results; no loading or evaluation of analysed
  code.
- Current `form-value` in structdelta.core strips metadata from forms,
  so doc strings are discarded during conversion. Delivering doc
  strings requires changing the conversion pipeline, not just reading
  extra data alongside it.
- rewrite-clj node metadata already carries source positions: each top
  level form node has `{:row :col :end-row :end-col}` (verified).

## Requirements

### Human rulings recorded (requirements review)

The following were asked of the human owner and answered on
2026-12-15; they are binding for design:

- Q1: doc-aware change detection — a changed doc string IS a form
  change (one removal + one addition, each showing its own doc).
- Q2: line ranges are display-only; position never affects what counts
  as changed.
- Q3: entries REPLACE full form text — `:added`/`:removed` carry only
  the identity and descriptive fields. This deliberately supersedes
  task 001's output shape (which carried full forms); the change is
  accepted as breaking.
- Q4: broad naming — any list form `(sym name ...)` whose head symbol
  is a recognised definition-like symbol gets named; the recognised
  head-symbol set is fixed by design and documented as a project
  decision.
- Q5: each occurrence of an unnamed form needs a distinct label, so
  output can say which occurrence changed (e.g. source-order index
  among identical unnamed forms).
- Q6: namespace is per-file: the name declared by the file's `(ns ...)`
  form; absent if there is none. No per-form namespace tracking, and no
  fidelity work for reader conditionals around `ns`.
- Q7: the CLI passes through whatever the library returns; no
  CLI-specific formatting work is in scope.

### Naming and identity

- R1. Every top-level form is given a deterministic identity that is
  derived only from the parsed source text (no evaluation). The rules
  for naming must be documented as a project decision. At minimum:
  - Any list form whose head symbol is in the recognised definition-like
    set and which carries a name argument (for example `(defn foo ...)`
    or `(def bar ...)`) is named by that symbol (Q4 ruling).
  - A form with no derivable name (for example a bare vector, or a call
    expression) is identified as unnamed; each occurrence of an unnamed
    form carries a distinct label derived deterministically from the
    source (Q5 ruling), so identical unnamed forms are individually
    identifiable in output.
  - Names that occur more than once at top level (redefinitions) are
    all reported; identity rules need not resolve which one "wins".
- R2. Form type is reported for every form: the leading symbol of a
  list form (`defn`, `def`, `ns`, ...), or an explicit representation
  for non-list forms (vector, map, set, literal).
- R3. The namespace context of each form is the name declared by the
  file's `(ns ...)` form (per-file; Q6 ruling). Files with no `ns` form
  have no namespace; this must be reported explicitly, not omitted
  silently.

### Descriptive data per changed form

- R4. Each changed (added or removed) top-level form entry in the diff
  output carries: name (when derivable), type, doc string when present,
  and source line range (start row/col through end row/col as they
  appear in the file being analysed). Line ranges are display-only:
  they never feed change detection (Q2 ruling). Entries do NOT carry
  full form text (Q3 ruling).
- R5. Doc strings are extracted from metadata attached to definition
  forms (for example `^{:doc "..."}` or a leading string argument of
  `defn`). The extraction rules must be documented. Doc strings
  participate in change detection: a doc-string-only edit reports as
  one removal and one addition, each entry showing its own doc string
  (Q1 ruling). This applies consistently in both directions.

### Compatibility and determinism

- R6. Existing behaviour is preserved unless a decision in this task
  supersedes it: parsing rules (task 001), error conventions, and the
  guarantee that structdelta never loads or evaluates analysed code.
- R7. Results are deterministic: identical inputs always produce byte
  identical output, including ordering.

## Competing requirements requiring trade-offs

Resolved by the human rulings above:

- Information richness versus churn: ruled — doc strings participate in
  change detection (Q1); line ranges do not (Q2). Reformatting that
  only moves line numbers therefore still reports no form changes.
- Backward compatibility versus usefulness: ruled — replace full form
  text with identity/descriptive fields, accepting a breaking change to
  task 001's output shape (Q3). Callers who need content must re-read
  the source; this is accepted scope.

## Constraints from the wider project

- No loading or evaluation of analysed code (quality requirement):
  naming must work on parsed structure only; it must not resolve or run
  anything. Affects R1 rules design.
- Deterministic results: naming and identity schemes must never depend
  on map iteration order, gensyms, or locale. Affects R1, R7.
- rewrite-clj is the chosen parser (architecture decision): line ranges
  come from node metadata; no alternate position source may be used.
- Compatibility with Clojure and Babashka: no JVM-only APIs in new
  code paths.
- EDN is the external representation: all identity fields must be
  EDN-compatible values.

## Input and output

### Inputs

| Input | Type | Cardinality | Depth | Notes |
|---|---|---|---|---|
| before source | string of Clojure text | 1 per comparison | arbitrary nesting | may be empty or invalid |
| after source | string of Clojure text | 1 per comparison | arbitrary nesting | may be empty or invalid |

Collections are realised in full; file sizes are expected to stay small
enough that streaming is unnecessary. (If a future scale requirement
appears, that is new scope.)

### Outputs

| Output | Type | Cardinality | Depth | Notes |
|---|---|---|---|---|
| added entries | vector of form-description maps | 0..n | shallow map with nested line range | source order |
| removed entries | vector of form-description maps | 0..n | shallow map with nested line range | source order |
| error value | `{:error msg}` | at most 1 | — | existing convention |

## Failure semantics

- Invalid source: unchanged from task 001 — explicit failure value
  naming the failing input. No new failure modes are invented.
- Forms that cannot be named or typed are not failures: they are valid
  unnamed/typed-as-such entries (R1, R2).
- A file with no `ns` form is not a failure: namespace is reported as
  absent (R3).

## Failure handling

- Defensive checks: only the two input strings need validation (parse
  failures already handled). Identity extraction operates on parsed
  nodes; any unexpected node shape must degrade to "unnamed" rather
  than throw.
- Errors are values, never exceptions, per existing convention.

## Out of scope

- Detecting updated/renamed/moved forms as single changes (needs the
  identity built here, but is follow-on work — name it in design).
- Ordering-change detection.
- Form-level diffs within a changed form (this task reports whole-form
  entries).
- Namespace dependency analysis.
- Versioned output schema with revision identities (project-level R-06;
  separate future task).
- Changes to non-Clojure line-range reporting in diff-revision-range.

## Acceptance criteria

Each case verified by a test.

| Input | Expected result | Verifies |
|---|---|---|
| Named `defn` added/removed | entry carries name, type `defn`, no doc, line range of the form; no full form text | R1, R2, R4 |
| Same file with one body-only edit to a named defn | change reported as removal+addition; descriptive fields otherwise equal | R5, R7 |
| Doc-string-only edit | reported as one removal and one addition, each entry showing its own doc string (both directions) | R1, R5 |
| Reformatting that only moves line numbers | no form changes reported | Q2 ruling |
| Unnamed form (bare vector) changed | entry marked unnamed with a distinct occurrence label; repeated identical unnamed forms distinguished | R1, Q5 |
| Redefinition of the same name | all occurrences reported with their names | R1 |
| Recognised definition-ish head (beyond `defn`/`def`) named per its argument | entry carries name and type = head symbol | R1, R2, Q4 |
| File without `ns` form | namespace reported absent | R3 |
| Duplicate name across two files in a revision diff | entries distinguishable by file | R3, R7 |
| Line ranges on multi-line forms | start row/col and end row/col match source | R4 |
| Identical sources (repeated calls) | byte-identical results | R7 |
| Invalid source | existing error convention preserved | R6 |

## Complexity and risks

Inherent complexity:

- Naming Clojure forms is convention-bound (macros like `defmacro`,
  aliasing via `declare`, `def` variants such as `defonce`, data-driven
  defs). The rule set must be fixed and documented; the boundary cases
  are inherent, not accidental.

Incidental complexity to avoid:

- Building a general form-matching engine before it is asked for.
- Reformatting or rewriting the conversion pipeline beyond what doc
  strings require.

Risks:

- Medium. The main risk is scope creep into update/rename detection.
  Mitigation: name those as follow-on work in design, do not implement.

## Criticality and maturity context

structdelta is a development-time analysis tool; a wrong name or line
number is an annoyance, not a safety issue, but it must never be
misleading (a missing doc string differs from "no doc string"). Task
design should record this per the create-task skill.

## Open questions

None blocking. All trade-offs resolved by the human rulings recorded
above; design must implement them and record the resulting decisions
(form identity/naming scheme, recognised head-symbol set, doc extraction
rules, output entry schema) in the Systura model, promoting the deferred
"Form identity and matching rules" architecture decision.