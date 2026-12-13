# Steps: list files changed between two revisions

## Slice 1: implementation and unit tests

- [x] Expose `resolve-revision` in `structdelta.git` (public defn with
      docstring; promoted per TD-01)
- [x] Implement `structdelta.git/changed-files` (public per TD-01): repo check;
      resolve both revisions; `git diff-tree -r --name-status -M -z`;
      NUL parser to sorted `{:files [...]}`; unknown status is error;
      never throws (implemented as public `changed-files` + private
      `parse-name-status`; see task-decisions TD-01/TD-02)
- [x] Quick REPL check against a scratch fixture repo (both runtimes)
- [x] Add `structdelta.core/changed-files-between` facade delegating
      to the git query; docstring covers args and result shapes
- [x] Extend test fixtures: multi-commit builder with add/modify/
      delete, content-preserving renames (`git mv`), paths with spaces
      and non-ASCII names, tags (branch fixture dropped after review:
      `git branch main` is flaky when the default branch is `main`)
- [x] AC1 test: fixture pair returns exactly the expected changed
      files; renames are single entries with `:from`/`:to`; unchanged
      files absent; cross-checked against the same `-z` plumbing call
      (porcelain quotes non-ASCII paths, so plain `git diff
      --name-status -M` is not a valid oracle)
- [x] AC2 tests: tag input resolves; branch inputs resolve (tested at
      git level and facade); abbreviated SHA gives the inherited
      rejection error
- [x] AC3 tests: non-repo dir, unknown revision (either argument) —
      `{:error ...}`, no throw
- [x] AC4 test: success value round-trips through `pr-str`/`read-string`
- [x] Edge tests: identical revisions give empty `:files`; unknown
      status handled per parser design
- [x] `clj -M:test` green

## Slice 2: quality gates and artifacts

- [x] `bb fmt check` (fix if needed) and `bb lint` clean
- [x] `bb test` green (AC5, R8)
- [x] Write `project-decisions.md` (candidate Systura refinements:
      `-z` plumbing convention; closed status vocabulary with
      unknown-is-error rule)
- [x] Write `task-decisions.md` (private names, parser shape, fixture
      builder placement)
- [x] Update `implementation.md` log; update steps.md; commit

## Review follow-ups (implementation review, 2026-12-12)

- [x] Fix fixture rename-detection hermeticity: repo sets no
      `diff.renames`/`diff.renameLimit`, so host git config can turn
      renames into delete+add and fail four tests spuriously
      (must-fix). Set e.g. `git -c diff.renames=true ...` or a
      repo-local `config diff.renames true` in the fixture init.
- [x] `parse-name-status`: `(vec (remove str/blank? tokens))` over-removes
      and would mis-pair status/path after an all-whitespace filename;
      strip only the single trailing empty token instead.
- [x] Add a direct assertion of the sorted `:files` invariant (design
      Q-01 determinism); current tests convert to sets or re-sort, so
      unsorted output would pass.
- [x] De-duplicate the ~60-line fixture / `run-git!` / `assert-success`
      copied verbatim between `git_test.clj` and `core_test.clj`
      (copies have already drifted: git copy sets `core.autocrlf input`,
      core copy does not); revisit TD-03 with a shared test namespace.
