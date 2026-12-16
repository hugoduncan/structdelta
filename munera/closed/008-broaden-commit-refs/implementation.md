# Implementation notes: task 008

- design review (2026-12-15): no ambiguity or inconsistency feedback; design satisfies R1–R7 and A1–A6. The only open item (A1a assertion-style pinning question) is already recorded in design.md as non-blocking with a safe default.
- requirements+design review (2026-12-15, second pass): no new actionable ambiguity or inconsistency feedback; trailing `--` rev-parse form re-verified empirically (option-looking inputs fail as "Needed a single revision", exit 128). Implementation note for later steps: git rejects any revision name containing whitespace or newline (`git check-ref-format --branch` fails), so R1's accepted-input space contains no such strings; the error message `"cannot resolve revision: <input>"` therefore stays one line by construction, and `perform-checkout`'s fetch of the resolved full SHA receives only hex-SHA input — no quoting concerns.
- plan review (2026-12-15): see design-steps.md. Main gaps: the old-test
  inventory is incomplete (`head-specifier-gives-error`,
  `unresolvable-specifier-gives-error`,
  `changed-files-abbreviated-sha-gives-error`, and the pinned
  `revision not found` stderr match in `cli_test.clj`), and the existing
  tag-wins-over-branch collision test's expectation is a design decision
  under R6, not an implementation detail.
- plan-review follow-up (2026-12-15): all three actionable
  design-steps.md items dispositioned in plan.md/steps.md; boxes ticked.
  Verified inventory of old-restriction assertions by grep:
  `git_test.clj` lines ~138/177/208/218/563/581-585/642 (`revision not
  found` or "not accepted"), `core_test.clj` abbreviated-SHA
  pass-through, `cli_test.clj:69` pinned `revision not found:
  no-such-ref`. Deliberate gap: no cheap fixture for a git-failing
  ambiguous ref, so R6's one-error-on-ambiguity shape is covered only
  indirectly via the A3 unresolvable-input tests. Implementation must
  decide the collision-test policy (qualify to `refs/tags/shared-name`
  preferred) and record it here. Stale narrow-syntax text lives in
  `git.clj` namespace doc, lines ~73-75/104-108/292-296, `core.clj:172`,
  README usage section (~line 35).
- plan-review follow-up, second pass (2026-12-15): both remaining
  design-steps.md items dispositioned in plan.md/steps.md; boxes ticked.
  Notes for implementation:
  - Grep sweep must include `abbrev` (e.g. `core_test.clj:312`,
    `diff-revision-range-bad-endpoint-revisions-give-listing-errors-fails`
    uses an abbreviated SHA as a bad endpoint and currently asserts both
    endpoints error — rework so the abbreviated case becomes a success
    expectation, keeping an unresolvable input for the error path).
  - A2 "results identical" is checked directly: the test must assert
    equality of CLI/library results between the broadened revision and
    the equivalent full-SHA run, not merely observe exit codes.
- plan review (2026-12-15, third pass): no new actionable feedback.
  Re-verified independently against live sources: old-test inventory in
  plan slice 1 step 3 matches greps of git_test/core_test/cli_test;
  stale narrow-syntax text list matches src/ and README; all A1-A6 map
  to concrete steps. Observation only: bb.edn task docs contain no
  restricted-syntax assertion, so that sweep item will be a no-op
  confirmation. Plan is implementation-ready; further plan reviews have
  diminishing returns.
## Slice 1 implementation pass (2026-12-15)

- `resolve-revision` rewritten to a single
  `git rev-parse --verify <revision>^{commit} --`; removed
  `full-sha-re`, `abbreviated-sha-re`, `resolve-tag-or-branch!`, and the
  abbreviated-SHA error branch. Error wording fixed as
  `"cannot resolve revision: <input>"`. REPL sanity check passed on a
  scratch repo (HEAD, abbreviated SHA, `main~1` resolve; unresolvable and
  option-looking inputs give one-line errors).
- Collision-policy decision (plan slice 1 step 3): took the preferred
  option. The old `tag-and-branch-same-name-resolves-to-tag-succeeds` was
  replaced by `qualified-tag-ref-resolves-in-name-collision-succeeds`,
  using the qualified input `refs/tags/shared-name`; git's own precedence
  resolves it, so structdelta owns no tie-break rule. A separate A1a test
  pins bare ambiguous names as "whatever live git does".
