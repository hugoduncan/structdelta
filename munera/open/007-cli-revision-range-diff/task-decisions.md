# Task decisions: 007 CLI revision-range diff

Decisions made during this task, suitable for later Systura modelling.

## D1. Repository discovery is CLI-private (from design)

- decision: repository root discovery (`repo-root`) lives as a private
  helper in `structdelta.cli`, not in `structdelta.git`.
- rationale: keeps the change minimal and avoids growing
  `structdelta.git`'s public API for a single consumer; spawn options
  duplicated from `run-git` (documented in code comment).
- revisit condition: extract to `structdelta.git` if a second consumer
  appears. Superseded by D7: extracted in the follow-up pass.

## D2. Spawn-option duplication over reuse (from design)

- decision: `repo-root` duplicates `run-git`'s spawn options
  (`:continue true`, `GIT_CONFIG_GLOBAL`/`GIT_CONFIG_SYSTEM`
  neutralisation, explicit `:dir`) rather than reusing `run-git`.
- rationale: `run-git` takes a `dir` argument and guards against
  non-directory paths (irrelevant for discovery) and is private.

## D3. Test seam for cwd-dependent acceptance cases (from implementation)

- decision: `repo-root` takes the directory as an explicit argument;
  tests vary it directly (`with-redefs` fallback on
  `#'structdelta.cli/repo-root` plus direct unit tests of discovery).
- rationale: JVM-wide `user.dir` is unreliable for concurrent agent
  sessions on this host; an explicit seam gives X1–X5 clean coverage
  without process-level invocation.

## D4. bb.edn and README in scope (human decision)

- decision: README.md (Usage + Maturity sections) and the `bb.edn`
  `diff` task doc are updated to describe revision-range diffing.
- rationale: stale documented usage would contradict the delivered
  CLI; consistency claim "no document describes single-file diff usage
  as current" must hold after this task.

## D5. README Maturity limitation wording (this pass)

- decision: keep one named limitation in the Maturity section (task
  006 caveat: revision names resolved more than once per run may be
  inconsistent if a name moves mid-call); drop the old "end-to-end
  diffing is future work" claim.
- rationale: design permits keeping the task 006 caveat; a short,
  plain statement preserves accuracy without internal detail.

## D6. Documentation-only final slice (this pass)

- decision: Step 4 changes README.md and bb.edn only; no code or test
  files changed in this pass.
- rationale: slices 1–2 delivered the behaviour and tests; docs were
  the only remaining functional gap per design's Scope of change.

## D7. Repository discovery extracted to structdelta.git (follow-up pass)

- decision: the D1 revisit condition is met, so repository root
  discovery is now the public `structdelta.git/repo-root` (built on
  the private `run-git`); `structdelta.cli` calls it and no longer
  defines its own helper. D2's spawn-option duplication is thereby
  removed: one definition of `:continue true` and the GIT_CONFIG_*
  neutralisation remains, inside `run-git`.
- rationale: cli's repo-root was a near-sibling of the private
  `repo-or-error` and duplicated run-git's spawn options; extracting
  to structdelta.git resolves both follow-ups with one change instead
  of recording a deferral. Public (not private) so tests can stub it
  at the same seam via with-redefs, keeping the D3 test-seam
  decision intact.

## D8. Systura D-07/D-08 amended directly at close (this pass)

- decision: the stale present-tense CLI claims in the Systura model are
  fixed by amending D-07-cli-failure-reporting and D-08-babashka-fs to
  Revision 2 in place, rather than deferring to a later
  extract-task-decisions run.
- rationale: both defects are one-to-two-sentence factual corrections
  against code delivered by this task; deferral would knowingly leave
  the model stale at close with no new evidence to gain. Evidence
  sections cite this task's requirements as the revision trigger.

## D9. run takes an optional discovery-directory argument (review pass 4)

- decision: `structdelta.cli/run` gained a 4th parameter, dir, with a
  3-arity overload defaulting it to `(System/getProperty "user.dir")`.
  Tests call the 4-arity directly with fixture directories; the
  with-repo-root-seam macro, `*repo-root-seam-dir*`, and the volatile
  recorder were deleted. One test pins default-arity behaviour via a
  deterministic oracle: the 3-arity call is compared against an
  explicit call with user.dir injected, so it holds on any host
  regardless of where the suite runs.
  `success-uses-only-the-injected-repo-root` was deleted.
- rationale: direct injection is simpler and more robust than JVM-wide
  user.dir manipulation or with-redefs stubbing at the git seam; it
  removes ~50 lines of test-only machinery while keeping R2's cwd
  wiring pinned. `run` remains pure-ish: only `-main` uses the default.
