# Requirements: Shallow checkout of a repository revision

## Purpose

Provide one building block for version diffing. A function checks out
one revision of a local git repository into a new temporary location.
The checkout is shallow. The return value includes the path to the
checkout.

A later task will call this function twice, once per version, and diff
the two checkouts. This task delivers only the single-checkout block.

## Context

- structdelta compares Clojure source at two revisions (R-01).
- Decision D-04 fixes Git as the revision source.
- Tasks 001 and 002 deliver comparison and a CLI for two files. They
  cannot yet produce those input files from a repository. This task
  closes that gap, one step at a time.

## Scope

In scope:

- One library function in the structdelta source tree. The namespace
  and name are design choices, not requirements.
- Input: a path to a local git repository, and one revision specifier.
- Output: a value that includes the path to a shallow checkout of that
  revision at a temporary location.

Out of scope (separate tasks):

- Diffing two checkouts. This is the consumer task.
- Remote repositories or URLs. Local paths only.
- Working-tree state, meaning uncommitted changes. Committed revisions
  only.
- A CLI command. This is a library building block (see D-05).
- Cleanup of temporary directories, unless Q3 below is answered.

## Requirements

- R1. The function takes the path to a local git repository and one
  revision specifier.
- R2. The function creates a new temporary location that is not inside
  the source repository.
- R3. That location holds a checkout of the given revision. The files
  match the committed state at that revision.
- R4. The checkout is shallow. It carries only the given revision, not
  the full history. Depth 1 is the target.
- R5. The return value includes the path to the checkout. The exact
  shape is open (see Q2).
- R6. The source repository is not changed. No new branches or refs in
  it, and its working tree stays as it was.
- R7. Failure gives a clear error: the path is not a git repository, or
  the revision does not exist. The error must say which case failed.
- R8. The code runs under both Clojure and Babashka with no changes
  (project constraint, see README and D-01).

## Wider project constraints

- D-04 (Git revision source): this task is the first piece of Git
  support. It must not pre-empt a later revision-source abstraction
  decision; keep the function simple and local.
- D-05 (library/CLI split): library function only. No CLI surface here.
- D-01 (Clojure implementation) and the README Babashka promise: R8.
- Testing-without-mocks convention: tests build real fixture git
  repositories in temporary directories. No mocks of git.

## Acceptance criteria

Each criterion names the requirement it verifies.

- AC1 (R3): A fixture repo has two commits. Check out the older one.
  The files in the checkout match the content at that commit.
- AC2 (R4): `git -C <checkout> rev-list --count HEAD` returns 1. This
  proves shallowness, not just correctness.
- AC3 (R5): The return value includes a path. The path exists, is a
  git repository, and its HEAD is the requested revision.
- AC4 (R6): After the call, `git status` in the source repo is clean
  and its ref list is unchanged.
- AC5 (R7): A non-repo path gives an error that says so. An unknown
  revision gives an error that says so. Neither case crashes with an
  opaque message.
- AC6 (R8): The test suite passes under both `bb test` and the Clojure
  test runner.

## Causes of inherent complexity

- Shallow checkout of an arbitrary commit SHA from a local repo is not
  one simple git command in all cases. Refs (tags, branches) are easy.
  Raw SHAs may need extra fetch options or a two-step init/fetch/
  checkout. The supported revision forms (Q1) decide how hard this is.
- Revision specifiers can be ambiguous: a branch name and a SHA can
  look alike to `git rev-parse`.

## Causes of incidental complexity

- Temporary directory naming and collision avoidance.
- Shelling out to the git CLI, because no git library is in deps. This
  brings process handling and error capture. Keep it minimal.

## Open questions

These change scope or success criteria. They need answers before
design.

- Q1. Which revision forms must work? Any rev-parseable ref (commit
  SHA, tag, branch name), or only commit SHAs? Affects R1 and AC5.
- Q2. What is the return value shape? A plain path string, or a map
  with `:path` plus other keys such as repo and revision? "Must
  include the checkout path" suggests a map. If a map, what else does
  it carry?
- Q3. Who removes the temporary directory? The caller, or does this
  function provide cleanup (for example a delete function in its
  return value)? Affects scope and adds an acceptance criterion if
  cleanup is in scope.

## Criticality

Unknown, pending user input. Expected: low. This is a building block
used by later tasks, not a shipped feature. Failure surfaces as an
error at the call site, not silent data loss. Confirm with the user.