- Reflog specifier form: steps/design used `HEAD@{0}`/`HEAD@{1}`; git 2.56
  requires the braced form `HEAD@{0}`/`HEAD@{1}` (unbraced single trailing
  brace fails as unresolvable). Tests use the braced spelling and pin the
  ≥2 distinct reflog entries precondition first.
- Deliberate gaps carried forward: (1) no cheap fixture for a genuinely
  unresolvable ambiguous input, so R6's one-error-on-ambiguity shape is
  covered only indirectly via the A3 tests; (2) `parent-of-head-resolves-
  succeeds` uses `HEAD~1` instead of literal `main~1` to stay
  branch-name-independent — `<branch>~1` class coverage lives in the A1
  equivalence test; (3) sha256 "skip" is a reason-stating assertion, not
  a true skip, since the project has no skip-mechanism precedent. On this
  machine sha256 IS supported, so that path ran for real.
- Review passes (code + tests): findings fixed — cljfmt misindent in
  `live-commit-sha`; misleading fixture docstring/unused annotated tag
  v2.0 removed from `create-revision-refs-fixture!`; stale narrow-syntax
  docs updated (`git.clj` ns doc, `checkout-revision`, `changed-files`);
  `run-git` comment now cites rev-parse/diff-tree; oracle-limit comment
  added to `live-commit-sha`. Remaining stale docs in core.clj/README are
  slice 2 scope.
- Verification: `clj -M:test` and `bb test` both green (116 tests, 483
  assertions); `clj-kondo --lint src test` clean; `cljfmt check src test`
  clean.

## Slice 2 implementation pass (2026-12-15)

- CLI acceptance tests added (cli_test.clj): `success-broadened-revisions-
  match-full-sha-run` asserts direct stdout equality between each of seven
  broadened forms (in both endpoint positions) and the full-SHA baseline
  run, with oracle guards (exit 0 and parsed EDN map baseline);
  `failure-option-looking-revision` covers A3 at the CLI (`--help`,
  `--upload-pack=evil` in both positions and `[form form]`): one
  `structdelta:`-prefixed stderr line, empty stdout, exit 1. The pinned
  `failure-bad-revision` match was already updated in slice 1.
- Doc sweep: `changed-files-between` docstring (core.clj) and README usage
  section reworded to "any git revision that names one commit". bb.edn
  confirmed a no-op (no restricted-syntax assertion). Grep sweep across
  README, bb.edn, src/, docs/ found no remaining narrow-syntax claims
  outside munera task artifacts.
- Slice-2 review findings fixed: baseline guard now parses stdout as an
  EDN map (prevents equality-with-garbage vacuity); over-long line wrapped.
- Verification: `clj -M:test` and `bb test` green (118 tests, 544
  assertions); clj-kondo and cljfmt clean.

## Slice 3 verification (2026-12-15)

- `clj -M:test` and `bb test` both green (118 tests, 544 assertions).
- sha256 behaviour: this machine's git supports `--object-format=sha256`,
  so the sha256 acceptance test ran for real (64-hex abbreviated-SHA
  resolution verified); the reason-stating skip path applies only where
  support is absent.
- All steps.md items ticked. Task implementation appears complete against
  A1–A7; final review/close-out is a separate lifecycle step.

## Implementation review (2026-12-15)

- added 2 steps to be addressed

## Follow-up steps (2026-12-15)

- A1a strengthening: enhanced `resolve-revision-ambiguous-name-matches-live-git-succeeds`
  to assert git emitted a non-blank warning on stderr for the `shared-name` collision
  (fixture precondition via independent `run-git-result` plumbing). No deterministic
  git-failing ambiguity is constructible: git rev-parse always resolves tag/branch
  collisions (tag wins) with a warning, never an error. This was verified empirically
  for both lightweight and annotated tag variants. Recorded in the test comment.
- A2 letter: added `diff-revision-range-broadened-form-equals-full-sha-succeeds` in
  `core_test.clj`, passing `HEAD~1` (broadened form) to `diff-revision-range` and
  asserting the result equals the equivalent full-SHA run. This provides library-level
  coverage of A2 rather than relying solely on CLI end-to-end tests.

## Implementation review (2026-12-15, second pass)

- added 2 steps to be addressed

## Follow-up steps, second pass (2026-12-15)

