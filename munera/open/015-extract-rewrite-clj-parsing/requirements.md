# Requirements — 015: Extract rewrite-clj parsing from structdelta.core

## Problem

`src/structdelta/core.clj` is 973 lines. It mixes two concerns:

1. Converting rewrite-clj syntax data into structdelta's EDN-level
   representation (parsing, node traversal, form value conversion,
   metadata/docstring extraction).
2. Diff orchestration (`compare-top-level-forms`, `diff-revision-range`,
   `diff`, entry analysis, pairing, labelling).

The rewrite-clj dependency is confined to the first concern; no other
source namespace mentions rewrite-clj. The file has grown with each
task and is now hard to scan and review as one unit.

## Purpose

Move the rewrite-clj dependent code into a new namespace so that:

- `rewrite-clj` appears in exactly one production namespace.
- `structdelta.core` keeps its role as the public library entry point
  (architecture decision: cli vs core separation).
- The diff orchestration logic can evolve without syntax-tree noise,
  and the parsing/conversion logic can be reviewed and tested on its
  own.

## Scope

In scope:

- Extraction of all rewrite-clj dependent functions from
  `structdelta.core` into a new namespace (design chooses the name;
  the task suggests a natural split along the parse boundary).
- Moving the conversion rules that are tied to the syntax tree:
  - parsing (`parse-root`, `parse-or-error`, `one-line` or its reuse);
  - node traversal helpers (`filtered-children`, reader-conditional
    detection);
  - form value conversion including the special-node rules (anonymous
    functions, tagged literals, syntax-quote, eval, metadata) — these
    are rewrite-clj node semantics;
  - description extraction (type/name/doc rules: `describe-node` and
    its supporting helpers, head-classification sets).
- Updating call sites in `structdelta.core` to use the new namespace.
- Updating tests that reach into moved privates (`#'structdelta.core/...`)
  or assert on moved keywords (e.g. `:structdelta.core/meta`,
  `:structdelta.core/fn`).

Out of scope (separate tasks if needed):

- Any change to comparison, pairing, labelling, or diff behaviour.
- Splitting the test file, or restructuring public API names.
- Renaming existing output keywords for aesthetics alone. (If the
  design decides a moved conversion keyword must rename — see the
  external-value constraint below — that rename is in scope; nothing
  else is.)

## Existing project constraints and how they affect this task

- **Architecture (docs/architecture.md):** rewrite-clj is the parsing
  layer; EDN is the external representation. Extraction must not change
  either. `structdelta.core` stays the library entry point — it may
  delegate, but must keep its current public functions
  (`compare-top-level-forms`, `changed-files-between`,
  `diff-revision-range`, `diff`).
- **Form identity and labelling rules (as recorded in
  docs/architecture.md; PD numbers are task-scoped and cited there —
  e.g. 009's PD-01/PD-02 as amended by later 009 rulings, 012's PD-06
  superseding its PD-05, 013's PD-07..PD-10; task 014 re-uses some PD
  numbers for different decisions):** these are closed rule sets that
  describe output. Moving the code that implements them must not alter
  their behaviour.
- **Systura protocol (AGENTS.md):** component creation/splitting is a
  systura-recordable decision. The new namespace becomes a modelled
  entity; record decisions in `project-decisions.md` and
  `task-decisions.md`. User ruling (2026-12-18, recorded in
  `requirements-questions.md`): create the new systura entity for the
  extracted parsing namespace even though the entities model currently
  excludes the internal analysis pipeline — designing and modelling the
  parsing seam is itself the design decision that admission rule
  anticipates. This takes precedence over the model's current
  exclusion; the model update is allowed by amended acceptance
  criterion 5.
- **Test strategy (no mocks):** tests call the real namespaces; the
  existing cognitect test-runner setup stays unchanged.
- **Simplified technical English** for docstrings and any new prose.

## Required behaviour (normal conditions)

- Every public function of `structdelta.core` keeps its current
  signature, arguments, return values, and error values
  (`{:error msg}` shapes and one-line messages).
- Parse errors surface exactly as today: parse failure becomes
  `{:error "<input-name>: <message>"}`, message on one line.
- All existing tests pass without any change to their assertions about
  output data — except where a test pins a now-moved private var or a
  moved conversion keyword's namespace (see acceptance criteria).
- The test suite and both runtimes stay green: Clojure (`clojure
  -M:test`, per the `:test` alias in deps.edn) and Babashka
  (`bb test`, the task defined in bb.edn; README documents this
  invocation). CLI smoke runs via `bb`. (`bb -A:test` is not a valid
  command here: bb.edn defines no aliases, so Babashka rejects the
  `-A` argument.)

## Lifecycle

This is a pure refactoring task within the existing build. No data
migration, no release step beyond the usual commit; git history is the
record.

## Inputs

- Source code of `structdelta.core` (one file, Clojure text, depth =
  whole repo tree as test fixture). Type: existing code; not modified
  in behaviour.
- Existing test suite (fixed set of files); must keep passing.

No streamed collections; all parsing is per-file and already eager.

## Outputs

