# Task decisions: 006 structured diff for a changed range

Format: each decision names the context, the decision, and the
justification. Suitable for later Systura promotion under "decision".

## D1 — Public entry point

- Context: R1 requires one public function; no name is fixed by
  requirements or prior tasks.
- Decision: `structdelta.core/diff-revision-range` returning
  `{:files [...]}`, matching the envelope shape of
  `changed-files-between`; empty range yields `{:files []}`.
- Justification: reuses the established result convention; consumers
  unwrap `:files` for both listing and analysis results.

## D2 — Checkout destination

- Context: requirements left caller-supplied vs self-created temp dirs
  open (ambiguity).
- Decision: function creates two temporary directories via
  `babashka.fs/create-temp-dir`; no destination parameter; cleanup in
  `finally`.
- Justification: smaller public API; `checkout-revision`'s contract
  (fresh empty dir) is trivially satisfied; R3 cleanup is mandatory
  anyway.

## D3 — Per-file error isolation shape

- Context: R6 requires per-file failures to be recorded, not thrown;
  exact key is a design decision.
- Decision: errors live inside the result key — `{:error msg}` under
  `:diff` for Clojure files (identical to parse-error output of
  `compare-top-level-forms`), under `:lines` for non-Clojure files.
- Justification: zero extra keys; unparseable-input case already has
  this shape, so no special-casing needed.

## D4 — Non-Clojure line-range source and shape

- Context: R5 requires git-supplied line ranges, exact shape open.
- Decision: `git diff -U0 <sha-a> <sha-b> -- <path>` per file; parse
  only hunk headers; entry carries `:lines` as a vector of
  `{:old-start :old-count :new-start :new-count}` records (omitted
  counts default to 1).
- Justification: `-U0` eliminates context lines, so each header is an
  exact changed range; per-file single-pathspec invocation avoids
  multi-file rename/quoting parsing in this layer. Linear cost is
  accepted (exploratory tool).

## D5 — Renamed non-Clojure files

- Context: requirements ambiguity on whether renamed non-Clojure
  entries report from/to or to-only.
- Decision: report `:from`/`:to` (identity), with ranges computed
  across the range endpoints (`-- <to-path>`).
- Justification: keeps rename identity uniform across file types;
  git's own rename detection in diff output is not relied upon here.

## D6 — One-sided Clojure files

- Context: R4/user decision: added/deleted `.clj` files compared
  against empty content.
- Decision: missing side reads as `""`; no special case in the
  pipeline beyond reading a possibly absent path.
- Justification: minimal code; `compare-top-level-forms` already
  handles empty input, yielding all-added/all-removed forms.

## D7 — Reuse over re-derivation

- Context: constraints forbid forking revision resolution or error
  guards.
- Decision: the pipeline calls `changed-files-between`,
  `checkout-revision`, and `compare-top-level-forms` unchanged; no new
  validation logic beyond string type checks.
- Justification: satisfies R2 by construction; single source for
  wording of resolution errors.
## D8 — Rename old-side path resolution (execution decision, slice 1)

- Context: design says "path joined onto checkout root"; for renames
  the old tree holds the file under `:from`, not `:to`. Review found
  comparing `:to` on both sides would report all forms removed+added
  for a content-preserving rename, defeating the structural diff.
- Decision: `entry-old-path` = `(or (:path entry) (:from entry))` and
  `entry-new-path` = `(or (:path entry) (:to entry))`; the old checkout
  is read via the former, the new via the latter. D6's
  missing-side-as-empty applies only to genuinely added/deleted files.
- Justification: a pure rename with identical content must report no
  form changes; pin with a slice-3 test (AC2).

## D9 — Temp-dir handling details (execution decision, slice 1)

- Context: `fs/create-temp-dir` returns a java.nio Path;
  `checkout-revision` rejects non-string destination dirs.
- Decision: stringify temp dirs at creation; cleanup via best-effort
  `delete-temp-tree!` (`{:must-exist? false}` plus catch, honouring the
  never-throws convention). Checkout errors are checked as
  `(or (:error ca) (:error cb))` — checking only the first result would
  silently swallow a second-checkout failure (review finding).
