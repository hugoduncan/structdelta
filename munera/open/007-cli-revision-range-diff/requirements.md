# Requirements: Replace single-file CLI with revision-range diff

Status: stable, minimal-requirements-challenge applied.

## Purpose

The CLI can only diff two local files today. Task 006 delivered
`structdelta.core/diff-revision-range`, which diffs two revisions of a
git repository. This task replaces the CLI command with that
capability.

## Context

- The old single-file mode is removed, not kept alongside. Top-level
  form comparison remains available as the library function
  `compare-top-level-forms`.
- The CLI is a thin pass-through. Everything except argument checking
  and repository discovery delegates unchanged to
  `diff-revision-range`: revision syntax (full SHA, tag, or branch
  name only), error messages, per-file result entries (`:diff` for
  Clojure, `:lines` otherwise), the empty-range result `{:files []}`,
  and temporary checkout cleanup. These are constraints on reuse, not
  requirements; they are already tested at the library level in task
  006 and are not restated below.
- This is an exploratory analysis tool; failure consequences are low.

## Requirements

- R1. Command signature: exactly two arguments, `<before> <after>`,
  both revision strings, in before-then-after order.
- R2. The repository is discovered from the current working directory.
  Running from any subdirectory works; running outside a repository
  is an expected failure. (One way to achieve this: `git rev-parse
  --show-toplevel`.)
- R3. On success, print the result of `diff-revision-range` as
  exactly one EDN form to stdout, followed by a newline, and exit 0.
- R4. A handled failure (wrong argument count, outside a repository,
  bad revisions) prints one `structdelta: <msg>` line to stderr and
  exits 1; stdout stays empty on every failure path. Handled
  failures do not throw. Wrong argument count prints a usage message
  naming the new signature. Unexpected internal errors may surface as
  exceptions.

## Acceptance examples

- X1. Inside a repo: `structdelta main feature/x` exits 0; stdout is
  one EDN form of the shape `{:files [...]}`.
- X2. From a subdirectory of the repo, the same command behaves
  identically to X1 (repository discovery works below the root).
- X3. Outside any repository: exit 1, one stderr error line saying no
  repository was found, stdout empty.
- X4. `structdelta main no-such-ref`: exit 1; stderr names the bad ref
  using the underlying revision-resolution message; stdout empty.
- X5. Wrong argument count (one arg, or three args): exit 1; a usage
  message naming the two-revision signature on stderr; stdout empty.

## Known limitation (accepted)

- Task 006 caveat carries forward unchanged: revisions are resolved
  more than once per run, so a branch or tag name that moves mid-call
  can desync the listed file set from the checkouts. Harmless with
  full SHAs; not fixed by this task.

## Out of scope

- Human-readable output formats (stdout stays EDN only).
- Resolving SHAs once up front (the caveat fix above).
- Options or flags of any kind (no `--help`, no repo override).
