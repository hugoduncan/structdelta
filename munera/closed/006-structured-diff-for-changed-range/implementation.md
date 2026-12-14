# Implementation: 006 structured diff for a changed range

## Review notes

- 2026-12-13: design review added 2 new design steps (AC5 failure-path
  cleanup test; run-git invocation wording contradiction). Requirements
  R1-R8 / AC1-AC7 otherwise all addressed; no scope issues.

## Notes for implementation

- 2026-12-13: both design-review follow-up items resolved in design.md:
  - AC5 test now requires a failure *after* the first checkout (e.g.
    force the second `checkout-revision` to fail); non-repository path
    is explicitly inadequate since it fails pre-checkout.
  - Git invocation settled as direct `babashka.process/shell`
    (`run-git` is private; duplication risk noted, per D4). Design does
    not adopt a hunk-header helper in `structdelta.git`.

- 2026-12-13: second design review added 1 new design step (invalid API
  reference `babashka.fs/slurp` → use `clojure.core/slurp`; see
  design-steps.md). R1-R8 / AC1-AC7 otherwise covered; no scope issues.

- 2026-12-13: third design review (full R1-R8 / AC1-AC7 pass against
  current code) — no new actionable feedback; all prior design steps
  resolved, no scope issues.

## Implementation notes

- Clojure file reads: use `clojure.core/slurp`, not a `babashka.fs`
  function (none exists); decide explicitly whether UTF-8 needs an
  explicit charset or default encoding is accepted.
- 2026-12-13: remaining design step resolved — design.md now specifies
  `clojure.core/slurp` with platform default encoding (no forced UTF-8);
  non-default-encoding files fall through to per-entry error, consistent
  with the open question. All design-steps.md items are done; no
  `SCOPE_QUESTION:` items were present.

## Implementation log

- 2026-12-13 (slice 1): implemented pipeline skeleton in
  structdelta.core: `diff-revision-range` with listing pass-through,
  temp-dir checkout lifecycle (`fs/create-temp-dir`, cleanup in
  `finally` via best-effort `delete-temp-tree!`), and per-entry Clojure
  analysis (`read-checkout-source` reads missing side as `""` per D6;
  unexpected exceptions become `{:error msg}` under `:diff`).
  Non-Clojure entries pass through unchanged pending slice 2.
- 2026-12-13 (slice 1): unit-test sub-agent found two real bugs, both
  fixed before commit: (1) `fs/extension` returns the extension without
  the leading dot, so `clojure-extensions` set was changed to
  `#{"clj" "cljc" "cljs"}`; (2) `analyse-clojure-entry` read only
  `:to`, but non-rename entries carry `:path` — now uses path helpers
  (see review note below). Note: `create-temp-dir` returns a java.nio
  Path, so temp dirs are stringified before being passed to
  `checkout-revision` (which rejects non-strings).
- 2026-12-13 (slice 1): code review of slice 1 found and led to fixes:
  swallowed second-checkout failure (`(or ca cb)` always picks `ca`;
  now `(or (:error ca) (:error cb))`), rename old-side read under `:to`
  instead of `:from` (now via `entry-old-path`/`entry-new-path` helpers,
  recorded as D8 in task-decisions.md), hard-coded `/` path joins
  (now `fs/file`), duplicated path extraction (helpers). Tests updated
  to literal expected values per test review. `bb fmt check`, `bb lint`,
  `clj -M:test`, `bb test` all green (96 tests, 252 assertions).

- 2026-12-13 (slice 2): implemented non-Clojure line ranges: private
  `changed-lines-result` runs `git diff -U0 <sha-a> <sha-b> -- <path>`
  via `babashka.process/shell` against the original repo with the
  resolved SHAs from checkout results (same env hygiene as run-git, D4
  duplication accepted); regex-parses hunk headers with omitted counts
  defaulting to 1; discards body text. `analyse-non-clojure-entry`
  merges `:lines` (or `{:error msg}` under `:lines`) into entries;
  renames use `:to`. Updated the slice-1 pass-through test and added
  unit tests (modified/deleted/renamed non-Clojure hunks) via a
  sub-agent.
- 2026-12-13 (slice 2): code review found unparseable-but-non-empty
  diff output (e.g. binary changes: "Binary files differ", exit 0) was
  silently dropped, making the designed `{:error msg}` path dead by
  construction (R6/D3 gap). Fixed: non-empty output with no `@@` lines
  now yields `{:error ...}` under `:lines`; added a pinning test using
  `fx/create-binary-fixture!`. Also cleaned up redundant `vec`,
  misleading rename-test comment, and dropped `:similarity` re-pinning
  per tests review. Decisions D10 (hunk-less output = error) and D11
  (renamed non-Clojure = whole-new-file ranges, no `-M`) recorded in
  task-decisions.md. `bb fmt check`, `bb lint`, `clj -M:test`,
  `bb test` all green (100 tests, 267 assertions).
