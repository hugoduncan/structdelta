# Requirements: Form identity and naming in diff output

## Purpose

The structural diff currently reports whole form values under
`:added` and `:removed`. As a user of structdelta, I need to know, for
each changed top-level form:

- the namespace it appears in;
- its name, where one exists (for example `foo` from `(defn foo ...)`);
- its type (`defn`, `def`, `ns`, ...), and a clear signal when the
  form is unnamed;
- its doc string, where one is present;
- the source line range the form occupies.

This task designs and implements form identity: a stable, deterministic
per-file label for each top-level form, so output entries can carry
names, type, doc and source location instead of full form text (ruling
Q3). "Identity" here means per-file labelling only; cross-revision
form matching (updated/renamed detection) remains out of scope. It
resolves the deferred "Form identity and matching rules" decision
listed in docs/architecture.md, as far as labelling goes.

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

### Human rulings recorded (requirements review + question-file answers)

The following were asked of the human owner and answered on
2026-12-15; they are binding for design. Q1–Q7 were answered directly;
the five numbered answers at the end came from answering
requirements-questions.md during the first requirements review:

- Q1: doc strings are content, not a special case — any metadata edit
  (doc or otherwise) reports as a form change (one removal + one
  addition). See R5; this supersedes the initial framing of the question
  which assumed a metadata-stripping pipeline.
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
- QA1 (R4 vs R5): keep the dedicated doc descriptive field; only output
  extracts it (leading string child or `^{:doc}`), change detection
  stays uniform.
- QA2: entries with identical descriptive fields after a change are an
  accepted outcome; no content fingerprint.
- QA3: cross-file distinguishability comes from the enclosing per-file
  entry's `:path`; form descriptions carry no file identity.
- QA4: non-plainly-extractable `ns` (reader conditionals) reports absent
  namespace plus incomplete-analysis marker; Q6 stands.
- QA5: R7 relaxed to equal-value determinism including contract order;
  byte-level identity dropped.
- QA6 (occurrence labels): weak option — unique within one output list,
  source-order index among identical unnamed forms; no cross-version
  correlation promise, so line-position-derived labels are ruled out
  (they would collide with Q2).
- QA7 (reader conditionals): degrade to unnamed. Q6's exclusion extends
  from `ns` to naming through top-level reader conditionals; the project
  requirement on preserving reader conditionals is satisfied at parsing
  level, and the naming gap is a documented known limitation for a
  future fidelity task.

The findings from both review passes were applied: F1–F10 in commit
8376a85 (purpose wording, per-side namespace placement, identity scope
statement, conversion-filtering wording, unknown-head clause,
outcome-not-mechanism phrasing, schema encoding left to design, R6 note
on `diff-revision-range` shape change, enumerable degrade rule,
terminology alignment), plus the second pass's eight findings in this
revision (namespace listed inside R4; `:reader-macro`/`:meta` type
representations and metadata-intervening name-argument handling made
explicit in failure semantics; QA6/QA7 label basis recorded). The
second-pass "byte identical" and Purpose-hedge findings were already
resolved by 8376a85.

### Naming and identity

- R1. Every top-level form is given a deterministic per-file label that
  is derived only from the parsed source text (no evaluation). The
  rules for naming must be documented as a project decision. At minimum:
  - Any list form whose head symbol is in the recognised definition-like
    set and which carries a name argument (for example `(defn foo ...)`
    or `(def bar ...)`) is named by that symbol (Q4 ruling).
  - A form with no derivable name (for example a bare vector, or a call
    expression) is identified as unnamed; each occurrence of an unnamed
    form carries a distinct label derived deterministically from the
    source (Q5 ruling), so identical unnamed forms are individually
    identifiable in output. The label basis is fixed by question-file
    answer QA6: a source-order index among identical unnamed forms,
    unique within one output list (weak option — no cross-version
    correlation promised). It is per source string and NOT stable across
    edits that insert or remove other forms. A definition wrapped in a
    top-level reader conditional degrades to unnamed per the failure
    semantics; naming through conditionals is out of scope (QA7 ruling).
  - Names that occur more than once at top level (redefinitions) are
    all reported; identity rules need not resolve which one "wins".
- R2. Form type is reported for every form: the leading symbol of a
  list form (`defn`, `def`, `ns`, ...), or an explicit representation
  for non-list forms (vector, map, set, literal). A list form whose head
  is not a symbol (for example `((fn [] 1))`) gets an explicit
  unknown-head type representation; it is never misreported as named.
- R3. The namespace context of each form is the name declared by the
  file's `(ns ...)` form (per-file; Q6 ruling). Files with no `ns` form,
  or whose `ns` cannot be plainly extracted (for example reader
  conditionals in `.cljc`, excluded from fidelity work by Q6), have no
  namespace; this must be reported explicitly — as an absent namespace
  plus a marked-incomplete-analysis signal for that file — not omitted
  silently. Namespace is reported per side of the comparison (the before
  and after sources each carry their own ns name, so an `ns` rename is
  visible).

### Descriptive data per changed form

- R4. Each changed (added or removed) top-level form entry in the diff
  output carries: name (when derivable), type, doc string where one is
  present, source line range (start row/col through end row/col as they
  appear in the file being analysed), and the per-file namespace context
  from R3. Line ranges are display-only:
  they never feed change detection (Q2 ruling). Entries do NOT carry
  full form text (Q3 ruling). The doc field is output-level descriptive
  data only, extracted by two fixed conventions: a leading string child
  of a named definition form, or `^{:doc}` metadata. It never feeds
  identity. A missing doc string is reported as absent, never silently
  dropped. Entries are names-and-locations, not content dumps: when two
  edits produce removal/addition entries with identical descriptive
  fields (for example a same-line-count body edit), that outcome is
  explicitly accepted; no content fingerprint is added (question-file
  answer 2).
