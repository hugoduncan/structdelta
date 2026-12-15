# Implementation notes

- design review: added 1 actionable follow-up in design-steps.md (repo-root helper must spell out reuse of structdelta.git run-git spawn mechanism — env hygiene + never-throw on non-zero git exits); no scope issues
- resolved design-step: repo-root duplicates `run-git`'s spawn options (`:continue true`, `GIT_CONFIG_GLOBAL`/`GIT_CONFIG_SYSTEM` neutralisation) rather than reusing `run-git`; rationale: `run-git` takes a `dir` arg (irrelevant for cwd-based discovery) and is private; never-throw guarantee satisfied structurally via `:continue true`
- design re-review: added 2 new items in design-steps.md: one SCOPE_QUESTION (README/bb.edn document the old CLI, but the scope of change says "one file changes") and one ambiguity follow-up (pin X4 exact stderr substring)
- resolved design-step: pinned X4 stderr to exact substring `"revision not found: no-such-ref"` from `resolve-revision`'s named-ref path; clarified abbreviated-SHA path is distinct and not exercised by X4 test
- SCOPE_QUESTION deferred to user: README/bb.edn may document old CLI signature; scope of change says "one file changes"; whether doc updates belong in this task is a human decision
- design re-review (pass 2): added 1 new ambiguity follow-up in design-steps.md (never-throw claim for "git absent" vs. IOException from babashka.process/shell); no scope issues; previous items verified resolved
- resolved design-step: git-absent IOException falls under R4's permitted unexpected-internal-error exception path (same assumption as existing `run-git`); updated never-throw claim in design.md to be precise about handled vs. unhandled failure modes
- design re-review (pass 3): no new actionable ambiguity or inconsistency feedback; all prior items resolved or deferred (SCOPE_QUESTION stands)
- design re-review (pass 4): added 1 new ambiguity follow-up in design-steps.md — README Maturity section staleness not covered by design's README revision plan; prior SCOPE_QUESTION resolved by human decision (README in scope), other items remain resolved
- resolved design-step: README revision plan now covers both the Usage section and the Maturity section (old "compares two Clojure files" / "future work" claims must be reworded); consistency claim "no document describes single-file diff usage as current" holds after this change; SCOPE_QUESTION item left unchecked (bb.edn part concerns scope boundary — deferred to user)
- design re-review (pass 5): no new actionable ambiguity or inconsistency feedback; README scope statement verified against requirements (Usage + Maturity sections both planned; consistency claim now true); only open item is the standing bb.edn SCOPE_QUESTION, which awaits human decision
- slice 1 done: `repo-root` takes explicit dir (design open question 1 hint adopted); spawn options duplicated from `run-git` with comment; `run` sequence per plan (usage → discovery → diff-revision-range → pr-str/fail!); single-file mode deleted
- slice 2 done: cli_test rewritten on fixture repos (X1–X5). Cwd seam uses the sanctioned `with-redefs` fallback on `#'structdelta.cli/repo-root` — concurrent agent sessions reset JVM-wide `user.dir` between reads, making setProperty unreliable on this host; recorded in with-cwd docstring
- review fix: added direct `repo-root-discovery` test via `#'` idiom (root / subdirectory / non-repo) so the real discovery helper has coverage independent of the stub; dropped dead `System/setProperty` block from with-cwd; corrected comments claiming the X1/X2 cases exercise real discovery. macOS /var -> /private/var symlink handled by comparing against git's own root resolution
- verified: clj -M:test green (110 tests), bb fmt check, bb lint clean on both runtimes after fixes (bb test to reconfirm at slice 3 gate)
- slice 3 done: README Maturity now says the CLI diffs two git revisions and keeps only the task 006 limitation wording; Usage documents `<before> <after>` revisions with repo discovery from cwd, `{:files [...]}` output, `structdelta:` stderr + exit 1 on failure; both invocations (bb diff and clojure -M -m) use revision args; bb.edn diff doc updated. task-decisions.md created (D1–D6). All gates re-verified green: clj -M:test (110 tests), bb test, bb fmt check, bb lint
- docs review fix: docs/requirements.md "Current scope note" still described single-file CLI usage — rewrote to say the CLI diffs two Git revisions via diff-revision-range and compare-top-level-forms is library-only; mementum/state.md open-task line refreshed for task 007
- implementation review: added 2 steps to be addressed (X1 vacuous positive assertion; D1/D2 revisit condition now met)
- follow-up pass: strengthened X1 (`success-revision-range-in-repo`) with fixture-derived assertions (2 entries; src.clj entry equals the literal modified/:diff map; notes.txt carries :status/:path/:lines only), so an argument-passing regression cannot pass vacuously. Renamed `success-from-subdirectory` to `success-uses-only-the-injected-repo-root` and restated its purpose: it pins that run's output depends only on the injected repo root; real subdirectory discovery stays covered by `repo-root-discovery`
- follow-up pass: resolved D1/D2 revisit condition (D7) — extracted public `structdelta.git/repo-root` built on the private `run-git`, deleted cli's duplicated spawn code, retargeted the with-redefs seam and direct discovery tests to `structdelta.git/repo-root`. Gates re-verified green: clj -M:test (110 tests), bb test, bb fmt check, bb lint
- implementation review pass 2: correctness clean; coverage/consistency found stale Systura D-07/D-08 CLI claims; simplification facet flagged cli_test seam comment triplication — added 2 steps to be addressed
- follow-up pass 2 done: amended Systura D-07 (Revision 2: `.isFile` pre-check removed with single-file mode; handled failures are now arg-count/repo/revision checks) and D-08 (Revision 2: no `java.io.File` uses remain in cli.clj/git.clj); recorded as task decision D8. cli_test seam hygiene: `with-cwd` renamed to `with-repo-root-seam`, the triplicated user.dir justification consolidated into its docstring, and `fixture-repo-root` now calls the real `structdelta.git/repo-root` instead of hand-running `rev-parse --show-toplevel`. Gates re-verified green: clj -M:test (110 tests), bb fmt check, bb lint
- implementation review pass 3: added 4 steps to be addressed (repo-root-discovery oracle tautology; seam-stub doesn't pin cwd wiring; board.md missing Open entry for 007; state.md status stale)
- follow-up pass 3 done: replaced `fixture-repo-root` oracle in `repo-root-discovery` with independent `(fx/run-git! repo "rev-parse" "--show-toplevel")`; seam now records the dir passed to discovery via `*repo-root-seam-dir*` volatile and `success-revision-range-in-repo` asserts it equals a pre-captured `user.dir` (avoids widened race window per review finding 1); added Open entry for 007 to board.md; refreshed state.md task status. Review pass findings addressed: expected-dir captured once before run (finding 1), var-consumer comment added (finding 2), comment precision fixed (findings 4/5). Gates re-verified green: clj -M:test (110 tests), bb fmt check, bb lint
- implementation review pass 4: coverage, correctness, simplification facets reviewed; 1 material issue added (optional dir arg on `run` to eliminate test seam machinery); no other actionable findings
- follow-up pass 4 done: added optional dir parameter to `structdelta.cli/run` (3-arity overload defaults to user.dir); deleted `with-repo-root-seam`, `*repo-root-seam-dir*`, `fixture-repo-root`, and `success-uses-only-the-injected-repo-root`; tests call `(run args out err dir)` directly. Recorded as task decision D9. Review findings addressed: replaced the environment-coupled `default-discovery-directory-is-user-dir` first draft with a deterministic oracle (3-arity result compared against explicit `(run args out err user.dir)`, identical on any host); arg-count test now passes a real temp dir instead of nil; run-cli docstring updated. Gates re-verified green: clj -M:test (110 tests), bb fmt check, bb lint
- implementation review pass 5: correctness/coverage and docs/Systura facets clean; simplification facet found cli.clj missing trailing newline (fixed directly) and writer-pair duplication in the user.dir oracle test — added 1 step to be addressed
- follow-up pass 5 done: simplified the writer-pair duplication in `default-discovery-directory-is-user-dir` — explicit-user.dir call site now reuses `run-cli`; default-arity call site uses a local capture helper; oracle comparison unchanged. Gates re-verified green: clj -M:test (110 tests), bb test, bb fmt check, bb lint
- implementation review pass 6: correctness/coverage and simplification facets clean; docs facet found stale mechanism claim in Systura D-07 (Revision 2) — added 1 step to be addressed. Two minor optional findings not actioned (dir-is-a-file edge message unreachable via real CLI; X2 covered at helper level per design fallback)


## Follow-up pass 6

- Fixed the mechanism claim in systura/decisions/structdelta/decisions/D-07-cli-failure-reporting.md: revision-resolution failures are now described as arriving via the {:error msg} value from diff-revision-range, distinct from the pre-delegation arg-count and repo-discovery checks. Outcome (never surface as exceptions) unchanged.

## Implementation review pass 7

- Three facets reviewed (correctness/coverage, simplification, docs consistency); correctness and simplification clean; added 1 step to be addressed (stale state.md follow-up count)

## Follow-up pass 7

- Refreshed the stale task 007 line in mementum/state.md: follow-up count updated from "1–4" to "1–7" complete, pending close.

## Implementation review pass 8

- Three facets reviewed (correctness/coverage, simplification, docs consistency); simplification clean; added 3 steps to be addressed

## Implementation review pass 9

- Three facets reviewed (correctness/coverage, simplification, docs consistency); no blocking or material issues found; checked off pass 8 item 1 (trailing-newline assertion already landed in fb3cd43)

## Test review pass 1

- Three facets reviewed (well-formed/coverage, infra-dependency injectability, hygiene/lint); coverage and hygiene clean; added 2 steps to be addressed (host-repo coupling in default-discovery test; unpinned structdelta: prefix on bad-revision stderr)

## Test review follow-ups

- `default-discovery-directory-is-user-dir` rebuilt on a fixture repo in a temp dir: user.dir is pointed at the fixture for a minimal window and restored in `finally`; the default-arity call must exit 0 with a valid EDN result, so the test discriminates even when the suite runs outside any git repo (also removes ambient host-repo coupling).
- Added `repo-root` to the `src/structdelta/git.clj` function list in mementum/state.md.
- `failure-bad-revision` now pins the R4-mandated prefix with `(is (str/starts-with? (:err r) "structdelta: "))`.

## Test review pass 2

- Three facets reviewed (well-formed/hygiene, coverage, infra-dependency injectability); hygiene and injectability clean; added 1 step to be addressed (usage-failure path does not pin the R4 `structdelta:` prefix)

## Test review pass 2 follow-up

- `failure-wrong-argument-count` now pins the R4 prefix: added `(is (str/starts-with? (:err r) "structdelta: "))` for each arg-count case; step checked off.

## Test review pass 3

- Three facets reviewed (well-formedness/hygiene, coverage X1-X5, infra-dependency injectability); no material issues; no new follow-up steps

## Test-shaper review

- Four facets reviewed (simple, consistent, robust, economical); added 1 step to be addressed

## Test-shaper review follow-up

- Split `success-revision-range-in-repo` into two `testing` blocks: "exit-status, stderr, and stdout-framing contract" and "delegates fixture revisions through to diff-revision-range". Anti-vacuous guard comment kept in the content block. Gates green: clj -M:test (110 tests), bb fmt check, bb lint.

## Test-shaper review pass 2

- Four facets reviewed (simple, consistent, robust, economical); added 2 steps to be addressed

## Test-shaper review pass 2 follow-ups

- Removed the literal diff-content pin from `success-revision-range-in-repo`; the CLI boundary now checks file count, entry key sets, and per-entry `:status` only (content stays pinned by core_test). The `:status` pins were added after a delegated review flagged that key sets alone would not catch a swapped-revision-order regression; the anti-vacuous guard comment states this.
- Split `repo-root-discovery` into three named `testing` blocks: root from repo dir, root from nested subdirectory, nil for non-repo dir. Each block builds its own temp fixture.
- Gates re-verified green: clj -M:test (110 tests), bb fmt check, bb lint.

## Test-shaper review pass 3

- Four facets reviewed (simple, consistent, robust, economical); no material issues found; only advisory observations (no new follow-up steps)

## Docs review pass 1

- User-facing docs facet reviewed (README, docs/requirements.md, bb.edn, mementum/state.md, Systura D-07/D-08) against cli.clj/git.clj/core.clj; all claims verified accurate; no stale single-file references remain. No material issues; 3 minor findings not actioned (abbreviated-SHA and HEAD~1 restriction undocumented in README Usage; state.md carries a stale pass-count line that violates the state.md convention; no CHANGELOG for the breaking CLI change — advisory, defensible while unreleased). No new follow-up steps added.

## Code-shaper review pass 1

- Three facets reviewed (simplicity, consistency, robustness); no new actionable issues. Robustness re-raised the git-absent IOException path; refuted as duplicate of the recorded design decision that it falls under R4's permitted unexpected-internal-error exception path.