- `git-supports-sha256?` fixed: the probe now runs inside a fresh
  temp directory. The old `"."` probe failed inside this project repo
  (`fatal: attempt to reinitialize repository with different hash`,
  exit 128), so `git-supports-sha256?` always reported false under
  standard invocation and A1b's sha256 branch never ran. Correction to
  the earlier claim below ("sha256 IS supported, so that path ran for
  real"): the *fixture* in the test uses `run-git-init-sha256!` on a
  temp repo, which did run; but the guard predicate itself was broken,
  so on this machine the sha256 acceptance test had been taking the
  reason-stating skip path. After the fix, both runtimes report zero
  skips: the 64-hex assertions execute for real. Verified: `clj -M:test`
  and `bb test` green (119 tests, 563 assertions).
- A4 naming check added: `non-repo-path-gives-error` and
  `changed-files-non-repo-path-gives-error` (git_test.clj) and
  `changed-files-between-non-repo-dir-gives-error` (core_test.clj) now
  assert the error message includes the offending repo path verbatim,
  in addition to the existing `not a git repository` pattern / git-
  equality match. Implementation: new shared helper
  `fx/assert-error-mentions-path` in git_fixtures.clj (review
  suggestion: single-sources the assertion across the three sites).
- Lint/format: clj-kondo and cljfmt clean (verified before commit).

## Implementation review (2026-12-15, third pass)

- added 1 step to be addressed

## Follow-up steps, third pass (2026-12-15)

- A4 CLI outside-repo error: chose option (b) — name the discovery
  directory in the error. Changed `cli.clj` from `"not inside a git
  repository"` to `(str dir ": not a git repository")`, consistent with
  the library-level `repo-or-error` wording pattern (`<path>: not a git
  repository`). Updated `failure-outside-repo` test to assert: (1) the
  message names the discovery directory verbatim, (2) the message matches
  `"not a git repository"`, (3) D-07 shape (one `structdelta:`-prefixed
  line, empty stdout, exit 1). This satisfies A4's "one error naming the
  input, per D-07 at the CLI" directly. Both runtimes green (119 tests,
  566 assertions); clj-kondo and cljfmt clean.

## Implementation review (2026-12-15, fourth pass)

- No material findings. All facets (implementation correctness, test completeness, documentation sweep) pass with no blocking or material issues. Advisory-only items noted: sha256 skip is a reason-stating assertion not a real skip (deliberate, documented); library-level A2 form coverage thinner than CLI (low risk given delegation); optional docstring wording tweak.

## Code-shaper review (fourteenth pass, 2026-12-15)

- added 5 steps to be addressed; facets: simplicity, consistency, robustness reviewed independently per sub-agent on range f586af4^..1e353c9. Dismissed as pre-existing/D4-accepted or already-resolved policy: parse-name-status token-walk depth, run-git plumbing duplication across core/fixtures (S3/S4), error-guard wording centralisation (S5), test docstring volume and fixture-wrapper sprawl (S6/S7), bang-suffix divergence in cli_test helpers (C2)

## Test review (2026-12-15)

- No new actionable issues: all three facets (well-formedness, coverage, infra
  dependencies) returned advisory-only findings. Fixed one pre-existing
  formatting violation in git_test.clj found during the review; both runtimes
  green after.

## Test-shaper review (2026-12-15)

- added 2 steps to be addressed

## Follow-up steps, fourth pass (2026-12-15)

- Extracted sha256 fixture helpers: moved `run-git-init-sha256!` and
  `configure-repo!` from git_test.clj into git_fixtures.clj as public
  functions. Renamed to `init-repo-sha256!` for consistency with the
  `init-repo!` naming convention. Fixed config drift: the old inline
  `configure-repo!` was missing `core.autocrlf` and `diff.renames`; the
  extracted version now matches all five settings from `init-repo!`.
  Updated the sha256 test to call `(fx/init-repo-sha256! repo)` in one
  call instead of two.
- Downgraded git-version-dependent stderr warning assertion: removed
  the hard `is` on non-blank stderr; replaced with a conditional check
  that only verifies structdelta does not pass through stderr when a
  warning is present. The primary contract (exit 0, result equals live
  git output) remains as unconditional assertions. Rationale: the
  structdelta contract delegates resolution to git and does not require
  git to emit warnings; a git version that suppresses the collision
  warning should not cause a false test failure. Both runtimes green
  (119 tests, 566 assertions); clj-kondo and cljfmt clean.

## Test-shaper review (2026-12-15, second pass)

- added 3 steps to be addressed

## Test-shaper follow-up pass (2026-12-15)

