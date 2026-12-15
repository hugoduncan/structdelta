# Design: Broaden accepted commit refs

## Summary

Replace the hand-written revision-matching logic inside
`structdelta.git/resolve-revision` with a single git plumbing call:

```
git rev-parse --verify <revision>^{commit} --
```

The revision string and the `^{commit}` peel are one argument; the
trailing `--` puts every later token outside option-parsing territory,
so input that looks like a git option (for example `--help`) is treated
as an unresolvable revision instead of as a git flag. Verified
empirically on this machine: with the trailing `--`, option-looking
strings produce git's "Needed a single revision" failure (exit 128),
not option parsing. On success, git prints the full-length commit SHA
(40-hex or 64-hex per the repository's hash algorithm); that value is
returned as `{:sha s}` unchanged. On any non-zero exit, resolve-revision
returns one-line `{:error msg}`.

This is the whole behavioural change. All existing type guards
(string revision, string repo-path, repository presence) stay exactly
as they are. The private regexes `full-sha-re` and
`abbreviated-sha-re`, the `resolve-tag-or-branch!` helper, and the
dedicated abbreviated-SHA error message are deleted — git decides what
resolves; structdelta does not.

## Concepts and ownership

1. **Revision resolution (changed)** — owns R1, R2, R3, R6.
   `resolve-revision` in `structdelta.git` keeps its public contract
   (`{:sha s}` / `{:error msg}`, never throws) but delegates validity
   entirely to `git rev-parse --verify ... --`. It runs through the
   existing private `run-git`, so spawn options, `:dir`, and environment
   neutralisation (`GIT_CONFIG_GLOBAL`/`GIT_CONFIG_SYSTEM`) are unchanged.

2. **Consumers (unchanged)** — own R5 by delegation.
   `checkout-revision`, `changed-files`, `structdelta.core/changed-files-between`,
   `structdelta.core/diff-revision-range`, and the CLI all resolve
   through `resolve-revision`; none of them sees the change except that
   previously-rejected inputs now succeed. No call-site edits are needed.

3. **Documentation and tests (updated)** — own R7, A5, A6.
   Doc strings in `git.clj` (`resolve-revision`, `checkout-revision`,
   `changed-files`) and `core.clj` (`changed-files-between`), README,
   and bb.edn task docs stop asserting the narrow syntax. Tests that
   encoded the old restriction (for example `abbreviated-sha-gives-error`)
   are replaced with acceptance tests per A1–A4, run against real
   fixture repositories on both runtimes.

## Algorithm

`resolve-revision`, after the existing guards:

```
success? = run-git repo-path "rev-parse" "--verify" (str revision "^commit}") "--"
           is exit 0
on success: {:sha (:out r)}    ; trimmed full SHA from git
on failure: {:error ...}       ; one line, names the input
```

Notes on the pieces:

- **Single call.** One rev-parse replaces the current show-ref/rev-parse/
  cat-file sequences. The `--verify` mode accepts exactly one revision
  and requires it to name a single object; the `^{commit}` peel enforces
  the commit-only rule of R3 (a tag pointing at a tree fails, per git).
- **Trailing `--`.** After `--`, git takes remaining arguments as
  revisions only. Option-looking inputs therefore fail as unresolvable
  revisions with one error naming the input (A3), and no grammar
  parsing or hand-rolled validation is involved. The trailing form is
  used because plain `git rev-parse -- <rev>` echoes the `--` as a
  revision token (verified empirically, recorded in requirements).
- **Output.** On success git prints only the SHA on stdout; `run-git`
  already trims it. stderr is ignored on success — this is what makes
  partial ambiguity "accept silently" per the Failure semantics section
  of the requirements (R6): where git warns and resolves, structdelta
  returns just `{:sha s}`.
- **Error message.** On failure: `"cannot resolve revision: <revision>"`
  (wording may tighten during implementation; the fixed parts are that
  it is one line and contains the input verbatim). Git's own stderr is
  not passed through. This chooses the summarising-message option of
  the Competing requirements trade-off: git diagnostics for bad refs
  are cryptic ("Needed a single revision", "ambiguous argument") and
  locale-dependent, and surfacing them would need extra reduction logic
  to honour the one-line contract (D-07). A stable message that names
  the input satisfies R3 and A3 with no locale or multi-line concerns.

## What is removed

- `full-sha-re`, `abbreviated-sha-re` regexes.
- `resolve-tag-or-branch!` and both `show-ref` lookups (git resolves
  branch, tag, qualified refs, remote-tracking refs itself).
- The dedicated "abbreviated commit SHAs are not accepted" error path.
  Per the human waiver in requirements-questions.md, no compatibility
  is preserved; task 003's unpromoted candidate decision recording
  strict revision validation is superseded (see project-decisions.md).

## Guards kept unchanged

- `repo-path` must be a string (`repo-path-error`).
- Revision must be a string.
- Repository presence check (`repo-or-error`) in each public entry
  point, as today. Non-string inputs never reach the git call; nothing
  throws.

## Test strategy (maps to acceptance criteria)

- Fixture-based equivalence tests: for each representative class
  (abbreviated SHA, `HEAD`, `HEAD~1`, `main~1`, `v1.0^{}`, qualified
  ref, numeric reflog entries `HEAD@0}`/`HEAD@1}`), assert structdelta's
  result equals live `git rev-parse <rev>^{commit}` output in the same
  fixture (A1, A2).
- Ambiguity: fixture constructs an explicit collision; expected outcome
  is taken from live git in the same test run (A1a; see noted ambiguity
  below on the final pinning form).
- Ruled classes: uppercase full SHA equals lowercase result; sha256
  fixture with skip-with-reason when the runtime git lacks
  `--object-format=sha256`; remote-tracking ref equals its target in a
  fixture with a configured remote (A1b).
- CLI end-to-end: broadened forms produce exit 0 and identical diff;
  unresolvable revision produces one stderr line prefixed `structdelta:`,
  empty stdout, exit 1; option-looking inputs fail the same way (A2, A3).
- Guard regressions unchanged (A4); text sweep removes all assertions
  of the old restriction (A5); full suite green on JVM and bb (A6).

## Noted but not blocking

- **A1a pinning form.** The last requirements question (whether "match
  live git in the same test run" is sufficient for ambiguity, versus
  skip-with-reason pinning) is still unanswered by the human. The design
  does not depend on the answer: the implementation delegates entirely
  to git either way; only the assertion style of one test class may
  differ. Implementation will default to the delegation pattern (match
  live git in the same run) and can be switched if the ruling says so.
- **Error wording is deliberately loose here.** "cannot resolve
  revision: <input>" meets R3/A3 as written; the exact phrasing is a
  task-internal detail fixed during implementation, since tests pin it.
- **`diff-revision-range` re-resolves per call** (existing behaviour).
  The widened race window is accepted by human ruling (Q3); no
  resolve-once consistency work happens here.
