# Implementation log: 005 list files changed between revisions

- Slice 1 delivered: `resolve-revision` made public; private
  `parse-name-status` parser and public `changed-files` query added in
  `structdelta.git`; `changed-files-between` facade added in
  `structdelta.core`. No new dependencies; works under bb and clj.
- Parser implementation notes: NUL splitting via an `indexOf` loop on
  `(str (char 0))` (regex escape forms proved fragile across
  runtimes); status dispatch via a string-key map; rename score
  validated against `^\d+$` before `parse-long`. A rename-record bounds
  off-by-one found during test authoring was fixed
  (`(<= (+ i 2) (dec token-count))`).
- Tests: multi-commit fixture with content-preserving renames,
  space/non-ASCII paths; AC1 cross-check uses the same `diff-tree -z`
  plumbing as production because porcelain `diff --name-status` quotes
  non-ASCII paths (would have caused a false mismatch). Facade tests in
  `core_test.clj`. Identical revisions pinned to `{:files []}`.
- Reviews: test review found nested `deftest` forms (inline-def) and a
  fixture flakiness risk (`git branch main` fails when the default
  branch is already `main`) — both fixed; cross-check helper switched
  to `-z`. Code review: score validation added, nested `if-let` error
  shadowing flattened. Remaining noted items: pre-existing `run-git`
  trims stdout (filenames with trailing whitespace unsupported — out of
  scope); `changed-files` visibility widening recorded in
  task-decisions TD-01.
- Quality gates green at slice close: `bb test`, `clj -M:test` (75
  tests, 0 failures), `bb fmt check`, `bb lint` all clean.
- Implementation review (facets: code, tests, docs): no must-fix in
  code; one must-fix test-hermeticity issue and 12 follow-up items added
  to steps.md.
- Addressed 11 of the 12 review follow-ups: shared `structdelta.git-fixtures`
  test namespace (fixture sets `diff.renames true`, fixes drift); parser now
  strips only the single trailing empty NUL token; new tests for whitespace
  filename and sorted `:files`; hoisted status-kind map; extracted `repo-or-error`
  repo check; renamed `resolved` to `res-error`; refreshed namespace, README, and
  scope-note docstrings; removed "design D3" citation from `resolve-revision`.
- Quality gates green after follow-up work: `bb test`, `clj -M:test` (77 tests,
  0 failures), `bb fmt check`, `bb lint` all clean.
- Implementation review round 2 (facets: code, tests, docs): no
  must-fix issues; added 11 nice-to-have follow-up steps to steps.md.
- Addressed all 11 round-2 follow-up steps: `T` failure mode documented in
  `changed-files` docstring; NUL splitting via `str/split` + trailing-token
  strip; unknown status handled by explicit `(nil? kind)` guard (the suggested
  `(not= kind :renamed)` predicate silently swallowed unknowns);
  `assert-success` moved to `structdelta.git-fixtures`; facade test now asserts
  delegation equality with the git-level result; two-letter unknown-status
  (`X99`) parser test added; TD-01 citation and plan.md note fixed;
  `docs/requirements.md` trailing newline added. Gates green on both runtimes
  (78 tests, 0 failures); fmt and lint clean.
- Implementation review round 3 (facets: code, tests, docs): code and
  tests clean (no must-fix); docs found one must-fix (stale TD-05
  contradicts delivered NUL-splitting code). Added 7 follow-up steps
  to steps.md.
- Addressed all 7 round-3 follow-ups: TD-05 marked superseded;
  plan.md post-review note covers the README change; design.md item 2
  notes "superseded by TD-01"; README trailing newline added. Tests:
  `git-exit-code!`/`create-fixture-repo!`/`assert-error-matching`
  removed from `git_test.clj` in favour of shared `structdelta.git-fixtures`
  helpers (`run-git-exit`, `create-simple-fixture!`,
  `assert-error-matching`); core_test inlined error checks replaced;
  fixture file writes use explicit UTF-8 via `write-file!`. Memoization
  follow-up declined: suite runtime is not noticeable. Gates green on
  both runtimes (78 tests, 193 assertions); fmt and lint clean.