- Justification: keeps every public entry point throw-free per D7 and
  matches the design's "return the error after cleanup".

## D10 — Hunk-less non-empty diff output is an error (execution decision, slice 2)

- Context: review found the promised `{:error msg}` for "output cannot
  be parsed" was dead by construction: binary changes print "Binary
  files ... differ" with no `@@` lines and exit 0, so `keep` silently
  dropped them and reported `{:lines []}` — indistinguishable from "no
  changes", contradicting R6/D3's error-isolation contract.
- Decision: `changed-lines-result` returns
  `{:error "no hunk headers in diff output for <path>"}` when the diff
  output is non-empty but contains no `@@` header lines; otherwise
  parses records. Empty diff output still yields `{:lines []}`.
- Justification: makes the designed error trigger reachable and pins
  binary behaviour with a test (uses `fx/create-binary-fixture!`).

## D11 — Renamed non-Clojure files report whole-new-file ranges (execution decision, slice 2; refined post-implementation review)

- Context: `git diff -U0 <sha-a> <sha-b> -- <to-path>` does not track
  renames without `-M`, so a renamed file reads as one big added range
  (`@@ -0,0 +1,N @@`) — every line of the new revision, including lines
  the old path already had unchanged. The alternative (reporting only
  the genuinely changed lines across the rename) would need rename-aware
  matching: both paths in a single diff invocation plus decoding of
  git's rename header records, in a layer whose whole design is per-file
  single-pathspec invocations with trivial hunk-header parsing. Review
  (2026-12-13 follow-ups) asked that this trade-off be made explicit so
  the whole-new-file consequence reads as deliberate.
- Decision: confirmed deliberately. Accept whole-new-file line ranges
  for renamed non-Clojure files; no `-M` plumbing, no rename-header
  decoding. `:from`/`:to` remain descriptive identity (D5); `:lines` is
  computed across the two resolved SHAs against the `:to` path only.
  Pinned by
  `diff-revision-range-renamed-non-clojure-entry-keeps-endpoints-and-lines-succeeds`.
- Justification: the per-file invocation and trivial parsing are the
  point of this layer (D4); rename-aware matching was weighed and is out
  of scope for this exploratory tool. The cost is bounded: renames of
  non-Clojure files report a superset of truly changed lines, never a
  wrong subset.

## D12 — AC5 forced-failure technique (execution decision, slice 3)

- Context: plan risk fallback for AC5 required a failure *after* the
  first checkout. Investigation found no natural git state that makes
  only the second endpoint's checkout fail after listing succeeds:
  both endpoints resolve up front in one call and pass pre-resolved
  SHAs, checkout dirs are self-created empty temp dirs, and a non-repo
  path fails before any temp dir exists.
- Decision: plan fallback (b) — force the failure test-only via
  `with-redefs` on `structdelta.git/checkout-revision`: a counting
  wrapper lets the first checkout run for real, then deletes the repo
  directory just before the second call; the second checkout fails on
  its own ("not a git repository"). Production code is untouched and
  all real code executes; only a filesystem state is forced.
- Justification: closest available trigger that exercises exactly the
  R3 path (cleanup of an existing live temp dir when a later step
  fails); redef scope is safe because tests are sequential.

## D13 — AC5 temp-area isolation (execution decision, slice 3)

- Context: review found whole-`java.io.tmpdir` set-equality
  assertions race-prone against unrelated processes; and the earlier
  before/after equality approach masked pre-existing stray dirs. A
  follow-up code review then proved that re-pointing
  `java.io.tmpdir` is a no-op on this JVM (babashka.fs caches the
  default temp location at startup), which had made the leak
  assertions vacuous.
- Decision: the AC5 test rebinds `babashka.fs/create-temp-dir` so both
  calls' dirs land in an isolated, empty, UUID-named area outside the
  test's own temp dir; it then asserts that area is empty after each
  call. Any leftover entry is unambiguously a leak. Liveness was
  verified by mutation (disabling `delete-temp-tree!` fails the test).