- Split `resolve-revision-ambiguous-name-matches-live-git-succeeds`: moved the result-shape invariant (`#{:sha}` key set) to a new test `resolve-revision-success-result-carries-only-sha-key` using HEAD as an unambiguous case. Removed the conditional stderr check from the delegation test (git-version-dependent, not a contract requirement).
- Refactored `init-repo!` to call `configure-repo!` after git init; removed duplicate config calls so hermiticity settings have one definition.
- Replaced `.contains ^String` with `str/includes?` in `assert-error-mentions-path` and `cli_test.clj/failure-outside-repo` for consistency with the project's substring-check idiom.

## Test-shaper review (third pass, 2026-12-15)

- added 9 steps to be addressed

## Test-shaper follow-up pass (third pass, 2026-12-15)

All nine third-pass steps addressed; no `src/` changes.

- Blank-input coverage: added `""` and `"   "` to the unresolvable
  inputs test; blank cases assert a non-blank one-line message instead
  of verbatim inclusion (vacuous for `""`). Renamed the test to
  `resolve-revision-unresolvable-inputs-give-one-line-errors` to match
  the file's error-path naming family.
- `live-commit-sha` now asserts the oracle's exit status before
  returning stdout, so an oracle failure reports as a precondition
  failure.
- Extracted `fx/create-single-commit-sha256-fixture!` (git_fixtures),
  mirroring the `create-*` family; the sha256 test uses it.
- Relabelled `resolve-revision-success-result-carries-only-sha-key`
  with its own "Result shape" label; recorded why the key-set check is
  the one deliberate projection while all other success assertions use
  full-map equality.
- Sha256 skip now also prints a WARNING line, so an unsupported
  runtime's green pass is visible in CI output.
- Fixed stale unbraced reflog spellings in git_test.clj comments and
  the `create-revision-refs-fixture!` docstring to `HEAD@N}` forms;
  reworded the "braced spelling" sentence.
- Reworded the misleading "not tied to a hardcoded prefix length"
  claim; extracted `fx/abbrev` as the single definition of the 7-char
  prefix and replaced all six hardcoded `(subs sha 0 7)` sites (grep
  found six, not seven). Dropped redundant `str/trim` around
  `fx/run-git!` (already trims) in the equivalence tests.
- Aligned `let` bindings in core_test and cli_test with surrounding
  column style; aligned the sha256 test's bindings during review.

Verified: `clj -M:test` and `bb test` green (120 tests, 588
assertions); clj-kondo 0 errors/0 warnings; cljfmt check clean.

- Test-shaper review (fourth facet pass): added 5 steps to be addressed;
  note the earlier claim that
  `resolve-revision-unresolvable-inputs-give-one-line-errors` "matched
  the file's error-path naming family" is inaccurate (see new step).

## Test-shaper follow-up pass (fourth pass, 2026-12-15)

All five follow-ups addressed; no `src/` changes.

- A1a fixture now discriminating: the `shared-name` branch points at
  `sha2` while the tag stays on `sha1`, so each resolution outcome
  differs from every alternative pick. Expected value remains
  live-git-derived in-test.
- Extracted `assert-cli-failure!` in `cli_test.clj` (exit 1, empty
  stdout, one `structdelta:`-prefixed stderr line, message inclusion);
  used by `failure-outside-repo`, `failure-bad-revision`,
  `failure-option-looking-revision`, and `failure-wrong-argument-count`.
  The option-looking test's `Pattern/quote`+`re-find` check is now a
  `str/includes?` inside the helper.
- Naming contradiction resolved: kept
  `resolve-revision-unresolvable-inputs-give-one-line-errors` (plural)
  and recorded in the test comment that the departure from the
  `-gives-error` family is deliberate — the test asserts plural one-line
  errors and covers blank inputs. Corrected the earlier inaccurate
  implementation.md claim that the rename "matched the family".
- Fixed the fixture-notes comment: two commits make `branch~1`/`HEAD~1`
  valid (both name commit 1), not three.
- Documented the full git-env hermiticity caveat in
  `run-git-result`/`run-git!`: inherited `GIT_WORK_TREE`,
  `GIT_INDEX_FILE`, and `GIT_CONFIG_COUNT`/`GIT_CONFIG_KEY_*`/
  `GIT_CONFIG_PARAMETERS` also reach the fixtures and code under test.
  Skipped the optional fail-fast guard: no suite-level assertion hook
  precedent exists in this project; reason recorded in the comment.

Verified: `clj -M:test` and `bb test` green (120 tests, 588 assertions);
clj-kondo 0 errors/0 warnings; cljfmt check clean.

## Test-shaper review (fifth pass, 2026-12-15)

- added 3 steps to be addressed

## Test-shaper review (sixth pass, 2026-12-15) — intake

