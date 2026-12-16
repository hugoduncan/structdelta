# Plan: Form identity and naming in diff output

## Approach

Three code changes in `src/structdelta/core.clj`, then test/doc work.

1. Conversion keeps metadata (design concept 1, PD-03, TD-02): the
   `:meta` case of `form-value` stops stripping and emits
   `[:structdelta.core/meta <metadata-form> <annotated-form>]`; delete
   the "strip metadata" paragraph from the doc string. Everything else
   in conversion is unchanged.

2. Identity extraction (design concept 2/4, PD-01/PD-02, TD-03/04/05/
   06/08): a new private `describe-form` layer over the parsed root,
   deriving per top-level form: type (head keyword or fixed sentinel,
   with `:reader-conditional` derived from the `?`/`?@` first-child
   marker), name (recognised head set; metadata-skipping, at most one
   leading string for docstring-taking heads; non-symbol degrades to
   unnamed), doc (node `:meta` map `:doc` key, or leading string for
   `defn`/`defn-`/`defmacro` only), and location (`:row :col :end-row
   :end-col` from node metadata). Per TD-01, `top-level-forms` returns
   pairs of (converted value, description) in one traversal.

3. Namespace context (design concept 5, PD-04): a private ns-context
   function per source side producing `{:namespace ns-or-nil
   :ns-analysis plain|absent|incomplete}`; the first top-level `ns`
   list form with a plain-symbol name wins; any top-level reader-
   conditional marker without a plain-extractable ns gives
   `:incomplete`.

4. Output shape (design concept 6, PD-04): `compare-top-level-forms`
   compares only converted values (unchanged differencing) and emits
   description maps with keys `:name :type :doc :location :occurrence`,
   always present; occurrence is a per-list source-order index among
   identical unnamed forms (TD-05); the envelope gains `:before`/`:after`.
   `diff-revision-range` needs no edit — it embeds the whole result.
   Existing task-001 tests that assert raw converted values under
   `:added`/`:removed` are updated to the new entry shape in the same
   slices that change behaviour, keeping the suite green per slice.

Implementation order: three slices plus a verification/artifact slice.
Slice 1 changes conversion only (metadata visible); slice 2 adds the
description layer and the new envelope, updating all affected existing
tests; slice 3 completes the acceptance-criteria test matrix and the
doc sweep; slice 4 verifies both runtimes and updates artifacts.

## Slice 1: metadata participates in change detection

Steps:

1. Rewrite the `:meta` case of `form-value` per design concept 1 /
   TD-02: convert both parts with the same recursive rules; update the
   doc string (delete the strip note, document the sentinel and the
   accepted collision edge case alongside the existing ones). Delete
   any "metadata stripped" wording elsewhere in the namespace docs.
   Implements design concept 1; satisfies R5 internally. Requires:
   nothing. Check: `clj -M:test` green except tests that pin old
   metadata-stripping behaviour (inventory in slice 2 step 1); REPL
   check shows `(defn ^{:doc "d"} foo [] 1)` converts with the `:meta`
   sentinel visible.
2. Update any existing test that asserts stripped-metadata equality
   (grep tests for `meta`, `^:` and "stripp"). Requires: step 1.
   Check: `clj -M:test` green; `bb test` green.

## Slice 2: descriptions, namespace context, new envelope

Steps:

1. Inventory every existing test whose assertions touch the output of
   `compare-top-level-forms` or `diff-revision-range :diff` (the whole
   of `top-level-forms-extraction`, the compare-* tests, and
   `diff-revision-range-edited-clojure-file-gives-literal-diff-
   succeeds` at minimum). Record the inventory in implementation.md so
   the update is complete and auditable. Requires: nothing (read-only;
   can start before code changes). Check: inventory lists each affected
   test.

2. Implement `describe-form` per design concept 2/4: type sentinels
   (TD-04 closed set plus derived `:reader-conditional`, TD-08), the
   recognised head-symbol set with metadata-skipping name extraction
   and the malformed-vector degrades to unnamed, doc extraction (node
   meta map first; leading string only for `defn`/`defn-`/`defmacro`,
   TD-03), and location from node `:row/:col/:end-row/:end-col`.
   Degrade rather than throw on unrecognised node shapes. Requires:
   slice 1 (values stable before descriptions ride along). Check: REPL
   spot checks for `(defn foo "doc" [] 1)`, `^{:doc}` form, bare
   vector, `((fn [] 1))`, `#?(:clj ...)`, malformed `(defn ([x] x))`.

3. Implement the namespace-context function per design concept 5 /
   TD-07: first top-level `ns` with plain-symbol name → `:plain`; no
   ns but a reader-conditional marker (`?` or `?@`) → `:incomplete`;
   otherwise `:absent`; candidate `ns` with non-symbol name → nil +
   `:incomplete`. Requires: step 2 (same marker helper). Check: REPL
   spot checks on the four status paths.

