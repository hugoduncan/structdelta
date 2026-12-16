# Project decisions: task 008

Decisions from this task that may be promoted to the project's Systura
model. Format is suitable for later inclusion in a systura model.

## Candidate decision (supersession)

- Revision input syntax is exactly git's rev-parse grammar; structdelta
  delegates all revision validity to git and adds no hand-written
  validation. Success means `git rev-parse --verify <rev>^{commit} --`
  exits 0, and the resolved full-length commit SHA (40-hex by default,
  64-hex in sha256 repositories) is returned. This **supersedes** task
  003's unpromoted candidate decision that restricted revision syntax to
  full 40-hex SHAs, tag names resolvable via `refs/tags/<name>`, and
  branch names resolvable via `refs/heads/<name>` (recorded in
  munera/closed/003-shallow-revision-checkout/project-decisions.md).
  That candidate was never promoted to the Systura model; the human
  explicitly authorised this supersession (requirements-questions.md
  ruling). The dedicated abbreviated-SHA rejection error is likewise
  retired, with an explicit human waiver of script-facing compatibility.

## Candidate decision refinement

- The revision-input boundary of SD-core-interface / D-04 is generalised:
  any revision string that git resolves locally to a commit object is
  valid input to the library and CLI entry points. Ambiguity and peel
  semantics follow git with no structdelta-specific policy (R6).