- R5. Metadata is part of the form, like any other content. Change
  detection must treat metadata uniformly: an `^{:doc "..."}` edit is a
  content change reported exactly like a code edit (one removal + one
  addition), and nested metadata follows the same rule as top-level
  metadata. A leading string docstring — `(defn foo "doc" [] 1)` — is
  already an ordinary child node and needs no special handling. There
  are no doc-specific rules for change detection; the obligation is an
  outcome: whatever survives conversion filtering (whitespace, comments,
  reader-discarded forms — per task 001's existing filters) is part of a
  form's change identity. (Configurable metadata *treatment* — e.g.
  ignoring metadata by option — remains out of scope, per the project
  requirements' deferral.)

### Compatibility and determinism

- R6. Existing behaviour is preserved unless a decision in this task
  supersedes it: parsing rules (task 001), error conventions, and the
  guarantee that structdelta never loads or evaluates analysed code.
  Note that `diff-revision-range`'s output shape changes too, because it
  embeds `compare-top-level-forms` results under each Clojure entry's
  `:diff` key; callers of both functions see the new entry shape.
- R7. Results are deterministic: identical inputs always produce equal
  values, including collection ordering where ordering is part of the
  contract (source order for `:added`/`:removed`). Byte-level identity
  of printed output is NOT required (question-file answer 5); tests
  compare values, not serialised bytes.

## Competing requirements requiring trade-offs

Resolved by the human rulings above:

- Information richness versus churn: ruled — all parsed content,
  including metadata, participates in change detection (Q1, R5); line
  ranges do not (Q2). Reformatting that only moves line numbers or adds
  comments therefore still reports no form changes.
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

Required content per entry: the descriptive fields named in R4 (name
where derivable, type, doc where present, source line range) plus the
per-file namespace context from R3. The exact encoding — map keys,
nesting of the line range, how absent namespace/unnamed state is
encoded — is a design decision (the public EDN schema remains deferred
to its own future task; docs/architecture.md). The output table below
describes content, not schema:

| Output | Type | Cardinality | Depth | Notes |
|---|---|---|---|---|
| added entries | vector of form descriptions | 0..n | shallow map incl. source location | source order |
| removed entries | vector of form descriptions | 0..n | shallow map incl. source location | source order |
| error value | `{:error msg}` | at most 1 | — | existing convention |

`compare-top-level-forms` takes two source strings and carries no file
identity; in `diff-revision-range`, per-file context is already provided
by the enclosing entry (`:path`) nesting each `:diff`. Form-description
entries do not carry file identity.

## Failure semantics

- Invalid source: unchanged from task 001 — explicit failure value
  naming the failing input. No new failure modes are invented.
- Forms that cannot be named or typed are not failures: they are valid
  unnamed/typed-as-such entries (R1, R2). Top-level `:reader-macro` and
  `:meta` nodes get an explicit type representation of their own (not a
  silent fall-through), and the name argument of a definition is read
  from the form's structure with any intervening metadata accounted for.
- A file with no `ns` form, or whose `ns` cannot be plainly extracted,
  is not a failure: namespace is reported as absent (R3).

## Failure handling

- Defensive checks: only the two input strings need validation (parse
  failures already handled). Identity extraction operates on parsed
  rewrite-clj nodes; naming and typing enumerate the node tags they
  understand, and any other node shape degrades to "unnamed" rather than
  throw.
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
| Doc string shown in entry | an added/removed defn with a doc (leading or `^{:doc}`) shows its doc in the entry; absence of doc is reported as absent, never silently dropped | R4 |
| Same file with one body-only edit to a named defn | change reported as removal+addition; descriptive fields otherwise equal | R5, R7 |
| Doc-string-only edit (leading string) | reported as one removal and one addition, each entry showing its own doc (both directions) | R5 |
| Metadata-only edit (`^{:...}` on any form) | reported as a content change, same as code | R5 |
| Reformatting that only moves line numbers | no form changes reported | Q2 ruling |
| Unnamed form (bare vector) changed | entry marked unnamed with a distinct occurrence label; repeated identical unnamed forms distinguished | R1, Q5 |
| Redefinition of the same name | all occurrences reported with their names | R1 |
| Recognised definition-like head (beyond `defn`/`def`) named per its argument | entry carries name and type = head symbol | R1, R2, Q4 |
| File without `ns` form | namespace reported absent | R3 |
| Same form name in two different files (`diff-revision-range`) | entries distinguishable by the enclosing per-file entry's `:path`, not by fields inside the form descriptions | R3, R6 |
| List form with non-symbol head (e.g. `((fn [] 1))`) changed | reported as unnamed/unknown-head type; never misreported as named | R2 |
| `.cljc` with reader-conditional `ns` | namespace reported absent and analysis marked incomplete for the file | R3, Q6 |
| Line ranges on multi-line forms | start row/col and end row/col match source | R4 |
| Identical sources (repeated calls) | equal results, including collection ordering per contract | R7 |
| Invalid source | existing error convention preserved | R6 |

## Complexity and risks

Inherent complexity:

- Naming Clojure forms is convention-bound (macros like `defmacro`,
  aliasing via `declare`, `def` variants such as `defonce`, data-driven
  defs). The rule set must be fixed and documented; the boundary cases
  are inherent, not accidental.

Incidental complexity to avoid:

- Building a general form-matching engine before it is asked for.
- Reformatting or rewriting the conversion pipeline beyond what keeping
  metadata requires.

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
(form identity/naming scheme, recognised head-symbol set, output entry
schema) in the Systura model, promoting the deferred "Form identity and
matching rules" architecture decision.