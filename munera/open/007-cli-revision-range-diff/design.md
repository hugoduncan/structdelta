# Design: Replace single-file CLI with revision-range diff

## Scope of change

Code files: `src/structdelta/cli.clj` is rewritten; tests in
`test/structdelta/cli_test.clj` are rewritten to match. No changes to
`structdelta.core`, `structdelta.git`, or the public library API. The
`:cli` alias in `deps.edn` keeps working unchanged (same `-main`).

Docs: per a human decision on this task's SCOPE_QUESTION, updating
`README.md` is in scope. Two README sections are revised:

- Usage section (lines 34–52; line 51 shows the old single-file
  invocation `clojure -M -m structdelta.cli before.clj after.clj`):
  documents revision-range diffing — two revision arguments
  `<before> <after>` (full SHA, tag, or branch name), discovery from
  the current working directory, one EDN form with `:files` on stdout,
  `structdelta: <msg>` + exit 1 on handled failure. Both documented
  invocations (`bb diff ...` and `clojure -M -m structdelta.cli ...`)
  change to revision arguments; the described output shape changes
  from `:added`/`:removed` maps to the `diff-revision-range` result.
- Maturity section (lines 19–26): currently says "`bb diff` compares
  two Clojure files" and "end-to-end diffing of two revisions is
  future work". Both statements become false once this task delivers
  revision-range diffing, so the section must be reworded to describe
  the CLI as diffing two git revisions and to drop the "future work"
  claim (the task 006 caveat about repeated revision resolution may be
  kept if a limitation is worth naming).

Revising both sections makes true the closing consistency claim in
Requirements coverage notes: after this task, no document in the
repository describes single-file diff usage as current.

`bb.edn`'s `diff` task doc also hard-codes the old signature, but no
human decision covers it; it is not updated by this task and is noted
as an open question below (the design's consistency requirement is met
by fixing README now and revisiting bb.edn separately).

The old single-file mode is removed, not kept: `read-source` and the
`compare-top-level-forms` require are deleted from the CLI namespace.

## Command structure

The three-part shape of the current CLI is preserved exactly:

- `(run args out err)` — pure-ish core: returns exit status 0 or 1,
  writes only to the supplied `out`/`err` ports, never throws for bad
  input. Tests keep calling this function with StringWriters.
- `(-main & args)` — unchanged skeleton: `(System/exit (run args
  *out* *err*))`.

### run's decision sequence

1. If `(not= 2 (count args))`, print the usage line and fail with 1:
   `structdelta: usage: structdelta <before> <after>` (usage message
   names the new two-revision signature; R4/X5).
2. Discover the repository root from the current working directory by
   running `git rev-parse --show-toplevel`. On non-zero exit, fail
   with a fixed message naming no repository found (R2/R4, X3):
   `structdelta: not inside a git repository`. Because discovery runs
   in the cwd, any subdirectory works.
3. Delegate unchanged: `(diff-revision-range repo before after)`.
   - On `{:error msg}`: print `structdelta: <msg>` to err, return 1.
     Bad-ref messages come straight from task 006's revision
     resolution, so X4 (stderr names the bad ref) is satisfied with no
     new code; the only message text used is whatever `resolve-revision`
     already returns verbatim.
   - On success: `(print-line! out (pr-str result))`, return 0 (R3).
     The empty-range case `{:files []}` prints as ordinary EDN; no
     special handling.

`fail!` and `print-line!` are kept as-is; only their callers change.

### Repository discovery helper

A new private helper in `structdelta.cli`, `(repo-root)`, runs
`git rev-parse --show-toplevel` and returns either a directory path
string or nil (no repo found). It never throws on a non-zero git exit;
a non-zero exit means "not inside a git repository".

The helper invokes git directly via `babashka.process/shell`, using
the same spawn options as `structdelta.git/run-git`:

- `{:out :string :err :string :continue true}` — captures stdout/stderr,
  does not throw on non-zero exit.
- `:env {"GIT_CONFIG_GLOBAL" "" "GIT_CONFIG_SYSTEM" ""}` — neutralises
  host git configuration so results are deterministic and independent
  of the caller's environment.
- No `:dir` option — discovery runs in the JVM's cwd, which is correct
  for R2 (any subdirectory works; the helper does not need to target
  a specific directory).

This duplicates the spawn options from `run-git` rather than reusing
it. The reason: `run-git` takes a `dir` argument and guards against
non-directory paths (irrelevant for discovery), and exposing it as a
public API would grow `structdelta.git`'s surface for a single CLI
consumer. If a second consumer appears, revisit extraction.

