# Steps: shallow checkout of a repository revision

## Slice 1: implementation and unit tests

- [x] Add `babashka/process {:mvn/version "0.6.26"}` to `deps.edn`;
      verify `babashka.process` resolves under `clj`
- [x] Implement `structdelta.git/checkout-revision` per design
      Algorithm steps 1–7 (validate repo; resolve revision incl.
      abbreviated-SHA rejection; validate checkout dir; init; shallow
      fetch from `file://`; checkout FETCH_HEAD; return `{:path :sha}`)
- [x] Quick REPL check: scratch fixture repo, call returns `{:path :sha}`
- [x] Add `test/structdelta/git_test.clj` with real fixture repos in
      temp dirs (no mocks); register in `structdelta.test-runner`
- [x] AC1 test: two-commit fixture; older commit checked out; file
      content matches that commit
- [x] AC2 test: `rev-list --count HEAD` = 1 in the checkout
- [x] AC3 tests: return map keys; path is a repo; HEAD equals SHA; tag
      and branch inputs resolve to the same full SHA
- [x] AC4 test: source repo clean and refs unchanged after call
- [x] AC5 tests: non-repo, unknown revision, non-empty checkout dir,
      inside-repo checkout dir each give a distinct clear error; no
      crash
- [x] Abbreviated-SHA test: 7–39 hex input gives the dedicated
      rejection message (D3 follow-up)
- [x] Directory-creation test: missing parents are created (R2/Q5)
- [x] `clj -M:test` green

## Slice 2: dual-runtime verification and artifacts

- [x] `bb test` green (AC6, R8)
- [x] Update steps.md, implementation.md; commit

## Review follow-ups

- [x] Fix non-existent repo path to return error value instead of throwing exception (R7 gap)
- [x] Add test for HEAD rejection (design D3 intent not covered by tests)
- [x] Add test for relative specifier rejection like main~1 (design D3 intent not covered by tests)
- [x] Use fully qualified ref path in `rev-parse` after tag/branch resolution to avoid ambiguity when both a tag and branch share the same name (e.g. `refs/tags/<name>^{commit}` instead of `<name>^{commit}`)
- [x] Fix formatting regression in `test_runner.clj`: `-main` body lost indentation when git-test was added; run `bb fmt fix` or manually restore 2-space indent
- [x] Replace `use-fixtures :each` and dynamic var `*temp-dir*` in `git_test.clj` with a macro or explicit binding pattern (coding standards: no use-fixtures, no dynamic vars)
- [x] Add test for empty existing checkout directory succeeding (boundary between "non-existent dir" and "non-empty dir" cases per R2)
- [x] Simplify `checkout-revision` nesting: extract git operations (init, fetch, checkout) into a helper function to reduce 8-level nesting in the success path
- [x] Fix clj-kondo lint error: "Unresolved symbol: temp-dir" in git_test.clj:77. The macro-generated binding from `with-temp-dir` is not resolved by clj-kondo. Add `#_:clj-kondo/ignore` or configure clj-kondo to understand the macro pattern.
- [x] Add test that checks out the second commit (sha2) and verifies file content is "version 2\n" — confirms checkout works for arbitrary commits, not just the first
- [x] Remove setup-verification assertions from `empty-existing-checkout-dir-succeeds`: the three `is` calls checking directory exists/is-directory/is-empty verify test fixture state, not function behavior. Replace with a plain precondition or remove entirely (the function's success already proves the directory was usable)
- [x] Remove incidental assertions from `directory-creation-with-missing-parents`: the pre-condition `(is (not (.exists ...)))` and post-condition `.exists`/`.isDirectory` checks verify test setup state rather than the function's contract. The `(is (nil? (:error result)))` assertion already confirms the checkout succeeded into the nested path
- [x] Fix abbreviated-SHA check incorrectly rejecting valid tag/branch names: the regex `^[0-9a-f]{7,39}$` matches before checking refs, so a branch or tag named "abcdef1" (7 hex chars) is rejected as an abbreviated SHA instead of being resolved. R1 allows any tag/branch name without character restrictions. Fix: check refs first, then apply abbreviated-SHA rejection only if ref lookup fails
- [x] Remove setup-verification assertion from `non-existent-repo-path-gives-error`: the `(is (not (.exists (File. non-existent))))` call verifies test fixture state rather than function behavior. Same pattern previously fixed in `empty-existing-checkout-dir-succeeds` and `directory-creation-with-missing-parents`. Remove the assertion or replace with a comment
- [x] Add test for checkout-dir path that exists as a file (not directory): when `checkout-dir` is an existing file, the function should give a clear error. Current code fails at `.mkdirs` with "could not create checkout directory" but this boundary is untested
- [x] Split `ac3-tag-and-branch-resolve-to-same-sha` into two tests: one for tag resolution and one for branch resolution. Currently tests two distinct behaviors (tag input and branch input) in a single test, violating the simplicity principle of single concern per test
- [x] Add test verifying detached HEAD on success: design invariant states "checkout has exactly one commit and detached HEAD" but no test asserts HEAD is detached. Verify `git symbolic-ref HEAD` exits non-zero after successful checkout
- [x] Add test verifying validation errors produce no side effects: design invariant states "validation errors produce no side effects: nothing is created or modified before all checks pass." Assert that when validation fails (e.g. inside-repo dir), the checkout directory was not created on the filesystem