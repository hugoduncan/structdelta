# Design: Move changed-lines querying to the git module

## Summary

Move `changed-lines-result` out of `structdelta.core` into
`structdelta.git` as a new public function `changed-lines-by-sha`, built on
the private `run-git` helper that already owns spawn options and environment
hygiene. The core's single caller, `analyse-non-clojure-entry`, calls the new
function instead. Parsing logic (hunk-header regex, benign mode-change
branching, binary-marker check) moves verbatim; only the invocation layer
changes. Behaviour of `diff-revision-range` is unchanged (R2): same parsed
`:lines`/`:error` values for the same inputs.

## D1 — Public shape: `changed-lines-by-sha`

New public function in `structdelta.git`:

```clj
(changed-lines-by-sha repo-path sha-a sha-b path)
;; -> {:lines [{:old-start n :old-count n :new-start n :new-count n} ...]}
;;    or {:error msg}   — never throws
```

- **Name**: `changed-lines-by-sha` mirrors the existing
  `changed-files-by-sha` convention in the same namespace: "take two
  already-resolved SHAs, skip re-resolution". The requirements' domain and
  range names exactly this input shape ("two already-resolved commit SHAs"),
  so the public contract takes SHAs, not revisions — no resolution logic
  moves with the code.
- **Parameters**: `repo-path`, `sha-a`, `sha-b`, `path` — same order and
  types as today's private function; `path` is the repo-controlled path
  string (callers pass the rename's `:to` path for renames, unchanged). The
  `:(literal)` prefixing stays inside the function, so callers cannot forget
  it (D15 memory travels with the code).
- **Result map**: `{:lines [...]}` / `{:error msg}`, keys and record fields
  unchanged (`:old-start :old-count :new-start :new-count`, omitted counts
  defaulting to 1). The consumer in core destructures exactly these.
- **Never throws**: a top-level `try/catch Exception` is kept, returning
  `{:error msg}` with the message trimmed and newline-collapsed (same
  one-line guarantee as R4).

## D2 — Reuse `run-git`; no visibility change needed

The moved code calls `structdelta.git/run-git` directly. Because the new
function lives in the same namespace, `run-git` stays private — no exposure
or restructuring of shipped code (the R3-vs-stability trade-off resolves in
favour of reuse with zero interface churn).

What reuse buys and what it changes:

- **Spawn options/env**: `run-git` already supplies the exact env map
  (`GIT_CONFIG_GLOBAL`/`GIT_CONFIG_SYSTEM` cleared, `LC_ALL=C`,
  `LC_MESSAGES=C`) and `:continue true`. The C-locale rule (D24 memory) is
  satisfied by reuse, with no separate mechanism (requirements' explicit
  ruling). After the move, `src/` contains exactly one construction of git
  spawn options (AC5); core loses its `babashka.process` require entirely.
- **Output trimming**: `run-git` trims `:out`/`:err`. Today's direct caller
  does not trim, but its raw stdout never leaves the function; hunk parsing
  is line-wise regex over `str/split-lines`, so leading/trailing trimming
  cannot change parsed results. Permitted under R2's internal-only clause;
  no divergence record needed.
- **NUL-byte and missing-directory guards**: `run-git` answers these with a
  synthetic `{exit 128}` result instead of letting `process/shell` throw.
  This strictly widens the never-throws guarantee without changing any
  success-path output.
- **Error-text drift** (R4 permits, shape preserved): a git failure now
  reads `git diff failed for <pr-str path>: <one-line err>` exactly as
  today, but environment-level failures (e.g. missing repo directory) can
  carry `run-git`'s wording ("not a directory: …"). Still one line, still
  correctly shaped; no test pins the old text at that boundary.

## D3 — Parsing moves verbatim; `one-line` gets a local copy

The hunk-header regex, `benign-mode-re`, binary-marker check, and the
benign/no-hunk/error branching order move unchanged into
`changed-lines-by-sha`. These are pure functions of git output text; moving
them is transcription, not redesign.

Error-message trimming/collapsing needs core's private `one-line` helper.
Two copies across namespaces would re-create a small duplication of the same
kind this task removes. Decision: define a private `one-line` in
`structdelta.git` and have core keep its own (core's is still used by
`parse-root`, `analyse-clojure-entry`). The existing comment in core already
accepts this exact idiom ("Mirrors git.clj's inline idiom; D4 accepts this
small duplication") — the acceptance criterion AC5 targets *spawn-options
and environment hygiene* duplication in production code, not a two-line
string utility. A shared util namespace would be heavier churn than the
duplication it removes.

## D4 — Core changes: call site only

`analyse-non-clojure-entry` calls `(git/changed-lines-by-sha repo-path
sha-a sha-b (entry-new-path entry))`. Its contract is unchanged: renames are
still diffed against the `:to` path (`entry-new-path` stays in core; the
caller decides *which* path to ask about, git module only asks how). The
`:lines`/`:error` mapping into the entry is unchanged.

Removed from core: `changed-lines-result`, `benign-mode-re`, and the
`babashka.process` require. No other core behaviour moves — file classification,
checkout lifecycle, and delta-report assembly stay exactly as they are (out of
scope per requirements).

## D5 — Tests move to `git_test.clj`; coverage does not shrink

The forced-failure tests currently in `core_test.clj` use `with-redefs` on
`babashka.process/shell` and reference the private var. All of them migrate:

1. **Move** the git-diff-failure test, the newline-in-path one-line error
   test (now calling `git/changed-lines-by-sha`), and the mode-change /
   empty-file-add-delete edge-case coverage into `git_test.clj`, using the
   `fx/with-git-diff-shim` fixture, extended per TD-07: it rebinds
   `babashka.process/shell` by content match (unchanged), and each matched
   call is now recorded as `{:opts opts-map :argv argv-rest}` in
   `*git-diff-shim-calls*`, so path-sensitive tests can force failures for
   a specific pathspec and count matches per path. The newline-in-path test
   reads argv from the recording to fire conditionally and asserts fired
   exactly 1; R5b likewise keys on the recorded argv. Every forced-failure
   test asserts its shim fired — no vacuous passes (R5).
2. **Add** the two named cases R5 requires at the new home:
   - R5a: a mode change *combined with content changes* reports real line
     ranges (not `{:lines []}`, not an error) — pins that the benign-mode
     branch does not swallow mixed diffs.
   - R5b: a filename containing pathspec metacharacters (`*`, `?`) or
     starting with `:` is matched literally and returns only that file's
     ranges (pins D15 `:(literal)` handling at unit level).
3. **Retain** the C-locale pin test (`...git-diff-runs-in-c-locale-succeeds`)
   where it is: it drives the public `diff-revision-range` entry point and
   stays green via `run-git`'s env map (requirements' explicit ruling — its
   deletion would drop the D24 governing-decision fix). No new env-contents
   unit test (that would test `run-git`, not this task).
4. Behaviour-level tests for changed-line edge cases (binary error, mode-only
   change, empty add/delete) remain covered through the public
   `diff-revision-range` entry point in core tests and/or at the new home;
   the union of both files' coverage is a superset of today's (AC2/AC3).

Both suites must pass under `clj -M:test` and `bb test` unchanged in code,
plus `bb fmt check` and `bb lint` (AC4).

## Alternatives considered

- **Expose `run-git` or generalize it into a public invocation API**: more
  churn to shipped, tested code for no consumer need; R2 keeps stability of
  the helper as the stronger requirement. Rejected — same-namespace use needs
  no exposure.
- **Keep a private `changed-lines-result` in core delegating to git**: fails
  AC1's spirit (capability provided by `structdelta.git`, single caller
  indirection) and keeps core holding git-invocation-adjacent code. Rejected.
- **Name the function `changed-lines`**: implies revision inputs like
  `changed-files`; the SHAs-only contract makes `changed-lines-by-sha` the
  honest name, consistent with `changed-files-by-sha`.

## Decisions recorded (for task-decisions.md)

- **TD-03 (design)**: public shape is `changed-lines-by-sha(repo-path
  sha-a sha-b path)` — SHAs-only inputs mirroring `changed-files-by-sha`;
  result map unchanged.
- **TD-04 (design)**: reuse private `run-git` in-namespace; no visibility
  change; trimming and guard widening accepted as internal-only differences
  under R2's clause.
- **TD-05 (design)**: error-message utility duplicated (`one-line`) rather
  than introducing a shared util namespace; AC5 scopes duplication to spawn
  options and environment hygiene.
- **TD-06 (design)**: no `repo-or-error` pre-check added to the new function;
  current behaviour is that git failure surfaces per-file as `{:error msg}`
  without a repository-existence probe, and adding one would change error
  text at a boundary R4 does not require changing.

## Open questions (noted, non-blocking)

- Whether a future batch/whole-repo query (explicitly out of scope) wants
  revisions instead of SHAs; if so it can wrap `resolve-pair` + this
  function without renaming anything here.