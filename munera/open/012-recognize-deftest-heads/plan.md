# Plan: recognise `deftest` as a named definition head

## Approach

Two slices. The code change is one set membership edit; the rest is
tests and documentation.

Slice 1 changes the head set and adds all acceptance tests in one
pass, keeping the suite green throughout. Slice 2 updates
docs/architecture.md and task artifacts.

## Slice 1: extend head set and verify

Steps:

1. Change `docstring-definition-heads` in `src/structdelta/core.clj`
   from `'#{defn defn- defmacro}` to `'#{defn defn- defmacro deftest}`.
   The `named-heads` union derives from this set, so no other code
   change is needed. Requires: nothing. Check: existing test suite
   passes (`clj -M:test`).

2. Add tests for AC1–AC3:
   - AC1: `(deftest foo "doc" body)` → name `foo`, type `:deftest`,
     doc `"doc"`.
   - AC2: doc precedence — `^{:doc}` wins over leading string; post-
     name string wins over `^{:doc}`. At least one competing candidate
     per source.
   - AC3: `(deftest [a b] ...)` and `(deftest "x" ...)` degrade to
     unnamed, no doc claimed. Requires: step 1. Check: new tests pass;
     full suite green (`clj -M:test` and `bb test`).

## Slice 2: documentation and artifacts

Steps:

1. Update `docs/architecture.md`: add `deftest` to the recognised
   docstring-taking head list in "Form identity and labelling", with a
   brief Midje rationale. Requires: slice 1 (behaviour confirmed).
   Check: grep confirms `deftest` appears in the head list.

2. Record project-decisions.md (extension of PD-02's closed set) and
   task-decisions.md; update implementation.md. Requires: slice 2
   step 1. Check: both decision files exist and are committed.

## Review coverage (plan → acceptance criteria)

- AC1 (named deftest with doc): slice 1 step 2.
- AC2 (doc precedence, competing candidates): slice 1 step 2.
- AC3 (malformed degrades to unnamed): slice 1 step 2.
- AC4 (no regression): slice 1 steps 1–2 run the full suite; existing
  tests unchanged unless a fixture intentionally relied on unnamed
  `deftest` (none expected per design).
- AC5 (docs/architecture.md updated, decisions recorded): slice 2
  steps 1–2.

## Decisions made in this plan

- Two slices rather than one: the code+test change is self-contained
  and verifiable before doc work begins; docs are a separate concern
  per project convention (R3 / PD-02 documentation-level change).
- No new namespace or helper functions — single set membership edit.