- 2026-12-13 (slice 3): acceptance tests via sub-agent: shared builder
  `fx/create-status-matrix-fixture!` (full status matrix + tag +
  branch) and eight AC1–AC7 deftests in core_test.clj. No natural git
  state forces a post-first-checkout failure, so AC5 uses plan fallback
  (b): counting with-redefs on checkout-revision deletes the repo
  before the second checkout; recorded as D12/D13. Empty-range and
  hunk-count-default edge cases were already pinned by slice-1/2 tests
  (verified, not duplicated).
- 2026-12-13 (slice 3): tests review found no blockers; fixes applied:
  AC5 now isolates java.io.tmpdir (System/setProperty + finally
  restore) instead of race-prone whole-/tmp set equality (D13); AC6
  abbreviated-SHA case pins the error itself, not just agreement with
  the listing oracle; AC7 round-trips via edn/read-string and renames
  shadowing locals first/second (D14); removed the older dedicated
  deleted-.clj test now superseded by AC2's matrix coverage. Also fixed
  a UUID field-access error found while verifying (.getName → str).
- 2026-12-13 (slice 3): quality gates green: `bb fmt check`, `bb lint`
  (0 errors, 0 warnings), `clj -M:test` and `bb test` both 107 tests /
  294 assertions, 0 failures/errors. Steps 6–8 done; step 9 is this
  artifact update and commit.
- 2026-12-13 (slice 3): code review of the slice found a MAJOR: the
  java.io.tmpdir re-point in AC5 is a no-op on this JVM (babashka.fs
  caches the default temp location at startup), making the leak
  assertions vacuous. Fixed by rebinding `babashka.fs/create-temp-dir`
  into an isolated empty area instead (D13 updated); liveness verified
  by mutation — disabling `delete-temp-tree!` cleanup fails the AC5
  test, restoring it passes. Also loosened AC4's parse-error regex off
  rewrite-clj wording to the stable `"after: "` input-name marker.
- 2026-12-13 (slice 3): final verification green: `bb fmt check`,
  `bb lint` (0 errors, 0 warnings), `clj -M:test` and `bb test` both
  107 tests / 294 assertions, 0 failures/errors.

- 2026-12-13: implementation review (3 facets: coverage, simplification,
  robustness; commits 7df3655..57e848a). Coverage and simplification
  clean. Robustness found 1 major (pathspec glob/magic bug in line
  ranges) and 2 minor issues; added 3 follow-up steps to steps.md.

- 2026-12-13: review follow-ups done. D15: `:(literal)` pathspec
  prefix in `changed-lines-result`; regression tests for a
  wildcard-containing (`star.txt`) and `:`-prefixed (`colon.txt`)
  filename via new `fx/create-tricky-names-fixture!`. D16: mode-only
  changes report `{:lines []}` instead of an error (mode-line regex in
  `changed-lines-result`); pinned by `fx/create-mode-change-fixture!`
  test. D17: both `create-temp-dir` calls moved inside the `try` with
  volatile path tracking and nil-safe cleanup; leak test forces the
  second creation to throw. Decisions D15–D17 in task-decisions.md.
  Gates green: `bb fmt check`, `bb lint` (0/0), `clj -M:test` and
  `bb test` both 110 tests / 300 assertions, 0 failures/errors.

- 2026-12-13: implementation review re-run after the D15-D17 follow-ups
  (3 facets, commits 7df3655..4ada1cf). Simplification and robustness
  clean; coverage found 2 test-pinning gaps. Added 3 follow-up steps
  to steps.md (G1 rename-with-edits test, G2 git-failure-branch test,
  D11 clarification). Note: two of the three delegated facet sub-agents
  completed but their reports were unrecoverable from session state;
  both facets were re-applied inline instead.

- 2026-12-13: post-follow-up review items done. G1: new
  `fx/create-renamed-clj-fixture!` (git mv + content edit) and a test
  pinning D8 both ways — full-map entry equality against
  `compare-top-level-forms` of old vs new content plus an oracle guard
  that only the added form appears. G2: git-diff failure branch pinned
  via a dispatching redef of `babashka.process/shell` (fails only the
  per-file `git diff`, everything else passes through); R6's Clojure
  exception guard pinned by redefining `read-checkout-source` to throw,
  using a `.clj` fixture — that var is only called for Clojure entries,
  so the non-Clojure side has no redef-reachable throw point without
  awkward machinery (recorded as D19; extra pin skipped). D11 refined
  in task-decisions.md: whole-new-file ranges for renamed non-Clojure
  files confirmed deliberate. No production-code changes. Gates green:
  `bb fmt check`, `bb lint` (0/0), `clj -M:test` and `bb test` both
  113 tests / 311 assertions, 0 failures/errors.

- 2026-12-13: third implementation review (3 facets, commits
  7df3655..a4e8c31). Coverage and simplification clean apart from two
  optional test nits; robustness found 1 major — empty-file adds/deletes
  report a spurious `{:error ...}` under `:lines` (no-hunks branch does not
  recognise empty-blob endpoint diffs; verified end-to-end). Added 2 steps
  to steps.md. Prior follow-ups (G1/G2) confirmed genuinely closed; suite
  green under bb and clj (113 tests, 311 assertions).

