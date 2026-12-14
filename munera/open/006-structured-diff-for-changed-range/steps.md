# Steps: 006 structured diff for a revision range

## Slice 1: pipeline skeleton — listing, checkout, Clojure files

- [x] Step 1: scaffold `diff-revision-range` with listing
      pass-through to `changed-files-between`; docstring states both
      result shapes (D1, R2, D7)
- [x] Step 2: add checkout lifecycle — two temp dirs via
      `create-temp-dir`, `checkout-revision` per endpoint, cleanup in
      `finally`, capture resolved SHAs (D2, R3)
      (resolved SHAs captured but not yet consumed; slice 2 uses them)
- [x] Step 3: analyse Clojure entries — read contents from checkouts
      (missing side = `""`), call `compare-top-level-forms`, merge as
      `:diff`, per-entry `try` guard; return `{:files [...]}` in
      listing order (R4, R6, R7, D3, D6); non-Clojure entries pass
      through for now

## Slice 2: non-Clojure line ranges and error isolation

- [x] Step 4: private line-range helper — `git diff -U0 <sha-a>
      <sha-b> -- <path>` via `babashka.process/shell` against the
      original repo; regex-parse hunk headers (omitted counts = 1);
      return `{:lines [...]}` or `{:error msg}` (D4)
- [x] Step 5: wire non-Clojure entries through the helper; renamed
      non-Clojure keep `:from`/`:to`; no text or forms in any
      non-Clojure entry (R5, R6, D5)

## Slice 3: acceptance tests, quality gates, artifacts

- [x] Step 6: extend `test/structdelta/git_fixtures.clj` with a
      builder covering the full status matrix plus unparseable `.clj`,
      non-Clojure change, tags/branches (AC1–AC4, AC6 fixtures)
- [x] Step 7: acceptance tests AC1–AC7 in `core_test.clj`, including
      empty-range edge case and hunk-count default; AC5 uses a forced
      post-checkout failure (see plan.md risk fallbacks)
- [x] Step 8: quality gates — `bb fmt check`, `bb lint`, `clj -M:test`
      and `bb test` all green (R8, AC7)
- [x] Step 9: record execution decisions in `task-decisions.md`; fill
      `implementation.md`; commit
## Review follow-ups (2026-12-13 implementation review)

- [x] Fix pathspec globbing/magic-prefix bug in `changed-lines-result`:
      filenames containing wildcards (`*`, `?`) or starting with `:`
      are silently mis-interpreted by git — hunks from other files can
      merge into one entry, or a changed file reports empty ranges.
      Pass the pathspec as `":(literal)" + path`; add regression tests
      for a wildcard-containing and a `:`-prefixed filename (reviewer
      verified the fix direction empirically). (D15)

- [x] Decide and record treatment of mode-only changes (chmod without
      content change): currently they hit the no-hunk-header guard and
      report `{:lines {:error ...}}`, conflating them with binary
      changes. Either report `{:lines []}` or document mode-only →
      error; record as a task decision either way. (D16: `{:lines []}`)

- [x] Move both `fs/create-temp-dir` calls inside the `try` (or guard
      creation) in `diff-revision-range`: if the second creation throws,
      the first temp dir leaks and an exception propagates, violating
      the documented "never throws" contract and R3 cleanup. Trivial fix;
      add or extend a test if practical. (D17: both creations inside the
      try; leak pinned by a forced-second-creation-failure test)

## Review follow-ups (2026-12-13 post-follow-up implementation review)

- [x] Add a test pinning D8 in both directions: rename a `.clj` file
      *with* content edits (`git mv moved.clj dest/moved.clj` plus an
      added form) and assert the entry's `:diff` matches
      `compare-top-level-forms` of old vs new content. The existing
      status-matrix rename preserves content, so it cannot catch
      reading both sides via `entry-old-path`. (Coverage gap G1)

- [x] Pin the `{:error ...}` git-failure branch under `:lines` in
      `changed-lines-result`: use `with-redefs` on
      `babashka.process/shell` to return a non-zero exit stub and
      assert the entry gets `{:error ... "git diff failed"}` while the
      overall call succeeds. The same redef technique could also pin
      R6's per-file exception guards, currently tested only for parse
      errors (AC4). (Coverage gap G2)

- [x] Decide and record whether line ranges should be whole-file for
      renames: `git diff -U0 -- <to-path>` without `-M` reports the
      renamed file as one big added range (`@@ -0,0 +1,N @@`). D11
      accepted this trade-off but its justification is not obvious
      from the recorded decision; refine or confirm D11 so a future
      reader knows it was deliberate. (Simplification facet: no code
      change if confirmed)

## Review follow-ups (2026-12-13 third implementation review)

- [x] Fix spurious `{:error ...}` under `:lines` for empty-file adds/deletes:
      adding or deleting an *empty* file produces a diff with `new file mode`
      / `deleted file mode` lines and no hunks, which hits the D10
      "no hunk headers in non-empty output" error branch. Verified end-to-end:
      a deleted/added empty `.txt` entry reports
      `{:lines {:error "no hunk headers in diff output for ..."}}`. The correct
      result is `{:lines []}` (a zero-line change alters no ranges). Extend the
      benign-no-hunks condition in `changed-lines-result` to recognise
      `new file mode`/`deleted file mode` with empty blobs (the D16 mode-only
      case requires `old mode` and does not cover this), and add regression
      tests for added-empty and deleted-empty non-Clojure files.