- Implementation review round 4 (facets: code, tests, docs): one
  must-fix test bug (`run-git-exit` missing `apply` makes the
  detached-head assertion dead); added 10 follow-up steps to steps.md.
- Addressed all 10 round-4 follow-ups. Must-fix: `run-git-exit` dropped
  (its `apply` bug made the detached-head test pass for the wrong
  reason — a vector argv reaches `process/shell` as one string, so any
  non-zero git error satisfied `not= 0`; the test now asserts the
  "not a symbolic ref" error text via `run-git-result`). Tests: shared
  `init-repo!` in fixtures (both builders use it); divergent-branch
  fixture + tree-to-tree regression test pinning R2. Code:
  `parse-name-status` guards an empty status token so "never throws"
  holds, with a unit test for two consecutive NULs. Artifacts: TD-02
  points at plan.md; design.md/plan.md oracle mentions marked
  superseded (`-z` diff-tree). Declined (noted in review, no action):
  collapsing facade error tests, the `X99` test, and memoizing fixtures —
  each keeps a distinct signal or the suite is fast. Gates green on both
  runtimes (80 tests, 198 assertions); fmt and lint clean.
- Implementation review round 5 (facets: code, tests, docs): no
  must-fix; added 4 follow-up steps to steps.md. Docs facet clean.
- Round 5: tightened rename-score pattern to git's real domain
  (`[0-9]{1,3}$`) so huge digit strings error instead of overflowing
  `parse-long`; recorded the `run-git` trim limitation for
  whitespace-ending last paths; added exact entry-count assertion and
  a huge-score parser test; skipped fixture macro (low value); synced
  TD-06 with the new pattern. bb/clojure tests, fmt, lint green.
- Implementation review round 6 (facets: code, tests, docs): code and
  tests clean; docs found 2 must-fix TD-06 wording issues ("widened"
  vs narrowed; misleading "Superseded"), fixed in place. Added 5
  follow-up steps to steps.md (4 closed during the round; one
  optional score-width test left unchecked for future work).
- Round-6 follow-up closed: added near-boundary score-width coverage
  (`R100` accepted with `:similarity` 100, `R1000` errors) to the
  rename-score parser test; steps.md item marked done.
- Implementation review round 7 (facets: code, tests, docs): no
  must-fix; suite green on both runtimes (81 tests). Added 5 follow-up
  steps to steps.md (env-var isolation in `run-git`; non-commit-object
  revision coverage; binary-file case; non-100 rename similarity; stale
  TAB record in design.md spike note). Docs and task artifacts
  otherwise consistent with delivered behaviour.
- Implementation review round 8 (facets: code, tests, docs): no
  must-fix in committed code/docs; committed suite green on both
  runtimes. Found two must-fix bugs plus supporting items in the
  uncommitted WIP (binary/non-commit-tag fixture helpers) and added 9
  follow-up steps to steps.md. Note: `src/structdelta/git.clj` (GIT_DIR
  nil neutralization, round-7 item) and `test/structdelta/git_fixtures.clj`
  have uncommitted changes that were not part of this review's commit
  range; the WIP fixture helpers contain the must-fix bugs above.

## Round 7/8 follow-up (2026-12-13)

- GIT_DIR neutralization not implemented: babashka.process turns a nil
  `:env` value into an empty string rather than removing the variable;
  git then fails with `fatal: not a git repository: ''`. Verified on
  both runtimes (JVM clj and bb). A comment in `run-git` records this;
  the round-7/8 items are marked not-done for this reason. GIT_WORK_TREE,
  GIT_OBJECT_DIRECTORY, GIT_INDEX_FILE likewise left as inherited.
- Non-string revision guard uses `if-not`, not `when-not`: `when-not`
  does not halt a following multi-branch body (caught by tests). Test
  sits at the `resolve-revision` level because `changed-files` calls
  `repo-or-error` (which spawns git) before resolving.
- Non-rename suffix check: any non-empty suffix after the status letter
  on A/M/D is an unparsable-record error; reuses existing error style.