- [x] Update stale `structdelta.git` namespace docstring ("Shallow
      checkout of a single revision") to cover resolution and
      tree comparison.
- [x] Update stale "Current scope note" in `docs/requirements.md`
      (git revision input is now delivered as
      `structdelta.core/changed-files-between`); consider the README
      Maturity section too.
- [x] Rename misleading binding `resolved` in `changed-files` (it holds
      an error message, e.g. `res-error`).
- [x] Hoist the status→kind map out of the `parse-name-status` loop to a
      top-level private def; keep one source of truth for the closed
      vocabulary (the A/M/D branch currently restates it).
- [x] Extract duplicated repo check (`rev-parse --git-dir` + error
      message) shared by `checkout-revision` and `changed-files` into a
      small private helper.
- [x] Fix steps.md Slice 1 wording: "Expose `resolve-revision` …
      (`defn-`, docstring)" reads as if it stayed private; it was
      promoted to public (TD-01).
- [x] `resolve-revision` docstring cites "design D3", a task-artifact
      reference not resolvable from the source; state the rule directly.
- [x] Low priority: consider memoizing/read-only shared fixtures in
      tests (~12 tests each rebuild the same repo); only if suite
      runtime becomes noticeable. Not done: suite runs fast on both
      runtimes, so no change; revisit only if runtime grows.

## Review follow-ups (implementation review, 2026-12-12, round 2)

All facets reviewed clean (no must-fix). Nice-to-haves only:

- [x] Code: status `T` (type change, e.g. file→symlink) turns the whole
      query into an error; either add `T` to `status-kinds` or document
      the failure mode in the `changed-files` docstring/error message.
- [x] Code: replace the hand-rolled quadratic NUL-splitting loop with
      `(str/split out nul)` plus a single trailing-empty-token strip
      (check `=` against `""`, not blank?).
- [x] Code: `(contains? #{:added :modified :deleted} kind)` re-states
      part of the closed vocabulary; prefer `(not= kind :renamed)` to
      keep `status-kinds` as the single source.
- [x] Tests: cross-check helper `name-status-records` in `git_test.clj`
      still uses `(remove str/blank? tokens)` — same over-removal
      pattern removed from production; strip only the trailing empty
      token.
- [x] Tests: `assert-success` is still duplicated verbatim in
      `git_test.clj` and `core_test.clj`; move into
      `structdelta.git-fixtures`.
- [x] Tests: `changed-files-between-success-shape` restates the full
      expected entry set already asserted at the git layer; assert
      delegation/shape instead of duplicating fixture expectations.
- [x] Tests: add a two-letter unknown status (e.g. `"X99"`) case to
      pin the defensive-mapping rule stated in the design.
- [x] Steps.md hygiene: Slice 1 bullet "Implement **private**
      `structdelta.git/changed-files`" still reads as if it stayed
      private; reword to note it is public per TD-01.
- [x] Task artifacts: TD-01 cites "(design D2)" but design.md has no
      D2 label; point to the Concepts section item instead.
- [x] Task artifacts: plan.md still sketches private `changed-files`
      and `parse-name-status!`; add a note that TD-01/TD-02 supersede
      them (convention: revise plan.md when approach changes).
- [x] Docs hygiene: `docs/requirements.md` lacks a trailing newline;
      add one.

## Review follow-ups (implementation review, 2026-12-12, round 3)

- [x] Task artifacts (must-fix): TD-05 in `task-decisions.md` says
      NUL splitting uses an indexOf loop and avoids `str/split`, but
      round-2 replaced it with `(str/split out nul)` + trailing-token
      strip; revise TD-05 to match the delivered code (or mark it
      superseded) before any Systura extraction.
- [x] Task artifacts: `plan.md` Approach still says "No README change
      (no CLI surface, R exclusions)" and the self-review note repeats
      it; the README Maturity section was changed during follow-ups —
      extend the post-review note to cover this.
- [x] Task artifacts: design.md Concepts item 2 calls `changed-files`
      "New private function" with no local marker; add "(superseded by
      TD-01)" so each artifact is self-explanatory for later extraction.
- [x] Docs hygiene: `README.md` lacks a trailing newline; add one for
      consistency with the `docs/requirements.md` fix.
- [x] Tests: `git-exit-code!` in `git_test.clj` duplicates the
      process/shell + env-isolation logic of `run-git!` in
      `git_fixtures`; add a `run-git-exit` (or `:continue` option) so
      git invocation isolation lives in one place.
- [x] Tests: move the second fixture builder `create-fixture-repo!`
      into `git_fixtures` (or derive both fixtures from one base-repo
      helper) so git-config hygiene changes apply everywhere; and move
      an `assert-error-matching`-style helper into `git_fixtures`,
      replacing the four inlined `(find result :error)` + regex blocks
      in `core_test.clj`.
- [x] Tests (low priority): fixture writes a non-ASCII filename via
      `spit`, whose encoding depends on host default charset; consider
      writing with explicit UTF-8 or documenting UTF-8 as a suite
      precondition.

## Review follow-ups (implementation review, 2026-12-12, round 4)

- [x] Tests (must-fix): `run-git-exit` in `git_fixtures.clj` calls
      `(run-git-result dir args)` instead of `(apply run-git-result dir
      args)`, so the argv vector reaches `process/shell` as one string;
      `detached-head-on-success-succeeds` asserts a non-zero exit that
      comes from the invalid git invocation, not from a detached HEAD.
      Fix `apply` (or drop the unused helper) and re-verify the test can
      fail for the right reason.
- [x] Tests: R2 tree-to-tree semantics are not regression-sensitive —
      the fixture history is linear, so a merge-base or HEAD-comparison
      regression would pass all tests. Add a divergent-branch fixture
      (compare across a fork) to pin AC1/R2.
- [x] Code: `parse-name-status` can throw on an empty status token
      (`(subs status 0 1)` on `""`, i.e. two consecutive NULs), which
      contradicts the docstring's "never throws" promise for malformed
      output. Add a one-line blank-token guard or token-parity check
      (purely defensive; real git never emits this).
- [x] Tests: fixture builders `create-simple-fixture!` and
      `create-changed-files-fixture!` duplicate ~6 `init`/`config` lines
      including the hermiticity-critical `GIT_CONFIG_GLOBAL=""`,
      `commit.gpgsign false`, `diff.renames true`; extract a shared
      `init-repo!` so future hermiticity fixes apply everywhere.
- [x] Tests: facade error tests in `core_test.clj` (tag, abbreviated
      SHA, non-repo dir, unknown revision) duplicate git-level
      assertions one layer down; the delegation test already pins the
      wiring. Consider collapsing to one facade success plus one error
      case.
- [x] Tests: `parse-name-status-two-letter-unknown-status...` (`"X99"`)
      exercises the same nil-kind error path as `"U"` and adds no new
      signal; only worth keeping if it becomes a real-but-unhandled
      pair like `"C100"` (copy) to pin that copies currently error.
