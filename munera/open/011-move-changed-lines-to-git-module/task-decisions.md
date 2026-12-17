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