- Binary test kept as a separate deftest instead of folding into the AC1
  entry set, so the AC1 count assertion (6) stays valid.
- Modified-rename score test derives the expected value from the `-z`
  diff-tree oracle (no magic number); the oracle record format is
  `R<score>TABoldTABnew`, so the score is extracted with `subs`/`indexOf`
  rather than a tab-split regex.
- Fixture `tag-tree!` peelspec fixed to `<sha>^{tree}`; verified against
  real git on both runtimes (tree object tagged, tag rejected by
  `resolve-revision`).
- `write-binary-file!` converts bytes > 127 to signed before
  `byte-array`; fixture runs on both runtimes.
- Implementation review round 9 (facets: code, tests, docs): no
  must-fix; suite green on both runtimes (86 tests). Added 2 low-priority
  follow-up steps to steps.md (non-ASCII filename native-charset
  precondition in git_fixtures; unmarked plain `git diff --name-status`
  oracle wording in requirements.md AC1).
- Round-9 follow-ups done: UTF-8 native-encoding precondition comment
  in `git_fixtures.clj` at the non-ASCII `git mv`; requirements.md AC1
  oracle wording marked superseded by the `-z` plumbing call. Suite
  green on both runtimes (86 tests). No code/test behavior changed.
- Implementation review round 10 (facets: code, tests, docs): code and
  docs clean; added 2 low-priority follow-up steps to steps.md (fixture
  `GIT_TEMPLATE_DIR` hermeticity; entry-count assertion on the
  divergent-branch test).

## Round-10 follow-ups (2026-12-13)

- `init-repo!` now runs `git init -q --template=`: the empty-template
  flag overrides any host `GIT_TEMPLATE_DIR`, closing the last template
  leakage path into fixture `.git`. Verified with a populated
  `GIT_TEMPLATE_DIR` containing a hook — no hook appears in the fixture.
- Divergent-branches test now asserts exact entry count (2) before set
  comparison, matching the AC1 count-pinning pattern from round 5.
- Implementation review round 11 (facets: code, tests, docs): all
  facets clean; no new issues or follow-up steps for range
  b1fbb07..c331c7f.
- Task-test review round 12 (facets: code, tests, docs): no must-fix;
  tests clean. Added 4 follow-up steps to steps.md (2 code: `:files`
  is a seq not the documented vector; non-string `repo-path` throws;
  2 task artifacts: TD-06 regex quote and TD-03 round attribution).

## Round-12 follow-ups (2026-12-13)

- `parse-name-status` now returns `(vec (sort-by entry-key acc))`, so
  `:files` is a vector in all cases (empty case included). Added an
  `is (vector? ...)` assertion to the identical-revisions test.
- `repo-or-error` gained a `(not (string? repo-path))` guard returning
  `{:error "repo-path must be a string…"}`, covering both public
  entry points; pinned by a new `changed-files-non-string-repo-path-gives-error-succeeds`.
- TD-06 in task-decisions.md now quotes the delivered pattern
  `[0-9]{1,3}$` (no leading caret; `re-matches` anchors fully).
- TD-03 round attribution corrected: shared assertion helpers moved in
  round 3, not "round-2".
- Both runtimes green: `bb test` and `clj -M:test`, 87 tests / 219
  assertions; `bb fmt check` and `bb lint` clean.
- Task-test review round 13 (facets: code, tests, docs): no must-fix;
  range dcaba32..dcb5006 verified green on both runtimes. Added 1
  follow-up step to steps.md (pin `vector?` on a non-empty `:files`).
- Task-test review round 14 (facets: code, tests, docs): no must-fix;
  range dcaba32..c0b8f65 verified green on both runtimes. Added 4
  follow-up steps to steps.md (1 low-priority code: `resolve-revision`
  direct-call non-string throws; 3 task artifacts: TD-03 per-helper
  round attribution, TD-03 amendment ordering, design.md R6 error list).
