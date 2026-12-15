# Requirements: Broaden accepted commit refs

## Purpose

Accept, as the revision arguments of structdelta's library functions
and CLI, any revision string that git itself would normally accept
(rev-parse syntax). Today `structdelta.git/resolve-revision` accepts
only full 40-hex SHAs, tag names, and branch names; it rejects
abbreviated SHAs and expressions such as `HEAD`, `main~1`, `v1.0^2`,
or `HEAD@{2 days ago}` with an error. This task removes that
limitation so users can pass the same revision strings they would use
on the git command line.

## Context

- `resolve-revision` (task 003) is the single resolution point used by
  `changed-files`, `checkout-revision`, and hence
  `structdelta.core/changed-files-between` and
  `diff-revision-range`, and by the CLI (`structdelta <before>
  <after>`).
- The current restriction was a deliberate early-stage decision:
  hand-written tag/branch lookup via `show-ref` plus full-SHA checks,
  with abbreviated SHAs rejected by a dedicated error message. It is
  recorded in test names, error strings, and an unpromoted candidate
  decision (task 003's project-decisions.md); it was not promoted to
  a Systura model decision. Task 008 supersedes that candidate
  decision per the human ruling recorded in
  requirements-questions.md; no project requirement mandates the
  restriction. R-01 governs comparing revisions, but says nothing about
  which revision strings are accepted, so it neither requires nor
  forbids the broadened syntax.
- The downstream consumers already work purely in resolved full SHAs,
  so broadening resolution does not change their contracts.

## Requirements

- R1. Any revision string that `git rev-parse` resolves to a commit
  object is accepted by `resolve-revision`, including at minimum:
  - full and abbreviated commit SHAs;
  - `HEAD` and `HEAD~n`, `HEAD@{...}` forms;
  - branch and tag names, including fully qualified ones
    (`refs/heads/main`, `refs/tags/v1.0`);
  - revision expressions with `~`, `^`, and `^{commit}` peels;
  - remote-tracking refs such as `origin/main` (git resolves them
    locally, no network involved).
- R2. Resolution still returns a full-length hex commit SHA for the
  repository's hash algorithm on success (40-hex by default, 64-hex in
  sha256 repositories), so all downstream behaviour (checkout,
  diff-tree, line ranges) is unchanged.
- R3. A revision that git cannot resolve, or that resolves to a
  non-commit object (e.g. a tag pointing at a tree — currently
  rejected by the `^{commit}` peel), returns `{:error msg}`; the error
  reporting contract is D-07's and the Failure semantics section below,
  not R2. The message identifies the offending
  input and must not be misleading;
  a dedicated error for one specific rejected class (the current
  "abbreviated SHAs" message) is no longer applicable.
- R4. All existing guard behaviour is preserved: non-string arguments
  are rejected with an error, `repo-path` must be a string, and
  resolution never throws.
- R5. The broadened acceptance applies uniformly across every public
  entry point that takes revisions (`resolve-revision`,
  `checkout-revision`, `changed-files`, `changed-files-between`,
  `diff-revision-range`, and the CLI), because they all delegate to
  `resolve-revision`. No per-call-site behaviour changes are expected,
  but note some consumers (e.g. `diff-revision-range`) resolve a
  revision string more than once per call; that is existing behaviour,
  not a new resolution path.
- R6. Ambiguity follows git: when a revision string is ambiguous to
  git (e.g. it names both a tag and something else), behaviour matches
  what git would do; structdelta does not add its own disambiguation
  policy. This also pins peel semantics: the `^{commit}` commit-peel
  used by resolution behaves as git's rev-parse defines it, with no
  structdelta-specific constraint on intermediate peel targets.
- R7. Existing documentation and code text that describe the narrow
  syntax is updated to match. This includes library doc strings
  (`resolve-revision`, `checkout-revision`, `changed-files` in git.clj;
  `changed-files-between` in core.clj), README, bb.edn task docs, all
  tests, and error strings. Any text asserting the old restriction is
  retired or replaced.

## Explicit exclusions (separate work)

- Working-tree comparison (`revision` vs working tree): out of scope;
  belongs to a later task per R-01.
- Accepting non-commit objects (blobs, trees, annotated-tag objects)
  as first-class outputs: out of scope. The single acceptance rule for
  object kind is: success means `git rev-parse --verify <rev>^{commit}`
  succeeds and yields a full-length commit SHA; anything else fails per
  R3. Whether `^{}` peel targets are constrained is a design question
  under R3's "not misleading" rule.