- [x] Tests: `name-status-records` cross-check inherits `run-git!`'s
      `str/trim`, which would corrupt whitespace-padded paths; add a
      comment noting the limitation if fixtures expand.
- [x] Task artifacts: TD-02 cites "the design's `parse-name-status!`
      sketch", but that name appears only in plan.md Approach; point
      TD-02 at plan.md for clean Systura extraction.
- [x] Task artifacts: design.md coverage section and plan.md step 5
      still state the AC1 oracle is plain `git diff --name-status -M`,
      but the delivered cross-check uses the `-z` plumbing call; add a
      "(superseded: oracle is the `-z` diff-tree call)" marker to both.
- [x] Code (low priority): `resolve-revision` may spawn up to three git
      subprocesses per revision (tag, branch, rev-parse); negligible at
      current scale, but note it if a "compare many revisions" feature
      lands.

## Review follow-ups (implementation review, 2026-12-12, round 5)

- [x] Code: `parse-name-status` rename-score validation uses
      `^\d+$`, so an unbounded digit string (e.g. `R99999999999999999999`)
      passes the regex but `(parse-long score)` throws on the JVM,
      contradicting the "never throws" promise. Tighten the pattern to
      git's real domain (e.g. `^\d{1,3}$`, scores are 0–100) so overflow
      becomes a normal unparsable-record error.
- [x] Code: `run-git`'s `(str/trim out)` undercuts the whitespace
      preservation design for the last path — a changed file whose name
      ends in a space is corrupted if it sorts last. Either run diff-tree
      via an untrimmed variant of `run-git` for the `-z` path, or record
      the limitation with a one-line comment in `changed-files` /
      `parse-name-status`.
- [x] Tests: AC1 assertions compare sets, so duplicate records for one
      file would pass all tests. Added exact entry-count assertion (6) in
      `changed-files-returns-expected-entries-succeeds`.
- [x] Tests (low priority): ~10 deftests repeat the same preamble;
      not done: no further changed-files tests are expected, so the
      macro adds indirection without reducing future duplication.

## Review follow-ups (implementation review, 2026-12-12, round 6)

- [x] Task artifacts: TD-06 said the pattern was "widened" to
      `^[0-9]{1,3}$`; it was actually narrowed. Reworded to "Changed
      from … narrowed" so Systura extraction is not misled.
- [x] Task artifacts: TD-06 ended with "Superseded in round-5
      follow-up", implying the stated decision was superseded; nothing
      is. Removed the misleading word; noted the entry was amended in
      place.
- [x] Steps.md hygiene: round-5 item quoted the score pattern with a
      missing brace; fixed to the correct 3-digit regex in place.
- [x] Tests (low priority): add a near-boundary score-width pair
      (`R100` valid vs `R1000` invalid) to pin the 3-digit bound from
      the success side; folded into
      `parse-name-status-rename-score-boundary-returns-correct-result-succeeds`.
- [x] Code (observation): the comment "The pattern is anchored with
      `$`" misattributes anchoring — `re-matches` anchors fully; the
      `$` is redundant. Comment placement also sits above the whole
      `cond` rather than the rename branch. Cosmetic; not worth churn.

## Review follow-ups (implementation review, 2026-12-12, round 7)

- [x] Not done as specified: babashka.process turns a nil `:env` value into an empty string (not removal), and git rejects `GIT_DIR=""`; a comment in `run-git` records this. Original item:
      `GIT_DIR`/`GIT_WORK_TREE`/`GIT_OBJECT_DIRECTORY`/`GIT_INDEX_FILE`;
      `babashka.process/shell` `:env` is merged over the host env, so a
      caller with these set runs every query against an unrelated
      repository (silently wrong results). Add nil values for these keys
      to the `:env` map (verify bb.process nil-removal semantics first),
      mirroring the existing `GIT_CONFIG_*` hermiticity handling.
- [x] Tests: covered by `changed-files-tree-named-tag-gives-error-succeeds` (tag via `tag-tree!`). Original item:
      object (e.g. a tag on a tree or blob); the `^{commit}` peel in
      `resolve-revision` enforcing "both revisions must be commits" has
      zero coverage, so dropping the peel would pass the suite. Add a
      fixture tag on a tree/blob and assert `{:error ...}`, no throw.
- [x] Done as a separate deftest (`changed-files-binary-file-modified-succeeds`) rather than folding into the AC1 set, keeping the AC1 count at 6. Original item:
      only non-Clojure text; add one binary file (NUL/invalid-UTF-8
      bytes) changed between fixture commits and pin its entry name, so
      later trimming/encoding "help" is caught. Fold into the AC1
      expected-entry set (bump the count assertion).
- [x] Done: `changed-files-modified-rename-similarity-matches-oracle-succeeds` derives the expected score from the `-z` diff-tree oracle. Original item:
      preserving (`:similarity` 100); nothing pins a non-100 score
      transported unmodified. Optionally add a modified rename and derive
      the expected score from the `-z` diff-tree oracle, no magic number.
