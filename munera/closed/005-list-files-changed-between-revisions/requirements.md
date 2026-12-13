# Requirements: List files changed between two revisions

## Purpose

Give structdelta a function that returns the list of files changed
between two revisions of a local git repository. This is the first
step toward revision-to-revision diffing: downstream work will use
the returned paths to fetch before and after file contents (via the
existing `structdelta.git` checkout capability) and run the
structural diff on them.

## Context

- Task 003 delivered `structdelta.git/checkout-revision`, which
  resolves revisions (full SHA, tag, branch) and does a shallow
  checkout of one revision.
- The existing CLI (`bb diff`) compares two files. This task adds no
  CLI surface; it extends the programmatic interface only.

## Requirements

- R1. Provide one public function in `structdelta.core`. It accepts:
  - a path to a local git repository directory, and
  - two revision strings.
  It returns the files that changed between the two revisions.
- R2. The comparison is tree-to-tree: the file trees of the two
  revisions are compared directly (like `git diff A B`), not via a
  merge base.
- R3. Every returned entry identifies:
  - the change status: added, modified, deleted, or renamed; and
  - the file path.
  A renamed entry also carries both the old and the new path.
- R4. All files in the repository are listed, whatever their file
  extension or type (Clojure source, data, binary, etc.).
- R5. Revision syntax follows the existing `structdelta.git` rules:
  full 40-hex commit SHA, tag name, or branch name only. Abbreviated
  SHAs are rejected with an error in the same style as
  `checkout-revision`. The resolution logic is reused, not
  reimplemented.
- R6. Expected errors (missing repository, unknown revision, bad
  arguments) never throw. The function returns an `{:error msg}` map,
  matching the existing result-map convention in `structdelta.git`.
- R7. On success the return value is EDN-serialisable Clojure data
  (usable with `pr-str`). The exact keys and nesting are a design
  decision; the information required by R3 must be present.
- R8. The implementation works unchanged under both Clojure and
  Babashka, and uses `babashka.fs` / `babashka.process` for git and
  filesystem interaction (existing project constraint).

## Domain and range

- Input domain: a local git repository directory path; two revision
  strings resolvable per R5. Both revisions must be commits.
- Output range: on success, one value containing exactly the set of
  changed files with the information required by R3 (no unchanged
  files). On failure, `{:error msg}`.

## Constraints from the wider project

- Babashka compatibility and `babashka.fs`/`babashka.process` usage
  (task 004 decision). Affects R8: no JVM-only libraries or shell
  assumptions outside babashka.process.
- Revision resolution rules of `structdelta.git` (task 003 design D3,
  which deliberately rejects abbreviated SHAs). Affects R5: this task
  must not silently widen accepted revision syntax; if reuse proves
  hard, that is a constraint conflict to surface, not resolve by
  forking the rules.
- `structdelta.core` vs `structdelta.cli` separation
  (docs/architecture.md). Affects scope: no CLI change in this task.
- EDN as the external data representation (docs/architecture.md).
  Affects R7.

## Scope and exclusions

In scope:

- One public function in `structdelta.core` returning changed files
  between two revisions, with tests.

Not in scope (separate tasks):

- Any CLI command or argument parsing for this capability.
- Fetching before/after file contents or checking out revisions
  (exists; wiring it to this output is later work).
- Running the structural diff on changed files.
- Remote repositories, submodules, copy detection.
- Filtering by path, extension, or change status.

## Criticality and maturity

Low criticality. The purpose is to feed a future diff pipeline, and
the function is re-runnable: a wrong file list misleads the consumer
but damages nothing permanently. Maturity expectation: an early,
correct utility with good tests; not performance-tuned (no optimised
plumbing needed yet).

## Causes of complexity

Inherent:

- Git rename detection semantics: how a rename is detected and what
  "renamed" means must be pinned down and reflected in the output.
- Paths with unusual characters (spaces, non-ASCII) in git output.
- Error surface: repository validation plus two revision resolutions.

Incidental:

- Spawning git through babashka.process portably under bb and JVM.
- Keeping result-map conventions consistent with `structdelta.git`.

## Ambiguities noted

- Whether rename detection should be on or off, and the sensitivity,
  is not fixed by these requirements; it is a design decision that R3
  must satisfy once made. (Default expectation: renames detected.)
- Empty repository edge cases (e.g. comparing a revision against the
  empty tree) are not required here; design may return an error or an
  empty list, but must pick one and test it.

## Acceptance criteria

Each criterion names the requirement(s) it verifies. Tests use a
fixture git repository built by the tests themselves.

- AC1 (R1, R2, R3, R4): Given a fixture repository with a commit
  that adds, modifies, and deletes files, and a second commit that
  renames one file, calling the function on the two commits returns
  entries covering exactly those changes: the added, modified, and
  deleted files with correct statuses, and the renamed file as one
  entry carrying both paths. The result matches what
  `git diff --name-status` (with rename detection) reports for the
  same pair (superseded: oracle is the `-z` plumbing call, since
  porcelain quotes non-ASCII paths), and unchanged files do not
  appear. Verifies the core
  outcome, tree-to-tree comparison, all-files domain, and R3 status
  information.
- AC2 (R5): Calling the function with a tag name or branch name as a
  revision resolves it; an abbreviated SHA returns `{:error ...}` in
  the existing style. Verifies revision-rule reuse and rejection of
  new syntax.
- AC3 (R6): Calling the function on a non-repository directory, or
  with an unknown revision string, returns `{:error msg}` and never
  throws. Verifies the error convention.
- AC4 (R7): The success value round-trips through `pr-str`/EDN parse
  without loss. Verifies EDN-serialisability.
- AC5 (R8): The function is exercised by the existing test suite run
  under Babashka (`bb test`) and works there with no conditional
  code. Verifies dual-runtime compatibility.

## Summary of risks for the user

- Main complexity: rename detection semantics and git-output parsing
  edge cases (quoted paths). Both are design-level choices with clear
  tests.
- One constraint tension to watch: if clean reuse of `structdelta.git`
  revision resolution requires refactoring it, that refactor belongs
  to this task's plan and must not change existing behaviour.
