# Design: Shallow checkout of a repository revision

## Summary

Add one library function, `structdelta.git/checkout-revision`, that
checks out a single committed revision from a local git repository into
a caller-supplied directory. The checkout is shallow (depth 1). The
function returns `{:path <dir> :sha <full-sha>}` on success or
`{:error <msg>}` on failure, following the existing error-value
convention in `structdelta.core`.

The implementation shells out to the git CLI via `babashka.process`.
It is built into Babashka; for the Clojure CLI it is added as a Maven
dependency, `babashka/process {:mvn/version "0.6.26"}` (R8). No git
library is added.

## Interface

```clojure
(structdelta.git/checkout-revision repo-path revision checkout-dir)
;; Returns {:path s :sha s} on success.
;; Returns {:error msg} on failure. Never throws for expected errors.
;;
;; repo-path    — path to a local git repository directory
;; revision     — commit SHA (full 40 hex characters), tag name, or branch name
;; checkout-dir — destination directory; created if absent (with
;;                parents); must not be inside repo-path; must not
;;                already exist and be non-empty
```

The function is total for all expected failure modes. Unexpected
runtime failures (e.g. git binary missing) propagate as exceptions;
these are not "clear error" cases per R7.

## Algorithm

1. **Validate source repo.** Run `git rev-parse --git-dir` in
   `repo-path`. If exit ≠ 0, return
   `{:error "<repo-path>: not a git repository"}`.

2. **Resolve revision to full commit SHA.** In `repo-path`:
   - If `revision` matches `^[0-9a-f]{40}$`: run
     `git cat-file -e <sha>^{commit}`. Exit ≠ 0 → error "revision not
     found".
   - Else if `revision` matches `^[0-9a-f]{7,39}$`: return error
     "abbreviated commit SHAs are not accepted; provide the full
     40-character SHA" (R7). This prevents abbreviated SHAs from
     falling through to tag/branch checks and producing a misleading
     "revision not found" error.
   - Else: run `git show-ref --verify --quiet refs/tags/<revision>`;
     if exit = 0, it is a tag. Otherwise run
     `git show-ref --verify --quiet refs/heads/<revision>`; if exit =
     0, it is a branch. If neither resolves, return error "revision not
     found". Then resolve via `git rev-parse <ref>^{commit}` to get the
     full SHA.
   - The resolved SHA is used for both the fetch and the `:sha` return
     value (R5).

3. **Validate checkout directory.**
   - Compute canonical paths of both `repo-path` and `checkout-dir`.
   - If `checkout-dir` canonical path equals `repo-path` canonical path,
     or starts with `repo-path` canonical path + separator, return error
     "checkout directory must not be inside the source repository"
     (R2, R7). The equality check prevents initializing a git repo on
     top of the source repo itself.
   - If `checkout-dir` exists and is non-empty, return error "checkout
     directory already exists and is not empty" (R2, R7).
   - Create `checkout-dir` including missing parents via
     `.mkdirs`. If creation fails, return the IO error message.

4. **Initialize checkout repo.** Run `git init -q` in `checkout-dir`.

5. **Shallow fetch.** Run
   `git fetch --depth 1 file://<canonical-repo-path> <resolved-sha>`
   in `checkout-dir`. Exit ≠ 0 → return error including git's stderr.

6. **Checkout.** Run `git checkout -q FETCH_HEAD` in `checkout-dir`.
   Exit ≠ 0 → return error including git's stderr.

7. **Return** `{:path <checkout-dir> :sha <resolved-sha>}`.

### Why init + fetch-from-path instead of clone

`git clone --depth 1` checks out the default branch first, then needs a
second fetch and checkout for non-tip revisions. It also leaves an
`origin` remote in the result. The init + fetch-from-path approach:

- Works uniformly for all three revision forms (verified by spike).
- Leaves no remote configuration in the checkout.
- Produces a detached HEAD at exactly one commit (AC2: count = 1).
- Does not modify the source repository (R6, verified by spike).