- [x] Annotated "(spike without `-z`; delivered form is NUL-delimited)". Original item:
      record as TAB-separated (`R100<TAB>old<TAB>new`) while the Parsing
      section and delivered code use NUL-delimited records; amend to
      `R100\0old\0new` or annotate "(spike without `-z`; delivered form
      is NUL-delimited)" so a later extraction pass is not misled.

## Review follow-ups (implementation review, 2026-12-13, round 8)

- [x] Fixed: the stray-brace peelspec was corrected and verified against real git on both runtimes. Original item:
      invalid revspec `<sha>^tree}` (stray `}`); git exits 128 and
      `run-git!` throws, so every caller fails with an exception. Change
      to `(str commit-sha "^tree}")`.
- [x] Fixed: values > 127 mapped to signed equivalents before `byte-array`; fixture verified on both runtimes. Original item:
      `(byte-array (map byte bytes-vec))`; values > 127 (e.g. `0xFF`)
      throw `IllegalArgumentException` on both runtimes, so
      `create-binary-fixture!` can never run. Map values > 127 to signed
      equivalents (e.g. `(if (> % 127) (- % 256) %)`) before `byte`.
- [x] Not done: the nil-removal mechanism does not work with babashka.process (nil becomes an empty string, which git rejects); see the round-7 `run-git` entry. Original item:
      neutralize an inherited `GIT_DIR` (and optionally `GIT_WORK_TREE`);
      a runner with it set redirects every fixture init/config/commit to
      an unrelated repository. Add `"GIT_DIR" nil` to both env maps, as
      production `run-git` now does.
- [x] Docstring corrected to say the filename is plain ASCII and the interesting bytes are in the content. Original item:
      filename "contains a NUL-adjacent byte pattern", but the file is
      plain ASCII `bin.dat`. Fix the docstring or use such a filename.
- [x] Done: an `if-not (string? revision)` guard returns `{:error ...}` (`when-not` does not halt a multi-branch body); tested at the `resolve-revision` level. Original item:
      revision (e.g. `nil`) inside `re-find`, contradicting the "never
      throws" promise. Add a `(when-not (string? revision) {:error ...})`
      guard or soften the docstring wording.
- [x] Done: non-empty suffix on a non-rename status is now an unparsable-record error; pinned by `parse-name-status-non-rename-junk-suffix-returns-error-succeeds`. Original item:
      a malformed non-rename status with junk suffix (e.g. `A9x`) parses
      as `:added`. Optionally reject non-empty suffix on non-rename kinds
      for symmetry, if it adds no noise.
- [x] Superseded marker added in place. Original item:
      cross-check as plain `git diff --name-status -M` with no superseded
      marker (round 4 marked design.md coverage and plan.md step 5 but
      missed this occurrence); add "(superseded: oracle is the `-z`
      plumbing `git diff-tree -r --name-status -M -z` call)".
- [x] TD-03 amended in place with an amendment note. Original item:
      helpers stay local", but `assert-success` now lives in
      `structdelta.git-fixtures`; reword so a later Systura extraction is
      not misled.
- [x] Trailing newlines added to design.md, plan.md, requirements.md. Original item:
      requirements.md in the task directory lack trailing newlines, while
      README.md/docs were given one for consistency; add or accept as-is.

## Review follow-ups (implementation review, 2026-12-13, round 9)

- [x] Done: comment added above the `git mv "my file.txt"
      "wörld.txt"` call in `create-changed-files-fixture!` noting the
      non-ASCII git argument follows the platform native charset
      (JVM: `sun.jnu.encoding`) and UTF-8 native encoding is a suite
      precondition.
- [x] Done: AC1 now says "(superseded: oracle is the `-z` plumbing
      call, since porcelain quotes non-ASCII paths)", consistent with
      design.md/plan.md markers.

## Review follow-ups (implementation review, 2026-12-13, round 10)

- [x] Done: `init-repo!` passes `--template=` to `git init`, so a host
      `GIT_TEMPLATE_DIR` cannot leak template files (e.g. hooks) into
      fixture `.git` directories. Verified: with `GIT_TEMPLATE_DIR` set,
      no hook is copied; suite green with the variable pointing at a
      populated template on both runtimes. Original item:
      Fixture hermeticity: `init-repo!` in
      `test/structdelta/git_fixtures.clj` does not neutralise a host
      `GIT_TEMPLATE_DIR`; templates copy into every fixture `.git`
      (same class of env leakage as the closed `GIT_CONFIG_GLOBAL`).
- [x] Done: added `(is (= 2 (count (:files result))))` before the set
      comparison, matching the AC1 test's count-pinning pattern.
      Original item: Consistency: add an exact count assertion to
      `changed-files-divergent-branches-tree-to-tree-succeeds` in
      `test/structdelta/git_test.clj`; it compares a set with no entry
      count, unlike the AC1 test (round 5) which pins the count so
      duplicate records cannot pass.

## Review follow-ups (task-test-review, 2026-12-13, round 12)

