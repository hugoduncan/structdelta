# Plan: recognise `deftest` as a named definition head

> **Partly superseded by PD-06/TD-11 (2026-12-17).** The implemented
> design uses a separate `plain-definition-heads` set; `deftest` claims
> no string doc — only pre-name `^{:doc}` supplies one. Slice 1 step 1
> and the AC1/AC2 statements below describe the original
> docstring-head approach; see project-decisions.md PD-06 and
> task-decisions.md TD-11 for the ruling that governs.

## Approach (original — partly superseded)

Two slices. The code change is one set membership edit; the rest is
tests and documentation.

Slice 1 creates the decision records, changes the head set, and adds
all acceptance tests in one pass, keeping the suite green throughout.
Slice 2 updates docs/architecture.md and refines task artifacts.

## Slice 0: decision records (before execution)

Per the Munera protocol, required files must exist before execution
begins; both were left out of the original plan (finding P-1).

1. Create `project-decisions.md` recording the extension of PD-02's
   closed docstring-head set to include `deftest`, with the D1 Midje
   rationale (referencing the scope decisions in requirements.md, not
   restating them). Requires: nothing. Check: file exists.
2. Create `task-decisions.md` recording task-internal execution
   choices; reference rather than restate the owner's scope decisions
   (D1/D2) already in requirements.md to avoid drift. Requires:
   nothing. Check: file exists.

## Slice 1: extend head set and verify

Steps:

1. Change `docstring-definition-heads` in `src/structdelta/core.clj`
   from `'#{defn defn- defmacro}` to `'#{defn defn- defmacro deftest}`.
   The `named-heads` union derives from this set, so no other code
   change is needed. Requires: slice 0 (decision records exist).
   Check: existing test suite passes (`clj -M:test`).

2. Add tests for AC1–AC3:
   - AC1: `(deftest foo "doc" body)` → name `foo`, type `:deftest`,
     doc `"doc"`.
   - AC2: doc precedence — leading string wins over `^{:doc}` when a
     pre-name `^{:doc}` coexists (TD-10); post-name
     string wins over `^{:doc}`. At least one competing candidate
     per source.
   - AC3: `(deftest [a b] ...)` and `(deftest "x" ...)` degrade to
     unnamed, no doc claimed. Requires: step 1. Check: new tests pass;
     full suite green (`clj -M:test` and `bb test`).

## Slice 2: documentation and artifact refinement

Steps:

1. Update `docs/architecture.md`: add `deftest` to the recognised
   docstring-taking head list in "Form identity and labelling", with a
   brief Midje rationale. Requires: slice 1 (behaviour confirmed).
   Check: grep confirms `deftest` appears in the head list.

2. Refine `project-decisions.md` and `task-decisions.md` if slice 1–2
   discoveries warrant it; update implementation.md. Both files were
   created in slice 0 per protocol. Requires: slice 2 step 1. Check:
   both decision files reflect the final state and are committed.

## Review coverage (plan → acceptance criteria)

- AC1 (named deftest with doc): slice 1 step 2.
- AC2 (doc precedence, competing candidates): slice 1 step 2.
- AC3 (malformed degrades to unnamed): slice 1 step 2.
- AC4 (no regression): slice 1 steps 1–2 run the full suite; existing
  tests unchanged unless a fixture intentionally relied on unnamed
  `deftest` (none expected per design).
- AC5 (docs/architecture.md updated, decisions recorded): slice 0
  (records created), slice 2 step 1 (docs), slice 2 step 2 (refine).

## Decisions made in this plan

- Two slices rather than one: the code+test change is self-contained
  and verifiable before doc work begins; docs are a separate concern
  per project convention (R3 / PD-02 documentation-level change).
- No new namespace or helper functions — single set membership edit.