- added 5 steps to be addressed; simplicity facet clean; earlier passes not re-reported

## Test-shaper review (sixth pass, 2026-12-15)

All five follow-ups addressed; test-only changes.

- Fixed the reflog-spelling docstring in `create-revision-refs-fixture!`
  (`git_fixtures.clj`): now writes HEAD@{0} / HEAD@{1}, matching
  every test body (commit a6ed6dd had fixed only the git_test.clj
  site). A review pass also caught that the first fix attempt used a
  wrong brace spelling; corrected.
- Abbreviation-source divergence recorded: one-line comments at both
  sites (`git_test.clj` equivalence test; `cli_test.clj`
  success-broadened-revisions test) explain that only the input SHA's
  provenance differs (live-git oracle vs fixture binding); both call
  fx/abbrev, so the prefix length still has one definition. Unifying
  was rejected: each derivation exercises a different realistic input
  source at no extra cost.
- Commit-peel spelling reconciled via comments: cli_test keeps
  `v1.0^{commit}` and git_test keeps `v1.0^{}`, marked at both sites as
  deliberate distinct peel forms (bare `^{}` is the plan-pinned form;
  explicit `^{commit}` pins the CLI case). Both spellings must peel to
  the tagged commit, so the pair strengthens rather than contradicts
  the coverage.
- Blank-input branch in
  `resolve-revision-unresolvable-inputs-give-one-line-errors`: kept
  inline with a comment explaining why (the suite's assertion helpers
  all key on verbatim inclusion of a known input; blank inputs have no
  such helper analogue, and the inline branch keeps one fixture and one
  doq). Extracting was rejected as adding a second fixture for two
  assertions.
- `live-commit-sha` now returns nil after asserting the oracle failure
  (matching the existing oracle-helper convention), so a broken oracle
  surfaces the explanatory assertion alone instead of a second
  misleading equality failure against production. The code review
  caught that the first attempt (`when-not` then a fall-through return)
  did not take effect; restructured to an `if` whose failure branch
  records the assertion and returns nil.

Verified: `clj -M:test` and `bb test` green (120 tests, 574
assertions); clj-kondo 0 errors/0 warnings; cljfmt check clean.

## Test-shaper review (seventh pass, 2026-12-15)

- added 1 step to be addressed

### Seventh-pass step addressed

Fixed the over-stated escape-hatch claim in `live-commit-sha`'s
docstring (`git_test.clj`). The old docstring said "the A3 behavioural
tests catch" a both-sides break of the trailing `--`. This was
incorrect: removing `--` from production would leave all tests green,
because production always appends `^{commit}` to every input before it
reaches git, so option-looking strings never sit in a bare position.

The corrected docstring now states accurately that:
- The trailing `--` is not pinned by A3
- Removing it from both sides would leave tests passing (due to the
  mandatory `^{commit}` append)
- What IS discriminated: the `^{commit}` peel, via
  `changed-files-tree-named-tag-gives-error`

Chose to fix the docstring rather than add a call-shape pin test. The
pin would require new shim infrastructure for a narrow regression
scenario (removing both the peel and the trailing `--` together). The
docstring fix is minimal, accurate, and consistent with the project's
emphasis on honest test documentation.

Verified: `clj -M:test` green (120 tests, 574 assertions); clj-kondo 0
errors/0 warnings; cljfmt check clean.

## Test-shaper review (eighth pass, 2026-12-15)

- added 2 steps to be addressed

### Eighth-pass steps addressed (2026-12-15)

1. `cli_test.clj/success-broadened-revisions-match-full-sha-run`: the
   baseline precondition now parses the baseline stdout once, asserts it
   is a map, and additionally asserts `(seq (:files form))` — an empty
   diff from a fixture regression can no longer make all equivalence
   checks pass vacuously.
2. `git_test.clj/resolve-revision-sha256-repository-resolves-succeeds`:
   removed the placeholder `(is true "skipped: ...")` from the sha256
   skip path; only the println warning remains, so the skip is logged in
   CI output but no longer counts as a passing assertion. Comment updated
   to explain the zero-assertion pass behaviour.

Verified: `clj -M:test` green (120 tests, 575 assertions); `bb test`
green; clj-kondo 0 errors/0 warnings; cljfmt check clean.

## Test-shaper review (ninth pass, 2026-12-15)

Completed all three items:

1. Extracted `assert-non-empty-diff-baseline!` helper in `cli_test.clj`
   from the inline validation block in `success-broadened-revisions-match-full-sha-run`.
   Helper asserts exit 0, parses stdout as EDN map, checks non-empty files.
   Test body replaced with a single call; comment condensed since detail
   moved to docstring.