- [x] Done: wrapped in `(vec (sort-by entry-key acc))`; added an
      `is (vector? (:files result))` assertion to the empty-revisions
      test. Original item:
      `parse-name-status` returns `(sort-by entry-key acc)`, a
      seq/list (empty case is a `PersistentList`), but the docstring
      and design.md "Data structure" section promise a sorted vector.
      Wrap in `(vec ...)` so `pr-str` prints brackets and consumers
      can use vector operations.
- [x] Done: added a `(not (string? repo-path))` guard to
      `repo-or-error` returning `{:error "repo-path must be a string…"}`,
      covering both `checkout-revision` and `changed-files`; pinned by
      `changed-files-non-string-repo-path-gives-error-succeeds`.
      Original item:
      `changed-files`/`repo-or-error` throw on a non-string
      `repo-path`, while the analogous case for revisions is guarded
      in `resolve-revision`; add the guard so "never throws" holds
      symmetrically.
- [x] Done: TD-06 now quotes the delivered pattern `[0-9]{1,3}$`
      (no leading caret) with a note that `re-matches` anchors fully.
- [x] Done: TD-03 round attribution corrected to round 3 with an
      amendment note.

## Review follow-ups (task-test-review, 2026-12-13, round 13)

- [x] Done: added `(is (vector? (:files result)))` to
      `changed-files-returns-sorted-entries-succeeds` in
      `git_test.clj`. Original item: Tests (low priority): add
      `(is (vector? (:files result)))` to a non-empty `:files` case;
      currently only the empty case pins vector-ness, and
      `(= '(1 2) [1 2])` is true on both runtimes, so a regression
      returning a non-empty list from `parse-name-status` would pass
      every existing assertion.

## Review follow-ups (task-test-review, 2026-12-13, round 14)

Range reviewed: dcaba32..c0b8f65; suite green on both runtimes
(87 tests / 220 assertions). No must-fix; nice-to-haves only.

- [x] Code (low priority): `resolve-revision` now guards a non-string
      `repo-path` with the same `"repo-path must be a string…"` error;
      pinned by
      `resolve-revision-non-string-repo-path-gives-error-succeeds`.
- [x] Task artifacts: TD-03 attribution corrected per helper
      (`assert-success` moved in round 2, `assert-error-matching` in
      round 3) and amendment notes reordered chronologically.
- [x] Task artifacts: design.md "Error handling (R6)" now lists the
      `repo-path must be a string` guard added in round 12.

## Review follow-ups (task-test-review, 2026-12-13, round 15)

Range reviewed: c0b8f65..HEAD; suite green on both runtimes
(88 tests / 222 assertions). No must-fix; nice-to-haves only. Tests
and docs facets clean.

- [x] Code (low priority): extract the duplicated non-string
      `repo-path` guard (identical `(not (string? repo-path)) →
      {:error "repo-path must be a string, got: …"}` shape) shared by
      `resolve-revision` and `repo-or-error` into one private helper,
      so a future wording change cannot silently diverge between the
      two boundary paths.
- [x] Code (low priority): mention the non-string `repo-path`
      precondition in the `resolve-revision` docstring, which currently
      documents only revision input shapes.

## Review follow-ups (task-test-review, 2026-12-13, round 17)

Range reviewed: e7c0e3c..HEAD; suite green (88 tests / 222 assertions).
Code and docs facets clean; no must-fix. Tests facet nice-to-haves:

- [x] Done: added
      `checkout-revision-non-string-repo-path-gives-error` in
      `git_test.clj`, asserting `{:error ...}` and that the checkout
      directory is not created (pins guard ordering). Original item:
      Tests: `checkout-revision` with a non-string repo-path is
      untested, although the shared `repo-path-error` guard now backs
      three public entry points (`resolve-revision`, `changed-files`,
      `checkout-revision`). Add a test in `git_test.clj` asserting
      `{:error ...}` and that the checkout directory is not created
      (pins guard ordering).
- [x] Done: both repo-path guard tests now also pass `:foo`. Original item:
      Tests: both repo-path guard tests pass only `nil`; add a second
      non-string type case (e.g. `:foo`) to pin the `pr-str` formatting
      branch of the message for non-nil inputs. Fold into an existing
      test to stay economical.
- [x] Done: all three guard tests now assert the full
      `repo-path must be a string, got: …` message. Original item:
      Tests: guard assertions match only `#"repo-path must be a
      string"`; tighten one test to also assert the `got: …` suffix so
      a format-string divergence between callers cannot pass.
- [x] Done: convention is now `-gives-error` (or `-returns-error`) for
      error paths, `-succeeds` only for success tests; renamed all
      `-gives-error-succeeds`/`-returns-error-succeeds` deftests.
      Historical entries in steps.md and implementation.md above were
      left as written (records). Original item:
      Tests (low priority, pre-existing): error-test naming mixes
      conventions (`non-repo-path-gives-error` vs
      `…-gives-error-succeeds`); the `-succeeds` suffix on error paths
      reads oddly. Pick one convention for guard/error tests.

## Review follow-ups (task-test-review, 2026-12-13, round 18)

Range reviewed: 9705bb4..95536e7; facets: simple, consistent, robust.
Consistent and robust clean. Simple facet: one finding.

