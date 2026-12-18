# Task decisions — 015

## TD-015.01: Single extracted namespace, not split further

**Decision:** One new namespace (`structdelta.parse`), even if it remains
large. Split later only if evidence demands it.

**Rationale:** Requirements suggest single ns; premature splitting adds
churn without reducing cognitive load.

## TD-015.02: Minimal public seam (three functions)

**Decision:** `parse-or-error`, `top-level-forms`, and `ns-context` are
public from the new namespace. Everything else stays private. User
ruling 2026-12-18 confirms this rule: any function core needs after the
extraction must be public in `structdelta.parse`.

**Rationale:** No consumer outside core needs intermediate functions;
widening visibility would leak parsing concerns into orchestration.
`ns-context` is public because `compare-top-level-forms` calls it
directly (core lines 680–681); keeping it private while moving its
implementation to the parse namespace would break the call graph or
force rewrite-clj helpers back into core, defeating the extraction.
(Revised from two to three functions after design review flagged the
inconsistency — see TD-015.04.)

## TD-015.04: `ns-context` is a public seam function (resolves review finding)

**Decision:** Add `ns-context` as a third public function in
`structdelta.parse`, alongside `parse-or-error` and `top-level-forms`.

**User ruling (2026-12-18):** Make `ns-context`, and anything else
needed by core, a public function in the parse namespace. Verified
against the call graph: core's only remaining dependency on moving
code beyond the three seam functions is `one-line` (lines 760, 889),
which TD-015.03 duplicates rather than exports — consistent with the
ruling, since duplication avoids adding a public function at all. No
other function from the move list is called outside the moving set.

**Context:** Design review found that the original design listed
`ns-context` as private but declared only two public functions, while
core's `compare-top-level-forms` calls `ns-context` directly at lines
680–681. The seam contract was inconsistent with the actual call graph.

**Alternatives considered and rejected:**
- Return ns-context alongside `top-level-forms`' payload: rejected —
  changes the shape of an existing return value, adds coupling between
  two independent reads, and forces callers to destructure a combined
  result when they only need one half.
- Keep `ns-context` in core: rejected — it uses `filtered-children`,
  `token-sexpr`, `node/tag`, `pre-name-walk`, and
  `top-level-reader-conditional?`, all rewrite-clj helpers that must
  move; keeping it in core would retain rewrite-clj requires there,
  violating AC 1.

**Rationale:** Making `ns-context` public is the minimal change that
preserves the call graph exactly. It adds one function to the seam
surface but keeps the return shape unchanged and avoids coupling. The
seam is still minimal: three functions, each mapping to one concern
(parse, extract forms, read ns context).

## TD-015.05: Preserve the raw-root return shape (no `{:root ...}` envelope)

**Decision:** `parse-or-error` returns the raw rewrite-clj root node
directly on success, or `{:error msg}` on failure — exactly as the
current code does. The design's earlier claim of a `{:root ...}`
envelope was a misstatement and is removed; no envelope is introduced.

**Context:** Design review found that design.md described
`parse-or-error` as returning `{:root <rewrite-clj root>}`, but the
code returns the raw root node from `parse-root` on success. Both
`top-level-forms` and `ns-context` consume that raw node directly.

**Rationale:** Task 015 is a behaviour-preserving extraction.
Introducing an envelope would change internal call sites for no gain
and risk altering behaviour, violating the requirements' behaviour-
preservation constraint. The minimal-change option (preserve the shape)
is correct. `top-level-forms` and `ns-context` argument descriptions in
design.md updated to say "the raw root node returned by
`parse-or-error` on success".

## TD-015.03: Duplicate `one-line` rather than export it

**Decision:** Keep a private `one-line` in both `structdelta.core` and
`structdelta.parse`. Do not make it public from the parse namespace.

**Rationale:** One line of logic; already accepted as duplicated with
`git.clj` (D4); widening API for it would couple orchestration to parsing.