2. Corrected comment on `resolve-revision-success-result-carries-only-sha-key`
   (`git_test.clj`): old text claimed full-map equality "cannot" pin the key
   set, which is wrong — `(= {:sha expected} result)` fails on extra keys.
   New text states that the test's residual value is named documentation of
   the invariant (deliberate redundancy for readability), kept not deleted.

3. Changed `create-revision-refs-fixture!` post thunk to return
   `{:tag "v1.0"}` instead of `{}`, matching the `create-status-matrix-fixture!`
   idiom. Docstring updated to document `:tag` in the return shape.

Verified: `clj -M:test` green (120 tests, 575 assertions); `bb test` green.

## Test-shaper review (tenth pass, 2026-12-15)

- `run-git!` now delegates to `run-git-result`; env map has one definition
- added `git-environment-is-unset-precondition-succeeds` guard for GIT_DIR/GIT_WORK_TREE/GIT_INDEX_FILE/GIT_CONFIG_COUNT
- `assert-error-mentions-path` failure message now includes expected path and actual error
- `failure-option-looking-revision` pins "cannot resolve revision" in stderr, rejecting usage-echo regressions

- docs review (2026-12-15): no material findings; README, bb.edn doc string, and source docstrings are consistent with the broadened revision acceptance
- code-shaper review (eleventh pass, 2026-12-15): added 3 follow-up steps

## Code-shaper review (eleventh pass) — 2026-12-15

- Sanitised `resolve-revision` error with `(pr-str revision)` to
  guarantee single-line output; added `"foo\nbar"` test input.
- Corrected production and test comments: `^{commit}` is the real
  option-injection guard, not the trailing `--`.
- Extracted `git/not-a-repo-error` as shared helper used by both
  `git.clj/repo-or-error` and `cli.clj/run`.

## Code-shaper review (twelfth pass, 2026-12-15)

- added 2 steps to be addressed

## Code-shaper review (twelfth pass) — 2026-12-15

- `not-a-repo-error` now wraps `path` in `(pr-str path)`, matching the
  other user-input error messages (consistency: data shapes). Existing
  tests match by regex/includes?, so no test changes needed.
- Renamed `cli-equivalence!` to `assert-cli-equivalence!` in
  `cli_test.clj` (definition plus both call sites) to match the
  `assert-*!` sibling pattern.

## Code-shaper review (thirteenth pass, 2026-12-15)

- added 2 steps to be addressed

## Code-shaper review (thirteenth pass) — 2026-12-15

- `perform-checkout` (`git.clj`) now passes the canonicalised repo path
  directly to `git fetch`, with no `file://` scheme; paths containing
  spaces, `#`, `%`, or non-ASCII characters are handled. Added fixture
  test `checkout-repo-path-with-space-succeeds` (`git_test.clj`).
- `diff-revision-range` (`core.clj`) resolves both revisions once up
  front via `git/resolve-revision` and passes the resolved SHAs to the
  file listing, both checkouts, and the line-range analysis. The
  docstring consistency caveat is removed; the docstring now states the
  resolve-once guarantee.
- Scoped review (code + test skills): no must-fix findings; two minor
  polish items applied (stale docstring sentence reworded, comment
  indentation aligned). `bb fmt check`, `bb lint`, `clj -M:test`, and
  `bb test` all green.

## Fourteenth-pass code-shaper follow-up implementation (2026-12-15)

- **Step 1 (repo guard)**: `diff-revision-range` now checks
  `git/repo-root` before resolving revisions; returns the standard
  `<path>: not a git repository` error for non-repo directories. Test
  `diff-revision-range-non-repo-dir-gives-error` added in core_test.clj.
- **Step 2 (C locale + newline collapse)**: `run-git` env map now
  carries `LC_ALL=C` and `LC_MESSAGES=C`. All three `perform-checkout`
  error sites and the `diff-tree-by-sha` failure path collapse embedded
  newlines via `(str/replace err #"\n+" " ")`.
- **Step 3 (extract temp-dir lifecycle)**: Private `with-two-checkouts`
  helper in core.clj encapsulates two-temp-dir creation, dual checkout,
  callback invocation, and finally-block cleanup. The remaining
  `diff-revision-range` body reads resolve → list → analyse at ≤3 levels.