Local `file://` transport allows fetching arbitrary SHAs without server
configuration (`uploadpack.allowReachableSHA1InWant` is not needed for
local clones/fetches; verified by spike).

## Process execution

A private helper runs git commands via `babashka.process/shell`:

```clojure
(require '[babashka.process :as process])

(defn- run-git
  "Run git with args in dir. Returns {:exit n :out s :err s}.
  Never throws for non-zero git exits."
  [dir & args]
  (let [{:keys [exit out err]}
        (apply process/shell
               {:dir dir :out :string :err :string :continue true}
               "git" args)]
    {:exit exit :out (str/trim out) :err (str/trim err)}))
```

`:continue true` is required: without it, `shell` throws an
`ExceptionInfo` on any non-zero exit (verified by spike). With it, the
exit code and captured streams are returned as data, which the
error-value convention (D2) needs. Verified identical behavior under
both Clojure CLI (with `babashka/process` 0.6.26 from Maven) and
Babashka (built-in), including exit codes and stderr capture for
failure cases.

Dependencies: add `babashka/process {:mvn/version "0.6.26"}` to
`deps.edn`. Babashka already provides it; no `bb.edn` change needed.

## Design decisions

### D1. Namespace `structdelta.git`, function `checkout-revision`

The namespace names the domain (git), not the operation. This leaves
room for future git-related functions without renaming. The function
name describes what it does: check out a revision. Alternative
considered: `structdelta.checkout` — rejected because "checkout" is
ambiguous (could mean version control checkout or UI checkout) and
doesn't suggest the git domain.

### D2. Error values, not exceptions, for expected failures

Consistent with `structdelta.core` convention (task 001 D2): failures
are `{:error msg}` maps, keeping the function total and simplifying
caller discrimination. The consumer task checks `(find result :error)`
before using `:path`/`:sha`. Unexpected runtime errors (missing git
binary, OS-level IO failure during mkdirs) propagate as exceptions;
these are infrastructure failures, not user-facing error cases per R7.

Alternative considered: throw `ex-info` with structured data. Rejected:
breaks consistency with existing codebase and forces every caller into
try/catch for expected cases.

### D3. Strict revision validation via show-ref + regex

R1 excludes HEAD and relative specifiers (`main~1`). `git rev-parse` is
too lenient: `refs/heads/master~1` resolves (verified by spike). Using
`show-ref --verify --quiet` against explicit ref namespaces plus a 40-hex
regex for SHAs naturally rejects HEAD, `~1`, and other excluded forms
without special-casing. This matches R1's "exactly three forms" precisely.

Abbreviated commit SHAs (7–39 hex characters) are explicitly rejected
with a dedicated error message rather than falling through to the
tag/branch checks. Without this guard, an abbreviated SHA would fail
both `show-ref` lookups and produce a misleading "revision not found"
error. The explicit rejection satisfies R7's requirement that errors say
which case failed.

Alternative considered: lenient (pass anything to rev-parse). Rejected:
accepts excluded forms silently, violating the terminology contract.

### D4. Resolve SHA in source repo before fetching

Resolving the revision to a full commit SHA in the source repository
(step 2) serves two purposes: (a) provides `:sha` for R5 without a
second lookup after checkout, and (b) eliminates ambiguity between tag
names, branch names, and SHAs at fetch time. The fetch always uses the
resolved SHA, which is unambiguous.

Alternative considered: fetch by original specifier directly. Rejected:
works but requires a separate `rev-parse` in the checkout to get `:sha`,
adding a step and a failure mode.

### D5. Canonical-path prefix check for inside-repo detection