4. Rewire `top-level-forms` to pairs (TD-01) and `compare-top-level-
   forms` to return `{:before {...} :after {...} :added [...] :removed
   [...]}` with description entries per design concept 6; occurrence
   labelling per TD-05 (per output list, source order, among identical
   unnamed forms — compare converted values plus name/type). Update
   doc strings. Keep `{:error msg}` convention untouched. Requires:
   steps 1–3. Check: `clj -M:test` shows only the slice-2 step-1
   inventory tests failing (old-shape assertions).

5. Update every inventoried test to the new entry shape and add the
   acceptance tests for rows verified by this slice alone: named defn
   add/remove carries name/type/doc/line-range and no full text (R1,
   R2, R4); body-only edit gives removal+addition with equal
   descriptive fields (R5, R7); doc-string-only and metadata-only
   edits report both directions (R5); reformatting-only moves no
   changes (Q2); unnamed vector forms get distinct occurrence labels
   and repeated identical ones are distinguished (R1, Q5);
   redefinitions all reported (R1); a recognised head beyond defn/def
   is named (R1, R2, Q4); non-symbol head reports `:unknown-head`,
   never named (R2); `.cljc` reader-conditional ns gives absent +
   `:incomplete` (R3, Q6); file without ns reports `:absent`; line
   ranges on multi-line forms match source; repeated calls give equal
   values including ordering (R7); invalid source keeps the existing
   convention (R6). Requires: step 4. Check: `clj -M:test` green;
   `bb test` green.

## Slice 3: diff-revision-range coverage and doc sweep

Steps:

1. Add/extend `diff-revision-range` tests: same form name in two files
   is distinguished by the enclosing entry's `:path`, not by fields in
   descriptions (R3, R6); the existing literal-diff test already updated
   in slice 2 confirms the propagated shape (R6 note). Requires:
   slice 2. Check: `clj -M:test` green.

2. Sweep user-facing text per simplified technical English: `core.clj`
   namespace and function doc strings describing the output shape,
   README's diff-output description if it shows raw forms,
   docs/architecture.md — move "Form identity and matching rules" out
   of Deferred decisions to record the promoted labelling decision
   (PD-01), naming cross-revision matching as remaining follow-on.
   Requires: slice 2 step 4 (shape fixed). Check: grep for stale
   wording ("metadata is stripped", raw-form examples under
   `:added`/`:removed`) finds nothing.

## Slice 4: dual-runtime verification and artifacts

Steps:

1. Run `clj -M:test` and `bb test`; both green (dual-runtime
   constraint). Requires: slices 1–3. Check: exit status 0 for both.
2. Update `steps.md` checkboxes and `implementation.md`; commit.

## Review coverage (plan → acceptance criteria)

- Named defn entry / doc shown / line ranges on multi-line forms:
  slice 2 step 5. Body-only edit, doc-only edit, metadata-only edit,
  reformatting-only: slice 2 steps 1–2 (slice 1 change) + slice 2
  step 5 tests. Unnamed occurrence labels / repeated unnamed forms:
  slice 2 step 5. Redefinitions: slice 2 step 5. Recognised head
  beyond defn/def: slice 2 steps 2 and 5. No ns form: slice 2 step 5.
  Two files same name via `:path`: slice 3 step 1. Non-symbol head:
  slice 2 steps 2 and 5. `.cljc` reader-conditional ns: slice 2 steps
  3 and 5. Repeated-call determinism incl. ordering (R7/QA5): slice 2
  step 5. Invalid source convention (R6): existing tests kept green by
  slice 1 plus slice 2 step 4's no-change-to-error-path rule.
- Design decisions: concept 1 → slice 1; concepts 2/4 → slice 2 steps
  2, 5; concept 3 (pairs) → slice 2 step 4 (TD-01); concept 5 → slice
  2 steps 3, 5; concept 6 envelope and always-present keys → slice 2
  steps 4–5. PD-01..PD-04 map via the same slices; TD-03..TD-08 are
  applied in slice 2 as named above.

Not covered beyond the above: nothing new; follow-on work (cross-
revision matching, conditional naming, EDN schema) is explicitly not
implemented, per design.

## Decisions made in this plan

- Four slices rather than one monolith: conversion change first keeps
  metadata-in-detection independently verifiable before descriptions
  ride along on top of it.
- All existing-shape test updates land inside the slice that changes
  the shape (slices 1–2), so the suite is green after each slice; no
  branch carries a red suite.
- No new namespace: everything lives in `structdelta.core`'s existing
  private layer, per TD-01's single-traversal choice.
- Architecture.md deferral update is planned as doc work (slice 3),
  not a separate step outside the task.