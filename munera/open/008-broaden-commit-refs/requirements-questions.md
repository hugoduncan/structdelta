# Requirements questions: 008 broaden accepted commit refs

Unanswered human choices found during the requirements review. Only a
human answers or checks these.

- [x] REQUIREMENTS_QUESTION: Compatibility exception: is removal of the dedicated abbreviated-SHA error message ("abbreviated commit SHAs are not accepted") acceptable, or must any script-facing compatibility be preserved? The requirements assume no compatibility promise exists (early stage); only the human can grant that waiver.
  Answer: Removal is OK. No script-facing compatibility needs to be preserved; the project is early-stage with no compatibility promise. R3/R7's removal of the dedicated abbreviated-SHA error stands as written.

- [x] REQUIREMENTS_QUESTION: The current `^[0-9a-f]{40}$` check rejects uppercase 40-hex SHAs, which git accepts. Broadening to rev-parse delegation will silently start accepting uppercase SHAs (per R6 "follow git"). Is accepting uppercase full SHAs intended?
  Answer: Yes. Accepting uppercase full 40-hex SHAs is intended; follow git's behaviour.

- [x] REQUIREMENTS_QUESTION: Accepting moving revisions like `HEAD` widens the mid-call name-movement window in `diff-revision-range` (it re-resolves each revision string at checkout time, per its documented caveat). The requirements exclude this caveat "unless the design shows broadened expressions make it materially worse". Does the human consent to accepting a wider race window as-is, or should resolve-once consistency become an acceptance criterion?
  Answer: The human consents to accepting the widened mid-call race window as-is. Resolve-once consistency is not an acceptance criterion for this task.

- [x] REQUIREMENTS_QUESTION: R1 lists `HEAD@...}` forms including date selectors (`HEAD@2 days ago}`), which depend on wall-clock time and reflog availability. Is accepting git's full reflog selector set intended (including the untested date forms, which tests would cover only via delegation), or is a narrower reflog obligation sufficient?
  Answer: The full git set is intended, including wall-clock-dependent date selectors. Acceptance rests on delegation: as long as git resolves those forms itself, structdelta accepts them and does not implement resolution.

- [x] REQUIREMENTS_QUESTION: `run-git` neutralises `GIT_CONFIG_GLOBAL`/`GIT_CONFIG_SYSTEM`, but repo-level config (e.g. `core.abbrev`) still applies to both the implementation and any git oracle used in tests. Is matching default-config or repo-config git the intended oracle environment, or should resolution ignore repo-level revision-related config too?
  Answer: The intended oracle environment is default-config git. Resolution and tests target default configuration; no extra neutralisation of repo-level revision-related config is required for this task.

- [x] REQUIREMENTS_QUESTION: Task 003's unpromoted candidate decision (munera/closed/003-shallow-revision-checkout/project-decisions.md) records strict revision validation. The requirements' Context says the restriction survives only in test names and error strings, which understates this record. May task 008 supersede that candidate decision without a human ruling on it?
  Answer: Yes. Task 008 may supersede task 003's unpromoted candidate decision; no separate human ruling is needed first.

- [x] REQUIREMENTS_QUESTION: R2 pins the success output at "a full 40-hex commit SHA", but git supports sha256 repositories where rev-parse returns a 64-hex SHA. Broadening will silently start accepting such repos. Should R2 generalise to "full-length hex SHA for the repository's hash algorithm" (follow git, consistent with the Q2 ruling on uppercase SHAs), or should sha256 repositories be explicitly excluded as unsupported (which then needs honest error handling)?
  Answer: Broaden to any full SHA size that git supports, e.g. 64-hex SHAs in sha256 repositories. R2 generalises to "full-length hex SHA for the repository's hash algorithm"; sha256 repositories are not excluded.

- [x] REQUIREMENTS_QUESTION: If resolution error messages pass through git's own diagnostics (an option left open by the Competing requirements section), those diagnostics are translated by locale. Should the resolution invocation pin C locale (consistent with existing practice in diff-revision-range), or is message-text stability excluded from acceptance beyond A3's "contains the input" rule?
  Answer: Tests may pin locale for stable expected text, but the production path must not pin locale; resolution follows the ambient environment. Message-text stability is therefore a test concern only, not an acceptance requirement on production behaviour.

- [x] REQUIREMENTS_QUESTION: Remote-tracking refs such as origin/main resolve locally with plain git rev-parse (no network access), but the exclusions bar "remote revision syntax" while R1 accepts whatever git resolves. Are remote-tracking refs accepted via delegation (and should the exclusion be narrowed to fetching/remote names only), or explicitly excluded as unresolvable input?
  Answer: Remote-tracking refs such as origin/main are accepted via delegation, consistent with the general ruling that all resolving behaviour matches what git itself does. The exclusion is narrowed to fetching from remotes and other operations that require network access; locally resolvable remote-tracking ref syntax stays in scope because git resolves it without touching the network.

- [ ] REQUIREMENTS_QUESTION: A1a's ambiguous-ref cases delegate outcome to git (R6), but warn-and-resolve vs hard-error precedence for name collisions has varied across git versions, and the test environment cannot pin the ambient git version. Is asserting "matches live git in the same test run" (the delegation pattern already used for reflog date forms under A1) sufficient for A1a, or must ambiguity acceptance be pinned to a specific expected outcome with skip-with-reason logic like the sha256 case in A1b?
  Answer: The delegation pattern is sufficient. Asserting "matches live git in the same test run" satisfies A1a; no pinning to a specific expected outcome and no skip-with-reason logic is needed for ambiguity cases.