The never-throw guarantee required by R4 is satisfied structurally for
handled failure modes: `:continue true` prevents
`babashka.process/shell` from throwing on non-zero exit; the helper
treats any non-zero exit as "no repo" and returns nil; `run` maps that
to the fixed error message. If the `git` binary is absent, `shell`
throws an IOException (it does not return a result map). This falls
under R4's permitted unexpected-internal-error exception path — the
same assumption `structdelta.git/run-git` already makes — so no
explicit spawn-failure handling is added.

## Failure model

All handled failures (R4) flow through the same path: one
`structdelta: <msg>` line on stderr, empty stdout, exit 1, no throw.
This matches the current CLI's contract and requires no new machinery.
Unexpected internal errors are allowed to surface as exceptions
(R4), so no catch-all is added around `diff-revision-range`.

The "stdout stays empty on every failure path" property holds
structurally: nothing is printed to `out` until after
`diff-revision-range` has returned success (R3 print is the final
step).

## Testing design

Rewrite `cli_test.clj` around a fixture repository instead of temp
files. The existing `test/structdelta/git_fixtures.clj` already builds
git fixture repos for `git_test.clj`; reuse it (create a fixture repo,
make a commit on one branch and a change on another, resolve branch
names to refs).

New test cases mirror the acceptance examples through `(run ...)`:

- X1: two revisions in the fixture repo — status 0, stdout is one EDN
  form with `:files`, stderr empty.
- X2: same call with cwd set to a subdirectory of the fixture repo —
  byte-identical behaviour. Cwd control needs save/restore around each
  test (e.g. `(System/setProperty "user.dir" ...)` does not affect
  process cwd reliably; if the external `git` process inherits the JVM
  cwd, exercise this by running discovery from a temp dir created as a
  subdir — see open questions). If cwd manipulation proves unreliable
  in-process, cover X2 at a lower level: unit-test `(repo-root)` with
  cwd changed, or verify discovery against the fixture's own subpath.
- X3: run outside any repo (e.g. from a fresh temp dir) — status 1,
  one stderr line containing "not inside a git repository" (or final
  wording), stdout empty.
- X4: `structdelta main no-such-ref` — status 1, stderr matches
  `"revision not found: no-such-ref"` (the exact substring emitted by
  `structdelta.git/resolve-revision` for an unrecognised named ref),
  stdout empty. Use `(re-find #"revision not found: no-such-ref"
  err-output)` to pin the precise message. The claim "no new message
  text" is correct for the named-ref-not-found path; the abbreviated-SHA
  path emits a different message and is not exercised by this test case.
- X5: 0/1/3 args — status 1, stderr usage line names `<before> <after>`
  signature, stdout empty (existing test shape, updated message).

The suite must not depend on this project's own git repository state;
all repo-dependent cases use fixture repos only.

## Explicitly not in this design (out of scope, restated)

- No human-readable output; stdout is EDN only.
- No resolve-SHAs-once fix (task 006 caveat carries forward).
- No flags/options, no `--help`, no repo override argument.
- `compare-top-level-forms` remains library-only; the CLI no longer
  references it.

## Open questions (non-blocking)

1. Cwd for tests: whether JVM in-process cwd changes are sufficient to
   test X2/X3 through `run`, or whether X2/X3 need a process-level
   invocation (`bb`/`clojure -M`) or lower-level unit test of
   `(repo-root)`. To be settled during implementation; the acceptance
   examples do not dictate the mechanism.

   Design hint (recommendation, not a requirement): have the discovery
   helper take cwd as an explicit argument rather than reading it
   implicitly at git-spawn time, and let tests vary it directly — via
   injection for happy paths or `with-redefs` to simulate a non-repo.
   This would give X1–X5 a clean test seam without process-level
   invocation. The planner may adopt this or choose another approach
   to the same ambiguity.
2. Discovery helper placement: private to `structdelta.cli` (chosen)
   vs. a public function in `structdelta.git`. Chosen as CLI-private to
   keep the change minimal; reversible later.
3. README/bb.edn staleness — RESOLVED by human decision: README.md is
   in scope and must be updated (see Scope of change). The `bb.edn`
   `diff` task doc remains stale after this task; a follow-up should
   decide whether to update or defer it.

## Requirements coverage notes

- R1–R4, X1–X5 map to the CLI rewrite and test design above; none of
  them reference documentation artefacts. The README revision is an
  acceptance criterion by human decision (stale documented usage would
  contradict the delivered CLI), not by a numbered requirement: after
  this task, no document in the repository describes single-file diff
  usage as current.