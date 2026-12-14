# Design: Structured diff for a revision range

## Public API

One new public function in `structdelta.core`:

```clojure
(diff-revision-range repo-path revision-a revision-b)
```

- `repo-path`    — path to a local git repository directory (string).
- `revision-a`, `revision-b` — diff range endpoints, same syntax as
  everywhere else in the project: full 40-hex SHA, tag name, or branch
  name. Resolution is delegated unchanged; this function adds no new
  revision syntax and no validation logic of its own beyond type checks.

Returns on success: `{:files [entry ...]}` — the same envelope shape
as `changed-files-between`, so consumers that already unwrap
`:files` treat both results uniformly. Empty range returns
`{:files []}`, not an error. On expected failure: `{:error msg}` in
the existing convention. Never throws for expected errors; unexpected
exceptions are out of scope (the whole call chain is built never to
throw).

No checkout-destination argument: the function creates two temporary
directories itself (see Checkout lifecycle below). This resolves the
requirements ambiguity by choosing caller-supplied destinations as the
alternative not taken.

## Entry shape

Each entry corresponds to exactly one changed file and merges a
change descriptor with its analysis result:

- Clojure file (`.clj`, `.cljc`, `.cljs`):

  ```clojure
  ;; modified / added / deleted
  {:status :modified :path "src/x.clj"
   :diff {:added [...] :removed [...]}}     ; or {:error msg} from parse

  ;; renamed
  {:status :renamed :from "a/old.clj" :to "b/new.clj" :similarity n
   :diff {:added [...] :removed [...]}}     ; or {:error msg}
  ```

  The `:diff` value is exactly the result of
  `compare-top-level-forms`, including its `{:error msg}` shape for
  unparseable input. A per-file failure therefore needs no separate
  key: the `:error` inside `:diff` both records and isolates the
  failure (R6).

- Non-Clojure file:

  ```clojure
  {:status :modified :path "docs/x.md"
   :lines [{:old-start n :old-count n :new-start n :new-count n} ...]}
  ```

  `:lines` is a vector of changed-range records, one per hunk. Zero
  counts mean inserted/removed regions (hunks with no new-side lines,
  e.g. pure deletions). No file text and no parsed forms ever appear
  in these entries. Renamed non-Clojure files carry `:from`/`:to`
  like Clojure renames; line ranges are computed against the
  range endpoints (see below), so from/to is descriptive only for
  them.

Entries keep the deterministic order of `changed-files-between`'s
sorted file list; the function does not re-sort or parallelise per
file.

## Pipeline

1. **List.** Call `changed-files-between repo-path revision-a
   revision-b`. If it returns `{:error ...}`, return that unchanged —
   this reuses repository validation and revision resolution (R2) with
   no duplication, and covers AC6.
2. **Checkout both revisions.** Create two fresh temporary directories
   with `babashka.fs/create-temp-dir` and call `git/checkout-revision`
   for each endpoint into its own directory. On error, return the
   error after cleanup (below). Each checkout re-resolves the revision
   internally; the re-resolution is cheap and keeps this layer free of
   SHA plumbing. The resolved SHAs from `checkout-revision` results are
   also used as endpoints for line-range git invocations, so named refs
   need not remain resolvable mid-call.
3. **Analyse per file.** For each listed entry:
   - **Clojure file**: read the file content from each checkout (path
     joined onto the checkout root; missing side reads as `""`) and
     call `compare-top-level-forms before after`. Missing-side-as-empty
     makes added files report all forms as `:added` and deleted files
     all as `:removed`, per R4. Files are read with `clojure.core/slurp` (the same call
     `structdelta.cli` uses), which decodes using the platform default
     encoding; an explicitly UTF-8 charset requirement is not imposed. A
     non-default-encoding Clojure source would surface as decode errors
     and become a per-entry error, matching the accepted open question
     below.
   - **Non-Clojure file**: see Line ranges below.
   - Wrap in `try` so an unexpected per-file exception (e.g. an I/O
     surprise) becomes `{:error msg}` under `:diff`/`:lines`, never
     aborting the range.
4. **Return** `{:files [...]}`; clean up in `finally`.

## Line ranges for non-Clojure files

Line ranges come from git, not from content this project decodes (R5):

- Run `git diff -U0 <sha-a> <sha-b> -- <path>` in the repository
  (`:to` path for renames). `structdelta.git/run-git` is private, so
  invoke git through `babashka.process/shell` directly with the same
  environment hygiene as `run-git` (trimmed output, `GIT_CONFIG_*`
  cleared, `:continue true`). If this duplication proves painful, an
  alternative for implementation is a small hunk-header helper in
  `structdelta.git`; noted but not chosen.