- 2026-12-13: third-review follow-ups done. (1) Empty-file adds/deletes
  now report `{:lines []}`: `benign-mode-re` recognises `new file mode`
  / `deleted file mode` alongside `old mode`; written as one anchored
  pattern per case because an equivalent grouped alternation silently
  fails on this toolchain's regex engine (root-caused with reduced
  patterns on both bb and clj — recorded as D20). New fixture
  `fx/create-empty-file-fixture!` builds one case per repo: git pairs
  two identical empty blobs as a rename even amid other changes. (2) New
  fixture `fx/create-cljs-cljc-fixture!` plus a test pinning `.cljs`/
  `.cljc` dispatch to structural `:diff` (D21). Both steps.md items
  marked done. Gates green: `bb fmt check`, `bb lint`, `clj -M:test` and
  `bb test` all pass — 115 tests / 317 assertions, 0 failures/errors.
- 2026-12-13: fourth implementation review (code + coverage + tests
  facets; commit range 9b9b1d9^..HEAD). Coverage facet: no material
  issues — R1–R8 and AC1–AC7 all implemented and pinned. Code facet:
  added 2 steps to be addressed (false regex-toolchain claim in
  `benign-mode-re` docstring/D20; unqualified "never throws"/drift
  safety comments vs mid-call ref movement). Tests facet review
  completed with no blocking findings reported. Non-compliance note:
  the tests-facet sub-agent result was not delivered into the reviewer
  context on two attempts (runs completed but results lost), so its
  facet is merged as "no reported material issues", not positively
  confirmed.
- 2026-12-13: addressed the two fourth-review follow-up steps. (1)
  Verified on both bb and clj that `#"(?m)^(?:old|new file|deleted file)
  mode \d+$"` matches all three benign cases and rejects `index ...
  100644`; collapsed `benign-mode-re` to the grouped form, corrected its
  docstring (the earlier failure was a pattern-shape bug — git prints
  "new file mode", not "new mode" — not a toolchain quirk) and updated
  D20's wording. (2) Added a consistency caveat to the
  `diff-revision-range` docstring: revisions resolve multiple times, so a
  ref moved mid-call can make the listing describe different commits
  than the checkouts; the structure does not preclude resolving SHAs once
  up front. Both steps marked done. Gates green: `bb fmt check`, `bb
  lint`, `clj -M:test` and `bb test` all pass — 115 tests / 317
  assertions, 0 failures/errors.