- One or more new production namespaces containing the moved code.
  Type: Clojure source. Cardularity decided at design time (single
  namespace suggested by the user's split proposal).
- Modified `structdelta.core` without rewrite-clj usage.
- Test updates confined to var references and conversion-keyword
  namespaces where required by the move.

## Failure semantics

- Parse failures are not new failure modes; behaviour is unchanged
  (see Required behaviour). The task introduces no new error types and
  no new guarantees.
- If the extraction changes observable output, that is a defect of the
  refactor, not an acceptable degradation: fix before completion.
- No adverse runtime conditions beyond those already specified in
  earlier tasks are addressed here.

## Failure handling

- No defensive checks need adding; this task adds no new input paths.
- Existing error pass-through behaviour (parse errors → `{:error ...}`)
  is preserved as-is by moving the code, not redesigning it.

## Competing requirements / trade-offs

- **Namespace cohesion vs file size:** if a single extracted namespace
  remains large (>~600 lines), further splits are possible but risk
  churn. Resolution: one new namespace now; split later only if it
  earns its keep. (Task-level decision, recorded in
  `task-decisions.md`.)
- **Purity of the seam vs keyword churn:** the conversion keywords
  (`:structdelta.core/meta`, `:structdelta.core/fn`, ...) are internal
  values used only for change detection; converted form values never
  appear in output entries. User ruling (task creation): they may be
  renamed without affecting output. Simplify to `:structdelta/...`
  (e.g. `:structdelta/meta`, `:structdelta/fn`). The rename must keep
  the same non-collision property versus user-authored forms, and tests
  pinning the old names update accordingly.

## Maturity and criticality

structdelta is a low-maturity, single-user tool; failure consequences
are minor (wrong diff output, caught by eyeball or tests). This lowers
the bar for internal tidiness but not for behaviour preservation: the
existing test suite plus systura/pinned decisions are the contract.

## Acceptance criteria

1. `rg -l rewrite-clj src` lists exactly one production namespace, and
   it is not `structdelta.core`. (Verifies the extraction boundary.)
2. `structdelta.core` still defines all four public functions with
   unchanged arities; `rg` of the CLI and any consumer shows no source
   change needed for them to work. (Verifies architecture constraint:
   core stays the entry point.)
3. Full test suite passes on both Clojure and Babashka, with test
   edits limited to var references, conversion-keyword namespace
   changes required by the move, and the user-ruled keyword rename
   (`:structdelta.core/...` → `:structdelta/...`, recorded under "Open
   questions for the user" item 1 and commit 39be56d). (Verifies
   behaviour preservation under normal conditions.)
4. CLI smoke check produces equal results before/after for a fixed
   example repo pair, compared as parsed values per the project's
   determinism ruling (equal-value determinism; user ruling 2026-12-18:
   no byte-equality requirement anywhere). Verifies external result
   unchanged — the internal conversion keywords are not part of it.
5. The `structdelta` systura entities model gains exactly one new
   entity for the extracted parsing namespace (per the 2026-12-18 user
   ruling); no other existing entity is changed; the decisions model
   records the extraction as a decision; `project-decisions.md` and
   `task-decisions.md` exist with recorded decisions. The entity-model
   edit is verified by the Systura Entities validation checks in
   `.psi/skills/systura/systura-entities-protocol/validation.md`
   (working-definition checks on the changed paths, catalog agreement
   with the derived index) plus human semantic review of the new
   entity; the CLI's four Entities reads (`python3
   .psi/skills/systura/scripts/systura.py entities models|members|read|graph`)
   confirm placement. The decisions records are validated separately
   with `python3 .psi/skills/systura/scripts/systura.py decisions
   review validate`. (`systura.py` has no entity-validation command:
   its `decisions` scope is Decisions-only and its `entities` scope
   offers only the four reads, so a decisions-validate check cannot
   cover the entities edit.) (Verifies protocol compliance.)

## Complexity notes

- Inherent: rewrite-clj's node types force many small case branches in
  conversion; that complexity exists regardless of file layout.
- Incidental introduced by this task: none intended — the goal is to
  remove incidental complexity (one oversized namespace). Watch for a
  leaky seam: if callers need to know which functions moved, or
  private/public boundaries must widen beyond one clean parse+convert
  API, flag it rather than widening visibility ad hoc.

## Review notes

- Coverage of normal operation: ACs 1–4 cover extraction boundary,
  entry-point preservation, behaviour preservation on both runtimes,
  and external output stability.
- Lifecycle: single-pass refactor; git is the history; no data
  lifecycle.
- Adverse conditions: parse-failure path explicitly unchanged (Failure
  semantics); nothing unresolved.
- Failure-traceability: all failure requirements trace to the
  behaviour-preservation constraint on the effective output rules
  (recorded in docs/architecture.md under their task-scoped PD numbers;
  see the constraints section for provenance) and the
  architecture decision to keep EDN as external representation.
- Minimal-requirements-challenge applied: no new guarantees invented;
  the keyword-name question was resolved by user ruling — internal
  values, renamed to `:structdelta/...`, output unaffected.

## Open questions for the user

None outstanding. Resolved during task creation and review:

1. Conversion keywords are internal (change detection only, never in
   output entries). User ruled: rename to `:structdelta/...`; this is
   not an external change.
2. Systura modelling of the extracted namespace: user ruled option (b)
   — create a new entity and amend AC 5 (see
   `requirements-questions.md`, 2026-12-18).