- Justification: deterministic on both runtimes without touching JVM
  global state; the redef redirects only where dirs are created and
  all analysis code runs for real.

## D14 — AC7 uses edn/read-string (execution decision, slice 3)

- Context: review noted bare `clojure.core/read-string` can evaluate
  reader tags, diverging from the file's existing round-trip tests and
  R7's "EDN-serialisable" claim.
- Decision: round-trip via `edn/read-string`, matching the existing
  convention in core_test.clj.

## D15 — Literal pathspec for line ranges (review follow-up)

- Context: review found `changed-lines-result` passes the entry path
  as a raw pathspec, so git interprets glob metacharacters (`*`, `?`)
  and `:`-prefixed magic syntax. A name like `star.txt` would pull
  other files' hunks into one entry; `:weird.txt` would be parsed as
  magic and match nothing (verified empirically both ways).
- Decision: pass the pathspec as `":(literal)" + path`. Error messages
  still quote the original path. Regression tests cover a wildcard-
  containing name (`star.txt`) and a `:`-prefixed name (`colon.txt`).
- Justification: `:(literal)` disables all magic for that pathspec;
  it is plain text to git otherwise, so no behaviour changes for
  ordinary names.

## D16 — Mode-only changes report empty line ranges (review follow-up)

- Context: review noted a pure mode change (chmod, no content change)
  hit the no-hunk-header guard and reported `{:error ...}`, conflating
  it with binary changes; either behaviour was acceptable but needed a
  recorded decision.
- Decision: report `{:lines []}` for a hunk-less diff whose output is
  a mode-change record (`old mode <digits>` line). Binary and other
  hunk-less outputs keep the D10 error. Mode change plus content
  changes still parses hunks normally (mode lines simply carry no
  hunks of their own). Pinned by `create-mode-change-fixture!` test.
- Justification: a mode change alters no lines, so "no ranges" is the
  truthful report; reserving `{:error ...}` for output that genuinely
  cannot yield ranges keeps D10's contract unambiguous.

## D17 — Temp-dir creation inside the try (review follow-up)

- Context: review found both `fs/create-temp-dir` calls outside the
  `try`, so a throw from the second leaked the first directory and
  violated the R3 cleanup guarantee.