`.getCanonicalPath` resolves symlinks and normalizes `..`, giving a
reliable containment test. A simple string prefix on raw paths would
fail with symlinks or relative paths. The check rejects both exact
equality (`checkout-dir == repo-path`) and strict containment (prefix +
separator), preventing false matches on sibling directories with shared
prefixes (e.g. `/repo` vs `/repo-other`). Verified by spike on macOS
where `/tmp` is a symlink to `/private/tmp`.

### D6. No remote left in checkout directory

The init + fetch-from-path approach does not add a named remote. The
checkout has no `origin`, no tracking branches, and a detached HEAD.
This keeps the result minimal and avoids surprising the consumer task.
Alternative considered: `git clone` — rejected because it adds an origin
remote and checks out the default branch unnecessarily.

### D7. Tests build real fixture repos in temp directories

Per the testing-without-mocks convention stated in requirements: tests
create real git repositories using the same `run-git` helper (or direct
`babashka.process/shell` calls), commit files, create tags/branches,
then call `checkout-revision`. No mocks of git. Each test uses a fresh
temp directory tree cleaned up after. This exercises the actual git CLI
and catches runtime-specific issues.

## Coverage of acceptance criteria

| Criterion | Covered by |
|---|---|
| AC1 (R3): files match committed state at older commit | Algorithm steps 4–6: shallow fetch + checkout FETCH_HEAD produces exact tree at that commit. Tested with two-commit fixture repo. |
| AC2 (R4): `rev-list --count HEAD` = 1 | `--depth 1` fetch guarantees single-commit history. Verified by spike. Test asserts count directly. |
| AC3 (R5): return map has `:path` and `:sha`; path is a git repo; HEAD equals SHA; tag/branch resolve to same SHA as commit | Step 2 resolves all forms to full SHA; step 7 returns both keys. Test checks path exists, is a repo, HEAD matches, and tag/branch inputs give identical SHA. |
| AC4 (R6): source repo clean and refs unchanged after call | Init + fetch-from-path does not write to source repo (verified by spike). Test asserts `git status --porcelain` empty and ref list unchanged. |
| AC5 (R7): clear errors for non-repo, unknown revision, non-empty dir, inside-repo dir | Steps 1–3 each produce a distinct error message naming the failure case. Tests cover all four cases and assert no opaque crash. |
| AC6 (R8): suite passes under `bb test` and Clojure runner | `babashka.process/shell` behaves identically under both runtimes (verified by spike: same exit codes, same stderr capture). New test namespace registered in `structdelta.test-runner`. |

No acceptance criterion is left uncovered. No design choice blocks
planning.

## Invariants

- The function never modifies the source repository: no new refs, no
  working-tree changes, no config writes (R6).
- On success, the checkout directory contains exactly one commit in its
  history (`rev-list --count HEAD` = 1) and a detached HEAD.
- Validation errors (steps 1–3) produce no side effects: nothing is
  created or modified before all checks pass. Post-init failures (steps
  4–6) may leave a partially initialized directory; the caller owns
  cleanup per Q3. The error message identifies which validation or
  operation failed.
- The resolved SHA in `:sha` is the full 40-character hex SHA of the
  commit, regardless of input form.

## Assumptions

- The git CLI is available on PATH. If not, `babashka.process/shell`
  throws; this propagates as an unexpected runtime failure, not a
  user-facing error (consistent with D2).
- Local `file://` transport supports fetching arbitrary reachable SHAs
  without server-side configuration. Verified for the installed git
  version; assumed stable across environments where this tool runs.
- POSIX-style paths. Windows path handling (drive letters, backslashes)
  is out of scope; the project targets Clojure/Babashka on JVMs where
  `java.io.File` handles platform differences, but canonical-path
  containment testing assumes no Windows-specific edge cases.
- The checkout directory path may be relative or absolute; canonical
  resolution normalizes both before comparison.

## Out of scope (unchanged from requirements)

Diffing two checkouts, remote repositories/URLs, working-tree state,
CLI command, cleanup of the checkout directory, HEAD and relative
revision specifiers.

Ready to plan.