- **Step 4 (deduplicate resolve-pair)**: Public `resolve-pair` in git.clj
  unifies the "resolve a; conditionally resolve b; merge errors" idiom
  with consistent binding names. Private `diff-tree-by-sha` runs
  diff-tree on resolved SHAs. Public `changed-files-by-sha` skips
  re-resolution. `diff-revision-range` now uses `git/resolve-pair` +
  `git/changed-files-by-sha`, eliminating redundant rev-parse spawns.
  `changed-files` refactored to use the same helpers.
- **Step 5 (rename parameter)**: `not-a-repo-error` parameter renamed
  from `path` to `repo-path`.
- All 123 tests pass on both JVM and bb; formatting clean.

## Fifteenth-pass code-shaper review (2026-12-15)

- Added 5 follow-up steps to steps.md. No prior review notes covered
  these; simplicity-facet nesting suggestions were judged non-material
  and not recorded.

## Fifteenth-pass code-shaper follow-up implementation (2026-12-15)

- **Step 1 (repo-root guard)**: `repo-root` (`git.clj`) returns nil for
  non-string input instead of reaching `fs/directory?`, so
  `diff-revision-range :foo "a" "b"` returns the standard not-a-repo
  error rather than throwing. Regression test added in core_test.clj.
- **Step 2 (checkout cleanup)**: `prepare-checkout-dir` reports a
  `:created?` flag; `checkout-revision` best-effort deletes the
  directory it created when the checkout fails, so no partial state is
  left behind. Docstring documents the behaviour.
- **Step 3 (NUL-byte paths)**: both `fs/canonicalize` calls in
  `prepare-checkout-dir` are wrapped so a NUL-byte path maps to the
  existing "could not ..." error shape instead of throwing.
- **Step 4 (error-message hygiene)**: user-supplied path values at the
  core.clj/git.clj surfacing sites are `pr-str` wrapped; newlines are
  collapsed by a private one-line helper (D4-style duplication comment).
- **Step 5 (docstring fix)**: `with-two-checkouts` docstring corrected to
  describe what f receives (`{:path-a :sha-a ...}`) and that the function
  returns f's result.
- Tests added for each fix; three pre-existing assertions updated for the
  pr-str wording. Both scoped reviews (code + test skills) found no
  must-fix issues; polish-only follow-ups applied. JVM (`clojure -M:test`)
  and bb (`bb test`) suites green; cljfmt and clj-kondo clean.

## Code-shaper review (sixteenth pass, 2026-12-15)

- added 4 steps to be addressed; facets: simplicity, consistency, robustness reviewed independently per sub-agent on range ba10434^..8cc2efd. Consistency facet clean; one-line-collapse duplication across namespaces (flagged by simplicity) dismissed as D4-accepted policy

## Sixteenth-pass code-shaper follow-up implementation (2026-12-15)

- **Step 1 (flatten prepare-checkout-dir)**: Extracted `canonicalize-one`,
  `canonicalize-pair`, `create-checkout-dir!`, and `directory-not-empty?` as
  private helpers. `prepare-checkout-dir` now uses a flat cond dispatch at
  ≤3 levels with no throwaway `_` binding.
- **Step 2 (exception-safe cleanup)**: `checkout-revision` wraps
  `perform-checkout` in try/catch so the created-dir cleanup runs even when
  `perform-checkout` throws, and the "never throws" contract is preserved.
  Regression test added via `with-redefs`.
- **Step 3 (canonicalize error attribution)**: Each `fs/canonicalize` call
  gets its own try in `canonicalize-one`, so the error message names the
  correct input (repo-path vs checkout-dir). Comment corrected.
- **Step 4 (:created? invariant)**: Comments on `create-checkout-dir!` and
  the cleanup site state "the dir did not exist at check time" rather than
  implying "created by this call", with a note on the concurrent-creator
  caveat.
- Updated NUL-byte test to accept platform-dependent error wording (macOS
  canonicalize does not throw on NUL bytes; failure surfaces from
  perform-checkout instead).
- Both runtimes green (130 tests, 622 assertions); cljfmt and clj-kondo clean.

## Code-shaper review (seventeenth pass, 2026-12-15)

- added 3 steps to be addressed; facets: simplicity, consistency, robustness reviewed independently per sub-agent on range ba10434..e7fd0d5. Only one material finding (duplicate canonicalization forcing exception flow-control); remainder polish and grouped by theme

## Seventeenth-pass follow-ups (2026-12-15) — completed 2026-12-15

- **Step 1 (thread canonical path)**: Already implemented in a prior
  commit. `perform-checkout` takes `repo-canonical` as data; the catch
  label is `"unexpected error during checkout:"`; test matches that label
  and comments explain the safety-net role.
