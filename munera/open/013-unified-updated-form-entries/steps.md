# Steps: unified entries for updated top-level forms

## Slice 0: task protocol hygiene

- [x] Create `project-decisions.md` and `task-decisions.md` (required
      by the Munera protocol before execution; R7). Seed project
      decisions from design D1–D7 candidates suitable for Systura
      promotion.

## Slice 1: core pairing in structdelta.core

- [x] Add private `pair-updated` helper per D1/D5: group excess
      description maps by `[name type]`, exclude nil names (T-Q2), pair
      only 1-to-1 keys, return `[updated pairs]`; every other key stays
      unpaired; fail closed to unpaired on unexpected shapes
- [x] Wire into `compare-top-level-forms` between excess and result
      assembly per D5: move paired entries out of `:added`/`:removed`,
      add always-present `:updated` (empty vector when no pairs, D2);
      unified entry shape per D3 (`:name :type :before{:doc :location}
      :after...}`, no form text)
- [x] Sort `:updated` by `[before start-row before start-col name
      type]` per D4; confirm `:added`/`:removed` keep source order
- [x] Tests (named in plan verification obligations): body-only edit →
      one `:updated`; doc-only and metadata-only edits → per-side docs;
      pure add/remove unchanged; unnamed vector unpaired; redefinition
      unpaired deterministically; identical sources and line-shift-only
      reformatting report nothing; parse error → `{:error msg}` with no
      pairing; equal-value determinism over repeated runs
- [x] Update the task 009 tests pinning removal + addition for a single
      body/doc/metadata edit to expect one unified entry — suite green,
      both runtimes (`clj -M:test`, `bb test`)
- [x] Integration test: `diff-revision-range` over a revision pair with
      one edited named form shows the unified entry in the file's
      `:diff` (D7 inheritance; no code change expected — covered by
      the updated literal pins: edited-clojure-file, status-matrix and
      same-name-two-files tests all show unified entries)

## Slice 2: text renderer in structdelta.text

- [x] Add `~` updated-form section to `render-code-entry` per D6,
      between the existing sections; one line per `:updated` entry
      using both sides' ranges via the existing range-text helper
- [x] Degradation per D6: missing/foreign `:updated` renders nothing
      extra; unexpected shape falls back to total-on-anything rule; no
      identity re-derived by the renderer (task 010 contract)
- [x] Text test: fixture result with a unified entry renders one
      updated line and no removal/addition lines for it; update any
      existing text tests that assume every change lands in
      `:added`/`:removed`; suite green, both runtimes

- [ ] Follow-up discovered in review: `src/structdelta/core.clj` now
      exceeds the project's 800-line file limit (clojure-coding-
      standards). Extract the form-identity/naming section or a future
      matching helper into its own namespace as a separate task.

## Slice 3: documentation

- [x] `docs/architecture.md` per R6: promote "Cross-revision form
      matching" to a decided section for the within-file case (unique
      `[name type]` pairing; unnamed excluded; redefinitions unpaired);
      name cross-file and rename detection as still deferred; amend the
      PD-03-derived sentence in "Form identity and labelling"
- [x] Update `compare-top-level-forms` docstring and the public-API
      summary in `core.clj`: always-present `:updated`, paired entries
      move out of `:added`/`:removed`, D3 entry shape
- [x] Record slice decisions in `task-decisions.md`; promote durable
      ones to `project-decisions.md`; final full-suite run on both
      runtimes; append outcome notes to `implementation.md`
## Review-pass corrections (assessment batch)

- [x] Batch item 1 (Material: review-task-implementation-M1,
      task-test-review-A1 test-order sub-point, CS-01): render-code-entry
      section order now added → updated → removed per D6; docstring fixed;
      new text test pins the order with all three lists populated; clj -M:test
      and bb test green
- [x] Batch item 2 (Advisory: task-test-review-A2, TS-1): new core test
      asserts `defn foo` vs `defmacro foo` does not pair (:updated empty,
      types preserved on :removed/:added); clj -M:test and bb test green