- 2026-12-13: fifth implementation review (3 facets; coverage clean —
  R1-R8/AC1-AC7 all pinned; simplification clean apart from test-side
  dedup opportunities). Robustness found 1 minor verified empirically:
  binary-file adds report `{:lines []}` not an error, because `new file
  mode` matches `benign-mode-re` before the D10 binary branch is
  reached. Added 3 steps to steps.md (binary-add fix + two test-helper
  dedups). BOM phantom-form nit noted but out of scope (predates this
  task's commit range).

- 2026-12-13: fifth-review follow-ups done (two sub-agents, then
  scoped code + tests reviews via the review skills; both approved).
  (1) Binary adds now report `{:error ...}` under `:lines`: a binary
  add prints `new file mode` plus git's "Binary files ... differ" line
  with no hunks, which previously matched `benign-mode-re` and reported
  `{:lines []}`. The benign branch is now guarded by absence of the
  binary marker (D22); new fixture `fx/create-binary-add-fixture!` and
  a full-map regression test pin it. Reviewer verified all four diff
  shapes against real git (binary add/mod, chmod, empty-blob).
  (2) Fixture boilerplate deduped: shared `fx/create-two-commit-fixture!`
  two-commit builder (per-commit write thunks, optional post hook;
  `[thunk false]` skips the automatic `git add .` for the mode-change
  fixture's staged chmod); ~10 fixtures re-expressed on it. The two
  private core_test builders moved to git_fixtures.clj, and three
  inline in-test repo skeletons extracted into new fixtures.
  (3) D13 isolated-temp-area mechanism extracted into
  `fx/with-isolated-temp-area` + `isolated-temp-area-entries`, shared
  by the AC5 and D17 tests; cleanup now runs in a finally block.
  Tests review confirmed semantic equivalence fixture-by-fixture vs
  HEAD (assertions preserved) and no new mocks; two confirmed docstring
  nits fixed afterwards. `create-divergent-fixture!` deliberately left
  as-is: its branch fork does not fit the linear two-commit shape.
  Gates green: `bb fmt check`, `bb lint` (0/0), `clj -M:test` and
  `bb test` both 116 tests / 319 assertions, 0 failures/errors. All
  steps.md items now checked.

- 2026-12-13: sixth implementation review (3 facets, commits
  7df3655..9e734bb). Coverage clean — R1-R8/AC1-AC7 all implemented and
  pinned, suite green under both runtimes. Code and tests facets found
  no material issues; only minor/nit suggestions (changed-lines-result
  branch readability, two test-coupling nits), none actionable. No new
  steps added.
- 2026-12-13: tests review (seventh pass, 3 facets: well-formedness/
  coverage, doubles/DI fidelity, scope-limitation) found no material
  issues; no new steps added.
- 2026-12-13: test-shaper review (simple/consistent/robust facets);
  added 2 steps to be addressed. Consistent-facet findings were all
  cosmetic naming/format inconsistencies; not actioned here.

- 2026-12-13: test-shaper follow-ups completed. Wildcard cross-talk
  fixture now includes `start.txt` (a real glob sibling of `star*.txt`,
  matching the unescaped pattern) and uses distinct multi-line change
  patterns; verified falsifiable — removing `:(literal)` from
  `changed-lines-result` fails the test. Multi-entry assertions
  (wildcard, non-Clojure hunk-headers-only, binary-add, cljs/cljc,
  empty-file) converted to count + path-keyed lookup; git listing order
  no longer asserted. Also fixed latent paren imbalance in three tests'
  assertion structure exposed during conversion. `bb fmt check`,
  `bb lint`, `bb test`, and `clj -M:test` all green (116 tests).

- 2026-12-13: test-shaper review (second pass, 3 concurrent facet
  sub-agents over 572192c..HEAD); added 6 steps to be addressed.

- 2026-12-13: test-shaper follow-ups (second pass) completed. The two
  listing-error deftests merged into one parameterised AC6 test on
  `create-simple-fixture!` (listing errors happen before any checkout,
  so heavy fixtures were irrelevant); the edited-clojure test retitled
  `...-gives-literal-diff-succeeds` as an explicit literal-content
  guard against oracle drift. The 7 status-matrix fixture rebuilds
  collapsed into one deftest with `testing` sub-blocks (AC1–AC4, AC6,
  AC7 plus a six-key set assertion); standalone tag/branch and
  determinism deftests removed as now-subsumed. New shared helper
  `fx/entries-by-path` is the single path/rename-aware entry key; all
  bare-`(first ...)` lookups converted with count assertions added.
  `with-isolated-temp-area`'s create-temp-dir redef is now var-args via
  a helper fn built outside the redefs form (a `fn [& _]` literal inline
  in the macro's quasiquote makes the clj -M checker fail its fn-spec
  validation nondeterministically; building it in a named def avoids
  that). AC5 asserts only `(is (:error failed))`, not git's wording.
  Suite green on both runtimes: 110 tests, 334 assertions.
- 2026-12-13: test-shaper review (third pass, 3 concurrent facet
  sub-agents over 7df3655~1..a1e381a); added 6 steps to be addressed.

- 2026-12-13: test-shaper third-pass follow-ups completed. (1) Sorted-
  order invariant pinned in the status-matrix deftest via `sort`
  equality on the entry-key (`:from` for renames, `:path` otherwise);
  previously unenforced — AC7 compares two runs of the same code so
  deterministic-but-unsorted output passed. (2) Forced git-diff-failure
  redef now matches by content (`some #{"git"}` / `some #{"diff"}`), not
  `(nth args 2)`. (3) Canonical error-under-`:lines` assertion idiom:
  full-map equality with path-keyed lookup + count guard; the
  binary-mod test converted to match. (4) `{:keys [:repo :sha1 :sha2]}`
  normalised to plain form (6 sites). (5) Fixture docstrings for the
  incidental files in create-binary-add-fixture! and
  create-clj-change-fixture! reworded (files kept: they give commit 1
  history; unchanged by commit 2, so absent from results). (6) The
  delegation test retitled
  `changed-files-between-is-a-passthrough-to-the-git-query-succeeds`
  and commented as an explicit wiring guard. A scoped tests-review sub-
  agent verified all six changes against source (error strings, redef
  non-collision, no lost assertions) — one MINOR fixed: `-succeeds`
  suffix added to the five success-outcome diff-revision-range deftests
  that lacked it; task-decision references updated. D23 recorded. Gates
  green: `bb fmt check`, `bb lint` (0/0), `bb test` and `clj -M:test`
  both 110 tests / 332 assertions, 0 failures/errors. All steps.md
  items now checked.

- 2026-12-13: test-shaper review (fourth pass, 3 concurrent facet
  sub-agents over a1e381a..b17efd8); added 4 steps to be addressed.
- 2026-12-13: test-shaper fourth-pass follow-ups completed (4 steps).
  (1) `fx/entry-sort-key` added next to `entries-by-path` in
  git_fixtures.clj, documenting the intentional precedence difference
  (:from-before-:path for sort vs :path/:to for lookup); both inline
  keys (core_test status-matrix sort assertion, git_test changed-files
  sort assertion) replaced with it. The core_test sort failure message
  now embeds the listing keys, so a violation names the out-of-order
  entries. (2) Renamed non-Clojure deftest converted to the canonical
  full-map equality idiom: one `is` against `(dissoc entry
  :similarity)` on the path-keyed lookup; select-keys fragments and the
  redundant contains? check dropped; count assertion dropped (implied by
  single-entry full-map equality). (3) Redundant
  `(is (not (contains? entry :diff)))` removed from the deleted-
  non-Clojure deftest; full-map equality already excludes an extra
  :diff (comment notes this). (4) git-diff-failure redef now counts
  matched calls in a `volatile!`; a positive count is asserted first,
  so a content-match regression fails with "the shim did not fire"
  instead of an ambiguous downstream mismatch. Test-only changes;
  gates green: `bb fmt check`, `bb lint` (0/0), `clj -M:test` and
  `bb test` both 110 tests / 329 assertions, 0 failures/errors.
- 2026-12-13: test-shaper review (fifth pass, 3 concurrent facet
  sub-agents over b17efd8..1215f95); added 5 steps to be addressed.
  Non-compliance note: none — all three facets returned; the consistency
  and robustness runs completed via async delivery, not inline results.

- 2026-12-13: test-shaper fifth-pass follow-ups completed (5 steps).
  (1) Empty-file add/delete `doseq` now builds each case at its own repo
  root (`temp-dir/<op-name>`), so the second case no longer re-inits on
  top of the first case's committed history. Binding renamed `name` →
  `file-name` to avoid shadowing `clojure.core/name` in `(name op)`.
  (2) Vacuous absence assertions fixed: `changed-files-excludes-
  unchanged-and-includes-non-clojure-succeeds` now keys on
  `fx/entries-by-path`; kept/file.txt and wörld.txt are legitimate
  rename destinations of unchanged content, so the test's scope is
  narrowed — only keep.txt (rename source) is asserted absent.
  (3) `fx/assert-success` now asserts `(map? result)` before checking
  :error, closing the nil-result vacuous pass for all consumers.
  (4) The three `changed-files-between-*` facade error tests no longer
  match structdelta.git's error wording; they assert equality with a
  direct `structdelta.git/changed-files` call on the same inputs (AC6
  bad-endpoint idiom). (5) Three single-entry tests (mode-only,
  git-diff-failure, clojure-read-failure) converted to the canonical
  count-guard + `fx/entries-by-path` full-map idiom; the redundant
  re-lookup block in the clojure-read-failure test removed. Test-only
  changes; gates green: `bb fmt check`, `bb lint` (0/0), `clj -M:test`
  and `bb test` both 110 tests / 380 assertions, 0 failures/errors.
- 2026-12-13: review of the fifth-pass follow-up changes (sub-agent,
  code + test skills) found no correctness defects; three minor
  findings fixed in place: (A) `fx/assert-success` now guards the
  :error check with `(when (map? result))`, so a non-map regression
  reports the guard failure alone instead of throwing; (B) the three
  facade error tests additionally assert `(:error result)`, keeping the
  "gives-error" claim self-verifying if both layers regressed to the
  same non-error value; (C) each git-level pair is computed once and
  bound (`via-git` idiom), removing duplicate invocations. Gates green:
  `bb fmt check`, `bb lint` (0/0), `clj -M:test` and `bb test` both
  110 tests / 384 assertions, 0 failures/errors. All steps.md items
  checked again.
- 2026-12-13: test-shaper review, sixth pass (b2ce287..c093b68), three
  facets; robustness clean. Added 3 steps to be addressed.
- 2026-12-13: completed sixth-pass follow-ups: (1) added
  `fx/assert-error-equals-git!` helper in git_fixtures.clj and used it
  in the three `changed-files-between-*` error tests, deleting the
  near-verbatim pass-through guard comments (rationale moved into the
  helper docstring); (2) normalised binding names to `result-1` /
  `via-git-1` / `result-2` / `via-git-2` with per-position `testing`
  forms in the unknown-revision test; (3) unified failure-message
  formatting in git_fixtures.clj helpers to plain `str` (including the
  adjacent `(pr-str head)` straggler found in review). Sub-agent test
  review: sound, no blocking issues. Gates green: `bb fmt check`,
  `bb lint` (0 errors), `clj -M:test` and `bb test` both 110 tests /
  384 assertions, 0 failures/errors. All steps.md items checked.
- 2026-12-13: test-shaper review, seventh pass (c093b68..HEAD; simplicity
  and robustness facets clean); added 2 steps to be addressed.
- 2026-12-13: completed seventh-pass follow-ups: (1) renamed
  `fx/assert-error-equals-git!` to `assert-error-equals-git` (sibling
  assertion helpers carry no side-effect `!` marker) and updated its 4
  call sites in core_test.clj; (2) added a `(map? result)` guard to the
  helper, mirroring `assert-success`, so a non-map regression reports the
  contract failure instead of throwing from keyword invocation. Sub-agent
  test review: no issues found. Gates green: `bb fmt check`,
  `bb lint` (0 errors), `clj -M:test` and `bb test` both 110 tests /
  388 assertions, 0 failures/errors. All steps.md items checked.
- 2026-12-13: test-shaper review, eighth pass (c093b68..HEAD; simplicity,
  consistency, robustness facets via sub-agents). Robustness clean. Added
  1 step to be addressed (map-guard convention duplicated in two of three
  assertion helpers; assert-error-matching unguarded).

## Assertion-helper map guard (test-shaper review, eighth pass)

Extracted private `assert-result-map` in git_fixtures.clj: one shared
map guard used by assert-success, assert-error-matching and
assert-error-equals-git. assert-error-matching gains the guard it
lacked; failure messages unchanged for valid inputs. Rationale comment
moved into the helper docstring. Reviews (code + tests) approved with no
required fixes; bb fmt/lint, bb test and clj -M:test all green (110
tests, 426 assertions).
- 2026-12-13: test-shaper review, ninth pass (e922cf7..HEAD; consistency
  and simplicity facets clean). Added 1 step to be addressed.

## Explicit check-result in assert-result-map (test-shaper review, ninth pass)

assert-result-map now binds `(let [map?result (map? result)] ...)` and
returns it explicitly instead of relying on `clojure.test/is`'s return
value (on babashka `is` returns the asserted form's value, so the
docstring contract was only accidentally true). Callers unchanged.
Reviews approved; bb fmt/lint, bb test and clj -M:test green (110
tests, 426 assertions). All steps.md items checked.
- 2026-12-13: test-shaper review, tenth pass (e922cf7..HEAD; simplicity
  facet clean). Added 3 steps to be addressed. Consistency and
  robustness sub-agents disagreed on the JVM `is` return value;
  resolved empirically: both runtimes return the asserted form's value,
  so the helper docstring premise is factually wrong (step filed).

## Tenth-pass follow-ups (docstring premise, failure diagnostics, error-presence helper)

Addressed all three unchecked tenth-pass steps. Reworded
assert-result-map docstring: `clojure.test/is` returns the asserted
form's value on both runtimes; the explicit bind-and-return now cites
implementation-detail independence, not a runtime difference. Added
facade and git values to assert-error-equals-git's equality failure
message. Extracted private assert-error-present (truthiness-returning,
optional label) shared by assert-error-matching and
assert-error-equals-git; label made an optional parameter matching its
"when given" docstring. Sub-agent test review approved with only that
nit; bb fmt/lint, clj -M:test and bb test all green (110 tests, 426
assertions). All steps.md items now checked.

## Implementation log

- 2026-12-14: eleventh implementation review (3 facets over
  9b9b1d9^..HEAD). Coverage and tests clean. Robustness found 1 major:
  English-locale-dependent output classification in
  changed-lines-result (binary add may report empty ranges under a
  translated locale); added 1 step to be addressed.
- 2026-12-14: eleventh-pass step done. Forced C locale for the per-file
  git diff in changed-lines-result (LC_ALL=C, LC_MESSAGES=C in the env
  map; D24). Locale pinning via host locale is not portable, so pinned
  at unit level: rebinding babashka.process/shell captures each git
  diff opts map and asserts the locale keys
  (diff-revision-range-git-diff-runs-in-c-locale-succeeds). Gates green
  on both runtimes (111 tests, 431 assertions).
- 2026-12-14: twelfth implementation review (code-quality, tests, and
  coverage/robustness facets over 9b9b1d9^..HEAD; suite green on both
  runtimes). No material issues found in any facet; only MINOR nits
  already covered by recorded decisions or cosmetic. No new steps added.
- 2026-12-14: thirteenth review (test-shaper skill; 3 concurrent facet
  sub-agents over 9b9b1d9^..HEAD). All facets returned. Coverage and
  doubles/DI clean (minor gaps below acceptance-criteria scope);
  scope-limitation found one minor cross-module wording coupling. Added
  2 steps to be addressed.
- 2026-12-14: thirteenth-pass steps done. (1) De-coupled the listing-error
  regexes: `diff-revision-range-bad-endpoint-revisions-give-listing-errors-
  fails` now asserts error presence only (`(is (:error via-range) ...)`);
  the `(= via-listing via-range)` equality still pins content, so no
  structdelta.git wording is matched here. (2) D18 reworded to describe the
  git-diff shim as content-matched (any args containing "git" and "diff"),
  not position-matched. Gates green on both runtimes (`bb fmt check`,
  `bb lint`, `clj -M:test` and `bb test`: 111 tests, 427 assertions).
- 2026-12-14: fourteenth review (test-shaper skill; 3 concurrent facet
  sub-agents over 7df3655..HEAD: clarity/signal, coverage, doubles/DI).
  No material issues; added 1 step to be addressed.
- 2026-12-14: fourteenth-pass step done. Pinned the first-checkout-
  failure branch: new test `diff-revision-range-first-checkout-failure-
  cleans-up-succeeds` redefines checkout-revision to delete the repo
  before call 1, then asserts error return, empty isolated temp area,
  and no second checkout attempt (inline `(is (<= @checked 1))` guard
  plus final `(= 1 @checked)` shim-fired guard). Added the matching
  shim-fired guard `(= 2 @checked)` to the existing second-checkout
  AC5 test. Gates green on both runtimes (`bb fmt check`, `bb lint`,
  `clj -M:test` and `bb test`: 112 tests, 432 assertions).
- 2026-12-14: fifteenth review (task-test-review skill; 3 concurrent
  facet sub-agents over 9b9b1d9^..HEAD: well-formedness, coverage,
  doubles/scope). No material issues in any facet; only cosmetic nits
  (redundant inline guard, repeated assert-success, stale fixture
  comment) not worth steps. Added 0 steps.
- 2026-12-14: sixteenth test-shaper review (3 concurrent facet
  sub-agents over e922cf7..HEAD: simplicity/consistency, robustness,
  signal/economy). Robustness and signal/economy clean; added
  1 step to be addressed.
- 2026-12-14: sixteenth-pass step done. De-duplicated the two
  forced-checkout-failure tests into `fx/with-failed-checkout-call`
  (macro in git_fixtures.clj, mirroring `make-isolated-create-temp-dir!`'s
  precedent): takes fail-on-call index, repo, sha1, sha2; internally
  redefines checkout-revision with a counting shim that deletes the
  repo before call N; then calls diff-revision-range and asserts the
  three shared guards (shim-fired count, error presence, no leaks).
  Both callers now pass only their fixture args. The redundant in-shim
  `(is (<= @checked 1))` was dropped; the shared fired-count equality
  pins it. Test-only change; ~40 lines removed from core_test.clj.
  Review sub-agent found one issue (dead `& body` parameter, misleading
  docstring) — fixed before commit. Gates green on both runtimes:
  `bb fmt check`, clj-kondo clean, `bb test` and `clj -M:test`:
  112 tests, 431 assertions, 0 failures.
- 2026-12-14: seventeenth test-shaper review (3 concurrent facet
  sub-agents over c3d0106..95701d9: simplicity, consistency,
  robustness/signal-economy). Simplicity's structural findings (macro
  hides act/assert; bare 1/2 parameter) judged non-material — the
  extraction was itself a review-directed consolidation. Added
  2 steps to be addressed.

## 2026-12-14 seventeenth-pass test-shaper follow-ups (steps done)

- `assert-error-present` is now public and wraps the `assert-result-map`
  non-map guard; `with-failed-checkout-call` uses it instead of a
  hand-rolled `(is (:error failed#))`, and its docstring drops the
  false `*fail-on-call*` dynamic-var asterisks. The stale "fails any
  later call loudly" comment in the first-checkout test was replaced
  with the fired-count-guard wording. `bb fmt check`, `bb lint`,
  `bb test` (112 tests, 0 failures) all green.
- 2026-12-14: test-shaper review, eighteenth pass (9b9b1d9^..HEAD;
  simplicity, consistency, robustness facets via concurrent sub-agents);
  added 7 steps to be addressed.
- 2026-12-14: addressed all seven eighth-pass steps (D25). New shared
  `fx/with-git-diff-shim` macro (content-matched predicate, opts-map
  handler, dynamic fired/calls counters) replaces both hand-rolled
  shell redefs; fixture runners force C locale; AC5 success path gains
  a fired-count guard via an optional binds symbol on
  `with-isolated-temp-area` (sci workaround: explicit gensym for the
  counter, since macro-parameter let-bindings fail on babashka and
  `dir-count#` in a template auto-gensyms per occurrence); status-matrix
  deftest hoists its shared success assertion and splits AC6/AC7 into
  standalone deftests; dropped the subsumed error-only
  checkout-dir-inside-repo test; recorded the parser-level exception in
  the `entries-by-path` docstring. Gates green: `bb fmt check`,
  `bb lint`, `clj -M:test` (113 tests, 431 assertions), `bb test` —
  0 failures on both runtimes.
- 2026-12-14: scoped review of the eighth-pass changes found one
  must-fix: `with-git-diff-shim` never passed matched calls through when
  a fn handler ran, so the locale test's pass-through claim was false.
  Fixed: nil handler is now record-only pass-through; the handler is
  bound to a local before the branch because splicing a literal
  `(nil opts#)` fails JVM compilation and `if ~handler` mis-resolves.
  Review nit (binds-symbol ambiguity in `with-isolated-temp-area`)
  documented in the docstring. D25 wording corrected; all gates and both
  test runtimes green again.

## Code-shaper review (2026-12-14, 8b9448d..ef9da75)

- added 3 steps to be addressed (consistency: error-assertion bypass, double map-guard; simplicity/consistency: binds-slot heuristic)
- addressed the three code-shaper follow-up steps (test-only).
  The raw `is` in the AC6 bad-endpoint test now goes through
  `fx/assert-error-present` with the per-case label;
  `assert-error-equals-git` dropped its redundant outer
  `assert-result-map` guard so a non-map result reports once, matching
  `assert-error-matching`; `with-isolated-temp-area` lost the
  positional binds slot and now exposes its dir-creation count via the
  dynamic var `*isolated-temp-dir-count*` (bound per expansion),
  unifying the shim-internals idiom with `with-git-diff-shim`: the
  AC5 fired-count guard reads it; the other two call sites already
  used the no-binds shape and are unchanged. The stale
  discriminator-hazard docstring warning is gone. Gates green:
  `bb fmt check`, `bb lint`, `clj -M:test` (113 tests, 429 assertions),
  `bb test` — 0 failures on both runtimes.

## Code-shaper review, second pass (8b9448d..ba041c5; simplicity,
consistency, robustness facets via 3 concurrent sub-agents)

