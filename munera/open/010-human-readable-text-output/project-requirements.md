# Project requirements record: task 010

Project-level records arising from this task, for promotion into the
project's Systura model at closure. Format is suitable for later
inclusion in a systura model.

## PR-01 (promoted): file-entry contract — every entry carries :status

Every `:files` entry produced by `changed-files` /
`diff-revision-range` carries `:status`, renames included. The status
vocabulary is open, not closed: the parser accepts status values beyond
the known set (`:added`, `:modified`, `:deleted`, `:renamed`) instead
of erroring, and carries unknown values through so renderers can apply
an explicit unknown-status marker (task 010 R4/R8).

This **supersedes task 005 PD-02** ("Closed status keyword vocabulary
with unknown-is-error rule", `munera/closed/005-list-files-changed-between-revisions/project-decisions.md`),
which remains an unpromoted candidate: under the human Q7(a) ruling of
2026-12-16 (recorded in this task's requirements.md and
requirements-questions.md), task 010's open-vocabulary contract binds.
The supersession is recorded here at project level so no later reader
finds only the candidate convention with no successor.

Accepted additive schema changes that implement PR-01:

- unknown status values are preserved in the entry data, not dropped
  and not errors; exact EDN shape is a task 010 design decision;
- consumers of `changed-files`/`diff-revision-range` see only additive
  changes.

## PR-02 (accepted scope note): revision identity without version marker

Task 010 R7 adds revision identity to the `diff-revision-range`
result, satisfying the revision-identities half of project requirement
R-06 for this contract. The version-marker half of R-06 is explicitly
deferred: the human Q12 ruling of 2026-12-16 accepts the un-versioned
status quo as-is. R-06 remains partially met until a separate future
task adds the schema/version key. Recorded here so partial satisfaction
is an accepted position, not an unnoticed gap.