- [x] Kept the fixture deliberately: the test proves rejection even when
      every other argument (a real `sha1`) is valid. Added a
      one-line comment in `git_test.clj` saying so, per the step's
      stated alternative.

## Review follow-ups (task-test-review, 2026-12-13, round 19)

Range reviewed: 9705bb4..8c0104a; facets: simple, consistent, robust.
Simple and robust clean. Consistent facet: three low-priority findings.

- [x] Done: aligned with siblings. Original item:
      `resolve-revision-non-string-revision-gives-error` in
      `git_test.clj` was the loosest guard test — it matched only
      `#"revision must be a string"` and passes only `nil`, while its
      sibling repo-path guard tests assert the full `"...must be a
      string, got: ..."` message with two input types. Align it: assert
      `#"revision must be a string, got: nil"` and add a `(resolve-revision
      repo :foo)` case pinning `...got: :foo`, folded into the existing
      deftest.
- [x] Done: replaced with `fx/assert-error-matching` (all six inline
      pairs). Original item: the five `parse-name-status-*-returns-error` deftests in
      `git_test.clj` still use the inline `(is (find result :error))` +
      `(is (re-find pattern ...))` pair; every other error test uses
      `fx/assert-error-matching`, whose failure message shows the actual
      value. Replace the inline pairs with the shared helper (these tests
      were renamed in this range without picking up the standard
      abstraction).
- [x] Done: renamed the three facade tests with `-succeeds`. Original item:
      round 17's outcome-suffix convention (`-succeeds` on success
      paths) was applied only in `git_test.clj`; three success facade
      tests in `core_test.clj` carry no suffix
      (`changed-files-between-delegates-to-git-query`,
      `...-round-trips-edn`, `...-tag-resolves`). Rename them with the
      `-succeeds` suffix, or record in task-decisions that the convention
      is scoped to `git_test.clj`.

## Review follow-ups (task-test-review, 2026-12-13, round 20)

Range reviewed: 8c0104a..ff8d22c; facets: simple, consistent, robust.
One must-fix, otherwise nice-to-haves.

- [x] Code (must-fix): `checkout-revision` throws
      `IllegalArgumentException` (from `fs/canonicalize`) when
      `checkout-dir` is non-string, violating the "never throws for
      expected errors" contract that guards `repo-path` and `revision`.
      Add a string check on `checkout-dir` in `prepare-checkout-dir`
      (reuse the `"… must be a string, got: …"` wording) and a deftest
      `checkout-revision-non-string-checkout-dir-gives-error` asserting
      `{:error ...}` and that no directory is created.
- [x] Tests (low priority): simplify
      `resolve-revision-non-string-revision-gives-error`: the revision
      guard fires before any filesystem or git IO, so drop
      `create-changed-files-fixture!` and pass a plain temp-dir path
      string; this removes incidental setup and pins "guard precedes
      all IO".
- [x] Tests (low priority): extract the inline oracle-record parsing in
      `changed-files-modified-rename-similarity-matches-oracle-succeeds`
      (`subs`/`indexOf`/`parse-long` inside a defensive `when`) into a
      `git_fixtures` helper that asserts the single-rename-record shape
      and returns the score, so the test body is arrange → act → assert
      with no string surgery.
- [x] Tests (low priority): rename
      `compare-invalid-source-reports-error` to follow the round-17
      outcome-suffix convention (`…-gives-error`), completing the sweep;
      optionally note in task-decisions that pure `compare-*` tests are
      exempt from outcome suffixes.
- [x] Tests (low priority): replace the three inline
      `(is (find r :error))` + `(is (re-find …))` pairs in
      `compare-invalid-source-reports-error` with
      `fx/assert-error-matching`.
- [x] Tests (low priority): merge the split nested `testing` blocks in
      `changed-files-divergent-branches-tree-to-tree-succeeds` into one
      description string; the outer block reads as a truncated sentence.
- [x] Tests (low priority): `parse-name-status-non-rename-junk-suffix-returns-error`
      is the only error-suffixed deftest that also asserts a success
      path; either split the plain-parse assertion into an existing
      `-succeeds` test or rename to reflect both outcomes.
- [x] Tests (low priority): two assertions in
      `parse-name-status-rename-score-boundary-returns-correct-result-succeeds`
      still use raw `(is (re-find … (:error huge)))`; replace with
      `fx/assert-error-matching` for consistent failure messages.

Outcome (round 20): must-fix done — `prepare-checkout-dir` guards a
non-string `checkout-dir` with the standard message wording, pinned by
`checkout-revision-non-string-checkout-dir-gives-error`. Low-priority
items done: guard test simplified (no fixture); oracle parsing extracted
into `fx/single-rename-score-from-oracle`; `compare-invalid-source-…`
renamed and migrated to `fx/assert-error-matching`; split nested
`testing` merged; mixed-outcome deftest split; boundary-test assertions
use the shared helper. Plain-"A" parse coverage confirmed intact by test
review (whitespace-padded test). Reviews clean after one fix: the oracle
helper now fails with an assertion, not a downstream exception. Suite
green on both runtimes (90 tests / 237 assertions); fmt and lint clean.