- Round-14 follow-ups addressed: `resolve-revision` guards a non-string
  `repo-path` (same message as `repo-or-error`; new test pins it);
  TD-03 attribution corrected per helper (`assert-success` round 2,
  `assert-error-matching` round 3) and amendment notes reordered;
  design.md R6 error list now includes the repo-path string guard.
  Suite green on both runtimes (88 tests / 222 assertions); fmt/lint
  clean.
- Task-test review round 15 (facets: code, tests, docs): no must-fix;
  tests and docs clean. Added 2 low-priority follow-up steps to
  steps.md (duplicated non-string repo-path guard across
  `resolve-revision`/`repo-or-error`; missing precondition note in the
  `resolve-revision` docstring). Range c0b8f65..HEAD; suite green on
  both runtimes.

## Round-15 follow-ups (2026-12-13)

Extracted the non-string repo-path guard into private `repo-path-error`,
shared by `resolve-revision` and `repo-or-error`; documented the
non-string repo-path precondition in the `resolve-revision` docstring.
`bb fmt check`, `bb lint`, `bb test` (88 tests / 222 assertions) green.

- Task-test review round 16 (facets: code, tests, docs): all facets
  clean; range 6476254..e7c0e3c verified green on both runtimes. No
  new steps added to steps.md.

- Task-test review round 17 (facets: code, tests, docs): no must-fix;
  code and docs clean. Added 4 follow-up steps to steps.md (tests
  facet: pin `checkout-revision` guard path, second non-string type,
  `got:` suffix assertion, error-test naming). Range e7c0e3c..HEAD.

- Task-test review round 18 (facets: simple, consistent, robust): no
  must-fix; consistent and robust clean. Added 1 low-priority follow-up
  step to steps.md (incidental fixture setup in
  `checkout-revision-non-string-repo-path-gives-error`). Range
  9705bb4..95536e7.

- 2026-12-13 (round 18 follow-up): kept the real fixture in
  `checkout-revision-non-string-repo-path-gives-error` deliberately —
  it proves guard rejection even when all other args are valid; added a
  justifying comment. Suite green on babashka (89 tests / 229
  assertions).

- Task-test review round 19 (facets: simple, consistent, robust): no
  must-fix; simple and robust clean. Added 3 low-priority follow-up
  steps to steps.md (consistent facet). Range 9705bb4..8c0104a.

## Round 19 follow-ups (2026-12-13)

- Aligned `resolve-revision-non-string-revision-gives-error` with the
  repo-path guard tests: full message assertion plus a `:foo` case.
- Replaced all inline error-assertion pairs in
  `parse-name-status-*-returns-error` deftests (six) with
  `fx/assert-error-matching`.
- Renamed three `core_test.clj` success facade tests with `-succeeds`.
- Delegated test review: clean, no must-fix; one cosmetic blank-line fix.
- Suite green on both runtimes: bb and clj (89 tests / 232 assertions).

- Task-test review round 20 (facets: simple, consistent, robust): one
  must-fix — `checkout-revision` throws on a non-string `checkout-dir`
  (`fs/canonicalize`), uncovered by tests. Added 8 follow-up steps to
  steps.md; the rest are low priority. Blob-tag rejection judged
  covered by the shared peel test (tree-tag case); not added as a step.
  Range 8c0104a..ff8d22c. Non-compliance: none — three sub-agents ran,
  worktree untouched during review, one concurrent batch of two.

## Round 20 follow-ups (2026-12-13)

- Must-fix: `prepare-checkout-dir` now guards a non-string
  `checkout-dir` with the standard `"… must be a string, got: …"`
  wording; pinned by
  `checkout-revision-non-string-checkout-dir-gives-error`.
- Simplified `resolve-revision-non-string-revision-gives-error`: no
  fixture, plain temp-dir path (guard precedes all IO).
- Extracted `fx/single-rename-score-from-oracle` into git_fixtures;
  the modified-rename similarity test now has a clean assert body.
- Renamed `compare-invalid-source-reports-error` to
  `…-gives-error`; its three inline error pairs now use
  `fx/assert-error-matching`.
