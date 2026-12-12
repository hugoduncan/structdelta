# Requirements: Shallow checkout of a repository revision

## Purpose

Provide one building block for version diffing. A function checks out
one revision of a local git repository into a caller-supplied
directory. The checkout is shallow. The return value includes the
path to the checkout.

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
- Input: a path to a local git repository, one revision specifier, and
  a directory for the checkout.
- Output: a value that includes the path to the shallow checkout.

Out of scope (separate tasks):

- Diffing two checkouts. This is the consumer task.
- Remote repositories or URLs. Local paths only.
- Working-tree state, meaning uncommitted changes. Committed revisions
  only.
- A CLI command. This is a library building block (see D-05).
- Cleanup of the checkout directory. The caller owns cleanup.

## Terminology

- Revision specifier: one of exactly three forms — a commit SHA, a tag
  name, or a branch name (see Q1). `HEAD` and relative specifiers such
  as `main~1` are excluded.
- Ref: a named reference in the repository, meaning a tag or a branch.
  A raw commit SHA is not a ref.

## Requirements

- R1. The function takes the path to a local git repository, one
  revision specifier, and a directory for the checkout. Any of the
  three forms is accepted: commit SHA, tag name, or branch name.
- R2. The function checks out into the given directory. It must not be
  inside the source repository. If the directory does not exist, the
  function creates it, including any missing parent directories (Q5).
  If the directory already exists and is non-empty, the function fails
  with a clear error.
- R3. That location holds a checkout of the given revision. The files
  match the committed state at that revision.
- R4. The checkout is shallow. It carries only the given revision, not
  the full history. The depth must be exactly 1 (AC2 verifies this).
- R5. The function returns a map with at least two keys: `:path`, the
  path to the checkout directory, and `:sha`, the full commit SHA of
  the checked out version. The SHA resolves from any accepted revision
  specifier form (R1).
- R6. The source repository is not changed. No new branches or refs in
  it, and its working tree stays as it was.
- R7. Failure gives a clear error: the path is not a git repository, or
  the revision does not exist, or the checkout directory is unusable.
  A checkout directory inside the source repository counts as an
  unusable checkout directory (R2), and must produce this error.
  The error must say which case failed.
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
- AC3 (R5): The return value is a map with `:path` and `:sha`. The
  path exists, is a git repository, and its HEAD equals the SHA. A tag
  name and a branch name as input resolve to the same full SHA as the
  commit itself.
- AC4 (R6): After the call, `git status` in the source repo is clean
  and its ref list is unchanged.
- AC5 (R7): A non-repo path gives an error that says so. An unknown
  revision gives an error that says so. A non-empty checkout directory
  gives an error that says so. A checkout directory inside the fixture
  repository gives an error that says so. None of these cases crashes
  with an opaque message.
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

- Shelling out to the git CLI, because no git library is in deps. This
  brings process handling and error capture. Keep it minimal.

## Resolved questions

- Q1 (resolved): Any revision specifier must work: commit SHA, tag
  name, or branch name. Folded into R1 and AC3.
- Q2 (resolved): The return value is a map with `:path` and `:sha`.
  Folded into R5 and AC3.
- Q3 (resolved): The caller cleans up the checkout directory. Cleanup
  is out of scope for this task.
- Q4 (resolved): The caller supplies the checkout directory. The
  function does not create a temporary location. Folded into R1, R2,
  and AC5.
- Q5 (resolved): If the checkout directory does not exist, the
  function creates it, including any missing parent directories.
  Folded into R2.

## Criticality

Low, confirmed by the user's answers being scoped to a building block.
This function is used by later tasks, not shipped directly. Failure
surfaces as an error at the call site, not silent data loss.