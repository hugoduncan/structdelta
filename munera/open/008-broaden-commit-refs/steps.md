# Steps: broaden accepted commit refs

## Review follow-ups (post-eighteenth-pass implementation, 2026-12-15)

- [x] Fix `resolve-revision-caret-input-gives-error` — the test is
      vacuous against change #4 (hex output validation): git rejects
      `^HEAD`/`^main` at the rev-parse level before output validation
      fires, so removing the `re-matches` block would not fail this
      test. Either find a caret-prefixed input that makes git exit 0
      with a non-hex stdout (empirically verify), or replace with a
      `with-redefs` shim on `run-git` that returns
      `{:exit 0 :out "^malformed" :err ""}` to exercise the validation
      branch directly (robustness: meaningful failures)

## Code-shaper review (eighteenth pass, 2026-12-15)

- [x] Thread `repo-canonical` out of `prepare-checkout-dir`'s success
      value (e.g. `{:created? b :repo-canonical s}`) and delete the
      second `canonicalize-pair` call in `checkout-revision` (`git.clj`):
      the re-run duplicates canonicalisation purely to recover one
      string, adds a whole error branch and nested let, and pushes the
      function to ~6 levels of nesting (simplicity: single responsibility;
      locally comprehensible)
- [x] Fix the `canonicalize-pair` docstring claim (`git.clj`, ~line 124):
      it says "A non-string input gives the standard 'must be a string'
      guard error", but `canonicalize-one` catches only `fs/canonicalize`'s
      throw and emits "could not canonicalize <label>: …". Either correct
      the docstring to describe the real output or add a string guard so
      the claim becomes true (consistency: docstring/code coherence)
- [x] Guard `run-git` (`git.clj`) against NUL-byte strings: a
      `repo-path` containing an embedded `\u0000` reaches `process/shell`
      and throws `InvalidPathException` (verified), so every public entry
      point that accepts repo-path breaks its "never throws" contract.
      Catch in `run-git` and map to `{:exit 128 :err ...}` (single choke
      point), or pre-guard with a NUL check alongside `repo-path-error`;
      add a regression test (robustness: enforceable invariants)
- [x] Validate `resolve-revision`'s success output (`git.clj`): inputs
      beginning with `^` (e.g. `"^HEAD"`) make git echo back a malformed
      value — verified `{:sha "^c950fbb…"}` with a literal caret, which
      flows on as data into fetch args and `changed-files-by-sha`. Check
      `(:out r)` against a hex pattern (e.g. `[0-9a-f]+`, bounded idiom)
      before returning `{:sha s}`; otherwise return `{:error ...}`, so the
      "success yields a commit SHA" invariant is enforced as code, not by
      trusting git's input parsing (robustness: enforceable invariants)

## Code-shaper review (seventeenth pass, 2026-12-15)

- [x] Thread the canonical repo path from `prepare-checkout-dir`/
      `canonicalize-pair` into `perform-checkout` instead of recomputing
      `(fs/canonicalize repo-path)` there: the duplicate derivation is the
      only plausible throw source behind `checkout-revision`'s new catch, so
      passing it as data removes the exception-based flow control (simplicity:
      xor(computation, flow_control); robustness: policy-validated path not
      carried into mechanism). Give the remaining catch an honest generic label
      rather than reusing `"git checkout failed: "`, which names a different
      cause (consistency/robustness), and reassess whether
      `checkout-revision-thrown-checkout-deletes-created-dir-succeeds` still
      guards a reachable state
- [x] Record the `directory-not-empty?` policy decision: a failed inspection
      (e.g. permission error, which would not fail later) is swallowed to
      `false`, so checkout can proceed into a possibly non-empty directory;
      separate "refuse when emptiness cannot be verified" from the list-dir
      mechanism (tri-state return or propagate into the uniform `{:error msg}`
      shape), and drop the dead single-arity of `canonicalize-one` whose `"path"`
      label is off-vocabulary and has no caller (robustness: policy/mechanism;
      simplicity/consistency: local comprehension, naming)
