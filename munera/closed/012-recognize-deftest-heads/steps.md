# Steps: recognise `deftest` as a named definition head

> Slice 1 items below record the original docstring-head approach and
> were superseded by PD-06/TD-11 (2026-12-17): the ruling pass section
> at the bottom is authoritative — `deftest` is a plain definition head
> that claims no string doc.

## Slice 0: decision records (before execution)

- [x] Create `project-decisions.md`: record extension of PD-02's
      closed set to include `deftest`, with the D1 Midje rationale;
      reference (do not restate) the scope decisions in requirements.md
- [x] Create `task-decisions.md`: record task-internal execution
      choices; reference (do not restate) the owner's scope decisions
      (D1/D2) already in requirements.md

## Slice 1: extend head set and verify

- [x] Add `deftest` to `docstring-definition-heads` in
      `src/structdelta/core.clj` (`'#{defn defn- defmacro}` →
      `'#{defn defn- defmacro deftest}`)
- [x] Verify existing suite passes after the set change (AC4):
      `clj -M:test` green
- [x] Add AC1 test: `(deftest foo "doc" body)` produces name `foo`,
      type `:deftest`, doc `"doc"`
- [x] Add AC2 tests: doc precedence for `deftest` — post-name string
      wins over `^{:doc}`; leading string wins over a pre-name
      `^{:doc}` (TD-10); at least
      one competing candidate per source tested
- [x] Add AC3 tests: `(deftest [a b] ...)` and `(deftest "x" ...)`
      degrade to unnamed with no doc claimed
- [x] Full suite green under both runtimes: `clj -M:test` and `bb test`

## Slice 2: documentation and artifact refinement

- [x] Update `docs/architecture.md`: add `deftest` to the recognised
      docstring-taking head list with Midje rationale (AC5, R3)
- [x] Refine `project-decisions.md` and `task-decisions.md` if slice
      1–2 discoveries warrant it; update `implementation.md`, commit
## Follow-up (discovered in slice 1, resolved by owner ruling)

- [x] Owner ruling: TD-09 wording says `^{:doc}` wins over a legacy
      leading string, but code claims the leading string instead
      (pre-existing for `defn`). Fix code or fix docs/rulings.
      **Ruled 2026-12-17**: amend documents to match actual behaviour;
      keep the code. Recorded in task-decisions.md TD-10; task 009
      TD-09 amended in place with a pointer.

## Correction pass (authorised by review-task-implementation)

- [x] Add TTR-01 middle-leg test: `(deftest ^{:doc "m"} foo body)`
      claims doc `"m"` (metadata-only leg, no competing string)
- [x] Amend `docs/architecture.md` Doc bullet to state the leading-string
      precedence and re-wrap lines 36–37 (folds in CS-M1); verify no
      prose line exceeds 80 characters in that region
- [x] Re-run `clj -M:test` green with the new test included

## Ruling pass (owner reopened D1; supersedes PD-05 with PD-06)

- [x] Verify the premise empirically: clojure.test deftest has no
      docstring position (var :doc is nil); Midje defines no deftest
- [x] Reclassify `deftest` as a plain definition head: new
      `plain-definition-heads` set; `pre-name-walk` skips unclaimable
      strings for non-docstring heads (TD-11)
- [x] Re-cut the deftest test block to PD-06 semantics (strings never
      claimed; `^{:doc}` still claimed; degrade rules unchanged);
      TRR-A1 resolved by construction
- [x] Update `docs/architecture.md` Name/Doc bullets and record PD-06
      in project-decisions.md, TD-11 in task-decisions.md
- [x] Suites green under both runtimes: 190 tests / 894 assertions

## Post-review batch (authorised Advisory fixes only)

- [x] Stale task artifacts vs PD-06 (RTI-012-A1 + TTR-A2 + CS-A1):
      annotate design.md and plan.md as partly superseded by
      PD-06/TD-11; add pointer note at top of steps.md. Verified by
      grep: remaining pre-PD-06 wording inside marked-superseded
      sections only
- [x] Isolate the plain-head string-skip branch (TTR-A1): new testing
      block in core_test.clj — `(deftest ^:foo bar body)` → named,
      doc nil; `(deftest "a" "b" foo body)` → unnamed. `bb test` and
      `clojure -M:test` green: 190 tests / 896 assertions

Excluded from this batch (recorded, not actioned): CS-M1 (Mechanical —
never authorised; author states cosmetic); TS-ADVISORY-01 (duplication
confirmed but no demonstrable benefit; removing trades one framing for
another). Documentation report: no findings.