- Decision: create both dirs inside the try, tracking each path in a
  volatile that starts nil; `finally` deletes only paths that exist.
  An IO failure during creation propagates (unexpected failures are
  outside R6's expected-failure scope); the guarantee tested is that
  no checkout directory leaks — pinned by a redef test that forces the
  second creation to throw (same D13 isolation technique).
- Justification: minimal change; cleanup now covers every path where
  at least one directory exists.

## D18 — G2 coverage tests use scoped redefs, not blanket shell stubs (review follow-up)

- Context: the git-failure branch under `:lines` and R6's per-file
  exception guard for Clojure reads have no natural triggering state.
  A blanket `with-redefs` on `babashka.process/shell` that fails every
  call would also break listing and checkout (structdelta.git's private
  run-git uses the same var).
- Decision: two scoped redefs instead. (1) Git-diff failure: a
  dispatch wrapper passes through to the real shell for everything
  except the per-file `git diff` invocation (matched by content — any
  args containing both `"git"` and `"diff"`, not by argument position,
  so a changed call shape does not silently miss the shim), which
  returns `{exit 128, err "forced ..."}`;
  listing and checkouts run for real. The fixture's single non-Clojure
  entry then reports `{:error ...}` under `:lines` while the overall
  call succeeds (full-map equality on the entry). (2) Clojure read
  failure: redef `read-checkout-source` to throw, exercising
  `analyse-clojure-entry`'s catch branch directly — parse-error tests
  (AC4) do not reach that branch. Uses a `.clj` fixture (see D19). No
  production-code change was needed.
- Justification: both techniques force only the single failing step;
  all other code executes for real, mirroring the D12/D13 approach.

## D19 — read-checkout-source redef only fires for Clojure entries (review follow-up)

- Context: while writing the G2 Clojure-guard test, rebinding
  `structdelta.core/read-checkout-source` did not fire with a
  non-Clojure fixture (`create-simple-fixture!`): the hit counter
  stayed 0. This is expected, not an anomaly: the per-entry dispatch
  sends only Clojure entries through `analyse-clojure-entry`, the sole
  caller of `read-checkout-source`; non-Clojure entries go to
  `analyse-non-clojure-entry` and never read checkout sources.
- Decision: pin R6's Clojure exception guard with a `.clj` fixture
  only. The non-Clojure side's failure surface is already pinned by
  test (1) for the git-failure branch; its remaining catch branch has
  no throw point reachable via a redef without awkward per-entry
  dispatch machinery, so skip it rather than test the mechanism
  instead of the requirement.
- Justification: the coverage goal (a throw inside `analyse-clojure-
  entry` becomes `{:error msg}` under `:diff`, entry isolated) is fully
  exercised by the `.clj` redef. Recorded so a future reader does not
  treat the zero hit counter with a non-Clojure fixture as a runtime
  bug worth investigating.

## D20 — Empty-file adds/deletes report empty line ranges (review follow-up)

- Context: third implementation review found that adding or deleting
  an *empty* file produces a diff carrying `new file mode` /
  `deleted file mode` lines and no hunk headers, which hit the D10
  "no hunk headers in non-empty output" error branch. A zero-line
  change alters no ranges; reporting an error conflates it with binary
  changes. (The D16 benign case keys on `old mode`, which only pure
  mode changes print.) Verified end-to-end with real git fixtures.
- Decision: extend the benign hunk-less condition in
  `changed-lines-result` to recognise empty-blob endpoint diffs: the
  line patterns `^old mode \d+$`, `^new file mode \d+$` and
  `^deleted file mode \d+$` (renamed var `benign-mode-re`) with no hunk
  headers yield `{:lines []}`. Written as one anchored grouped
  alternation: `^(?:old|new file|deleted file) mode \d+$`. An earlier
  note claimed a grouped alternation "silently fails" on this toolchain;
  that was wrong — the original failure was a pattern-shape bug (git
  prints `new file mode`, so a bare `new` alternative cannot match). The
  grouped form matching all three cases and rejecting `index ... 100644`
  lines is verified on both bb and clj. Pinned by
  `diff-revision-range-empty-file-add-and-delete-report-empty-lines-
  succeeds`. Test-fixture note: one fixture per case, because git's
  rename detection pairs any two identical empty blobs as a
  similarity-100 rename even when other files change in the same
  commit.
- Justification: consistent with D16's principle — output that provably
  changes no lines reports `{:lines []}`; `{:error ...}` stays reserved
  for output that genuinely cannot yield ranges (binary). The added/
  deleted file-mode headers are exact, unambiguous markers of the
  zero-line case.

## D21 — .cljs/.cljc dispatch pinned with a dedicated fixture (review follow-up)

- Context: R4 lists `.clj`, `.cljc` and `.cljs`; every Clojure-side test
  used a `.clj` file, so narrowing `clojure-extensions` to `#{"clj"}`
  or mis-dispatching the other two extensions to the line-range branch
  would pass the whole suite.
- Decision: add `fx/create-cljs-cljc-fixture!` (one edited `.cljs` and
  one edited `.cljc`) and a test asserting full-map entries with
  structural `:diff` equal to `compare-top-level-forms` of old vs new
  content, and no `:lines`. No production-code change was needed; the
  dispatch already covers all three extensions.
- Justification: cheapest fixture that pins both untested extensions on
  the structural path in one call.

## D22 — Binary adds are never benign, despite their mode header (review follow-up)

- Context: adding a non-empty binary file produces a diff with no
  hunk headers but carrying `new file mode`, plus git's
  `Binary files /dev/null and b/bin.dat differ` marker. The D20 benign
  branch matched the mode header first, so a binary add reported
  `{:lines []}` — indistinguishable from a real empty-file add/delete
  (D20) instead of the D10 error that binary modifications already
  produce. Verified with real git: the add-case diff prints exactly a
  `diff --git` line, `new file mode`, an index line and the binary
  marker, in that order.
- Decision: in `changed-lines-result`, guard the benign branch with
  `(not (str/includes? out "Binary files"))`, so any hunk-less diff
  containing git's binary marker falls to the D10 error branch
  (`{:error "no hunk headers in diff output for ..."}`) regardless of
  mode headers. `old mode` (D16) and genuine empty-blob
  add/delete (D20, no binary marker) still report `{:lines []}`. The
  `benign-mode-re` and `changed-lines-result` docstrings now state the
  rule precisely: a mode header alone does not make a diff benign.
  Pinned by `diff-revision-range-binary-add-non-clojure-entry-gives-
  error-under-lines-succeeds` with fixture `fx/create-binary-add-fixture!`.
- Justification: the binary marker is git's explicit statement that
  content changed but cannot be expressed as line ranges, so it must
  dominate any metadata-only reading of the output. Checking the marker
  before the benign branch keeps D16 and D20 intact while making binary
  adds consistent with binary modifications under `:lines`.

## D23 — Test-shaper third-pass outcomes (review follow-ups)

- Context: third test-shaper review added six steps; all resolved on
  the test side only, no production change.
- Decision: (1) The status-matrix deftest now pins the R7 sorted-order
  invariant with a `(:from (:path))`-keyed `sort` equality — keying by
  `entries-by-path` keys (`or :path :to`) was rejected because it would
  not mirror git's actual entry-key sort (`:from` first). (2) The
  forced git-diff-failure redef matches args by content
  (`some #{"git"}` and `some #{"diff"}`), not position; `"diff"` cannot
  collide with listing (`diff-tree`) or checkout invocations.
  (3) Canonical "error under :lines/:diff" assertion idiom: full-map
  equality via path-keyed lookup with a count guard (binary-mod test
  converted to match the binary-add, git-failure and read-failure
  tests); partial-regex assertions on error wording are not used for
  these branches. (4) Fixture destructuring normalised to plain
  `{:keys [repo sha1 sha2]}`. (5) Incidental fixture files (binary-add's
  a.txt, clj-change's README.md) kept — they give commit 1 history and
  never appear in range results; docstrings now say so. (6) The facade
  equivalence test is explicitly a wiring guard: retitled
  `changed-files-between-is-a-passthrough-to-the-git-query-succeeds`
  with guidance that a content-equal reimplementation must replace it
  with entry-shape assertions. Follow-up consistency fixes from the
  scoped review: `-succeeds` suffix added to all success-outcome
  `diff-revision-range-*` deftests (naming convention alignment);
  local name `ks` → `listing-keys`.
- Justification: each item follows the facet the review named
  (robustness/consistency/simplicity); none changes behaviour under
  test.

## D24 — git diff runs under a forced C locale (review follow-up)

- Context: output classification in `changed-lines-result` keys on
  English git wording (`benign-mode-re`, the `"Binary files"` guard),
  but the env map only cleared `GIT_CONFIG_*`. Under a translated
  locale a binary add can lose its binary-marker match and fall into
  the benign branch, reporting `{:lines []}` — the wrong-data outcome
  D22 prevents.
- Decision: force `"LC_ALL" "C"` and `"LC_MESSAGES" "C"` in the env map
  of the per-file `git diff` invocation. Pinned with a unit-level test
  that rebinds `babashka.process/shell`, captures the opts, and asserts
  the locale keys — setting a translated locale on arbitrary hosts is
  not reproducible or portable as a test.
- Justification: LC_ALL overrides every per-category LC_* variable, so
  it alone suffices; LC_MESSAGES is set too because git has been
  observed to read it for some messages. C locale guarantees the exact
  English wording the classifiers match on (D22's guarantee depends on
  it). Both are additive to the existing hygiene map and cannot affect
  non-git behaviour.

## D25 — Test-shaper eighth-pass outcomes (review follow-ups)

- Context: eighth test-shaper review added seven steps; all resolved on
  the test side only, no production change.
- Decision: (1) The AC5 success-path leak assertion is guarded by a
  fired-count check: `with-isolated-temp-area` takes one optional binds
  symbol bound to its internal dir-creation count volatile, and the test
  asserts `(= 2 @count-box)` before asserting an empty area, so zero
  created dirs cannot pass vacuously. Babashka precondition discovered
  while implementing: a `let` binding whose name is a macro parameter
  fails on sci analysis, and `dir-count#` inside the macro template
  auto-gensyms per occurrence; both are avoided by taking one explicit
  gensym in the macro's `let` (verified on bb and clj). (2) Fixture git
  runners (`run-git-result`, `run-git!`) force LC_ALL/LC_MESSAGES=C, the
  D24 analogue: fixture tests match git's English stderr wording, which
  a translated host locale would reword. (3) The two git-diff shell-redef
  tests share one `fx/with-git-diff-shim` macro in git_fixtures.clj: a
  content-matched predicate (`git-diff-command?`), a per-call handler
  receiving the opts map (a nil handler is record-only pass-through, so
  the locale test still exercises real classification), and dynamic
  counters for fired-count and captured opts, so a production call-shape
  change updates one definition.
  (4) The status-matrix deftest asserts `(fx/assert-success result)`
  once instead of five times; AC6 (ref resolution) and AC7 (determinism +
  EDN round-trip) are standalone deftests with their own fixtures, since
  they make further calls rather than reading one shared result.
  (5) The redundant error-only
  `checkout-dir-inside-repo-gives-error` deftest is dropped; its sibling
  `...-no-side-effects` pins the same contract plus the side-effect
  guard. (6) `entries-by-path`'s docstring records a stated exception:
  direct parser-level tests may use positional access on small literal
  vectors, applied consistently in git_test.clj.
- Justification: each item follows the facet the review named
  (robustness/consistency/simplicity); none changes behaviour under test.

## D26 — Code-shaper second-pass outcomes (review follow-ups)

- Context: code-shaper second review added four steps; all resolved on
  the test/config side only, no production change.
- Decision: (1) The stale `count-box` unresolved-symbol exclusion and
  its comment are removed from `.clj-kondo/config.edn`; the remaining
  exclusions keep a corrected rationale comment. (2) The unused
  `[babashka.process]` require is dropped from core_test.clj; all
  shell redefs go through `fx/with-git-diff-shim`.
  (3) `with-failed-checkout-call` becomes
  `with-failed-checkout-sabotage`: it now takes a body, matching the
  file's `with-*` convention (mechanism: redef shim; verification and
  production call live at the call site / after the body). It guards
  up front that `*isolated-temp-area-path*` is bound (a clear assertion
  instead of a post-hoc NPE from the leak check), splices fail-on-call
  and repo exactly once via let-bound locals (the sha1/sha2 parameters
  were dropped: the production call, with its revisions, lives in the
  caller's body), uses `vswap!` for the counter, and runs all shared
  post-assertions inside the guard so a failed precondition reports one
  primary diagnosis instead of a misleading follow-on fired-count
  failure. The retained fired-count guard, error-presence routing via
  `fx/assert-error-present`, and no-leak assertion are unchanged; the
  error assertion moved to the call sites with a per-case label since
  the macro no longer makes the production call. Chosen shape: rename +
  body (not split into redef-only plus separate verification), because
  the two siblings differ only in their expected result labels.
  (4) D25's mention of `with-isolated-temp-area`'s optional binds
  symbol is superseded by the dynamic var `*isolated-temp-dir-count*`
  (already recorded there); this decision covers the macro rename only.
- Justification: each item follows the facet the review named; no test
  semantics or production behaviour change. Gates green on both
  runtimes (`bb fmt check`, `bb lint`, `clj -M:test`, `bb test`).
