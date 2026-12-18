# Plan: unified entries for updated top-level forms

## Approach

Two code slices, then a documentation slice. All code changes are
additive except the deliberate supersession of task 009's
removal+addition reporting for uniquely paired forms (required by R3;
the pinning tests are updated, not worked around).

1. Core pairing (`structdelta.core`, D1–D5, D7). One private helper
   in `core.clj` — call it `pair-updated` per D5's sketch — that takes
   the two excess-computed description lists and returns
   `[updated pairs-to-remove]`:

   - Group by identity key `[name type]`, excluding entries with
     `name` nil (R4, T-Q2). Named entries reach this point already
     carrying `:occurrence nil` from `label-occurrences` (per corrected
     D1); the helper works on description maps only.
   - A key with exactly one removed and one added candidate pairs;
     every other key (no counterpart, or ≥2 candidates on either side)
     leaves all its entries unpaired. Position, order, value similarity
     and doc equality are never consulted (R4).
   - Unified entry shape per D3: `{:name :type :before {:doc :location}
     :after {:doc :location}}`, always-present keys, no form text
     (PD-04); `:occurrence` is not carried on unified entries because a
     paired named entry's occurrence is nil by construction.

   Wire it into `compare-top-level-forms` between excess computation
   and result assembly (D5): compute `:added`/`:removed` as today, run
   pairing on their description maps, move paired entries out of both
   lists, and add `:updated` to the per-file envelope — always present,
   empty vector when no pairs (D2). Parse errors short-circuit before
   any pairing (failure semantics), so `parse-or-error` is untouched.

   Ordering (D4): sort `:updated` by `[before :location :start-row
   before :location :start-col name type]`; the nested locations make
   this a deterministic total order with no hash or clock dependence
   (R5). `:added`/`:removed` keep today's source order.

   Fail closed (D5): any unexpected map shape in pairing degrades that
   entry to unpaired; no new exception paths.

2. Text renderer (`structdelta.text`, D6). `render-code-entry` gains a
   `~ marker` section for `:updated` entries, positioned per D6
   (between the existing sections), one line each:

   ```
     ~ foo :defn old lines 10–14 → after lines 10–15
   ```

   using the existing `form-line`/range-text machinery for both sides.
   The renderer reads only the unified entry's own fields — identity is
   never re-derived (task 010 contract). Missing or foreign `:updated`
   renders nothing extra; a present one with an unexpected shape falls
   back to the existing total-on-anything rule, never throws.

3. Documentation (R6 + design-steps follow-up). `docs/architecture.md`:
   promote "Cross-revision form matching" from Deferred decisions to a
   decided section for the within-file case (unique `[name type]`
   pairing, unnamed excluded, redefinitions unpaired); name cross-file
   and rename detection as still deferred; amend the PD-03-derived
   sentence in "Form identity and labelling". In `core.clj`: update the
   `compare-top-level-forms` docstring and the public-API summary to
   describe the always-present `:updated` key, that paired entries move
   out of `:added`/`:removed`, and the D3 entry shape.

## Verification obligations

Suite green on both runtimes (`clj -M:test` and `bb test`) after every
code slice. Individual test cases are required by acceptance criteria,
so they are named in steps.md rather than left to implementation:

- body-only edit → one `:updated`, not removal + addition (R1, R3);
- doc-only and metadata-only edits → unified with per-side docs (PD-03);
- pure add/remove unchanged field-for-field (R2);
- unnamed vector stays unpaired (T-Q2, PD-01);
- redefinition `defn foo` → `defn foo` stays unpaired deterministically;
  identical sources and line-shifting-only reformatting report no
  changes (existing contracts);
- unparseable side → `{:error msg}`, no pairing attempted;
- `diff-revision-range` inherits: edited named form appears as one
  unified entry in the file's `:diff`;
- text renders one `~` updated line from a fixture result containing a
  unified entry; renderer never re-derives identity; missing/foreign
  `:updated` degrades to today's output;
- equal-value determinism: same inputs twice give equal results
  including all orderings.

Update, not work around, the task 009 tests that pin "one body-only
edit to a named defn" (or one doc/metadata edit) as removal + addition,
and any text tests assuming every change lands in `:added`/`:removed`.

## Coverage check

- R1/R3/PD-04 → slice 1; R2 → slice 1 (unchanged-paths tests);
  R4/T-Q2 → slice 1; R5/D4 → slice 1 ordering tests, both runtimes in
  every slice; failure semantics → slice 1 (parse-error test);
  D6/consumer row → slice 2; `diff-revision-range` row → slice 1
  integration test (D7 needs no code change — asserted via existing
  inheritance); R6 → slice 3. No acceptance criterion is unowned.

## Risks and assumptions

- Existing pins on the old reporting will fail mid-slice-1; updating
  them in the same step keeps every committed state green.
- The D4 sort key uses nested `:location` values; both locations are
  always present on unified entries (D3), so no nil-comparison edge.
- Assumption: `bb test` is available for the determinism/runtime rows
  where Babashka runs; same convention as tasks 009–012.

## Not covered by this plan

- Rename detection, cross-file matching (out of scope per T-Q1/T-Q3).
- The missing decision files: the task protocol requires
  `project-decisions.md` and `task-decisions.md` before execution; they
  do not yet exist in the task directory. Flagged to the user — either
  create them at design promotion or accept creation as slice 0.