- Merged the split nested `testing` blocks in the divergent-branches
  test; moved the plain-parse assertion out of
  `parse-name-status-non-rename-junk-suffix-returns-error` (plain
  parse is covered by whitespace-padded and AC1 tests); boundary test
  uses `fx/assert-error-matching`.
- Decision: `compare-*` pure-function tests are exempt from outcome
  suffixes; only error paths get `-gives-error`, success-path compare
  tests keep descriptive names (core_test convention).
- Task-test review round 21 (facets: simple, consistent, robust): no
  must-fix; added 7 follow-up steps.
- Round-21 follow-ups done: TD-07 exemption scoped to the success-path
  suffix; added `fx/nul-tokens` shared by both oracle consumers;
  `single-rename-score-from-oracle` asserts a digit-pattern match on
  the status token before `parse-long`; junk-suffix test tightened to
  `#"malformed status record"`; checkout-dir guard test now uses the
  `(is (not (fs/exists? …)))` form with a bound path; divergent-branch
  comment realigned. Deferred: modified-rename fixture extraction (no
  second consumer). Post-review polish: sibling guard-test binding
  renamed to `checkout-dir`; the oracle helper's two overlapping
  asserts merged into one pattern assert (`R[0-9]{1,3}`). Suite green
  on both runtimes (90 tests / 237 assertions); fmt and lint clean.
- Task-test review round 22 (facets: simple, consistent, robust): no
  must-fix; range c83d92c..a9a2bd1 reviewed by three sub-agents (one
  facet each); nul-tokens equivalence and fixture determinism verified.
  Added 4 follow-up steps to steps.md, all in the tests facet.
- Round-22 follow-ups done: oracle-helper rename assertion now embeds
  the offending status token (`pr-str`); oracle test guards on
  `(integer? expected-score)` so a helper assertion failure surfaces
  alone; no-side-effect message unified to "no side effect: directory
  not created" across the three checkout-dir guard tests; `checkout-dir`
  binding padded to file convention. Dismissed (per step's stated
  alternative): flattening the helper's count/pattern bail-outs — the
  two distinct failure messages distinguish shape vs content violations
  and are valued more than removing one nesting level. Suite green on
  both runtimes (90 tests / 237 assertions); fmt and lint clean.
- Test-shaper review round 23 (facets: simple, consistent, robust;
  range a9a2bd1..010bd76): no must-fix; added 3 follow-up steps to
  steps.md. Note: the robust facet sub-agent's first run produced no
  reportable output and was re-run successfully.
- Round-23 follow-ups completed (2026-12-13): docstring of
  `single-rename-score-from-oracle` now pins the nil-on-failure
  contract and the `(integer? score)` caller guard. The flatten-to-throw
  item was left unchecked: assert-and-return-nil is deliberate, so an
  oracle format change surfaces as one explanatory assertion rather than
  an exception (reason recorded in steps.md). The three no-side-effect
  assertion messages now name their specific invariant again. Suite
  green on both runtimes (90 tests / 237 assertions); fmt and lint
  clean.
- Test-shaper review round 24 (facets: simple, consistent, robust;
  range 010bd76..fcec45b): no must-fix; added 1 follow-up step to
  steps.md.
- Round-24 follow-up executed: deleted the redundant ordering comment
  in `checkout-revision-non-string-checkout-dir-gives-error`; the two
  sibling guard tests already convey the invariant via assertion
  messages alone. Suite green on both runtimes; fmt and lint clean.
- Test-shaper review round 25 (facets: simple, consistent, robust;
  range fcec45b..abc57f0): no must-fix in the committed diff itself,
  but full-suite review found one proven robustness gap — mutation of
  `checkout-revision` to prepare the checkout directory before revision
  resolution still passes all 90 tests. Added 7 follow-up steps to
  steps.md (1 must-fix: pin no-side-effect on resolution-error paths;
  fixtures hermeticity and UTF-8 precondition; naming/testing-string
  consistency; two simple-facet deferrals restated). Robust facet
  sub-agent's first run produced no reportable output and was re-run
  successfully. Worktree untouched by reviewers (mutation testing ran
  in a throwaway clone).
