# Task decisions: task 011

Task-internal execution decisions. Format suitable for later inclusion in
a systura model if promoted.

## TD-01 (at creation): the move is warranted; no counter-indication found

Checked before creating the task whether a specific reason forbids moving
`changed-lines-result` to `structdelta.git`:

- Task 006 chose direct git invocation in core only because `run-git` was
  private, and explicitly noted the `structdelta.git` helper alternative;
  its plan flagged the duplication for promotion once revisited. No decision
  argues core must own git invocations.
- Systura has no entity or decision placing line-range querying in the core
  module; SD-core-interface's boundary is about input/output contracts, not
  internal module placement (it explicitly excludes "Git plumbing details").
- The memories `git-pathspec-literal-prefix-for-repo-controlled-names` and
  `force-c-locale-when-classifying-git-output` are behavioural constraints
  on the query, not placement constraints; both travel with the code.

Conclusion: no reason against; the move discharges an acknowledged stopgap.

## TD-02 (at creation): task name is about behaviour, not the current var

The requirement states "provide the capability in structdelta.git" rather
than "move `changed-lines-result` verbatim". Rationale: design should be free
to reshape the interface (e.g. expose a small public function, or extend an
existing one) as long as AC1–AC4 hold. The var name is mentioned only for
traceability.
## TD-03 (design): public shape is `changed-lines-by-sha(repo-path sha-a sha-b path)`

SHAs-only inputs, mirroring the existing `changed-files-by-sha` naming and
contract convention in `structdelta.git`. The result map keys and record
fields are unchanged from today's private function. Satisfies R1 (public
shape is a design decision) without inventing revision-resolution the only
caller does not need.

## TD-04 (design): reuse private `run-git` in-namespace; no exposure

The moved function lives in `structdelta.git`, so it calls the existing
private `run-git` directly — spawn options and environment hygiene (R3/AC5)
converge on one construction point without touching `run-git`'s interface.
Two accepted internal-only differences under R2's clause: `run-git` trims
output (raw stdout never leaves the function; parsing is line-wise), and
`run-git`'s NUL-byte/missing-directory guards widen the never-throws
guarantee with synthetic exit-128 results.

## TD-05 (design): duplicate the two-line `one-line` helper rather than add a util namespace

AC5 scopes production duplication to spawn options and environment hygiene.
Core still needs its own `one-line` (used by `parse-root`,
`analyse-clojure-entry`); git.clj gets a private copy with the same
cross-reference comment pattern already accepted in core's comment. A shared
namespace is heavier churn than the duplication it removes.

## TD-06 (design): no repository-existence pre-check added to the new function

Today `changed-lines-result` surfaces git failure per file without probing
for a repository first; adding a `repo-or-error` guard would change error
text at a boundary R4 does not require changing, for no behavioural gain.
Behaviour stays: git failure → `{:error msg}` under `:lines`, isolated.

## Note (design review): TD-01 carries the mis-cited "stopgap" wording

TD-01 (written at task creation) contains "the move discharges an
acknowledged stopgap". The requirements ruling (2026-12-16) establishes that
neither task 006's design nor its task-decisions uses that word and removed
it from requirements. TD-01 is a historical record of the creation-time
check; the wording mis-cites its basis but does not change its conclusion
(no counter-indication found). Left in place rather than rewritten, per the
append-only convention for implementation/decision logs; flagged here so no
later reader treats it as authoritative.

## TD-07 (design review): extend `with-git-diff-shim` to record argv; confirm TD-05 and TD-04

Design review found the fixture could not support two migrated tests
(path-conditional failure forcing for the newline-in-path test, per-pathspec
sensitivity for R5b) because it records only opts maps. Human owner decision
(2026-12-16): extend the shared fixture rather than write bespoke
`with-redefs` for those two tests — one shim idiom across all migrated tests;
the extension is additive (handler signature unchanged; each matched call is
recorded as `{:opts opts :argv argv}` in `*git-diff-shim-calls*`), so existing
consumers are unaffected apart from reading the new record shape.

Same pass confirmed two existing decisions to close review items:

- **TD-05 confirmed**: AC5's anti-duplication scope is spawn options and
  environment hygiene; the two-line `one-line` helper is duplicated in
  `structdelta.git` rather than extracted into a shared util namespace.
- **TD-04/D2 confirmed**: error-text drift at the missing-repository boundary
  (`run-git`'s "not a directory: …" vs today's spawn-exception text) is
  permitted by R4's shape guarantee; no compat shim is added to pin the old
  wording. This implements the human owner's earlier R4 ruling (see
  `requirements.md` R4 and `requirements-questions.md`).

## TD-08 (implementation): newline-in-path test uses unconditional handler; argv read from recording deferred

The migrated newline-in-path test forces the failure with a
content-matched handler returning the forced result, and asserts the shim
fired exactly once. Under this fixture only one git diff call occurs, so
the path-conditional variant adds no signal; the TD-07 argv recording is
exercised instead by R5b (prefix verification) and remains available for
future path-sensitive cases. No behaviour uncovered by the unconditional
form: the function under test performs exactly one spawn.
