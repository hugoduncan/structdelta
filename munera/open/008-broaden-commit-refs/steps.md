# Steps: broaden accepted commit refs

## Review follow-ups (third pass, 2026-12-15)

- [x] Reconcile A4's CLI clause ("one error naming the input, per D-07
      at the CLI") with `cli_test.clj/failure-outside-repo`, which pins a
      fixed message (`structdelta: not inside a git repository`) that
      names no path, because the CLI takes a discovery directory rather
      than a user-supplied repo-path string. Either record the chosen
      interpretation (reading (a): the clause applies to library errors
      surfaced by the CLI, already covered by `failure-bad-revision` and
      `failure-option-looking-revision` naming the revision) in
      implementation.md/requirements notes, or name the discovery
      directory in the outside-repo error.

## Review follow-ups (second pass, 2026-12-15)

- [x] Fix `git-supports-sha256?` in `git_fixtures.clj`: probe inside a
      temp directory instead of `"."`; the current probe fails inside
      the project repo, so A1b's sha256 acceptance branch never runs
      under standard invocation (and a successful probe would leave a
      stray `.git` in the worktree). Re-run both runtimes, confirm the
      64-hex assertions actually execute on this machine, and correct
      the implementation.md claim that they did
- [x] Assert that the non-repo-path error message names the offending
      repo path (A4 "one error naming the input"): add an inclusion
      check to the existing `non-repo-path-gives-error` tests in
      `git_test.clj`/`core_test.clj`, instead of matching only
      `#"not a git repository"`

## Slice 1: resolve-revision rewrite and acceptance tests

- [x] Rewrite `resolve-revision` per design Algorithm: single
      `git rev-parse --verify <rev>^{commit} --`; keep guards and
      `run-git` unchanged; success `{:sha s}`, failure one-line
      `{:error msg}` naming the input
- [x] Delete `full-sha-re`, `abbreviated-sha-re`,
      `resolve-tag-or-branch!`, abbreviated-SHA error branch
- [x] Update `resolve-revision` doc string (broadened acceptance)
- [x] REPL sanity check: scratch repo resolves `HEAD`, abbreviated SHA,
      `main~1`; unresolvable input gives one-line error
- [x] Extend fixtures: ≥2 reflog entries for HEAD; tag/ref collision;
      configured remote with remote-tracking ref
- [x] A1 equivalence tests (live git in same run): abbreviated SHA,
      `HEAD`, `HEAD~1`, `main~1`, `v1.0^{}`, qualified refs
      (`refs/heads/main`, `refs/tags/v1.0`), `HEAD@0}`/`HEAD@1}`
- [x] Decide tag/branch collision policy for
      `tag-and-branch-same-name-resolves-to-tag-succeeds`: qualify to
      `refs/tags/shared-name` (preferred) or invert expectation; record
      choice in implementation.md
- [x] A1a ambiguity test: explicit collision fixture; outcome from
      live git; success carries only `{:sha s}`, no warnings surfaced
- [x] A1b ruled classes: uppercase full SHA equals lowercase; sha256
      fixture with skip-with-reason when unsupported; remote-tracking
      ref equals its target
- [x] A3 tests: `no-such-ref`, `--help`, `--upload-pack=...` each give
      one `{:error msg}` naming the input; no throw
- [x] A4 guard regressions kept: non-string revision, non-string
      repo-path, non-repo path errors unchanged
- [x] Replace/invert old-restriction tests per the full inventory in
      plan.md slice 1 step 3: `git_test.clj` (`abbreviated-sha-gives-error`,
      `changed-files-abbreviated-sha-gives-error`,
      `head-specifier-gives-error`, `unresolvable-specifier-gives-error`,
      wording-only updates to `unknown-revision-gives-error`,
      `changed-files-unknown-revision-gives-error`,
      `changed-files-tree-named-tag-gives-error`) and `core_test.clj`
      (`changed-files-between-abbreviated-sha-gives-error`;
      `diff-revision-range-bad-endpoint-revisions-give-listing-errors-fails`
      — abbreviated-SHA case becomes a success expectation, unresolvable
      case kept for the error path)
- [x] Grep sweep during replacement: search `abbrev` in addition to
      "revision not found" / "not accepted", so abbreviated-SHA
      assertions without the old error phrases are caught
- [x] `clj -M:test` green

## Slice 2: CLI end-to-end and documentation sweep

