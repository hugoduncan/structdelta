# Requirements: Git-style diff ranges

Status: draft.

## Purpose

The CLI accepts exactly two commit revisions and nothing else. Users
expect `git diff` semantics. This task broadens the accepted diff
ranges to match git, including comparisons against the index and the
working tree.

## Context

- Current behaviour (task 007): `structdelta <before> <after>`, both
  commit revisions, repository discovered from the working directory.
  The library entry point is `diff-revision-range` in
  `structdelta.core`; file materialisation uses shallow checkouts of
  resolved SHAs into temp dirs (`git.clj`'s `checkout-revision`).
- The existing two-commit form and its result shape must not change.
  Everything below extends the accepted argument forms; it does not
  redefine the per-file result entries (`:diff` for Clojure files,
  `:lines` otherwise).
- "Index" means git's staging area; "working tree" means the current
  on-disk state of tracked files. Untracked files are excluded from
  every comparison, matching `git diff`.
- Failure behaviour is unchanged: one `structdelta: <msg>` line to
  stderr, exit 1, empty stdout (task 007 R4 carry forward). Success
  prints exactly one form to stdout — the EDN form by default, or the
  text report when `--format text` / `-f text` selects it — and exits
  0. The `--format` selection is delivered behaviour from task 010 R1
  (see also docs/requirements.md's current scope note); task 007 R3's
  "exactly one EDN form" no longer describes the full contract.
- This is an exploratory analysis tool; failure consequences are low.

## Requirements

- R1. Accepted argument forms, with git's meanings:
  - no arguments: diff of the index against the working tree
    (`git diff`).
  - one argument `<rev>`: diff of `<rev>` against the working tree
    (`git diff <rev>`).
  - two arguments `<a> <b>`: diff of commit `<a>` against commit
    `<b>` (unchanged from today).
  - `<a>..<b>` as one token: same as `<a> <b>`.
  - `<a>...<b>` as one token: diff of `merge-base(<a>,<b>)` against
    `<b>` (`git diff a...b`).
- R2. A `--cached` flag (alias `--staged`) moves the comparison to the
  index, matching git:
  - no revision argument: index against HEAD (`git diff --cached`).
  - one argument `<rev>`: the index against `<rev>`, matching git's
    direction — it shows what is staged relative to `<rev>`, with
    `<rev>` as the base being compared against
    (`git diff --cached <rev>`). No single-revision form gives
    "`<rev>` against the index"; that comparison needs two arguments.
  - More than one positional revision argument with `--cached` is an
    error; git does not allow it either (modern git accepts at most
    one commit argument with `--cached`).
- R2a. The usage message and `--help` describe every argument form
  accepted by R1 and both aliases of the R2 flag (`--cached`,
  `--staged`). This carries forward task 007 R4 (wrong-argument-count
  errors print a usage message naming the signature) and task 010 R1
  (usage lists all output formats; `--help` prints it): with the new
  grammar, help text derived from the old two-revision signature would
  misdescribe the tool.
- R3. File listing and line ranges defer to git for every form, using
  index/worktree-aware git commands rather than commit-to-commit
  `diff-tree`. Untracked files never appear.
- R4. Clojure file content for a non-commit side is obtained without
  checkout: read working-tree files from disk, staged content via
  `git show :<path>`. Commit sides keep the existing temp-checkout
  mechanism. A path deleted on one side reads as empty content, so
  deleted files report all forms as removed (existing rule).
- R5. `:revisions` in the result continues to identify each side. For
  commit sides nothing changes. For index/working-tree sides there is
  no SHA; the design must choose an honest representation (e.g. a
  side kind marker) rather than inventing a fake SHA.
- R6. Revision syntax within each argument is unchanged: any git
  revision naming one commit, resolved by `resolve-revision`. Range
  tokens (`..`, `...`) are split before resolution; merge-base uses
  git's own `merge-base` command.
- R7. The existing output-format selection (task 010 R1) applies
  unchanged to every accepted argument form: with `--format text`
  selected, each new form must produce a complete text report. Under
  the text format, the revision header must identify each side
  consistently with R5's honest-representation rule — an
  index/working-tree side must not render in a way that discards its
  side-kind information (today `structdelta.text` renders a side with
  no ref and no SHA as `(no revision identity)`, which would do so).
  How the header names such a side is left to design, bound by Q1's
  outcome; the choice must not invent a fake SHA. This does not change
  the default EDN behaviour or task 010's other rendering rules.
- R8. After delivery, docs/requirements.md's "Current scope note"
  (which still says the tool supports comparison of two Git revisions,
  `bb diff <before> <after>`) must be amended to match the delivered
  behaviour, as it was already amended for task 010's `--format`.
  Precedent: owner-ruled memory
  `amend-docs-to-match-code-when-behaviour-coherent` — amend docs to
  match coherent code behaviour. No scope exception is needed: project
  requirement R-01 already mandates revision-with-working-tree
  comparison, and the Systura update follows the normal
  extract-task-decisions lifecycle. Design must either deliver the
  scope-note refresh or explicitly record it as deferred; it must not
  be silently dropped.

## Acceptance examples

- X1. `structdelta main feature/x` behaves exactly as today (regression).
- X2. With an unstaged edit to a tracked `.clj` file, `structdelta`
  (no args) reports that file's change under the Clojure diff; exit 0.
- X3. With only staged changes and a clean working tree, `structdelta`
  exits 0 and reports no changed files: `:files` is empty, and
  `:revisions` follows R5 (its shape pending Q1). The example must not
  be pinned to a literal `{:files []}` map — task 010 R7 made revision
  identity part of every `diff-revision-range` result.
- X4. `structdelta main` from a branch ahead of `main` reports the
  committed differences against the current files.
- X5. `structdelta main..feature/x` gives the same result as
  `structdelta main feature/x`.
- X6. On diverged branches, `structdelta main...feature/x` matches
  `git diff $(git merge-base main feature/x) feature/x` in file set.
- X7. `structdelta --cached main` shows what is staged, relative to
  main (the index against main, with main as the base);
  `structdelta --cached` reports index-vs-HEAD; two or more positionals
  with `--cached` exit 1 with one error line.
- X8. A new untracked `.clj` file appears in no diff result until it
  is staged or committed.

## Out of scope

- `git diff HEAD` vs no-args distinction beyond what R1/R2 state: a
  literal `HEAD` revision argument is just a revision and needs no
  special case.
- Submodules, sparse checkouts, worktrees of the same repository.
- Including untracked files (would need a flag; not git's default).

## Open design questions

- Q1. Representation of index/working-tree sides in `:revisions`
  (R5): side-kind marker vs omitted SHA key. Decide in design.
- Q2. Whether the working tree is read live or snapshotted for
  determinism against concurrent writers; git reads it live, so live
  is the default expectation, but note the caveat.