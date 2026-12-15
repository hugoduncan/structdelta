# Steps: 007 CLI revision-range diff

## Slice 1: CLI rewrite

- [x] Step 1: private `(repo-root dir)` in `structdelta.cli` —
      `git rev-parse --show-toplevel` via `babashka.process/shell`,
      spawn options duplicated from `run-git` (`:continue true`,
      `GIT_CONFIG_*` neutralisation, explicit `:dir dir`); return path
      string or nil; never throws on non-zero exit (R2, R4)
- [x] Step 2: rewrite `run` — delete `read-source`/`compare-top-level-forms`;
      arg-count check with new usage line (R1, X5); discover via
      `(repo-root user.dir)`, fixed "not inside a git repository" on nil
      (R2, X3); delegate to `diff-revision-range`, verbatim error
      passthrough via `fail!` (X4), `pr-str` result + exit 0 on success
      (R3); stdout untouched until success

## Slice 2: CLI tests

- [x] Step 3: rewrite `cli_test.clj` on fixture repos — X1 (success,
      one EDN form with `:files`), X2 (subdir cwd, identical behaviour),
      X3 (non-repo cwd, stderr message, empty stdout), X4 (bad ref,
      `"revision not found: no-such-ref"` substring), X5 (0/1/3 args,
      usage line); `clj -M:test` green

## Slice 3: docs, quality gates, artifacts

- [x] Step 4: revise README.md Usage and Maturity sections and the
      `bb.edn` `diff` task doc to revision-range diffing; drop "future
      work" claim; no document describes single-file usage as current
      (bb.edn in scope by human decision)
- [x] Step 5: quality gates — `bb fmt check`, `bb lint`, `clj -M:test`,
      `bb test` all green
- [x] Step 6: record decisions in `task-decisions.md`; fill
      `implementation.md`; commit

## Review follow-ups (implementation review)

- [x] Strengthen X1 (`success-revision-range-in-repo`) content
      assertion: assert something derived from the fixture — e.g. that
      `(:files form)` includes `src.clj` — so an argument-passing
      regression in `run` cannot pass vacuously; while doing so, either
      drop `success-from-subdirectory` or rename it to state it covers
      cwd-independence through the stub seam (it is near-tautological:
      both calls inject the identical root)
- [x] Resolve the D1/D2 revisit condition: `repo-root` duplicates
      `run-git`'s spawn options and `structdelta.git/repo-or-error` is a
      near-sibling of repository discovery; extract one shared private
      helper into `structdelta.git`, or record an explicit deferral
      decision in `task-decisions.md` (do not leave the satisfied
      revisit condition unaddressed)

## Review follow-ups (implementation review, pass 2)

- [x] Amend stale present-tense CLI claims in the Systura decision
      model: `systura/decisions/structdelta/decisions/D-07-cli-failure-reporting.md`
      still describes a deterministic non-regular-file pre-check that no
      longer exists (single-file mode removed), and `D-08-babashka-fs.md`
      claims `cli.clj` uses `java.io.File`, which it no longer does. Fix
      via the extract-task-decisions workflow at close, or record an
      explicit deferral in `task-decisions.md` so it is not lost