## Review follow-ups (task-test-review, 2026-12-13, round 21)

Range reviewed: ff8d22c..c83d92c; facets: simple, consistent, robust.
No must-fix; round 20 net-improved all three facets. Nice-to-haves only.

- [x] Done: TD-07 exemption scoped to the success-path suffix; error
      paths still carry outcome suffixes, with a round-21 amendment
      note. Original item:
      Task artifacts: TD-07 contradicts the code in the same commit —
      it exempts `compare-*` tests from outcome suffixes, but round 20
      renamed to `compare-invalid-source-gives-error`, which carries
      one. Scope TD-07 to success-path naming (or drop the exemption)
      so record and code agree.
- [x] Done: added `fx/nul-tokens` (split on NUL, strip only the
      trailing empty token); both oracle consumers now use it.
      Original item:
      Tests: extract a shared NUL-tokenize-and-strip-trailing-empty
      helper in `git_fixtures`, used by both `name-status-records`
      (git_test.clj) and `single-rename-score-from-oracle`; the two
      copies currently have drifting rationale comments and are two
      sources of truth for oracle-record parsing.
- [x] Done: status token is matched against
      `[A-Z][0-9]{1,3}` and asserted before `parse-long`, so a
      non-digit suffix surfaces as an assertion. Original item:
      Tests: in `single-rename-score-from-oracle`, `(parse-long (subs
      (first tokens) 1))` can still throw on a non-digit suffix after
      `"R"`; match the token against a digit pattern and assert before
      parsing, so an oracle-format change surfaces as an assertion.
- [x] Done: tightened to `#"malformed status record"`. Original item:
      Tests: `parse-name-status-non-rename-junk-suffix-returns-error`
      matches only the shared prefix `#"unparsable diff-tree output"`,
      so rejection via the wrong branch would pass; tighten to
      `#"malformed status record"` like siblings pin specific messages.
- [x] Done: both guard tests bind the intended path and use
      `(is (not (fs/exists? …)))`. Original item:
      Tests: make the no-side-effect assertion shape consistent between
      sibling guard tests — repo-path guard uses
      `(is (not (fs/exists? …)))`, checkout-dir guard enumerates the
      temp dir; bind the intended path and use one form in both.
- [x] Done: comment realigned to body indentation. Original item:
      Tests (formatting): realign the three explanatory comment lines
      in `changed-files-divergent-branches-tree-to-tree-succeeds`
      (kept old indentation after the nested `testing` merge).
- [ ] Tests (deferred, not done): no second consumer yet; extraction
      would add indirection without reducing duplication. Original item:
      inline modified-rename fixture setup in
      `changed-files-modified-rename-similarity-matches-oracle-succeeds`
      is the only such inline history; extract a
      `create-modified-rename-fixture!` only if another test needs it.

## Review follow-ups (task-test-review, 2026-12-13, round 22)

Range reviewed: c83d92c..a9a2bd1; facets: simple, consistent, robust.
No must-fix; all three facets clean apart from the low-priority items
below. Simple and robust verified `nul-tokens` as behaviourally
equivalent to the inlined copies it replaces (str/split never returns
an empty vector for a string input; peek on [] is nil-safe).

- [x] Done: rename assertion message now includes the offending token
      via `(pr-str head)`, matching the file's value-in-message
      standard. Original item: `single-rename-score-from-oracle` failure
      message omits the offending status token, so an oracle-format change
      surfaces only "what was expected"; embed the token in the message
      (e.g. `"… score; got status token: " (pr-str head)`), matching the
      file's own value-in-message standard (`assert-success`,
      `assert-error-matching`).
- [x] Done: caller wraps the score assertions in
      `(when (integer? expected-score))`, so a helper assertion failure
      surfaces alone, with no secondary nil comparison. Original item:
      when a guard in `single-rename-score-from-oracle` fails,
      it returns nil and the calling test proceeds to compare against
      `{:similarity nil}`, producing a noisy secondary failure that
      does not explain the violation; skip or assert upstream so only
      the explanatory assertion surfaces (e.g. caller guards on
      `(integer? expected-score)`).
- [x] Dismissed per the step's stated alternative: the separate count
      vs pattern failure messages are valued more than flattening, since
      they distinguish "output shape wrong" from "record not a rename".
      Original item:
      flatten the two-level nested
      bail-out in `single-rename-score-from-oracle` (count check →
      rename-pattern check) into one guarded expression if the merged
      assertion message stays meaningful; dismissible if the separate
      count vs pattern failure messages are valued more.
- [x] Done: all three no-side-effect assertions now use the message
      "no side effect: directory not created"; the `checkout-dir` let
      binding is padded to the file's 8-space value alignment. Original
      item:
      Tests (low priority, consistent facet): align the no-side-effect
      assertion style across the checkout-dir guard-test trio —
      `checkout-revision-non-string-checkout-dir-gives-error` now says
      "the checkout directory was not created" while its sibling repo-path
      guard says "the guard runs before prepare-checkout-dir creates the
      directory", and `checkout-dir-inside-repo-gives-error-no-side-effects`
      asserts with no message; also pad the new `checkout-dir` let
      binding to the file's value-alignment convention (8 spaces).

