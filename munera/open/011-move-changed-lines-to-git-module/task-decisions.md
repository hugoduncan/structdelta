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
