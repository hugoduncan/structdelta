# Requirements: Migrate file and path usage to babashka.fs

## Purpose

Apply project decision D-08 to the existing code. Replace direct
`java.io.File` use for path and filesystem operations with
`babashka/fs`, so all path and filesystem functionality follows one
idiom across the project.

This is a refactoring task. No behaviour change is expected or wanted.

## Context

- Decision D-08 (systura/decisions/structdelta/decisions/D-08-babashka-fs.md)
  prefers babashka.fs for existence/type checks, canonicalisation,
  path joining, and directory creation.
- Current `java.io.File` sites:
  - src/structdelta/cli.clj: `.isFile` pre-check on the input path (D7).
  - src/structdelta/git.clj: `.isDirectory` repo check; two
    canonicalisation blocks for the inside-repo and checkout-dir
    validation (D5, D6-related); `File/separator` string joining;
    file/directory checks on the checkout directory.
  - test/structdelta/git_test.clj and cli_test.clj: temp files,
    recursive delete helper, mkdirs, exists assertions.
- babashka.process is already a dependency (D-04); `babashka/fs` is
  built into Babashka and available on the JVM via the Maven artifact.

## Wider project constraints

- D-01 (Clojure implementation): the migrated code must run under both
  Clojure CLI and Babashka with no changes. `babashka/fs` must be added
  to deps.edn for the JVM side, in the same style as babashka/process.
- D-07 (CLI failure reporting): the `.isFile` pre-check behaviour is
  part of a fixed contract — missing paths and directories must fail
  deterministically with one stderr line. The migration must preserve
  this exactly; it is an equivalence refactor, not a redesign.
- Testing-without-mocks: tests keep using real temporary files and
  directories. Fixtures migrate to babashka.fs idioms (e.g.
  `fs/temp-dir`, `fs/delete-tree`) only where that simplifies them.

## Scope

In scope:

- Add `babashka/fs` as a dependency in deps.edn.
- Migrate all path/filesystem operations in src/ to babashka.fs.
- Migrate temp-directory and delete helpers in tests to babashka.fs
  where the current java.io code is incidental (helpers, recursive
  delete), not where it asserts specific behaviour.

Out of scope (separate tasks or not needed):

- Any behaviour change, new error cases, or new capabilities.
- Migrating `java.io.StringWriter` or other non-path stream use in
  tests; that is not filesystem functionality.
- A dependency audit beyond babashka/fs.

## Requirements

- R1. No `java.io.File` remains in src/ for path or filesystem
  operations after this task. Path type checks, canonicalisation, and
  joining use babashka.fs.
- R2. All observable behaviour is unchanged: every existing test in
  the suite passes with no assertion weakened or removed, under both
  `clj -M:test` and `bb test` (D-01).
- R3. The CLI failure contract (D-07) holds after migration: a missing
  path and a directory path each still produce exactly one stderr line
  prefixed `structdelta:` and exit status 1, with no output on stdout.
- R4. `babashka/fs` is declared in deps.edn with a released version,
  matching the babashka/process dependency style.

## Acceptance criteria

Each criterion names the requirement it verifies.

- AC1 (R1): `grep -rn "java.io.File" src/` returns no matches.
- AC2 (R2): The full test suite passes under both runtimes with the
  existing tests unmodified in their assertions (helper-internal
  migration allowed).
- AC3 (R3): Running the CLI with a missing path and with a directory
  path each print one `structdelta:` line on stderr, nothing on stdout,
  and exit 1 — verified under both runtimes.
- AC4 (R4): `clj -Sforce -M:test` resolves babashka/fs from deps.edn
  without error (fresh dependency resolution).

## Causes of inherent complexity

- Equivalence between java.io.File checks and babashka.fs equivalents
  is not exactly syntactic: canonicalisation semantics, trailing
  separators, and the "exists as a file" edge cases differ in
  representation. The D5 inside-repo prefix check depends on these
  details, so it must be migrated carefully.

## Causes of incidental complexity

- Test fixtures currently build temp state by hand with java.io; they
  predate any fs convention and mix styles. Migrate helpers only where
  the move is a clear simplification, not for uniformity's sake.

## Uncertainties

- Exact babashka/fs version to pin: pick a current release at design
  time. Low risk.