## Review follow-ups (task-test-review, 2026-12-13, round 23)

Range reviewed: a9a2bd1..010bd76; facets: simple, consistent, robust.
No must-fix; nice-to-haves only. Consistent and robust verified the
`(when (integer? ...))` guard still fails meaningfully on regression
(nil is returned only after an assertion failure has fired).

- [x] Done: docstring now states the nil-on-failure contract and the
      `(integer? score)` caller guard. Original item: document
      `single-rename-score-from-oracle`'s nil-on-failure contract in its
      docstring ("Returns nil only after recording an assertion failure;
      callers guard with `(integer? score)`"), so the convention is not
      implicit and a future edit returning nil without asserting cannot
      turn the caller's guard into a vacuous pass.
- [ ] Not done: deliberately kept. Throwing (or even plain
      `is-not`) would make an oracle format change surface as an
      unexpected exception in every test run; assert-and-return-nil
      keeps the failure as one explanatory assertion, and the caller's
      `(integer? expected-score)` guard makes a downstream comparison
      vacuous only if someone edits both the helper (to return nil
      without asserting) and the call site. Cheap mitigation landed:
      the docstring now pins the contract.
- [x] Done: each of the three no-side-effect assertions now names the
      broken invariant ("repo-path type guard ran before directory
      creation", "checkout-dir type guard ran before directory
      creation", "inside-repo check ran before directory creation").
      Original item: the unified `"no side effect: directory not
      created"` assertion message loses which invariant was broken;
      consider restoring per-test diagnostic context (e.g. "type guard
      ran before checkout-dir creation") if it stays cheap.

## Review follow-ups (task-test-review, 2026-12-13, round 24)

Range reviewed: 010bd76..fcec45b; facets: simple, consistent, robust.
No must-fix or nice-to-have; one low-priority item.

- [x] Done: comment deleted; the assertion message alone conveys the
      ordering invariant, consistent with its two siblings. Original
      item: delete the comment "The guard runs before
      prepare-checkout-dir can create anything" above the assertion in
      `checkout-revision-non-string-checkout-dir-gives-error`
      (`git_test.clj`); its two siblings convey the same ordering
      invariant only via the assertion message, so that one test now
      states it twice. Cosmetic; optional.

## Review follow-ups (test-shaper review, 2026-12-13, round 25)

Range reviewed: fcec45b..abc57f0; facets: simple, consistent, robust.
No must-fix; one proven gap plus nice-to-haves. Robust facet verified by
mutation testing in a throwaway clone: moving `prepare-checkout-dir`
before revision resolution inside `checkout-revision` still passes all
90 tests.

- [ ] Tests (must-fix): the checkout-revision error paths that fail at
      revision resolution (`unknown-revision-gives-error`,
      `head-specifier-gives-error`, etc.) never assert that no checkout
      directory was created, so reordering `checkout-revision` to call
      `prepare-checkout-dir` before `resolve-revision` passes the whole
      suite (verified by mutation). Add one `(is (not (fs/exists?
      checkout-dir)))` assertion to a representative resolution-error
      test to pin guard ordering.
- [ ] Tests: fixture hermeticity is incomplete — `run-git!`,
      `run-git-result`, and production `run-git` neutralise only
      `GIT_CONFIG_GLOBAL`/`GIT_CONFIG_SYSTEM`; an inherited `GIT_DIR`
      redirects every git call. Nil-env removal does not work (recorded
      in the round-7/8 notes), but env-var filtering before spawn may:
      investigate, or record as a deliberate suite precondition with a
      comment.
- [ ] Tests: the UTF-8 native-encoding precondition for the non-ASCII
      `wörld.txt` fixture argument is documented in a comment but not
      checked; add an explicit precondition assertion (e.g. on
      `sun.jnu.encoding`) or record why it is not feasible, so an
      environment failure is diagnosed distinctly from a behaviour
      failure.
- [ ] Tests (consistent facet): five parser error tests use
      `-returns-error` while 20 sibling error tests use `-gives-error`
      (`parse-name-status-unknown-status`, `-two-letter-unknown-status`,
      `-malformed-rename`, `-empty-status-token`,
      `-non-rename-junk-suffix`); TD-07 permits both, but the majority
      form should win — rename or record the split rationale in TD-07.
- [ ] Tests (consistent facet): three near-identical repo-path guard
      deftests open with an identical `(testing "a non-string repo-path
      returns {:error ...}…")` description; differentiate each by the
      entry point under test so failure output is unambiguous.
- [ ] Tests (simple facet, deferred): `resolve-revision-non-string-revision-gives-error`
      still wraps in `fs/with-temp-dir` although its comment says no
      fixture is needed; the round-20 simplification kept a temp dir it
      does not need — replace with a plain string path.
- [ ] Tests (simple facet, deferred again): extract a
      `create-modified-rename-fixture!` for the inline history in
      `changed-files-modified-rename-similarity-matches-oracle-succeeds`;
      the round-21 deferral said "only if another test needs it" — still
      true, so act only when a second consumer appears.