- Parse only the unified-diff hunk headers
  (`@@ -oldStart[,oldCount] +newStart[,newCount] @@`) with a regex;
  omitted counts default to 1. The diff body (line text) is discarded.
  With `-U0` there are no context lines, so every header is an exact
  changed range.
- If git fails or the output cannot be parsed, the entry gets
  `{:error msg}` under `:lines`, isolating the failure per file.

Running git once per non-Clojure file with a single-pathspec keeps
parsing trivial (no multi-file NUL protocol needed for this layer) and
sidesteps quoted/renamed path decoding in git's diff output; rename
pairings remain `structdelta.git`'s concern via the name-status list.
Cost is acceptable: exploratory tool, correctness first.

The endpoint SHAs used for these invocations are the resolved SHAs
returned by `checkout-revision`, so named refs need not remain
resolvable mid-call and results cannot drift between listing and
range computation.

Using per-endpoint checkouts would be wrong here: line ranges must be
against the two revisions in the original repository, and the original
repository already has both revisions.

## Checkout lifecycle

- Two `create-temp-dir` calls at entry; cleanup (`fs/delete-tree`,
  with `{:must-exist? false}` tolerance) in a `finally` that covers
  every return path — success, listed-error, checkout-failure (R3).
- Temporary directories also satisfy `prepare-checkout-dir`'s rules:
  they are fresh and empty, and never inside the source repository.
- Accepted limitation (from requirements): abnormal termination can
  leave stray temp directories; the OS temp-dir reaper is the backstop.

## Composition and reuse

- No new git plumbing: listing and resolution come from
  `changed-files-between`/`structdelta.git`; checkout from
  `checkout-revision`; comparison from `compare-top-level-forms`.
- Clojure-file detection is a simple extension check
  (`.clj`, `.cljc`, `.cljs`) on the entry's path (`:path` or `:to`).
- Babashka/Clojure compatibility: only `babashka.fs`,
  `babashka.process` (direct invocation for line-range diffs;
  `run-git` is private to `structdelta.git` — see Line ranges above,
  and D4's acknowledged duplication risk), `clojure.string`, and
  rewrite-clj are used (R8).

## Testing approach

Tests build a fixture git repository in a temp dir (existing project
pattern) and exercise the acceptance criteria:

- AC1/AC6: valid and invalid revision arguments; structural diff of an
  edited `.clj` file.
- AC2: added, deleted, renamed `.clj` files.
- AC3: non-Clojure entry with `:lines`, no text/forms.
- AC4: unparseable `.clj` alongside healthy files.
- AC5: snapshot the parent temp area before/after a successful call
  and after a failure that occurs *after* at least one checkout has
  been created — e.g. force the second `checkout-revision` to fail —
  to assert no stray directories. A non-repository path is not an
  adequate failure case for this: it fails during listing, before any
  temp directory exists, so it cannot verify R3's cleanup-on-checkout-
  failure requirement.
- AC7: `pr-str` round-trip determinism across two calls; suite green
  under both `clj` and `bb`.

## Design decisions recorded

1. Function name `diff-revision-range`; returns `{:files [...]}`
   envelope, empty range is `{:files []}`.
2. Checkout destinations: function creates temporary directories
   itself; no caller-supplied destination parameter.
3. Per-entry error key: errors live inside the result key (`:diff` or
   `:lines`) as `{:error msg}`, per-file isolation without extra keys.
4. Non-Clojure line ranges: hunks from `git diff -U0`, shaped as
   `{:old-start :old-count :new-start :new-count}` records under
   `:lines`; per-file git invocation with single pathspec.
5. Renamed non-Clojure files report `:from`/`:to` for identity, with
   line ranges computed across the range endpoints.
6. Missing side of an added/deleted file reads as empty string and is
   structurally compared (per user decision in requirements).

## Open questions / noted but not blocking

- Exact wording of `{:error msg}` for unexpected per-file exceptions
  will settle during implementation; convention only requires the map
  shape.
- Clojure sources are read via `clojure.core/slurp` (platform default
  encoding); a non-default-encoding `.clj` file would surface as a decode
  error and become per-entry `:error`. Accepted.
- Performance on repositories with many changed non-Clojure files is
  linear-in-files git invocations; explicitly out of scope for this
  task (exploratory tool, not optimised).