- [x] Apply the `one-line` idiom at the remaining raw-`ex-message` catch sites
      in core.clj (`changed-lines-result` outer catch, `parse-root`,
      `analyse-clojure-entry`, `with-two-checkouts`) or record that multi-line
      throw messages are accepted there (consistency: idioms)

## Code-shaper review (fourteenth pass, 2026-12-15)

- [x] Guard `diff-revision-range` (`core.clj`) with the repo check before
      resolving revisions: it calls `git/resolve-revision` without a
      `repo-or-error` guard, so a non-repo directory yields the misleading
      `"cannot resolve revision: \"HEAD\""` instead of the standard
      `"<path>: not a git repository"`. Every other public entry point
      (`changed-files`, `checkout-revision`) guards first. Expose or reuse
      the repo guard, and add the missing test
      `diff-revision-range-non-repo-dir-gives-error` in `core_test.clj`
      (asserts the error names the path and matches "not a git repository")
      (robustness: enforceable invariants; closes R1/R4)
- [x] Flatten or collapse raw git stderr before surfacing it in error
      messages (`git.clj`: `perform-checkout`'s init/fetch/checkout
      failures and the diff-tree failure path pass `(:err r)` verbatim):
      multi-line or locale-translated stderr flows into `cli.clj/fail!`,
      which can break D-07's exactly-one-stderr-line contract. Pin C
      locale in `run-git`'s env map (matching `core.clj/changed-lines-result`)
      and collapse embedded newlines to spaces (or one summary line) at
      the surfacing sites (robustness: enforceable invariants)
- [x] Extract the temp-dir/checkout lifecycle out of `diff-revision-range`
      (`core.clj`, ~lines 350–387): the body nests eight levels and tracks
      both temp dirs through `volatile!` + `try/finally`. Extract a private
      helper (e.g. `with-two-checkouts`) so the "if second creation fails,
      first is cleaned up" invariant is local rather than traced through
      interleaved mutable-state code; the remaining body then reads
      resolve → list → analyse at ≤3 levels (simplicity: locally
      comprehensible; robustness: orthogonal concerns)
- [x] Deduplicate the resolve-pair idiom and drop the redundant re-resolution:
      `diff-revision-range` resolves both revisions up front, then
      `changed-files-between` → `git/changed-files` runs `repo-or-error`
      plus two more `rev-parse` calls on the already-resolved SHA strings,
      and the identical "resolve a; conditionally resolve b; merge errors"
      block exists in both `core.clj` and `git.clj` with divergent binding
      names (`resolve-error` vs `res-error`). Add one shared pair-resolution
      helper (or a private diff/list path over resolved SHAs) so the
      facade skips redundant spawns and the idiom has one definition
      (simplicity: single responsibility; consistency: idioms/naming)
- [x] Rename `not-a-repo-error`'s parameter `path` to `repo-path`
      (`git.clj`, ~line 96): every other public function in the namespace
      uses `repo-path` for a repository path (consistency: naming)

## Code-shaper review (thirteenth pass, 2026-12-15)

- [x] Fix `perform-checkout` (`git.clj`): the fetch source uses raw
      string concatenation `(str "file://" repo-canonical)`, which
      produces an invalid URL for repo paths containing spaces, `#`,
      `%`, or non-ASCII characters. Git accepts plain local paths
      without the `file://` scheme. Remove the scheme prefix (pass
      the canonicalised path directly to `git fetch`) or percent-encode
      via `java.net.URI`. Add a fixture test with a space in the repo
      path (robustness: enforceable invariants)
- [x] Resolve revisions once in `diff-revision-range` (`core.clj`):
      the function resolves both revisions twice — once inside
      `changed-files-between` and again via `git/checkout-revision`.
      In a repo with concurrent writers the listing and checkouts can
      disagree silently. Resolve both SHAs up front (via
      `structdelta.git/resolve-revision`), pass them to the listing
      and both checkouts, and delete the docstring caveat that
      acknowledges the current design (robustness: orthogonal
      concerns)

## Code-shaper review (twelfth pass, 2026-12-15)

- [x] Wrap `path` in `(pr-str path)` inside `not-a-repo-error`
      (`git.clj`): every other error message that names user-supplied
      input uses `pr-str`; this function is the exception
      (consistency: data shapes)