- [x] A2 CLI tests: broadened forms give exit 0, one diff asserted equal
      to the CLI result of passing both endpoint full SHAs (direct
      equality, per A2's "results identical"); unresolvable revision
      gives one
      `structdelta:`-prefixed stderr line, empty stdout, exit 1;
      option-looking inputs fail the same way (A3 at CLI); update the
      pinned `revision not found: no-such-ref` match in
      `cli_test.clj/failure-bad-revision` to the new error wording
- [x] Update doc strings: namespace docs and `checkout-revision`,
      `changed-files` (`git.clj`), `changed-files-between`
      (`core.clj`); drop "abbreviated revision" wording per plan slice 2
      step 2
- [x] Update README and bb.edn task docs to describe broadened
      acceptance (simplified technical English)
- [x] Grep sweep: no stale "abbreviated SHA"/"full 40-hex only"
      restriction claims in tests, docs, or error strings

## Slice 3: dual-runtime verification and artifacts

- [x] `clj -M:test` green (A6)
- [x] `bb test` green (A6); note sha256 skip behaviour
- [x] Update steps.md, implementation.md; commit

## Review follow-ups

- [x] A1a strengthening: assert live git emitted a non-blank warning on
      stderr for the `shared-name` collision (fixture precondition), and
      add one constructed case where an ambiguous input fails in git,
      asserting one `{:error msg}` naming the input; or record why no
      deterministic git-failing ambiguity is constructible
- [x] A2 letter: add a direct library-level test passing a broadened form
      (e.g. `HEAD~1`) to `diff-revision-range`, asserting the listing
      equals the equivalent full-SHA run, instead of relying on CLI
      end-to-end coverage only

## Review follow-ups (test-shaper pass, 2026-12-15)

- [x] Extract sha256 fixture helpers (`run-git-init-sha256!`, `configure-repo!`)
      into `git_fixtures.clj` as a named fixture function; ensure the
      sha256 repo applies the same hermiticity settings (`core.autocrlf`,
      `diff.renames`) as `init-repo!` to prevent config drift. Replace
      inline setup in `resolve-revision-sha256-repository-resolves-succeeds`
      with the extracted fixture call.
- [x] Remove or downgrade the git-version-dependent stderr warning assertion
      in `resolve-revision-ambiguous-name-matches-live-git-succeeds`; the
      contract (structdelta delegates resolution to git) does not require
      git to emit warnings, so a version that suppresses the warning causes
      a false failure. Either drop the precondition or make it informational
      rather than assertion-failing.

## Test-shaper review (second pass, 2026-12-15)

- [x] Split `resolve-revision-ambiguous-name-matches-live-git-succeeds` to test one concern: the primary delegation contract (ambiguous name equals live git). Move the result-shape invariant (`#{:sha}` key set) to a separate test reusing any unambiguous case. Drop or relocate the conditional stderr check.
- [x] Refactor `init-repo!` in `git_fixtures.clj` to call `configure-repo!` after its `git init`, so the hermiticity config has a single definition. Currently `init-repo!` and `configure-repo!` each contain the same five config calls independently; they can drift silently.
- [x] Replace `.contains ^String` with `str/includes?` in `assert-error-mentions-path` (`git_fixtures.clj`) and in `cli_test.clj/failure-outside-repo`, for consistency with the project's dominant substring-check idiom.

## Test-shaper review (third pass, 2026-12-15)

### A3 / boundary coverage

- [ ] Add empty-string and whitespace-only revisions to the
      `resolve-revision-unresolvable-inputs-give-one-line-error-succeeds`
      input vector; for the empty case assert the message is non-blank
      and one line instead of the verbatim-inclusion check (which is
      vacuously true for `""`)

### A1 / oracle meaningfulness

- [ ] Make `live-commit-sha` (`git_test.clj`) fail loudly when the
      oracle invocation exits non-zero (assert `:exit` before returning
      `:out`), so an oracle failure reports "oracle precondition" rather
      than a misleading equality failure against production

### A1b / economy of setup

- [ ] Extract the inline repo construction in
      `resolve-revision-sha256-repository-resolves-succeeds` into a
      named fixture (e.g. `fx/create-single-commit-sha256-fixture!`)
      mirroring the existing `create-*` fixture family

### A1a / label hygiene

- [ ] Relabel `resolve-revision-success-result-carries-only-sha-key`:
      it currently claims "A1a" but tests the result-map shape; give it
      its own criterion label so each label maps to one test

### Naming consistency

- [ ] Decide and record a convention for error-path tests that assert
      structured errors: `resolve-revision-unresolvable-inputs-give-one-line-error-succeeds`
      fuses the file's `-gives-error` and `-succeeds` suffixes; either
      rename to match the surrounding family or add a comment stating
      the deliberate choice

### Skip visibility

- [ ] Make the sha256 skip observable in CI output (e.g. `println` a
      warning alongside the reason-stating assertion), so an invisible
      green pass is at least logged

### Assertion style consistency

- [ ] Unify success-result assertions for `resolve-revision` on one
      style (full-map equality, given the explicit single-key test) or
      record why key-projection and full-map styles coexist

### Comment accuracy / mechanics

- [ ] Fix stale brace-spelling comments: `git_test.clj` (~line 836) and
      `git_fixtures.clj` (`create-revision-refs-fixture!` docstring,
      ~line 504) write unbraced reflog forms (close-brace suffix only) while the code uses the braced HEAD@0} / HEAD@1}
      specifiers; correct both and fix the "above uses the braced spelling" sentence
- [ ] Reword or honour the claim in
      `resolve-revision-equivalence-accepted-specifiers-succeeds` that
      the abbreviated SHA "is not tied to a hardcoded prefix length":
      the code hardcodes `(subs head 0 7)`; also consider extracting an
      `fx/abbrev` helper since seven sites hardcode 7
- [ ] Align `let` bindings in `diff-revision-range-broadened-form-equals-full-sha-succeeds`
      (core_test.clj) and `success-broadened-revisions-match-full-sha-run`
      (cli_test.clj) with the surrounding files' column style; drop the
      redundant `str/trim` around `fx/run-git!` in
      `resolve-revision-equivalence-accepted-specifiers-succeeds`