- Revision strings that git would parse as command-line options (e.g.
  `--help`, `--upload-pack=...`): treated as unresolvable input, with
  one error naming the input. Handling must keep option-looking inputs
  from being parsed as git options without grammar parsing or
  hand-rolled validation, so the "no hand-rolled validation" rule
  below still holds. The `--verify` form of rev-parse (single-revision
  mode, with the revision placed after a trailing `--`) achieves this:
  git rejects option-looking strings as revisions rather than treating
  them as its own options. (Note: plain `git rev-parse -- <rev>` does
  not work — `--` before the argument is echoed as a revision token;
  verified empirically.)
- Fetching from remotes or any operation needing network access, and
  remote names used to fetch (`git fetch origin main`): the tool
  operates on local repositories only (unchanged). Remote-tracking
  refs such as `origin/main` are accepted when git resolves them
  locally (no network involved), per R1.
- The mid-call name-movement consistency caveat documented in
  `diff-revision-range`: out of scope, unconditionally — the human
  consented to accepting the widened race window as-is (Q3 ruling in
  requirements-questions.md); resolve-once consistency is not an
  acceptance criterion.

## Failure semantics

Two kinds of handled failure exist, distinguished only by their cause;
both share the same reporting path:

- Failures of the user's input: the revision string does not exist or
  is ambiguous to git (R3), or an argument has a bad type / is not a
  repository (R4).
- Both are reported as `{:error msg}` in the library and one CLI error
  line with exit 1; handled failures never surface as exceptions, per
  D-07 (`systura/decisions/structdelta/decisions/D-07-cli-failure-reporting.md`,
  Revision 2), under which unexpected internal errors may still throw.
  The tool does not retry.
- Unresolvable input is a user-input failure: report it, do not guess
  or fall back to another interpretation of the string.
- One-line contract: every resolution error is a single message that
  fits D-07's exactly-one-stderr-line rule. If a design option passes
  git diagnostics through (see Competing requirements), those
  diagnostics must be reduced or formatted to one line by the time
  they reach `{:error msg}` / the CLI; multi-line git stderr is never
  surfaced verbatim.
- Partial ambiguity (git warns but resolves): accept what git
  resolves; structdelta does not surface git warnings. This is a
  specified behaviour, not a tolerance invented for robustness.

## Failure handling

- Inputs needing defensive checks: none new beyond existing guards
  (string types, repository presence). Revision-string validity itself
  is delegated to git — structdelta must not hand-roll validation that
  could diverge from git's grammar. This avoids duplicating git's
  rev-parse rules in code.
- Errors passed up: all resolution and checkout errors propagate to
  the caller / CLI as today. No internal swallowing of revision errors.

## Domain, range, cardinality, depth

- Inputs: fixed arity — one revision string in `resolve-revision` and
  `checkout-revision`, two in the comparison functions, exactly two on
  the CLI. Type: string; syntactic domain = whatever `git rev-parse`
  accepts within a local repository. Depth: shallow strings; no nesting.
- Outputs: unchanged shapes — `{:sha s}` / `{:files [...]}` /
  `{:error msg}`; EDN-serialisable. Success or error, exactly one per
  call (cardinality as today). Nothing needs streaming; collections
  are fully realised (existing behaviour).

## Acceptance criteria

- A1. For each representative class in R1 (abbreviated SHA, `HEAD`,
  `HEAD~1`, `main~1`, tag with peel `v1.0^{}`, qualified ref,
  reflog selector), resolution returns the same full SHA that
  `git rev-parse <rev>^{commit}` returns in the test fixture
  repository. The reflog class is exercised with numeric-entry forms
  (`HEAD@0}`, `HEAD@1}`) against a fixture with at least two reflog
  entries for HEAD; wall-clock date selectors are not asserted as fixed
  strings — where used, they are compared only against live git output
  in the same test run. Verifies R1, R2.
- A1a. For each ambiguous revision string that the fixture repository
  constructs explicitly (e.g. a tag and a ref whose names collide so
  git warns or applies its own precedence), the outcome matches what
  git does: where git resolves, resolution succeeds and git's warning
  stream is not surfaced (the result map carries only `{:sha s}`);
  where git fails, one `{:error msg}` naming the input is returned.
  Acceptance never depends on accidental ambiguity in ambient state.
  Verifies R6.
