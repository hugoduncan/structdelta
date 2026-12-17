# Steps: recognise `deftest` as a named definition head

## Slice 0: decision records (before execution)

- [ ] Create `project-decisions.md`: record extension of PD-02's
      closed set to include `deftest`, with the D1 Midje rationale;
      reference (do not restate) the scope decisions in requirements.md
- [ ] Create `task-decisions.md`: record task-internal execution
      choices; reference (do not restate) the owner's scope decisions
      (D1/D2) already in requirements.md

## Slice 1: extend head set and verify

- [ ] Add `deftest` to `docstring-definition-heads` in
      `src/structdelta/core.clj` (`'#{defn defn- defmacro}` →
      `'#{defn defn- defmacro deftest}`)
- [ ] Verify existing suite passes after the set change (AC4):
      `clj -M:test` green
- [ ] Add AC1 test: `(deftest foo "doc" body)` produces name `foo`,
      type `:deftest`, doc `"doc"`
- [ ] Add AC2 tests: doc precedence for `deftest` — post-name string
      wins over `^{:doc}`; `^{:doc}` wins over leading string; at least
      one competing candidate per source tested
- [ ] Add AC3 tests: `(deftest [a b] ...)` and `(deftest "x" ...)`
      degrade to unnamed with no doc claimed
- [ ] Full suite green under both runtimes: `clj -M:test` and `bb test`

## Slice 2: documentation and artifact refinement

- [ ] Update `docs/architecture.md`: add `deftest` to the recognised
      docstring-taking head list with Midje rationale (AC5, R3)
- [ ] Refine `project-decisions.md` and `task-decisions.md` if slice
      1–2 discoveries warrant it; update `implementation.md`, commit