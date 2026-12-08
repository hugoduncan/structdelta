# Plan: Shallow checkout of a repository revision

## Approach

Add one new namespace, `structdelta.git`, with the public function
`checkout-revision` and a private `run-git` helper built on
`babashka.process/shell` (`:continue true`). Add the Maven dependency
`babashka/process {:mvn/version "0.6.26"}` to `deps.edn`; Babashka
already provides it, so `bb.edn` is unchanged. Tests go in a new
`test/structdelta/git_test.clj`, registered in the existing
`structdelta.test-runner`.

Namespace alias decision: require as `[structdelta.git :as git]` in
tests and consumers; no other alias needed.

Implementation order: two slices. Slice 1 builds the function and its
unit tests against real fixture repos (testing-without-mocks, D7).
Slice 2 verifies both runtimes end to end (AC6) and updates task
artifacts.

## Slice 1: implementation and unit tests

Steps:

1. Add `babashka/process {:mvn/version "0.6.26"}` to `deps.edn`.
   Requires: nothing. Check: `clojure -Sdescribe` resolves; a scratch
   require of `babashka.process` works under `clj`.
2. Implement `structdelta.git/checkout-revision` per design Algorithm
   steps 1–7 and Process execution section: validate source repo;
   resolve revision (40-hex SHA / abbreviated-SHA rejection / tag /
   branch) to full SHA; validate checkout dir (canonical containment,
   non-empty check, mkdirs); `git init -q`; shallow fetch from
   `file://<canonical-repo>` at the resolved SHA; `git checkout -q
   FETCH_HEAD`; return `{:path :sha}`. Implements D1–D7 and the design
   invariants (total for expected failures; no source-repo mutation).
   Requires: step 1. Check: namespace loads under both runtimes; quick
   REPL check against a scratch fixture repo returns `{:path :sha}`.
3. Add `test/structdelta/git_test.clj` and register it in
   `structdelta.test-runner` (require `[structdelta.git-test]`, add
   `'structdelta.git-test` to the `t/run-tests` call). Tests build real
   fixture git repos in temp directories via a helper macro that
   guarantees cleanup; no mocks of git (D7, testing-without-mocks).
   One test per acceptance criterion plus edge cases below.
   Requires: step 2. Check: `clj -M:test` green; `bb test` green.

Decisions implemented: D1 (namespace/function names), D2 (error
values), D3 (strict revision validation incl. abbreviated-SHA
rejection), D4 (resolve SHA before fetch), D5 (canonical-path prefix +
equality check), D6 (no remote left behind), D7 (real fixture repos).

Edge cases for unit tests:

- AC1: two-commit fixture; checkout older commit; file content matches
  that commit.
- AC2: `rev-list --count HEAD` = 1 in the checkout.
- AC3: return map has `:path`/`:sha`; path is a repo; HEAD equals SHA;
  tag and branch inputs resolve to the same full SHA as the raw SHA.
- AC4: source repo `status --porcelain` empty and ref list unchanged
  after a successful call.
- AC5: non-repo path, unknown revision, non-empty checkout dir, and
  checkout dir inside the source repo each give a distinct clear error;
  no crash. Also: abbreviated SHA (7–39 hex) gives the dedicated
  rejection message (D3 follow-up).
- Directory creation: missing parents are created (R2/Q5).

## Slice 2: dual-runtime verification and artifacts

Steps:

1. Run `clj -M:test` and `bb test`; both green (AC6, R8). Requires:
   slice 1. Check: exit status 0 for both.
2. Update `steps.md` checkboxes, `implementation.md`, and commit.
   Requires: step 1.

## Test depth

Consistent with project maturity: the suite is in-process, fast, and
uses real git CLI calls on small temp repos (same approach as tasks
001/002 use real files). No separate slow tier; fixture setup is a few
git commands per test.