- added 4 steps to be addressed. Non-compliance note: none — all three
  facet sub-agents returned results; no worktree changes by the review.
- all four steps addressed (test/config-only; see D26): removed the
  stale `count-box` kondo exclusion, dropped the unused
  `[babashka.process]` require, and reshaped
  `with-failed-checkout-call` into `with-failed-checkout-sabotage` —
  body-taking (file's `with-*` convention), up-front
  `*isolated-temp-area-path*` guard replacing the hidden NPE,
  fail-on-call/repo single-splice binds (unused sha1/sha2 params
  dropped after review), post-assertions inside the guard so misuse
  reports one diagnosis (`vswap!` counter). Both call sites now
  make the production call and label their own
  `fx/assert-error-present`. Gates green on both runtimes.

## Scoped review of the four follow-up changes (code + test sub-agents)

- Two sub-agent reviews (review-code-implementation and
  review-test-implementation skills, strictly scoped to the diff). All
  actionable findings fixed: dead sha1#/sha2# bindings and the
  false single-evaluation claim removed (parameters dropped entirely);
  fired-count assertion moved inside the precondition guard so misuse
  reports one diagnosis; stale `with-failed-checkout-call` docstring
  reference in `assert-error-present` updated. Gates re-run green on
  both runtimes (bb fmt check, bb lint — 0 warnings, clj -M:test and
  bb test — 113 tests). D26 wording aligned with the final shape.
- 2026-12-14: code-shaper review, third pass (simplicity, consistency,
  robustness facets via concurrent sub-agents over 8b9448d..HEAD).
  Simplicity clean. Added 2 steps to be addressed (stale sha1 kondo
  exclusion — confirmed by two facets; residual vreset! idiom in
  with-git-diff-shim).

## Code-shaper third-pass follow-ups
- Removed stale `sha1` from clj-kondo unresolved-symbol exclusion; verified empirically that only repo/checkout-dir/result are flagged (source: with-checkout-fixture quasi-quoting). Corrected comment accordingly.
- Normalised `with-git-diff-shim` counter to `(vswap! fired# inc)`, matching the file's preferred idiom.

## Code-shaper review, fourth pass (ba041c5..HEAD; simplicity,
consistency, robustness facets via 3 concurrent sub-agents)