- [x] Pin `.cljc`/`.cljs` dispatch (R4): every Clojure-side test uses a `.clj`
      file, so narrowing `clojure-extensions` to `#{"clj"}` or mis-dispatching
      `.cljc` to the line-range branch would pass the whole suite. Add one
      fixture entry with a changed `.cljc` (or `.cljs`) asserting a structural
      `:diff`.

## Review follow-ups (2026-12-13 fourth implementation review)

- [x] Correct the false "toolchain" claim about grouped regex alternation in
      `benign-mode-re`: the docstring (and D20's justification) says an
      anchored alternation like `(?:old|new|deleted) mode` "silently fails to
      match on this toolchain (verified on bb and clj)". The reviewer
      reproduced the *correct* grouped form `#"(?m)^(?:old|new file|deleted
      file) mode \d+$"` matching all three cases on both `clj -M` and `bb`,
      and correctly rejecting `index ... 100644`. The original failure was a
      pattern-shape bug (git prints "new **file** mode", so a bare `new`
      alternative cannot match), not an engine quirk. Either collapse the
      three patterns into one verified grouped pattern, or keep them and fix
      the docstring to state the real hazard. Update D20's wording either
      way; re-run `bb fmt check`, `bb lint`, and both test runtimes.
- [x] Qualify the "never throws"/safety comments in `diff-revision-range`
      against mid-call ref movement: revisions are resolved at several
      points (listing inside `changed-files-between`, then again per
      endpoint inside each `checkout-revision`). With full-SHA inputs this
      is harmless; with a branch or tag name that moves mid-call, the
      listed file set can describe different commits than the checkouts and
      line-range diffs. The design's claim that results "cannot drift"
      holds only between checkout and line-range SHAs, not against the
      listing. Cheapest fix: note this in the `diff-revision-range`
      docstring (the structure does not preclude resolving SHAs once later).

## Review follow-ups (2026-12-13 fifth implementation review)

- [x] Fix binary-file adds silently reporting `{:lines []}` instead of
      `{:error ...}`: git prints `new file mode` for every added file, so
      a binary addition's hunk-less output ("new file mode" + "Binary
      files /dev/null and b/... differ") matches `benign-mode-re` and wins
      over the D10 no-hunk-header error branch — indistinguishable from
      "no changes", re-opening the silent-swallow D10 was created to
      prevent. Verified empirically with real git. Fix: only treat
      `new file mode`/`deleted file mode` as benign when an empty-blob
      marker is present (e.g. no `Binary files ... differ` line), or check
      for the binary marker before the benign branch; add a regression
      test with a committed binary addition.

- [x] Deduplicate fixture boilerplate: the identical init-repo/write/add/
      commit/rev-parse skeleton appears in ~9 builders in git_fixtures.clj
      plus two private fixtures in core_test.clj (inconsistent with the
      convention that builders live in git_fixtures.clj). Extract a shared
      two-commit helper taking per-commit write thunks; move or re-express
      `create-clj-change-fixture!` and
      `create-non-clojure-modification-fixture!`. Test-only, ~100 lines.

- [x] Extract the D13 isolated-temp-area mechanism (UUID-named area
      outside temp-dir, `create-temp-dir` redef, entries listing, cleanup)
      into one shared test helper: it is copy-pasted between the AC5 and
      the D17 leak tests (~8 lines each), so the "leftovers are
      unambiguously leaks" guarantee has two implementations that can
      drift. Test-only.

## Review follow-ups (2026-12-13 test-shaper review)

- [x] Fix wildcard cross-talk test so it actually pins D15 for the
      glob half: in `create-tricky-names-fixture!`, both files change
      on the same line, so a naive unescaped `git diff -- star*.txt`
      still emits exactly the one asserted hunk — removing the
      `:(literal)` pathspec from production code would not fail this
      test for `star*.txt`. Give the two files different line-change
      patterns (e.g. change lines 3 and 5 in one) so a glob-
      interpreting pathspec merges hunks or picks up wrong counts,
      making the assertion falsifiable against the regression; update
      the test's claimed enforcement comment accordingly.

- [x] Remove order-fragile full-vector equality on multi-entry
      fixtures: `diff-revision-range-wildcard-and-colon-filenames-are-
      literal-succeeds` and
      `diff-revision-range-modified-non-clojure-entry-has-hunk-headers-
      only` (and, lesser, the binary-add and cljs/cljc tests) assert
      exact positional equality on `(:files result)`; git's listing
      order is an implementation detail that can vary by version, and
      a failure then prints two full maps with no contract signal. Use
      the path-keyed lookup pattern (`zipmap` per entry plus a
      `count` assertion) already established in neighbouring tests.

## Review follow-ups (2026-12-13 test-shaper review, second pass)

- [x] Consolidate duplicated listing-error tests:
      `diff-revision-range-unknown-revision-gives-listing-error` and
      `diff-revision-range-bad-endpoint-revisions-give-listing-errors-fails`
      assert the same invariant (`diff-revision-range` error ≡
      `changed-files-between` error plus message match) over two members
      of one small partition, on heavyweight fixtures (changed-files and
      status-matrix). The function errors before any checkout, so file
      content is irrelevant. Merge into one test parameterised over
      `["no-such-ref" (subs sha1 0 7)]` on a lightweight fixture
      (`create-simple-fixture!`), deleting the separate deftest.

- [x] Remove AC1 subsumption in
      `diff-revision-range-edited-clojure-file-gives-diff`: AC1 already
      asserts the same behavior via `compare-top-level-forms`; the only
      unique signal here is the literal expected map, which guards
      against oracle drift. Move that literal-map assertion into AC1 as
      an additional `is`, or retitle/comment this test explicitly as a
      literal-content guard so its purpose is not mistaken for
      duplication.

- [x] Stop rebuilding the status-matrix fixture 7× for read-only
      assertions (consumers at core_test.clj lines ~474, 494, 554, 572,
      636, 654, 667; ~2–3 s of the suite is duplicated setup, nothing
      mutates the repo). Collapse into one deftest with `testing`
      sub-blocks sharing a single fixture build.

- [x] Unify the entry-lookup idiom in core_test.clj: bare
      `(first (:files result))` at lines ~390, 413, 437, 531 vs the
      count-plus-path-keyed `zipmap` pattern used elsewhere; and two
      inline rename-aware key expressions `(map #(or (:path %) (:to %)))`.
      Extract one fixture helper (e.g. `fx/entries-by-path`) and use it
      everywhere, so "key" has a single definition.

- [x] Make the `with-isolated-temp-area` redef arity-robust:
      `(fn [] ...)` ignores babashka.fs's options arg, so if production
      ever passes options to `fs/create-temp-dir`, AC5/AC6-style tests
      fail with an ArityException that does not explain the contract
      broken. Accept var-args (`(fn [& _opts] ...)`) keeping the call
      counting unchanged.

- [x] Loosen the AC5 forced-checkout failure assertion: it matches
      `#"not a git repository"`, wording owned by another module's error
      contract; if that wording changes, this test fails even though the
      cleanup invariant under test is intact. Assert only that an error
      was returned (non-nil `(:error failed)`); reserve message matching
      for tests of the module that owns the wording.

## Review follow-ups (2026-12-13 test-shaper review, third pass)

- [x] Pin the sorted-order invariant robustly: after prior passes
      removed order assertions, no test fails if `changed-files-between`'s
      deliberate `sort-by entry-key` regresses (AC7 compares two runs of
      the same code, so unsorted-but-deterministic output passes). Add
      one order-robust assertion, e.g. in the status-matrix test:
      `(is (= (map key (:files result)) (sort (map key (:files result))))`
      with key = the entries-by-path key — this pins the sorted contract,
      not git's emission order. (Robustness facet)

- [x] De-couple the forced git-diff-failure redef from positional args:
      `diff-revision-range-git-diff-failure-gives-error-under-lines-succeeds`
      forces failure via `(= "diff" (nth args 2))`, assuming production's
      exact shell call shape; a changed call shape yields an
      unexplained IndexOutOfBounds or a content-mismatch failure. Match by
      content instead, e.g. `(some #{"diff"} args)`. (Robustness facet)

- [x] Unify the "error under :lines" assertion idiom across the three
      binary/git-failure tests: `...binary-non-clojure-entry...` matches a
      partial regex (`#"no hunk headers"`) while `...binary-add...` and
      `...git-diff-failure...` pin full-map/full-string equality. Pick one
      canonical style so wording drift breaks all or none, and future
      authors can tell which idiom to copy. (Consistency facet)

- [x] Normalise fixture-result destructuring in core_test.clj: ~9 sites
      use `{:keys [repo sha1 sha2]}` vs 5 sites using `{:keys [:repo :sha1
      :sha2]}` for the identical shape; normalise to the dominant plain
      form. (Consistency facet)

- [x] Fix incidental setup/docstring in two fixtures: `create-binary-add-
      fixture!` docstring says commit 2 has "no changes except" the binary
      add but does not explain commit 1's filler a.txt;
      `create-clj-change-fixture!` includes an unasserted README.md with no
      stated rationale (two deftests rely on its entry count/path set).
      Reword docstrings or drop the incidental files. (Simplicity facet)

- [x] Decide and record the intent of
      `changed-files-between-delegates-to-git-query-succeeds`: it asserts
      facade ≡ git-level equality, which pins an internal delegation
      decision rather than public behaviour; a content-equal reimplementation
      would fail it. Either drop/replace with a content assertion, or retitle
      it as an explicit wiring guard. (Robustness facet)

## Test-shaper review, fourth pass (a1e381a..b17efd8)

- [x] Extract the entry sort key into a shared fixture helper (e.g.
      `entry-sort-key` in git_fixtures.clj next to `entries-by-path`,
      documenting its intentional precedence difference: `:from` before
      `:path` for sort vs `:path`/`:to` for lookup). Replace the inline
      `#(or (:from %) (:path %))` in core_test.clj's status-matrix sort
      assertion (~lines 581-583) and the duplicate inline key in
      git_test.clj (~line 601) with it, so the comparison comes from one
      named definition. Make the failure self-explaining, e.g. an assert
      message including the listing keys, so an ordering violation names
      the out-of-order entries. (Consistency + Robustness facets)

- [x] Convert `diff-revision-range-renamed-non-clojure-entry-keeps-endpoints-and-lines-succeeds`
      (~lines 428-453) to the canonical full-map equality idiom used by
      its normalised siblings: one full-map assertion against the
      path-keyed lookup with `(dissoc entry :similarity)` for the
      nondeterministic field; drop the select-keys fragments and the
      redundant `contains?` check. (Consistency facet)

- [x] Drop the leftover redundant `(is (not (contains? entry :diff)))` in
      `diff-revision-range-deleted-non-clojure-entry-has-empty-new-count-succeeds`
      (~line 425): full-map equality already excludes an extra `:diff`;
      the binary tests converted from this belt-and-braces style.
      (Consistency facet)

- [x] Add a shim-fired guard to
      `diff-revision-range-git-diff-failure-gives-error-under-lines-succeeds`
      (~lines 779-780): count matched calls in the forced-failure redef
      (e.g. `volatile!`) and assert it is positive after the call, so a
      shim under-match fails with a precise diagnostic instead of an
      ambiguous "expected error, got success" downstream. (Robustness facet)

## Test-shaper review, fifth pass (b17efd8..1215f95)

- [x] Give each case in the empty-file add/delete `doseq` its own repo
      root (e.g. `(str temp-dir "/" (name op))`): both cases currently
      build at the same path, so the second `init-repo!` re-inits on top
      of the first case's committed history and index — case 2 carries
      unrelated setup from case 1 and its "first commit" is not on a
      clean base. (Simplicity facet)

- [x] Fix vacuous absence assertions in
      `changed-files-excludes-unchanged-and-includes-non-clojure-succeeds`
      (git_test.clj): the absent-path set is built from `:path`, which
      rename entries never carry, so "kept/file.txt"/"wörld.txt" can
      never appear regardless of behaviour. Use `fx/entries-by-path`
      keys (or `entry-sort-key`) or narrow the test's claimed scope.
      (Simplicity facet)

- [x] Make `assert-success` (git_fixtures.clj) reject non-map results:
      `(:error nil)` is `nil`, so the helper passes vacuously for a
      regression that returns `nil` instead of `{:path s :sha s}` /
      `{:files [...]}`. Assert `(map? result)` with an explanatory
      message before checking `:error`; one change covers every
      consumer. (Robustness facet)

- [x] Stop the three `changed-files-between-*` facade tests in
      core_test.clj from matching error wording owned by structdelta.git
      (`#"abbreviated commit SHAs are not accepted"`,
      `#"not a git repository"`, `#"revision not found"`). A rewording
      in git would fail them despite intact pass-through behaviour.
      Assert equivalence with a direct `structdelta.git/changed-files`
      call on the same inputs, as the AC6 bad-endpoint test already
      does. (Robustness facet)

- [x] Unify the three single-entry tests that still use direct full-
      vector equality (`...mode-only-change-reports-empty-lines-
      succeeds`, `...git-diff-failure-gives-error-under-lines-
      succeeds`, `...clojure-read-failure-gives-error-under-diff-
      succeeds`) to the canonical count-guard + `fx/entries-by-path`
      full-map idiom, and delete the redundant re-look-up assertion
      block in the clojure-read-failure test (fields already pinned by
      map equality). (Consistency + Simplicity facets)

## Test-shaper review, sixth pass (b2ce287..c093b68)

- [x] Extract a shared `fx/assert-error-equals-git!` helper in
      git_fixtures.clj (`(:error result)` guard + equality against the
      git-level call) and use it in the three
      `changed-files-between-*` error tests; delete the four near-verbatim
      5-line "pass-through guard" comment blocks (or move the explanation
      into the helper docstring). Test-only, ~30 lines of duplication.
      (Simplicity + Consistency facets)

- [x] Normalise binding names in
      `changed-files-between-unknown-revision-gives-error` to the suite's
      facade/via-git idiom (e.g. `result-1`/`via-git-1`,
      `result-2`/`via-git-2` with per-position `testing` forms); "first-bad"
      /"git-first"/"last-bad"/"git-last" names refer to argument position
      and are not locally comprehensible. (Consistency facet)

- [x] Unify failure-message formatting in git_fixtures.clj:
      `assert-success` reports with `(pr-str result)` while sibling
      `assert-error-matching` uses plain `(str ...)`; pick one so the two
      helpers report identically. (Consistency facet)

## Test-shaper review, seventh pass (c093b68..HEAD)

- [x] Rename `fx/assert-error-equals-git!` to drop the `!` suffix: its
      siblings in the assertion-helper family (`assert-success`,
      `assert-error-matching`) have no side-effect marker, and the file's
      `!` convention is reserved for observable effects (init-repo!,
      write-file!). Update the four call sites in core_test.clj.
      (Consistency facet)

- [x] Add a `(map? result)` guard to `assert-error-equals-git!`, matching
      the sibling `assert-success` convention established in this commit
      range: a non-map `result` currently throws from the keyword
      invocation instead of reporting the failed contract. Guard the
      `(:error ...)` check so the failure is self-explaining.
      (Robustness facet)

## Test-shaper review, eighth pass (c093b68..HEAD)

- [x] Unify the map-guard convention across the three assertion helpers
      in git_fixtures.clj (`assert-success`, `assert-error-matching`,
      `assert-error-equals-git`): the `(is (map? result) ...)` check,
      its verbatim guard comment, and the `(when (map? result) ...)`
      wrapper are now duplicated character-for-character in two
      helpers, while `assert-error-matching` still reads
      `(:error result)` unguarded — the convention is 2-of-3. The
      siblings' formatting already drifted once (pr-str vs str).
      Extract one named guard (e.g. a small private helper or shared
      macro) used by all three, with the rationale comment moved into
      its docstring. Test-only.
      (Simplicity + Consistency facets; Robustness facet clean.)

## Test-shaper review, ninth pass (e922cf7..HEAD)

- [x] Make `assert-result-map` return its check result explicitly:
      bind `(let [map?result (map? result)] ... map?result)` instead of
      relying on `clojure.test/is`'s return value. On babashka, `is`
      returns the value of the asserted form, not a boolean; this is
      currently harmless because `(map? result)` is always boolean, but
      the docstring's "return the truthiness of the check" contract is
      then only accidentally true, and broadening the predicate would
      diverge across the two supported runtimes. (Robustness facet)

## Test-shaper review, tenth pass (c1ec758..HEAD scope: e922cf7..HEAD test changes)

- [x] Correct the `assert-result-map` docstring premise in
      git_fixtures.clj (~lines 8-20): it claims "on babashka, `is`
      returns the value of the asserted form, so this contract is only
      accidentally true if it delegates to `is`". Verified empirically:
      `clojure.test/is` returns the asserted form's value on BOTH
      runtimes (bb and JVM clj; pass and fail cases). The explicit
      bind-and-return is still the right construct (the contract stays
      local and runtime-independent), but the comment must not document
      a non-existent runtime difference. Reword, e.g.: "`is` happens to
      return the asserted form's value on both runtimes; the result is
      bound and returned explicitly so the contract does not depend on
      that implementation detail." (Robustness facet)

- [x] Include the offending values in the `assert-error-equals-git`
      equality failure message in git_fixtures.clj (~lines 57-59): the
      `(is (= via-git result) ...)` message names only the contract and
      label, while every sibling helper embeds the actual values. A
      mismatch gives no diagnostic data. Append both values, e.g.
      `"; facade: " result ", git: " via-git`. (Consistency facet)

- [x] Align or centralise the duplicated `:error`-presence assertion in
      the two error helpers of git_fixtures.clj (`assert-error-matching`
      ~line 41 vs `assert-error-equals-git` ~line 55): identical check,
      drifted message wording (one carries a label, the other does not).
      The range centralised the map guard for exactly this reason; do
      the same here — e.g. extract a small private truthiness-returning
      presence-check helper with an optional label, or at minimum align
      the two message formats. (Consistency facet)

## Implementation review, eleventh pass (9b9b1d9^..HEAD)

- [x] Force C locale for the `git diff` invocation in
      `changed-lines-result` (core.clj): output classification keys on
      English git wording (`benign-mode-re`, the `"Binary files"` guard)
      while the env map only clears `GIT_CONFIG_*`. Under a translated
      locale a binary add can lose its binary-marker match and report
      `{:lines []}` — the wrong-data outcome D22 prevents. Add
      `"LC_ALL" "C"` (and ideally `"LC_MESSAGES" "C"`) to the env map,
      record the decision in task-decisions.md, and pin it with a test
      that sets a translated locale on the host if reproducible, else
      document the guard. (Robustness facet) (D24: LC_ALL/LC_MESSAGES=C
      added; pinned by shim-captured opts test `diff-revision-range-git-
      diff-runs-in-c-locale-succeeds` since host locale forcing is not
      portable)

## Test-shaper review, thirteenth pass (9b9b1d9^..HEAD)

- [x] De-couple the listing-error regexes in
      `diff-revision-range-bad-endpoint-revisions-give-listing-errors-
      fails` (core_test.clj ~lines 323-328): it matches `#"revision not
      found"` / `#"abbreviated"`, wordings owned by structdelta.git, so
      a rewording in git.clj fails this test despite intact pass-through.
      The `(= via-listing via-range)` equality already proves the error;
      replace `fx/assert-error-matching` with a wording-independent
      error-presence check (as done for the facade tests in the fifth-
      pass follow-ups). (Replaced `fx/assert-error-matching` with a
      wording-independent `(is (:error via-range) ...)` presence check;
      the equality assertions still pin error content.)

- [x] Update D18 in task-decisions.md: it describes the git-diff shim as
      matching the subcommand "at argument position 2", but the implemented
      shim (commit 527d962) deliberately matches by content, not position.
      Align the decision text with the code so a future reader does not
      restore positional matching. Documentation drift only. (D18 wording
      aligned with the content-matched shim.)

## Test-shaper review, fourteenth pass (7df3655..HEAD)

- [x] Pin the first-checkout-failure branch of `diff-revision-range`
      (src/structdelta/core.clj `(when-not (:error ca) ...)` guard): the
      forced-failure test only covers the *second* checkout failing. A
      first-checkout failure skips the second checkout entirely and
      leaves dir-b nil, so the `finally` cleanup's nil-tolerance path is
      unexercised. Add a sibling test (same redef technique, fail on
      call 1) asserting `{:error ...}` is returned, the isolated temp
      area is empty afterwards, and the second checkout is not
      attempted. Also add the shim-fired guard (`(is (= 2 @checked))`
      or similar) to
      `diff-revision-range-checkout-dirs-cleaned-up-after-failed-checkout-succeeds`
      so an inert redef self-diagnoses, matching the git-diff-failure
      test idiom. (Coverage + doubles/DI facets)

## Test-shaper review, sixteenth pass (e922cf7..HEAD)

- [x] De-duplicate the two forced-checkout-failure sibling tests in
      core_test.clj (`...checkout-dirs-cleaned-up-after-failed-checkout-
      succeeds` and `...first-checkout-failure-cleans-up-succeeds`,
      ~lines 640-737): they carry ~80% identical scaffolding (isolated
      temp area, orig-checkout/`checked (volatile! 0)` capture, a
      with-redefs shim sabotaging call *n* via `fs/delete-tree repo`,
      plus identical post-assertions), so a change to the forcing or
      cleanup idiom must be made twice in lockstep. Parameterise a
      small helper (mirroring `make-isolated-create-temp-dir!`'s
      precedent) taking the fail-on-call index and the repo path, so
      each test keeps only its distinctive post-assertions. Also drop
      one of the two mechanisms pinning "no second attempt" in the
      first-checkout test (the in-shim `(is (<= @checked 1) ...)`
      duplicates the post-hoc `(= 1 @checked)` guard). Test-only.
      (Simplicity facet) (extracted `fx/with-failed-checkout-call`
      macro taking fail-on-call index; shared fired-count/error/leak
      assertions live in the macro; in-shim redundant count check
      dropped)

## Test-shaper review, seventeenth pass (c3d0106..95701d9)

- [x] Route the error-presence check in `with-failed-checkout-call`
      (git_fixtures.clj) through the file's centralised helper family:
      the macro hand-rolls `(is (:error failed#) ...)` while every
      other error assertion goes through `assert-error-present`, which
      wraps the non-map `assert-result-map` guard and reports with a
      label. Centralising was the point of this refactor, so the new
      helper must not bypass it; note `assert-error-present` is
      currently `defn-` (private), so un-hide it or add a thin public
      wrapper for cross-namespace expansion. Also fix two docstring
      slips in the same macro: `*fail-on-call*` uses dynamic-var
      asterisks for a plain macro parameter (no such var exists —
      misleading next to real vars like `*isolated-temp-area-path*`),
      and two sentences have dropped words ("call *fail-on-call* first
      deletes", "exactly fail-on-call shim fires"). (Consistency facet)

- [x] Fix stale comment in
      `diff-revision-range-first-checkout-failure-cleans-up-succeeds`
      (core_test.clj ~line 678): it claims the shim "fails any later
      call loudly", but after extraction later calls pass through to
      the real checkout; detection is now via the shared fired-count
      equality guard. Reword or delete the sentence (the adjacent
      inline comment already states this correctly). (Robustness facet)

## Test-shaper review, eighteenth pass (9b9b1d9^..HEAD)

- [x] Add a shim-fired guard to the success-path leak assertion in
      `diff-revision-range-checkout-dirs-cleaned-up-after-failed-checkout-succeeds`
      (core_test.clj ~line 660): `(is (= #{} (fx/isolated-temp-area-entries)))`
      passes vacuously if zero temp dirs are created — e.g. production
      switches off `babashka.fs/create-temp-dir`. Expose the macro's
      dir-count volatile (bind or return it from
      `with-isolated-temp-area`) and assert ≥2 dirs were created on the
      success path, matching the fired-count guards already used by
      `with-failed-checkout-call` and the shell shims. (Robustness facet)

- [x] Force C locale in the fixture git runners: add `"LC_ALL" "C"`
      and `"LC_MESSAGES" "C"` to the env maps of `fx/run-git-result`
      and `fx/run-git!` (git_fixtures.clj ~lines 78-106). The D24 fix
      applied only to production's per-file `git diff`, but fixture
      runners feed tests that match git's English stderr wording
      (`"revision not found"`, `"not a symbolic ref"` in git_test.clj);
      on a translated-locale host those fail spuriously with a wording
      failure, not a contract violation. The affected assertions
      predate this range; the fix belongs in the fixture helper added
      within it. (Robustness facet)

- [x] Reduce duplicated shell-redef scaffolding in the two git-diff
      shim tests (core_test.clj: `diff-revision-range-git-diff-failure-
      gives-error-under-lines-succeeds` ~line 770 and
      `diff-revision-range-git-diff-runs-in-c-locale-succeeds` ~line 818):
      both hand-roll a near-identical content-matching predicate
      (`some #{"git"}` / `some #{"diff"}`) plus their own fired/seq
      guard, while checkout shims go through the shared
      `fx/with-failed-checkout-call`. Extract one helper in
      git_fixtures.clj taking a content-match predicate and a per-call
      handler (and capturing calls for inspection), so a production
      call-shape change updates one definition. Keep both tests'
      distinct assertions intact. (Consistency facet)

- [x] Hoist the repeated `(fx/assert-success result)` in
      `diff-revision-range-status-matrix-acceptance-cases-succeeds`
      (core_test.clj ~lines 509-604): it appears verbatim at the top of
      five `testing` blocks over the same immutable `result`; one call
      before the first `testing` block suffices. Keep AC6/AC7's
      per-call asserts for their own results. (Simplicity facet)

- [x] Split `diff-revision-range-status-matrix-acceptance-cases-succeeds`
      so AC6 (ref resolution) and AC7 (determinism + EDN round-trip)
      become standalone deftests: unlike the per-entry-shape blocks,
      they invoke `diff-revision-range` again with different arguments
      or re-compare results, which the shared-fixture rationale does
      not cover; each new deftest builds its own fixture. The remaining
      read-only entry-shape and sorted-order blocks may stay grouped.
      (Simplicity facet)

- [x] Resolve the two sibling `checkout-dir-inside-repo` deftests in
      git_test.clj (~lines 158 and ~307): one asserts only the error,
      the other asserts the same error plus no side effect — the first
      is subsumed by the second. Drop or merge it so the same contract
      is not pinned twice under near-identical names. (Simplicity facet)

- [x] Unify the lookup idiom in single-entry git_test assertions:
      `changed-files-binary-file-modified-succeeds` (~line 670) and
      `parse-name-status-rename-score-boundary-...` (~line 523) use
      positional `(first ...)` / full-vector equality on
      `(:files result)`, while the suite's documented convention is
      count-guard + `fx/entries-by-path`. For single-entry parser-level
      results a stated exception in the `entries-by-path` docstring is
      acceptable, but apply it consistently or convert. (Consistency facet)

## Code-shaper review, first pass (8b9448d..ef9da75)

- [x] Route the raw `(is (:error via-range) ...)` in
      `diff-revision-range-unknown-or-abbreviated-...` (core_test.clj
      ~line 330) through `fx/assert-error-present`: this commit range
      made that helper public for exactly this purpose, yet the call
      site introduced by the thirteenth pass still uses a bare `is`.
      A non-map `via-range` would currently throw from the keyword
      invocation instead of reporting the failed contract. Also correct
      the assertion message — it says "listing error passes through"
      but tests `via-range`, not `via-listing`. (Consistency facet)
      (Routed through `fx/assert-error-present` with the per-case label;
      bare `is` and misleading message removed.)

- [x] Remove the redundant outer `(when (assert-result-map result) ...)`
      guard from `assert-error-equals-git` (git_fixtures.clj ~line 70):
      it now calls the internally-guarded `assert-error-present`, so a
      non-map result reports the map-guard failure twice. The eighth
      pass unified this convention for `assert-error-matching`; apply
      the same to this helper. (Consistency facet)
      (Outer guard removed; helper now binds e from
      `assert-error-present` and guards on it, matching
      `assert-error-matching`.)

- [x] Replace the positional heuristic in `with-isolated-temp-area`'s
      optional binds slot with an unambiguous API: e.g. always bind
      the count volatile (callers that do not need it simply ignore
      it), or accept a leading `{:binds [sym]}` map. The current
      `(symbol? (first more))` discriminator silently misparses when
      a body form starts with a bare symbol — a risk the docstring
      must warn about rather than paper over. Also unify the two
      mechanisms for exposing shim internals (`with-git-diff-shim`
      uses dynamic vars; `with-isolated-temp-area` uses positional
      binds) so future authors copy one idiom, not two. (Simplicity +
      Consistency facets)
      (Binds slot removed; count exposed via dynamic var
      `*isolated-temp-dir-count*`, bound per expansion, mirroring
      `with-git-diff-shim`; the one binds-using call site updated —
      the other two already used the no-binds shape.)


## Code-shaper review, second pass (8b9448d..ba041c5)

- [x] Remove the stale `count-box` exclusion and its comment from
      `.clj-kondo/config.edn`: `count-box` exists nowhere in src/test
      after ba041c5 replaced the binds slot with dynamic var
      `*isolated-temp-dir-count*`, and the comment describes a macro
      parameter that no longer exists. A dead unresolved-symbol
      exclusion silently suppresses lint on any future symbol of that
      name. (Simplicity/consistency/robustness facets) (Removed; the
      remaining exclusions keep a corrected rationale comment.)

- [x] Drop the unused `[babashka.process]` require from
      `test/structdelta/core_test.clj` (~line 4): all direct
      `with-redefs [babashka.process/shell ...]` sites were replaced by
      `fx/with-git-diff-shim`; only a comment mentions the namespace.
      (Consistency facet) (Dropped; lint clean.)

- [x] Make the hidden precondition of `with-failed-checkout-call`
      (`test/structdelta/git_fixtures.clj`) explicit: its leak assertion
      calls `isolated-temp-area-entries`, which NPEs outside a
      `with-isolated-temp-area` body, after the shim has already run.
      Add an up-front guard (e.g. check `*isolated-temp-area-path*` with
      a clear error message), or make the leak check degrade when no
      area is bound. While in the macro, splice each argument exactly
      once via a local bind so effectful expressions are not
      double-evaluated by future callers. (Robustness facet; D25 does
      not cover this) (Added an up-front `*isolated-temp-area-path*`
      bound-guard assertion with a clear message; arguments now bound
      exactly once in the macro's let.)

- [x] Align the `with-failed-checkout-call` shape with the file's
      `with-*` conventions: every other `with-` macro takes a body, but
      this one hard-codes the production call and post-assertions, so
      call sites cannot see what runs. Either split mechanism (redef +
      body) from verification, or rename it to reflect execution +
      assertion; record whichever choice in task-decisions.md if kept.
      Also normalise its `(vreset! checked# (inc @checked#))` increment
      to the file's preferred `vswap!` idiom. (Simplicity + consistency
      facets) (Renamed to `with-failed-checkout-sabotage`, now
      body-taking per convention; production call and per-case error
      label moved to call sites; `vswap!` used. Recorded in D26.)

## Code-shaper review, third pass (8b9448d..ce58cb3)

- [x] Remove the stale `sha1` entry from the unresolved-symbol
      exclusion in `.clj-kondo/config.edn`: verified empirically that
      current clj-kondo flags only `repo`, `checkout-dir`, and `result`
      (all from with-checkout-fixture's quasi-quoting); excluding
      `sha1` suppresses lint on any future unresolved `sha1` symbol —
      the exact hazard the ce58cb3 count-box removal fixed. Update the
      comment to state the remaining three symbols and their source;
      re-run `bb lint` and `bb fmt check`. (Consistency + robustness
      facets, independently)
      (Verified: clj-kondo flags nothing for `sha1`; exclusion removed,
      comment corrected to the remaining three symbols; fmt/lint/test green.)

- [x] Change `(vreset! fired# (inc @fired#))` in `with-git-diff-shim`
      (git_fixtures.clj ~line 110) to `(vswap! fired# inc)`: the same
      range's other shim declares "`vswap!` is this file's preferred
      counter idiom" and D26 normalised the identical
      `vreset!/inc` form elsewhere, so the two new shim macros use
      different idioms. Mechanical; no semantic change. (Consistency
      facet)
      (Changed to `(vswap! fired# inc)`; fmt/lint/test green.)

## Code-shaper review, fourth pass (8b9448d..HEAD)

- [x] Fix the false public-rationale docstring on `assert-error-present`
      (git_fixtures.clj): it says "Public because cross-namespace test
      helpers (e.g. with-failed-checkout-sabotage) use it", but that
      macro contains no reference to the helper and lives in the same
      namespace; the genuine cross-namespace consumers are
      core_test.clj's direct `fx/assert-error-present` calls. Cite the
      actual callers, so a future reader does not look for a
      nonexistent coupling when deciding whether the function can be
      made private again. (Simplicity facet)
      (Fixed in bf55cc4; same fix as the fifth-pass step below, which
      was recorded first.)

## Code-shaper review, fourth pass (ba041c5..HEAD)

- [x] Correct the stale post-assertion comment on the first AC5 test
      (`diff-revision-range-checkout-dirs-cleaned-up-after-failed-checkout-succeeds`,
      core_test.clj ~line 692): it says "Post-assertions (error
      returned, fired-count guard, no leak) live in the macro", but
      after the `with-failed-checkout-sabotage` reshape the error
      assertion moved to the caller's body via
      `fx/assert-error-present`; the macro now holds only the
      fired-count and no-leak checks. Reword so it matches both the
      macro and the code directly below (e.g. "fired-count guard and
      no-leak check live in the macro; the error assertion lives here
      because its label is case-specific"). (Consistency facet)

- [x] Narrow or re-verify-trigger the project-wide
      `{:unresolved-symbol {:exclude [repo checkout-dir result]}}`
      exclusion in `.clj-kondo/config.edn`: this range removed
      `count-box` and `sha1` precisely because a standing exclusion
      silently suppresses lint on any future symbol of that name, yet
      the three survivors — including the very common names `result`
      and `repo` — keep an unbounded project-wide scope for a cause
      local to `with-checkout-fixture`'s quasi-quoting in git_test.clj.
      Prefer scoping (clj-kondo inline-config or macro hook limited to
      that file/context) or eliminating the need (bind/quote resolvable
      names); if the exclusion must stay global, add a re-verify
      comment tying its necessity to `with-checkout-fixture` so it
      cannot ossify into the next stale-entry hazard. (Robustness facet)

## Code-shaper review, fifth pass (ba041c5..da363a2)

- [x] Fix the stale example in `assert-error-present`'s docstring
      (test/structdelta/git_fixtures.clj ~lines 41-43): it says "Public
      because cross-namespace test helpers (e.g.
      with-failed-checkout-sabotage) use it", but the D26 reshape moved
      the error assertion out of that macro into callers' bodies — the
      macro contains no call to `assert-error-present` (verified by
      grep). Reword so the public rationale matches reality, e.g.
      "Public because tests in other namespaces (e.g.
      structdelta.core-test) call it directly." One-line change; nothing
      else references the claim. (Consistency facet)


## Code-shaper review, sixth pass (ba041c5..bf55cc4)

- [x] Align the misaligned comment block in `with-git-diff-shim`
      (test/structdelta/git_fixtures.clj ~lines 111-113): the "Record
      the opts map..." comment sits one column left of the adjacent
      `(vswap! fired# inc)` / `(vswap! calls# conj opts#)` forms — left
      un-aligned when this range changed the adjacent line. cljfmt does
      not catch comment indent. Shift right by one space. (Consistency
      facet; simplicity and robustness facets clean.)