- A1b. Ruled classes are covered: an uppercase full SHA resolves to
  the same commit as its lowercase form (Q2 ruling), and hash-size
  handling is checked against a sha256 fixture where the runtime's git
  supports `--object-format=sha256` (Q7 ruling; skipped with reason
  otherwise). Remote-tracking refs resolve to the same commit as their
  target in a fixture with a configured remote, per the remote-tracking
  ruling. Verifies R1, R2, R6.
- A2. Passing any of these forms to `changed-files-between` and
  `diff-revision-range`, and to the CLI arguments, succeeds and
  produces results identical to passing the equivalent full SHA. At the
  CLI, success is one diff on stdout with exit 0; end-to-end D-07
  failure behaviour (one stderr line prefixed `structdelta:`, empty
  stdout, exit 1) is asserted for an unresolvable revision. Verifies
  R5.
- A3. An unresolvable string (e.g. `no-such-ref`) yields one
  `{:error msg}` containing the input; no throw. Option-looking inputs
  (e.g. `--help`, `--upload-pack=...`) are also reported as unresolvable
  in this way, not parsed as git options. Verifies R3, R4.
- A4. Non-string revision or repo-path arguments still yield errors
  and never throw (regression of existing guards), and a `repo-path`
  that is not a repository yields one error naming the input, per D-07
  at the CLI. Verifies R4.
- A5. No test, doc string, or user-facing text asserts that abbreviated
  SHAs or `HEAD` forms are rejected; README/bb.edn describe the broadened
  acceptance. Verifies R7.
- A6. All existing tests pass under both JVM Clojure and Babashka,
  after replacing the assertions that encoded the old restriction
  (e.g. `abbreviated-sha-gives-error`). Verifies R7 plus the project
  dual-runtime constraint.

## Constraints from the wider project

- Dual runtime (JVM + bb): any resolution change must work under both;
  the solution is git-delegation based, so this is naturally satisfied,
  but A6 enforces it.
- Result-map error convention (`{:error msg}`, never throw) — constrains
  R3/R4 wording and tests.
- Plumbing-first convention: PD-01 of task 005 is an unpromoted
  candidate decision, not a wider-project constraint; it is cited here
  only because using `rev-parse` as the resolver happens to align with
  its plumbing-first intent. No project requirement mandates it.
- Simplified technical English style applies to updated docs.

## Maturity and criticality

structdelta is early-stage (README: "Early stage"). Failure modes are
soft: a wrong or misleading revision error costs the user one failed
command; nothing destructive depends on structdelta. Consequence:
prefer matching git's behaviour exactly over adding safety layers.
The main quality risk is a resolution result that silently disagrees
with what the user saw in `git rev-parse`; A1's equivalence checks
against actual git output guard this.

## Competing requirements / trade-offs

- R3 (clear error) vs R6 (follow git): when git's own diagnostic for a
  bad ref is cryptic (e.g. "ambiguous argument"), wrapping it verbatim
  may be unclear; the design must choose between passing git's stderr
  through and a summarising message. Trade-off noted for design; both
  satisfy R3 as long as the offending input appears in the message.
  If git's diagnostics pass through, they are translated by locale;
  tests that pin expected text may pin C locale, but the production
  path does not pin locale — it follows the ambient environment.
  Message-text stability is a test concern only, not an acceptance
  requirement on production behaviour.
- Keeping the dedicated abbreviated-SHA error removed (R3/R7) vs.
  users' existing scripts matching that message: no compatibility
  promise exists (early stage), so removal wins.

## Complexity notes

- Inherent: git's revision grammar is large; delegating to git keeps
  the tool's complexity flat instead of duplicating the grammar.
- Incidental risk: `run-git`'s output trimming and env neutralisation
  interact with every new resolution path; tests must exercise real
  repos, not mocks (project convention).

## Review coverage statement

- Normal operation: R1–R5, A1–A2 cover the accepted-input space by
  class rather than by enumeration, because the grammar is git's;
  ruled classes (uppercase SHA, sha256 hash size, remote-tracking refs)
  are covered by A1b.
- Lifecycle: none required — this changes no stateful lifecycle; each
  call remains independent and read-only.
- Adverse conditions: unresolvable input (R3), ambiguity (R6), bad
  types (R4) each have specified behaviour; git warnings are explicitly
  covered as "accept, do not surface".
- Failure traceability: R3/R4 trace to D-07 (CLI failure reporting) and
  the project's never-throw error convention; R1 traces to R-01
  (revision comparison).