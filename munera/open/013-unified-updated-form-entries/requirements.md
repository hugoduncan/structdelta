# Requirements: Unified entries for updated top-level forms

## Purpose

`compare-top-level-forms` reports a changed form as one removal entry
and one addition entry. A user reading the diff must infer that the two
entries are the same form before and after. docs/requirements.md asks
for "Added, removed, updated, moved and renamed forms", and
docs/architecture.md defers "Cross-revision form matching
(updated/renamed detection)" as the remaining half of the Form identity
and matching rules decision.

This task delivers the correlation step: within one before/after file
comparison, a removed entry and an added entry that are confidently the
same form are reported as **one unified (updated) entry** instead of
two entries. This resolves the deferred architecture decision for the
within-file case.

## Context

Constraints from the wider project that shape this task:

- PD-01 (task 009): identity is per-file labelling only — name, type,
  and a weak occurrence index for unnamed forms. Occurrence labels make
  no cross-version promise. "Updated/renamed/moved detection is
  follow-on work that must define its own correlation rules on top of
  these labels." This task defines those rules; PD-01 otherwise stands.
- PD-02: the recognised head-symbol set is fixed and closed. The set is
  as amended by task 012 PD-06 (owner ruling 2026-12-17, superseding
  PD-05): `deftest` is a recognised plain definition head — test forms
  appear as named entries typed `:deftest` that claim no string doc
  (current enumeration in docs/architecture.md, "Form identity and
  labelling"). Matching may use name and type; it must not extend head
  recognition here.
- PD-03: metadata is form content. A doc-string edit is a change, so a
  paired entry with differing docs is a genuine update, not two
  unrelated entries.
- PD-04: entries carry identity and description fields only — never
  form text. This holds for unified entries too.
- Task 009's acceptance table pinned "one body-only edit to a named
  defn" as removal + addition. This task deliberately supersedes that
  reporting behaviour; the tests pinning it are updated, not worked
  around.
- Q2 ruling (task 009): line positions never affect what counts as
  changed. Location stays display-only on unified entries.
- Consumers: `diff-revision-range` embeds `compare-top-level-forms` per
  Clojure file and inherits the change automatically. The text renderer
  (`structdelta.text`, task 010) reads entry fields and must not
  re-derive identity; it needs a defined rendering for unified entries.
  The CLI convention (one error line to stderr, exit 1 for handled
  failures, per D-07) is unchanged.
- Quality requirements that bind here: deterministic results; sound
  structural change identification; explicit representation of
  uncertainty; no loading or evaluation of analysed code; identical
  behaviour on Clojure and Babashka.

## Inputs

One comparison call takes two source strings (`before`, `after`), each a
Clojure file's full text (arbitrary top-level forms, possibly empty).
Cardinality: exactly two inputs per call, depth unbounded (any number
of top-level forms). No other input sources are added.

## Outputs

The comparison result keeps its envelope (`:before`, `:after` ns
contexts) and gains the unified reporting; `:added`/`:removed` remain
for unmatched forms. Entry maps keep always-present keys with nil where
absent (task 009 convention). Full form text never appears.

## Requirements

### Behaviour under normal conditions

- R1. When a removed entry and an added entry are confidently the same
  form, the result reports them as one unified entry. The correlation
  rules — which fields must agree, how candidates are chosen when
  several could pair, and what order pairs and unpaired entries appear
  in — are a task design decision, not prescribed here.
- R2. Forms with no confident counterpart keep today's treatment:
  removals under `:removed`, additions under `:added`, unchanged field
  for field.
- R3. A unified entry carries enough information for consumers to show
  what changed descriptively — the descriptive fields from both sides
  (for example each side's doc and line range) — under the PD-04 rule
  that no form text is included. Which exact keys hold them is a design
  decision; the schema change must be additive in effect so that pure
  additions and pure removals still read as they do today. Per the owner
  ruling of 2026-12-17 (requirements review Q2), unified entries live
  under a new key on the per-file `:diff` envelope alongside unchanged
  `:added`/`:removed`, and each changed form appears exactly once in the
  result — unified pairs move out of `:added`/`:removed`. The key name is
  fixed by design, not here. Task 010's renderer contract stays true and
  unamended.
- R4. Soundness over compactness: an incorrect pairing is worse than a
  missed one. A false unified entry hides two real facts (one removal,
  one addition) behind a fabricated continuity; two separate entries
  hide nothing. When the rules cannot establish identity confidently,
  the forms stay unpaired. Per the owner ruling on T-Q2, unnamed forms
  never pair at all — their occurrence labels are weak (PD-01) and
  position or order alone cannot establish identity. This is distinct
  from task 009's Q2 ruling (line ranges display-only), which governs
  locations, not pairing. See the trade-off note below.
- R5. Determinism: identical inputs produce equal results — the same
  values under a fixed total ordering — on both runtimes, per the
  project's governing determinism ruling (task 009 QA5/answer 5; owner
  ruling of 2026-12-17 relaxing the original byte-identity wording).
  Byte-level identity of printed output is not required. Pairing and
  ordering must be total functions of the two parsed sources — never
  dependent on hash iteration, clock, or locale — so equal-value
  determinism holds across machines and runtimes.

### Failure semantics

- No new failure modes: both sides already parse under the existing
  convention; a parse failure on either side still yields `{:error msg}`
  naming the failing input, with no unified reporting attempted.
- Handled failures never surface as exceptions; unexpected internal
  errors are not promised absent (D-07, Revision 2). Any unforeseen
  shape degrades to unpaired entries rather than guessing or raising.

### Failure handling

- The only defensive checks remain input parsing (already handled).
  Matching operates on already-parsed nodes and converted values; no
  errors are passed up from matching — by R4, uncertainty resolves to
  "do not pair".

### Trade-offs requiring owner awareness

- Noise vs soundness: a conservative rule misses real updates (they
  appear as removal + addition, today's behaviour — noisy but never
  wrong); an aggressive rule pairs on weaker evidence and risks false
  continuity. R4 biases toward conservative. The exact confidence bar
  belongs to design, within R1/R4. With T-Q1/T-Q2 ruled out, the surface is
  small: named forms only, paired on name and type.

### Documentation

- R6. docs/architecture.md: the deferred "Cross-revision form matching"
  decision is promoted to a decided section covering the within-file
  case, with the remaining cross-file scope named as still deferred.
  R6 also amends the PD-03-derived sentence in the "Form identity and
  labelling" section ("Metadata and docstrings are form content: an
  edit to either is one removal plus one addition"): detection stays
  uniform per PD-03, but reporting unifies when name and type pair, so
  no governing document contradicts the delivered behaviour for
  doc-only and metadata-only edits.
- R7. The task records its decisions in project-decisions.md and
  task-decisions.md, suitable for Systura promotion per the project
  protocol.

## Resolved questions (owner rulings, 2026-12-17)

Task-local question labels T-Q1…T-Q3 avoid collision with task 009's
Q-series rulings (e.g. task 009 Q1 is "doc strings are content", task
009 Q2 is "line ranges display-only"); only inherited rulings carry a
"(task 009)" qualifier.

- T-Q1 (rename detection): a form renamed `foo` → `bar` with a similar
  body shares no name; name-based pairing cannot catch it. **Ruled: out
  of scope for this task.** Renames stay removal + addition and are
  named as follow-on work; no body-similarity machinery is built here.
- T-Q2 (unnamed forms): may changed unnamed forms ever be paired?
  **Ruled: out of scope for this task.** Unnamed forms never pair
  (weak labels, PD-01; R4).
- T-Q3 (cross-file moves/renames): correlating forms across different
  files or namespaces needs a whole-range view beyond one file's
  before/after strings. **Ruled: out of scope for this task**; separate
  future task if wanted.

With these rulings the task's correlation surface is exactly: named
forms within one file's before/after comparison, paired on name and
type with conservative rules; everything else stays unpaired.

Further rulings from the requirements review (2026-12-17), recorded in
requirements-questions.md:

- T-Q4 (determinism bar): **Ruled (a)** — R5 relaxed to equal-value
  determinism including all orderings, per task 009 QA5/answer 5. No
  byte-level identity obligation; the acceptance row was updated.
- T-Q5 (schema placement): **Ruled (a)** — unified entries live under a
  new key on the per-file `:diff` envelope alongside unchanged
  `:added`/`:removed`; each changed form appears exactly once. The key
  name is fixed by design. Task 010's renderer contract stays true and
  unamended. Reflected in R3.

## Out of scope

- Rename detection (T-Q1 ruled out 2026-12-17): renamed forms stay
  removal + addition; named as follow-on work.
- Cross-file / cross-namespace form matching and moves (T-Q3 ruled out).
- Ordering-change detection (scoped out by task 009; still open).
- Form-level diffs within a changed form.
- Versioned output schema with a version marker (R-06 deferral stands).
- Any further extension of the recognised head-symbol set beyond its
  current members (PD-02 closed; membership as amended by task 012
  PD-06 — includes `deftest`).
- Changes to non-Clojure line-range reporting.

## Acceptance criteria

Each case verified by a test.

| Input | Expected result | Verifies |
|---|---|---|
| Named `defn` with one body-only edit | One unified entry, not a removal + addition; name and type equal on both sides; each side's line range present; no form text | R1, R3, PD-04 |
| Doc-string-only edit (leading string) to a named `defn` | One unified entry showing each side's own doc | R1, R3, PD-03 |
| Metadata-only edit (`^{:...}`) on a named form | One unified entry — metadata is content | R1, PD-03 |
| Pure addition and pure removal in the same file, no shared identity | Two separate entries under the existing keys, field-for-field as today | R2 |
| Changed unnamed bare vector at one position | Reported as removal + addition; never falsely paired | R4 (T-Q2 ruling), PD-01 |
| One `defn foo` replaced by a different-body `defn foo` (redefinition) | Deterministic pairing outcome; identical inputs give identical output | R1, R5 |
| Identical sources | No changes reported; no unified entries | existing contract |
| Reformatting that only moves line numbers | No changes reported | Q2 ruling (task 009) stands |
| Either side unparseable | `{:error msg}` naming the failing input; no pairing attempted | failure semantics |
| `diff-revision-range` over a revision pair where one Clojure file has an edited named form | The file's `:diff` contains the unified entry | R2 (inheritance) |
| Text output of a result containing a unified entry | Renders as one updated-form presentation; no identity fields re-derived by the renderer | consumers context |
| Same inputs, two runs, both runtimes (Clojure and Babashka where available) | Equal results including all orderings (equal-value determinism; not byte identity) | R5 |

## Complexity and risks

Inherent complexity:

- Correlation ambiguity: multiple same-named candidates (redefinitions),
  interleaved add/remove runs, and the noise-vs-soundness trade-off are
  properties of the problem, not the code.
- The confidence bar itself is a judgement call; R4 fixes its direction
  but design must still fix its value.

Incidental complexity to avoid:

- Building a general matching engine (task 009 named this explicitly);
  correlation here serves one comparison function and should stay as a
  bounded rule set over existing labels.
- Duplicating identity logic in the text renderer — task 010's
  read-only-fields constraint applies unchanged.

Risks:

- Medium. Main risk is scope creep into similarity heuristics or
  cross-file matching. Mitigation: the owner ruled T-Q1–T-Q3 out of scope on
  2026-12-17; the correlation surface is fixed to named forms within one
  file.
- Existing tests pinning removal+addition reporting must be updated in
  step; a test that still passes on old behaviour after this task is a
  missed update, not compatibility.

## Criticality and maturity context

structdelta is a development-time analysis tool (task 009 framing):
wrong output is an annoyance, not a safety issue — but it must never be
misleading. For matching specifically the misleading case is asymmetric:
a false pair fabricates continuity and conceals two changes, while a
missed pair only duplicates information the user already had. Hence R4's
conservative bias. This criticality context is inherited from task 009;
no new owner input was sought.

## Review

- Normal operation is covered by R1–R5 and the acceptance table: happy
  paths (pairing, unpaired forms, redefinition), the untouched edges
  (identical sources, reformatting), and both consumers.
- No lifecycle requirements: this is a pure function of two inputs;
  nothing is stored or sequenced across calls. Determinism (R5) replaces
  any stateful concern.
- Adverse conditions: parse failure is specified (error convention, no
  pairing); unforeseen node shapes degrade to unpaired entries; no other
  adverse condition arises because matching reads only already-parsed
  data. Every failure-related requirement traces to the D-07 handling
  convention (handled failures return `{:error msg}` values, not
  exceptions) and quality requirement "isolation of individual
  source analysis failures".
- Minimal-requirements-challenge pass: R3 could be read as prescribing
  schema, but it deliberately fixes only the invariant (both sides'
  descriptions visible, no form text) and leaves key layout to design —
  matching how PD-04 fixed invariants rather than shapes. The former
  T-Q1–T-Q3 questions are resolved by owner ruling (2026-12-17): all three
  out of scope, so no defaults remain that could expand or shrink
  scope unruled.