- [x] `cli_test.clj` seam hygiene: consolidate the user.dir-justification
      comment (currently triplicated across `fixture-repo-root`'s
      docstring, `with-cwd`'s docstring, and an inline redef comment) into
      one paragraph; rename `with-cwd` to reflect that it injects a repo
      root at the seam rather than changing cwd (e.g.
      `with-repo-root-seam`); optionally have `fixture-repo-root` capture
      the real `structdelta.git/repo-root` before redef instead of
      hand-running `rev-parse --show-toplevel`

## Review follow-ups (implementation review, pass 3)

- [x] `repo-root-discovery` in `cli_test.clj` compares
      `structdelta.git/repo-root` against itself: the "oracle" value
      `root` is produced by `fixture-repo-root`, which is the same
      function under test. The comment claims it compares "against
      git's own resolution of the root", but no such independent
      oracle exists, so a systematic wrong-path bug in `repo-root`
      passes silently. Replace the oracle with an explicit independent
      call (e.g. `(fx/run-git! repo "rev-parse" "--show-toplevel")` or
      equivalent existing helper), or drop the comment's oracle claim
      and rename the test to reflect what it actually pins (idempotent
      resolution from root, subdirectory, and non-repo)
- [x] `with-repo-root-seam` in `cli_test.clj` discards its argument
      (`(fn [_dir#] root#)`), so no test verifies that `run` passes
      the expected cwd to discovery. A regression that handed
      discovery a hardcoded or wrong directory would still pass every
      CLI test (success works because the stub ignores `_dir#`;
      failure only needs nil). Record `_dir#` in a volatile inside
      the seam and assert in one existing test (e.g.
      `success-revision-range-in-repo`) that it equals
      `(System/getProperty "user.dir")`, so R2's end-to-end wiring is
      pinned without flaky `user.dir` manipulation
- [x] `munera/board.md` has no Open entry for task 007 even though
      the task dir sits under `munera/open/`; the Munera protocol
      treats the board as the authoritative view of active tasks. Add
      `- [ ] 007 - CLI revision-range diff (open/007-cli-revision-range-diff)`
      under Open, or close the task and move it to `closed/`
- [x] `mementum/state.md` still describes task 007 as "open in final
      docs/artifacts slice, near done" after follow-up pass 2 landed.
      Refresh the one-line status (implementation + follow-ups
      complete; pending close) so the bootloader reflects current
      state

## Review follow-ups (implementation review, pass 4)

- [x] `run` reads `(System/getProperty "user.dir")` inline, forcing
      ~30 lines of test-only injection machinery (`with-repo-root-seam`
      macro, `*repo-root-seam-dir*` dynamic var, volatile recorder,
      capture-once dance). Add an optional 4th argument to `run` for the
      discovery directory (defaulting to `(System/getProperty
      "user.dir")`) so tests can call `(run args out err repo)` directly
      — no redefs, no macro, no dynamic var. Keep one focused test that
      pins the default-arity behaviour (R2 wiring via real `user.dir`);
      delete or repurpose the near-tautological
      `success-uses-only-the-injected-repo-root`

## Review follow-ups (implementation review, pass 5)

- [x] Add the missing trailing newline at end of `src/structdelta/cli.clj`
      (dropped by commit aaaef7a; every other source file ends with a
      newline and `bb fmt check` does not catch this). Fixed directly in
      review pass 5.
- [x] Simplify the duplicated writer-pair setup in
      `default-discovery-directory-is-user-dir` (`cli_test.clj`): extract a
      local capture helper (e.g. a `(fn [] [(StringWriter.) (StringWriter.)])`
      pair factory reusing the `run-cli` pattern) so each of the two arity
      call sites is one line, keeping the explicit-user.dir oracle intact

## Review follow-ups (implementation review, pass 6)

- [x] Fix the mechanism claim in Systura D-07 (Revision 2):
      `systura/decisions/structdelta/decisions/D-07-cli-failure-reporting.md`
      says handled failures (wrong argument count, not inside a git
      repository, unresolvable revisions) are "detected explicitly before
      delegating to the library". Only arg-count and repo discovery are
      pre-delegation checks; revision-resolution failures come back as an
      `{:error msg}` value from `diff-revision-range` and are reported via
      that value. Reword so each failure class matches its actual
      mechanism (the "never surface as exceptions" outcome still holds)

## Review follow-ups (implementation review, pass 7)

- [x] Refresh the stale task 007 line in `mementum/state.md`: it says
      "all follow-up passes (1–4) complete", but passes 5 and 6 have
      since landed; update so the bootloader reflects current state

## Review follow-ups (implementation review, pass 8)

- [x] Pin R3's trailing-newline contract in
      `success-revision-range-in-repo` (`cli_test.clj`): stdout is read
      with `edn/read-string`, which tolerates a missing or doubled
      trailing newline. The newline already regressed once (review pass
      5 fixed it in `cli.clj`). Add one assertion that `:out` ends in
      exactly one `\n` with no blank line after, e.g. `(is (re-find
      #"\S\n\z" (:out r)))`, or equivalent
- [x] Make `default-discovery-directory-is-user-dir` discriminating when
      the suite runs outside a git repository: as written, both calls
      yield the same "not inside a git repository" failure there, so a
      regression where 3-arity `run` ignores `user.dir` entirely passes.
      Fix by making the oracle content-dependent regardless of cwd — e.g.
      build a fixture repo in a temp dir, set `user.dir` to it for the
      duration of the test (restore in `finally`), and assert the
      default-arity call exits 0 with a successful EDN result; discovery
      passes the dir explicitly to git's `--dir`, so the property flows
      through. Note the recorded host caveat about JVM-wide `user.dir`
      resets in concurrent agent sessions — keep the window minimal or
      choose an alternative that does not rely on it
- [x] Add `repo-root` to the `src/structdelta/git.clj` function list in
      `mementum/state.md`: task 007 made it a public var and it is the
      CLI's discovery mechanism, but the bootloader still lists only
      `resolve-revision`, `checkout-revision`, `changed-files`

## Review follow-ups (test review)

- [x] Remove ambient host-repo coupling from
      `default-discovery-directory-is-user-dir` (`cli_test.clj`): as
      written it runs real git work against whichever repository the
      suite happens to be launched from (design's Testing rule: fixture
      repos only). Make the oracle deterministic and fixture-local — e.g.
      point `user.dir` at a temp dir (minimal window, per the recorded
      concurrent-session caveat) or compare invariant properties of both
      outcomes instead of exact equality on host-repo results
- [x] Pin the `structdelta:` stderr prefix in `failure-bad-revision`: the
      test checks a substring and single-line count but not the R4-mandated
      fixed prefix on every handled failure; one
      `(is (str/starts-with? (:err r) "structdelta: "))` assertion closes it

## Review follow-ups (test-shaper review, pass 2)

- [ ] Remove diff-content duplication from the second `testing` block in
      `success-revision-range-in-repo` (`cli_test.clj`): the literal
      `{:status :modified :path "src.clj" :diff {...}}` map is already
      pinned verbatim by `core_test`. At the CLI boundary, keep only
      file-count and key-set checks (or equality against a direct
      `diff-revision-range` call) so diff-content drift does not break
      two tests for one behavior. The anti-vacuous guard comment should
      be updated to reflect the lighter assertion
- [ ] Split the three boundary cases in `repo-root-discovery`
      (`cli_test.clj`) into three named `testing` blocks: root from the
      repo directory, root from a nested subdirectory, and nil for a
      non-repo directory. The current single `testing` string ("from
      inside the repository") does not describe the nil case

## Review follow-ups (test-shaper review)

- [x] Separate the mixed concerns in `success-revision-range-in-repo`
      (`cli_test.clj`) into two named `testing` blocks so a failure is
      locally attributable: one block for run's exit-status/stderr/
      stdout-framing contract, and a second (e.g. "delegates fixture
      revisions through to diff-revision-range") for the exact
      `src.clj` content pins and `notes.txt` key-set check. Keep the
      anti-vacuous argument-passing guard but make its intent clear from
      structure alone

## Review follow-ups (test review, pass 2)

- [x] Pin the `structdelta:` stderr prefix in
      `failure-wrong-argument-count` (`cli_test.clj`): R4 requires every
      handled failure to print one `structdelta: <msg>` line, but this test
      only checks the `<before> <after>` signature, exit 1, empty stdout,
      and one stderr line. A regression replacing `fail!` with a bare
      `print-line!` in the arg-count branch would still pass. One
      `(is (str/starts-with? (:err r) "structdelta: "))` assertion closes it