- Simplicity clean. Added 2 steps to be addressed (stale post-assertion
  comment on the first AC5 test; unbounded-scope kondo unresolved-symbol
  exclusion).

## Code-shaper fourth-pass follow-ups
- Fixed stale post-assertion comment on the first AC5 test: now states the macro holds only the fired-count guard and no-leak check; the error assertion lives in the caller's body with a case-specific label.
- Scoped the clj-kondo unresolved-symbol exclusion via `:config-in-ns` to structdelta.git-test (the only namespace needing repo/checkout-dir/result, from with-checkout-fixture quasi-quoting). Verified empirically: with an empty config exactly those 3 errors appear in git_test.clj; per-directory `.clj-kondo/config.edn` under test/ was NOT honoured by clj-kondo v2026.04.15, and rebinding the macro's let without quoting still flags the body symbols — `:config-in-ns` is the working narrowing. Comment records the re-verify trigger. Gates re-run green (bb fmt check, bb lint, clj -M:test, bb test).

## Code-shaper review, fifth pass (ba041c5..da363a2; simplicity,
consistency, robustness facets via 3 concurrent sub-agents)

- Simplicity and robustness clean. Added 1 step to be addressed
  (stale assert-error-present docstring example).

## Code-shaper fifth-pass follow-ups
- Fixed stale `assert-error-present` docstring example: the public rationale now names tests in other namespaces (e.g. structdelta.core-test) calling it directly, replacing the with-failed-checkout-sabotage reference that D26 made false. Docstring-only change; gates re-run green (bb fmt check, bb lint, clj -M:test, bb test).