- **Step 2 (directory-not-empty policy + dead overload)**: Already
  implemented. `directory-not-empty?` returns tri-state (`true`/`false`/
  `{:error msg}`); `prepare-checkout-dir` refuses when inspection fails;
  single-arity `canonicalize-one` dropped — now a two-arg function only.
- **Step 3 (one-line idiom)**: Already implemented. All three raw
  `ex-message` sites in core.clj (`changed-lines-result`, `parse-root`,
  `analyse-clojure-entry`) wrap with `(one-line ...)`.
  `with-two-checkouts` has no catch sites requiring the idiom.
- Tests green (130 tests, 623 assertions). Marked all three steps done.
- code-shaper review (eighteenth pass, 2026-12-15): facets simplicity, consistency, robustness reviewed the range ba5e202..HEAD plus worktree changes; added 4 steps to be addressed.
- code-shaper review (eighteenth pass implementation, 2026-12-15): all four items implemented.
  - Item 1: `prepare-checkout-dir` now returns `{:created? b :repo-canonical s}` on success; `checkout-revision` destructures it directly and the redundant second `canonicalize-pair` call (plus its error branch and nested let) is removed, reducing nesting by ~2 levels.
  - Item 2: Corrected `canonicalize-one` docstring to describe actual behaviour (catches exceptions from `fs/canonicalize`, no string guard).
  - Item 3: Added NUL-byte guard in `run-git` via new `nul-byte-in?` helper, checking both `dir` and all args before any filesystem or process operation. Maps to `{:exit 128 :out "" :err "argument contains NUL byte"}`. Added regression tests for `resolve-revision`, `repo-root`, `checkout-revision`, and `changed-files` with NUL-containing repo paths. Fixed pre-existing `checkout-revision-null-byte-checkout-dir-gives-error` test expectation (platform-dependent canonicalisation behaviour).
  - Item 4: Added output validation in `resolve-revision`: checks `(:out r)` against `#"[0-9a-f]+"` on success; non-matching values return the standard error. Added regression test for caret-prefixed inputs (`^HEAD`, `^main`).
  - Tests green (135 tests, 637 assertions).
- code-shaper review (post-eighteenth-pass, 2026-12-15): facets simplicity, consistency, robustness reviewed the uncommitted worktree changes; added 1 follow-up step. Material: caret regression test is vacuous against hex validation. Advisory: `directory-not-empty?` predicate naming vs tri-state return; NUL guard error message does not name offending input (convention divergence); git.clj inline one-line idiom omits trim step vs core.clj helper.
- follow-up fix (2026-12-15): replaced vacuous `resolve-revision-caret-input-gives-error` test with `with-redefs` shim on `run-git` returning `{:exit 0 :out "^malformed" :err ""}`, directly exercising the hex-output validation branch. Removed unused `real-run-git` var-get and temp-dir fixture (no real git needed). Tests green: 135 tests, 633 assertions.
- review (1394da5, 2026-12-15): facets simplicity/consistency/robustness reviewed HEAD~1..HEAD; added 2 follow-up steps.
- review (post-eighth-pass second review, 2026-12-15): correctness, code-quality, test-quality facets reviewed range a62b328..HEAD. No material production-code findings; mutation-tested caret and NUL tests confirmed non-vacuous. Added 2 follow-up steps (tri-state error branch untested; NUL-in-args disjunct untested).
- follow-up fix (2026-12-15): added the two missing regression tests.
  - `checkout-revision-uninspectable-checkout-dir-gives-error`: the
    planned `with-redefs` shim on `babashka.fs/list-dir` does not take
    effect (git_test still saw success with a real checkout), so the
    shim targets `structdelta.git/directory-not-empty?` instead,
    returning its error shape. Asserts the error names the directory,
    matches "could not inspect checkout directory", and that no
    directory was created. Verified discriminating: forcing the
    tri-state check to be ignored makes the test fail.
  - `resolve-revision-nul-byte-in-argument-gives-error`: NUL inside the
    revision argument on a valid repo pins the `(some nul-byte-in? args)`
    disjunct. Verified discriminating: removing that disjunct from
    run-git makes ProcessBuilder throw and the test error.
  - Tests green on both runtimes (137 tests, 641 assertions); clj-kondo
    and cljfmt clean. Both steps marked done in steps.md.
 - review (post-eighth-pass implementation): 3 facets reviewed c950fbb~1..HEAD. No blocking or material findings. All four items correct with non-vacuous tests.