- [x] Rename `cli-equivalence!` to `assert-cli-equivalence!` in
      `cli_test.clj`: siblings use the `assert-*!` prefix pattern
      (consistency: naming)

## Code-shaper review (eleventh pass, 2026-12-15)

- [x] Sanitise the raw input in `resolve-revision`'s error message
      (`git.clj`): a revision containing `\n` flows verbatim into
      `cli.clj/fail!`, producing multi-line stderr and violating the
      pinned D-07 one-line contract. Replace with `(pr-str revision)`
      or substitute newlines, and add a newline-bearing input to the
      A3 unresolvable-input test list (`git_test.clj`) (robustness:
      enforceable invariants)
- [x] Correct the production comment on the trailing `--` in
      `resolve-revision` (`git.clj`): it claims the `--` protects
      against option injection, but the real guard is that production
      always appends `^{commit}`, so no input ever reaches git in a
      bare option position. The comment misattributes the safety
      invariant; fix it to name `^{commit}` as the actual mechanism
      (robustness: enforceable invariants / latent fragility)
- [x] Extract "not a git repository" message construction into a
      shared helper or constant used by both `cli.clj/run` and
      `git.clj/repo-or-error`: currently two independent sites build
      the same wording, so a future change to one silently diverges
      (consistency: data shapes; robustness: policy/mechanism
      separation)

## Test-shaper review (tenth pass, 2026-12-15)

- [x] Implement `run-git!` (`git_fixtures.clj`) in terms of
      `run-git-result` so the hardened env map and hermiticity caveat have
      one definition; today both functions carry their own literal copy of
      the same env contract, so a future fix must be applied twice
      (simplicity/consistency: minimal incidental setup, fixtures)
- [x] Add an environment precondition `deftest` (git_test.clj, alongside
      `utf-8-native-encoding-precondition-succeeds`) asserting that
      `GIT_DIR`, `GIT_WORK_TREE`, `GIT_INDEX_FILE`, and
      `GIT_CONFIG_COUNT` are unset in `(System/getenv)`, with a message
      naming the variable. This supersedes the fourth-pass decision to skip
      the hermiticity guard for lack of precedent: that precedent does
      exist (robustness: deterministic, meaningful failures)
- [x] Include the offending values in `assert-error-mentions-path`'s
      failure message (`git_fixtures.clj`): currently static text that omits
      both the expected path and the actual error, unlike every sibling
      helper in the file (consistency: assertion style, meaningful failures)
