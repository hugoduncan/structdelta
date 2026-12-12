# Plan: Migrate file and path usage to babashka.fs

## Approach

Equivalence refactor in three slices. Slice 1 adds the dependency.
Slice 2 migrates `src/` per the design call mapping — cli.clj first
(one site, isolates any surprise), then git.clj (the five sites).
Slice 3 migrates test helpers only, deletes the hand-rolled recursive
delete, and runs dual-runtime acceptance verification plus artifact
updates.

No new namespaces, so no alias decisions. Each src migration is
followed immediately by `clj -M:test` and `bb test`, so a regression is
attributed to one file. Acceptance criteria are checked in slice 3 via
the existing suite plus two small commands (AC1 grep, AC3 CLI runs);
no new tests are required because behaviour is unchanged — the pinned
edge-case tests already in the suite (sibling prefix, regular-file
pre-check) serve as the acceptance evidence.

## Slice 1: dependency

1. Add `babashka/fs {:mvn/version "0.5.34"}` to `deps.edn` next to
   `babashka/process`. Implements D1 (design decision; task-decisions).
   Requires: nothing. Check: `clj -Sforce -M:test` resolves without
   error — this also starts AC4 evidence.

## Slice 2: src migration

2. Migrate `structdelta.cli/read-source`: `(File. path)` + `.isFile` →
   `(fs/regular-file? path)`; drop the `java.io.File` import.
   Implements R1 and preserves D-07 (design: call mapping; D3 decision
   in task-decisions). Requires: slice 1. Edge case unit test: none new
   — existing cli_test missing-path and directory tests pin the
   contract; do not modify their assertions. Check: `clj -M:test` and
   `bb test` green.

3. Migrate `structdelta.git/run-git`: `.isDirectory (File. dir)` →
   `(fs/directory? dir)`, same error map. Requires: slice 1. Check:
   both runtimes' suites green (git_test non-existent-repo-path case
   covers it).

4. Migrate the canonicalisation blocks in `prepare-checkout-dir` and
   `perform-checkout`: `(.getCanonicalPath (File. p))` →
   `(str (fs/canonicalize p))`. Preserves validation-before-creation
   semantics for non-existent checkout dirs (design: verified on both
   runtimes). Requires: step 3. Check: suites green; sibling-directory
   test still passes.

5. Migrate the inside-repo prefix check:
   `(str repo-canonical File/separator)` →
   `(str repo-canonical (fs/file-separator))`. Implements R1 removal of
   `File/separator` (design D2 correction, commit a0b6bd1). Requires:
   step 4. Edge case unit test: none new —
   `sibling-directory-with-shared-prefix-succeeds` pins the false-
   positive exclusion. Check: suites green.

6. Migrate the non-empty check:
   `(and (.exists f) (.isDirectory f) (seq (.list f)))` →
   `(and (fs/directory? checkout-dir) (seq (fs/list-dir checkout-dir)))`.
   Requires: step 4. Check: suites green; non-empty-checkout-dir and
   empty-existing-checkout-dir tests pin both sides.

7. Migrate creation: `(.mkdirs f)` → guarded `(fs/create-dirs
   checkout-dir)`, where any exception yields the existing
   `{:error "could not create checkout directory: ..."}` map (design:
   only control-flow shape change; keeps total-for-expected-errors).
   Requires: step 4. Edge case unit test: none new — the
   checkout-dir-exists-as-file-gives-error test covers the failure path.
   Check: suites green; `grep -rn "java.io.File" src/` returns nothing
   (AC1 satisfied).

## Slice 3: test helpers, verification, artifacts

8. Migrate git_test helpers: `temp-dir!` + `delete-recursively!` →
   `fs/create-temp-dir` + `fs/delete-tree`; delete the recursive helper
   and the `java.io.File`/`java.nio.file.Files` imports; `.mkdirs` in
   fixtures → `fs/create-dirs`; `(.exists (File. ...))` assertions →
   `(fs/exists? ...)`. No assertion changes beyond these mechanical
   swaps (R2). Requires: slice 2. Check: both suites green.

9. Acceptance verification and artifacts: run AC1 grep; verify AC3 by
   running the CLI (`bb diff` alias) with a missing path and with a
   directory path under both runtimes — expect one `structdelta:` stderr
   line, empty stdout, exit 1 in each case; confirm AC2 (no weakened
   assertions) via git diff of test files; final `clj -M:test`, `bb
   test`, `cljfmt check`, `clj-kondo`. Update steps.md,
   implementation.md, task-decisions.md. Requires: step 8. Check: all
   four ACs evidenced.

## Design coverage

- AC1 ← steps 2–7 (grep gate at step 7). AC2 ← every step's check is
  "existing tests unmodified and green"; git diff in step 9. AC3 ←
  step 2 + step 9 verification. AC4 ← step 1 (`-Sforce` resolution).
- All design decisions D1/D2/D3 mapped to steps; no new namespace, no
  alias decision needed. No under-specified behaviour found on review.