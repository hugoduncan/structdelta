# Task decisions: 005 list files changed between revisions

Execution-level decisions for this task (candidates for later review,
not yet project-wide).

- TD-01. `structdelta.git/changed-files` is public (`defn`), not the
  private query the plan sketched. Tests call it directly and the
  facade is one line; keeping it public avoids `#'` indirection in
  every test. Only `resolve-revision` promotion was pre-agreed (design
  "Concepts and ownership" item 1); this widens the surface
  deliberately.
- TD-02. Parser name is `parse-name-status` (no bang): pure function,
  no effects, so plan.md Approach's `parse-name-status!` sketch was
  renamed.
- TD-03. Fixture builder placement: duplicated minimal helpers in
  `git_test.clj` and `core_test.clj` rather than a shared namespace;
  the duplication is small and keeps each test file self-contained.
  Recorded as a conscious trade-off. Superseded in review follow-up:
  the copies drifted (git copy sets `core.autocrlf input`, core copy
  did not), so the fixture and `run-git!` moved to a shared test
  namespace `structdelta.git-fixtures`. Per-helper attribution:
  `assert-success` moved there in round-2 follow-ups,
  `assert-error-matching` in round-3 follow-ups.
  (Amended in place, round 8: the original "per-file assertion
  helpers stay local" wording became stale when those helpers moved.)
  (Amended in place, round 14: per-helper attribution corrected and
  amendment notes reordered chronologically.)
- TD-04. Status dispatch uses a string-key map (`{"A" :added ...}`)
  over `case` on characters: character literals interacted badly with
  the runtime's case dispatch during development, and the map keeps
  the closed vocabulary explicit in one place.
- TD-05. Superseded during round-2 review follow-ups: NUL splitting
  now uses `(str/split out nul)` with the single trailing empty token
  stripped (compared with `=` against `""`). The original indexOf-loop
  approach was dropped when plain regex forms proved portable enough.
- TD-06. Rename-record bounds check uses `(<= (+ i 2) (dec
  token-count))` with a named local (`two-after?`) to make the intent
  readable; score is validated against `[0-9]{1,3}$` (delivered
  pattern `#"[0-9]{1,3}$"`, no leading caret; `re-matches` anchors
  fully) before
  `parse-long`, so a bare `R` status errors instead of yielding
  `{:similarity nil}`. Changed from `^\d+$` in round-5 follow-up:
  unbounded digits could overflow `parse-long`, so the pattern was
  narrowed to git's real score domain, 0–100.
- TD-07. Outcome-suffix test naming convention (round 17): error
  paths end in `-gives-error`/`-returns-error`; success-path tests
  end in `-succeeds`. Exemption for pure `compare-*` tests in
  core_test.clj applies only to the success-path suffix: their
  success tests keep descriptive behaviour names without
  `-succeeds` (pre-existing facade's own suite), while error paths
  still carry outcome suffixes, e.g.
  `compare-invalid-source-gives-error`. Amendment (round 21): earlier
  wording exempted `compare-*` tests from all outcome suffixes, which
  contradicted the delivered code.