- [x] Pin the failure class in `failure-option-looking-revision`
      (`cli_test.clj`): assert the stderr message includes "cannot resolve
      revision" for each case, so a regression that rejects option-looking
      input via a different error path (e.g. a usage path echoing both
      endpoints) fails instead of passing on shape alone (robustness:
      behavior-focused / non-vacuous detection of A3's contract)

## Test-shaper review (ninth pass, 2026-12-15)

- [x] Extract the baseline validation block (~8 lines: parse stdout as
      EDN map, assert `(map? form)`, assert `(seq (:files form))`) from
      `success-broadened-revisions-match-full-sha-run` (`cli_test.clj`)
      into a named helper (e.g. `assert-non-empty-diff-baseline!`), so the
      test's arrange/act/assert structure is not buried under validation
      guards before the first equivalence check (simplicity: locally
      comprehensible)
- [x] Correct or remove `resolve-revision-success-result-carries-only-sha-key`
      (`git_test.clj`): its comment claims full-map equality "cannot" pin
      the key set, but `(is (= {:sha expected} result))` in the equivalence
      test already fails on any extra key. Either delete the standalone test
      (the equivalence test's map equality is the real pin) or keep it but
      correct the comment to state its residual value is named documentation
      of the invariant, not unique detection (economy: minimal redundant tests)
- [x] Return `{:tag "v1.0"}` from `create-revision-refs-fixture!`'s post
      thunk (`git_fixtures.clj`), matching the idiom used by
      `create-status-matrix-fixture!`, so consumers reference the tag name
      via the fixture map instead of hardcoding `"v1.0"` in specifier tables
      (consistency: data shapes)

## Test-shaper review (eighth pass, 2026-12-15)

- [x] Assert non-empty baseline in `success-broadened-revisions-match-full-sha-run`
      (`cli_test.clj`): after parsing the baseline stdout as EDN, assert
      `(seq (:files form))` so a fixture regression that produces an empty
      diff cannot make all equivalence checks pass vacuously (robustness:
      meaningful failures)
- [x] Replace the `(is true "skipped: ...")` in the sha256 skip path
      (`git_test.clj/resolve-revision-sha256-repository-resolves-succeeds`)
      with a non-passing marker (e.g. remove `is true`, keep only the
      println guard) so the skip is not counted as a passing assertion in
      test output and CI readers cannot miss it (robustness: meaningful
      failures / simple: single concern per deftest body)

## Test-shaper review (seventh pass, 2026-12-15)

- [x] Correct the over-stated escape-hatch claim in `live-commit-sha`'s
      docstring (`git_test.clj`): it says "the A3 behavioural tests catch"
      a both-sides break of the production command shape, but the A3
      option-looking tests do not discriminate the trailing `--` —
      empirically (git 2.56.1), `rev-parse --verify <input>^{commit}` and
      the same without `--` both fail identically for option-looking
      inputs, because production appends `^{commit}` to every input before
      it reaches git, so no input ever sits in a bare option position.
      Deleting `--` from production would leave the whole suite green; the
      only part of the command shape A3 actually pins is the `^{commit}`
      peel (via `changed-files-tree-named-tag-gives-error`). Either fix
      the docstring to state that narrow claim, or add a call-shape pin
      (e.g. an analogous shim recording rev-parse invocations and asserting
      the recorded args end in `"--"`) so the documented mechanism is
      discriminating (robustness: meaningful failures / vacuous detection)

## Test-shaper review (fifth pass, 2026-12-15)

- [x] Remove the redundant `raw` oracle precondition in
      `resolve-revision-ambiguous-name-matches-live-git-succeeds`
      (`git_test.clj`): it runs a second raw `rev-parse --verify
      shared-name^{commit} --` and asserts `(zero? (:exit raw))`, but
      the following `live-commit-sha` call already guards the same exit
      status with a clear failure message. Two oracle invocations of the
      same command make the authoritative precondition ambiguous; drop
      `raw` (simplicity: minimal incidental setup)
- [x] Make `hex-named-ref-resolves-correctly-succeeds` (`git_test.clj`)
      discriminating: the branch `abcdef1` points at `sha1`, so ref-name
      resolution and abbreviated-SHA object-prefix resolution are
      indistinguishable — a regression that ignores refs still passes.
      Point the branch at a different commit (e.g. `sha2`) and assert
      `:sha` equals that commit, so mis-resolution fails (robustness:
      behavior-focused / non-vacuous detection)
- [x] Fix the precondition charset in
      `utf-8-native-encoding-precondition-succeeds` (`git_test.clj`): it
      probes `Charset/defaultCharset` (`file.encoding`), but the actual
      precondition for spawning git with the `"wörld.txt"` argument is
      native argument encoding (`sun.jnu.encoding`). These are
      independent on modern JVMs (Java 18+ C-locale: default=UTF-8, jnu
      may be ASCII), so the guard can report green while
      `create-changed-files-fixture!` silently mangles the name. Probe
      the native charset explicitly (note the existing babashka/sci
      constraint: no single-arg `Charset/forName` overload) so a failing
      environment is named as the fixture precondition it is (robustness:
      meaningful failures). Pre-existing test, but its misleading comment
      was introduced by this task

## Test-shaper follow-ups (2026-12-15) — completed 2026-12-15 (see implementation.md)

- [x] Make the A1a ambiguity fixture discriminating: tag and branch
      `shared-name` both point at `sha1`, so any resolution outcome
      equals every alternative pick and a wrong-precedence regression
      passes green. Point the branch at a different commit (e.g.
      `sha2`) as
      `qualified-tag-ref-resolves-in-name-collision-succeeds` already
      does; expected value stays live-git-derived
- [x] Extract a CLI failure-shape helper in `cli_test.clj` (sibling of
      `cli-equivalence!`, e.g. `assert-cli-failure!`) asserting exit 1,
      empty stdout, one `structdelta:`-prefixed stderr line, and message
      inclusion; use it in `failure-outside-repo`, `failure-bad-revision`,
      `failure-option-looking-revision`, and the pre-existing
      `failure-wrong-argument-count`; switch the option-looking test's
      `Pattern/quote`+`re-find` inclusion check to `str/includes?`
- [x] Resolve the naming contradiction in
      `resolve-revision-unresolvable-inputs-give-one-line-errors`: its
      comment states error-path tests end in `-gives-error`, but the
      name does not, and implementation.md claims the rename matched the
      family. Either rename to a `-gives-error` form or record why this
      distinct suffix is deliberate (one line, one message, blank inputs)
- [x] Fix the fixture-notes comment in
      `resolve-revision-equivalence-accepted-specifiers-succeeds`
      ("three commits give branch~1"): `create-revision-refs-fixture!`
      has exactly two commits, where `branch~1` is still valid
- [x] Complete the git-env hermiticity caveat in
      `git_fixtures.clj` (`run-git-result`/`run-git!`): alongside
      `GIT_DIR`, document that `GIT_WORK_TREE`, `GIT_INDEX_FILE`, and
      `GIT_CONFIG_COUNT`/`GIT_CONFIG_KEY_*`/`GIT_CONFIG_PARAMETERS`
      also leak into fixtures and the code under test; optionally add a
      suite-level guard failing fast when any of them is set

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
      (`refs/heads/main`, `refs/tags/v1.0`), `HEAD@{0}`/`HEAD@{1}`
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

- [x] Add empty-string and whitespace-only revisions to the
      `resolve-revision-unresolvable-inputs-give-one-line-error-succeeds`
      input vector; for the empty case assert the message is non-blank
      and one line instead of the verbatim-inclusion check (which is
      vacuously true for `""`)

### A1 / oracle meaningfulness

- [x] Make `live-commit-sha` (`git_test.clj`) fail loudly when the
      oracle invocation exits non-zero (assert `:exit` before returning
      `:out`), so an oracle failure reports "oracle precondition" rather
      than a misleading equality failure against production

### A1b / economy of setup

- [x] Extract the inline repo construction in
      `resolve-revision-sha256-repository-resolves-succeeds` into a
      named fixture (e.g. `fx/create-single-commit-sha256-fixture!`)
      mirroring the existing `create-*` fixture family

### A1a / label hygiene

- [x] Relabel `resolve-revision-success-result-carries-only-sha-key`:
      it currently claims "A1a" but tests the result-map shape; give it
      its own criterion label so each label maps to one test

### Naming consistency

- [x] Decide and record a convention for error-path tests that assert
      structured errors: `resolve-revision-unresolvable-inputs-give-one-line-error-succeeds`
      fuses the file's `-gives-error` and `-succeeds` suffixes; either
      rename to match the surrounding family or add a comment stating
      the deliberate choice

### Skip visibility

- [x] Make the sha256 skip observable in CI output (e.g. `println` a
      warning alongside the reason-stating assertion), so an invisible
      green pass is at least logged

### Assertion style consistency

- [x] Unify success-result assertions for `resolve-revision` on one
      style (full-map equality, given the explicit single-key test) or
      record why key-projection and full-map styles coexist

### Comment accuracy / mechanics

- [x] Fix stale brace-spelling comments: `git_test.clj` (~line 836) and
      `git_fixtures.clj` (`create-revision-refs-fixture!` docstring,
      ~line 504) write unbraced reflog forms (close-brace suffix only) while the code uses the braced HEAD@{0} / HEAD@{1}
      specifiers; correct both and fix the "above uses the braced spelling" sentence
- [x] Reword or honour the claim in
      `resolve-revision-equivalence-accepted-specifiers-succeeds` that
      the abbreviated SHA "is not tied to a hardcoded prefix length":
      the code hardcodes `(subs head 0 7)`; also consider extracting an
      `fx/abbrev` helper since seven sites hardcode 7
- [x] Align `let` bindings in `diff-revision-range-broadened-form-equals-full-sha-succeeds`
      (core_test.clj) and `success-broadened-revisions-match-full-sha-run`
      (cli_test.clj) with the surrounding files' column style; drop the
      redundant `str/trim` around `fx/run-git!` in
      `resolve-revision-equivalence-accepted-specifiers-succeeds`

## Test-shaper review (sixth pass, 2026-12-15)

- [x] Fix the stale reflog-spelling docstring in `create-revision-refs-fixture!`
      (`git_fixtures.clj` ~line 524): it still wrote the wrong brace spelling for the reflog specifiers (HEAD@{0}/HEAD@{1})
      while all test bodies use the correct form; commit
      a6ed6dd fixed only the `git_test.clj` site, leaving contradictory
      spellings (consistency: fixtures/formatting)
- [x] Record why the abbreviation source differs between suites:
      `cli_test.clj/success-broadened-revisions-match-full-sha-run` derives
      its abbreviated SHA from the fixture binding (`fx/abbrev sha2`) while
      `git_test.clj/resolve-revision-equivalence-accepted-specifiers-succeeds`
      derives it from a live-git oracle; either unify or add a one-line
      comment at each site (consistency: data shapes/test abstractions)
- [x] Reconcile the commit-peel spelling for tag `v1.0`: `cli_test.clj` uses
      `v1.0^{commit}` while `git_test.clj` uses `v1.0^{}`; steps.md/plan pin
      `v1.0^{}` as the peel specifier, so either switch the CLI case or mark
      the two as deliberate distinct cases with comments (consistency)
- [x] Make the blank-input branch in
      `resolve-revision-unresolvable-inputs-give-one-line-errors`
      (`git_test.clj` ~lines 908–921) consistent with the suite's error
      assertion helpers: extract the empty-string case into its own test or
      comment why this test deliberately inlines the idiom (consistency:
      assertion style/test abstractions)
- [x] Guard the return value of `live-commit-sha` (`git_test.clj`
      ~lines 751–765): after a failed oracle precondition it still returns
      `(str/trim (:out r))` (empty string), producing a second, misleading
      equality failure against production; match the existing oracle-helper
      convention by returning nil on failure so only the explanatory assertion
      surfaces (robustness: meaningful failures)

## Code-shaper review (sixteenth pass, 2026-12-15)

- [x] Flatten `prepare-checkout-dir` (`git.clj`): the body now nests to
      ~7 levels (`if-not` → `let` → `try/catch` → sentinel compare →
      inner `let` → `cond`), and the `created?` flag is a
      resource-lifecycle concern smuggled out of a try block via a
      throwaway `_` binding. Extract e.g. a
      `canonicalize-pair repo-path checkout-dir` helper returning
      `[repo-canonical checkout-canonical]` or an error map, and handle
      the create/track step at that boundary, so each branch is locally
      comprehensible (simplicity: locally comprehensible; single
      responsibility)
- [x] Make the cleanup in `checkout-revision` (`git.clj`) exception-safe:
      the created-dir deletion sits after `perform-checkout` returns and
      outside any try/finally. If `perform-checkout` throws (e.g. its
      own unguarded `(fs/canonicalize repo-path)`), the created
      directory leaks AND the "never throws" contract is broken by
      propagation, so the documented invariant ("clean up on every
      failure path") only holds when `perform-checkout` returns a map.
      Wrap the call so cleanup keyed off `:created?` runs in a finally
      (or catch-and-convert), and add a regression test using
      `with-redefs` to make `perform-checkout` throw
      (robustness: enforceable invariants)
- [x] Fix canonicalize error attribution in `prepare-checkout-dir`
      (`git.clj`): both `canonicalize(repo-path)` and
      `canonicalize(checkout-dir)` share one try, but the error names
      only checkout-dir; if repo-path fails to canonicalise, the message
      points at the wrong input (contradicts A4's "one error naming the
      input"). Either give each call its own try/error or name both
      values; correct the inline comment whose claim is stronger than
      the code (robustness: enforceable invariants; consistency: data
      shapes)
- [x] Record the precise invariant for `:created?` tracking
      (`prepare-checkout-dir`, `git.clj`): `created?` is computed via
      `fs/exists?` separately from `create-dirs`, so under a concurrent
      creator a failed checkout can delete a directory this call did not
      create. Given single-threaded use and best-effort deletion this is
      acceptable, but the comment should state the invariant as "the dir
      did not exist at check time" rather than implying "created by this
      call", or use an atomic alternative if strictness matters
      (robustness: enforceable invariants / latent fragility)

## Code-shaper review (fifteenth pass, 2026-12-15)

- [x] Guard `repo-root` (`git.clj`) against non-string `dir`: it reaches
      `fs/directory?` unguarded, so `(diff-revision-range :foo "a" "b")`
      throws instead of returning an error, contradicting the
      "Never throws" docstring (verified: IllegalArgumentException from
      `:as-file`). Every other public entry point guards via
      `repo-path-error`. Guard in `repo-root` (return nil for non-strings)
      or in `diff-revision-range` via the shared `repo-path-error`, and add
      a regression test (robustness: enforceable invariants; closes R4)
- [x] Clean up the checkout directory when `perform-checkout` fails
      (`git.clj`): `prepare-checkout-dir` creates the dir, then any init/
      fetch/checkout failure returns an error leaving partial state behind
      for direct `checkout-revision` callers (the CLI path cleans up its own
      temp dirs in `with-two-checkouts`). Have `prepare-checkout-dir` report
      whether it created the directory and best-effort delete on failure
      paths, or document the caller obligation; prefer cleanup by
      construction (robustness: orthogonal concerns)
- [x] Move both `fs/canonicalize` calls in `prepare-checkout-dir` inside a
      try mapping exceptions to the existing "could not ..." error shape:
      a path containing a NUL byte throws outside the current try, so
      `checkout-revision` can throw on string input (verified), contradicting
      its contract (robustness: enforceable invariants)
- [x] Sanitise remaining raw interpolations in surfaced error messages and
      collapse embedded newlines at core.clj surfacing sites: path/
      checkout-dir values are interpolated without `pr-str`
      (`git.clj` "could not create checkout directory", `core.clj` git-diff
      failure and "no hunk headers ... for" sites), and the `core.clj` diff
      error uses only `str/trim`, which does not collapse embedded newlines,
      unlike the `\n+` → space replacement in git.clj. Paths may contain
      newlines, so multi-line text can reach D-07's one-line rule; use
      `pr-str` for user-supplied values and a shared one-line-collapse
      helper (robustness: enforceable invariants; consistency: idioms)
- [x] Correct the `with-two-checkouts` docstring (`core.clj`): it claims f
      receives and it returns `{:path-a s :path-b s}`, but f actually
      receives `{:path-a :sha-a :path-b :sha-b}` and the function returns
      f's result (the `{:files ...}` shape) on success. Fix at this
      cross-namespace seam where callers depend on documented shapes
      (consistency: data shapes)

## Review follow-ups (post-eighteenth-pass implementation review, 2026-12-15)

- [x] Rename `checkout-revision-null-byte-checkout-dir-gives-error`
      to use `nul-byte` spelling, matching the new tests and the source
      function `nul-byte-in?` (consistency: naming)
- [x] In `prepare-checkout-dir`, move the eager `directory-not-empty?`
      check after the containment (`starts-with?`) check so a permission
      error on an inside-repo path does not preempt the more actionable
      "must not be inside" error (robustness: error precedence)

## Review follow-ups (post-eighteenth-pass second review, 2026-12-15)

- [ ] Add a regression test for the `directory-not-empty?` tri-state
      error branch in `prepare-checkout-dir` (`git.clj`): the new "could
      not inspect checkout directory" path (when `list-dir` throws) has no
      test. A `with-redefs` shim on `fs/list-dir` to throw, then assert
      `checkout-revision` returns an error map naming the directory and
      does not create or enter it, would pin this branch (robustness:
      meaningful failures; the safety rationale — a failed inspection
      cannot prove emptiness — is untested)
- [ ] Add a test for NUL byte in a git *argument* (not just `dir`): the
      guard `(some nul-byte-in? args)` is only exercised via the `dir`
      disjunct. A test with NUL inside `revision` (e.g.
      `resolve-revision repo "a\u0000b"`) would pin that half of the
      condition; otherwise removing it passes all tests (robustness:
      meaningful failures)