## Code-shaper review, sixth pass (ba041c5..bf55cc4; simplicity,
consistency, robustness facets via 3 concurrent sub-agents)

- Simplicity and robustness clean. Added 1 step to be addressed
  (misaligned comment block in with-git-diff-shim).
- 2026-12-14: code-shaper review, fourth pass (simplicity, consistency,
  robustness facets via concurrent sub-agents over 8b9448d..HEAD).
  Consistency and robustness clean (robustness verified shims and locale
  guard by sabotage experiments in a temp copy; the two latent risks it
  noted — over-matching shim predicate, project-wide kondo exclusion —
  are not material today and predate/are out of this range's scope).
  Added 1 step to be addressed (false public-rationale docstring claim
  on `assert-error-present`). The duplicated hardened-env map between
  the two fixture git runners was re-raised but is a settled prior-pass
  decision; not re-added.

## Code-shaper review, seventh pass (bf55cc4..HEAD)

- Simplicity, consistency and robustness facets all clean via 3
  concurrent sub-agents. The one reported robustness finding (unanchored
  hunk-header regex matching added content lines) was refuted by direct
  experiment: `re-find` of the anchored pattern against
  "+@@ -99,5 +88,3 @@ fake header" returns nil on both runtimes, and a
  temp-repo reproduction shows exactly one line record. No new steps;
  marked the one stale unchecked duplicate step (already fixed in
  bf55cc4) done.
