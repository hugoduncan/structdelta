# Design: List files changed between two revisions

## Summary

One new public function in `structdelta.core`,
`changed-files-between`. It accepts a local git repository path and
two revisions, resolves both revisions by reusing the existing
resolution rules of `structdelta.git`, asks git for the tree-to-tree
name-status diff with rename detection via one plumbing call
(`git diff-tree -r --name-status -M -z`), parses the NUL-delimited
output, and returns plain EDN data. Expected errors return
`{:error msg}` maps; nothing throws.

No checkout is needed: only tree metadata is read, so no temporary
directories are created.

## Concepts and ownership

Fewest concepts that cover the scope (three, all small):

1. **Revision resolution** — owns R5, and the "is this a git repo"
   part of R6. Already exists as the private `resolve-revision` in
   `structdelta.git`. The design reuses it by moving it to a public
   var `structdelta.git/resolve-revision` (same behaviour, same
   result-map convention). No other resolution logic is written.

2. **Changed-file query** — owns R1, R2, R3, R4, R7. New private
   function in `structdelta.git`, e.g. `changed-files` (superseded by
   TD-01: shipped public): validates the
   repository (same check as `checkout-revision`), resolves both
   revisions, runs `git diff-tree -r --name-status -M -z sha1 sha2`
   through `babashka.process/shell` with the same environment
   hardening used by the existing private `run-git`, and parses the
   output. Lives in `structdelta.git` because all git plumbing lives
   there (task 003 pattern); `core` stays a thin library facade
   (D-05).

3. **Public entry point** — owns R1 (interface location) and R6
   (error pass-through). New public function
   `structdelta.core/changed-files-between` that delegates to
   `structdelta.git/changed-files`. This is where the SD-core-interface
   entity attaches; it consumes the delta-report *value contract*
   idea loosely — the file list is not yet a formal Systura entity.

What must remain true:

- `checkout-revision` behaviour is unchanged (existing tests must
  pass untouched).
- No new dependency, no JVM-only API, works under bb and Clojure
  (R8; D-01, D-08).
- Only git reads the repository; nothing is written to it or to disk.

## Algorithm and data structures

**Algorithm.** Two revision resolutions, then one git call:

```
git diff-tree -r --name-status -M -z <sha1> <sha2>
```

Spike findings (verified on this machine, 2026-12-12):

- `-M` enables rename detection; renames are reported as one record
  `R100<TAB>old<TAB>new` (spike without `-z`; delivered form is
  NUL-delimited) with the similarity score in the status.
  Content-preserving moves report `R100`. Default similarity is
  git's default (50%); acceptable and matches plain `git diff -M`.
- `-z` makes output NUL-delimited with raw paths: spaces survive
  unquoted, and non-ASCII paths survive unquoted. Without `-z`, git
  quotes non-ASCII paths (`"w\303\266rld.txt"`), which would require
  a dequoting parser. **Decision: always use `-z`.** This removes the
  parsing edge cases outright — a simpler solution that fully
  preserves intent.
- Comparing a commit against its own tree or another tree is not
  needed; both inputs are commits (per requirements domain), so
  `diff-tree` with two commit arguments is exactly R2 (tree-to-tree,
  no merge base). No `--root` flag needed: that only affects the
  initial commit of a history walk.

**Data structure.** The parsed result is one vector of maps, sorted
by path for deterministic output (Q-01 determinism):

```edn
{:files
 [{:status :added    :path "new.txt"}
  {:status :deleted  :path "gone.txt"}
  {:status :modified :path "changed.txt"}
  {:status :renamed  :from "old.txt" :to "new.txt" :similarity 100}]}
```

- Statuses are keywords, EDN-serialisable with `pr-str` and readable
  back (R7). Keyword set is closed: `:added`, `:deleted`,
  `:modified`, `:renamed`.
- Renames carry `:from`/`:to` and the git similarity score in
  `:similarity` (integer, e.g. 100). This satisfies R3 and keeps the
  information lossless.
- Alternative considered: a flat set of strings with no status.
  Rejected — R2 answer b requires statuses, and a map per file is the
  clearest structure; space efficiency at expected scale (hundreds
  to thousands of paths) is irrelevant versus clarity.

**Parsing.** Split output on `\0`. Records come in pairs (or triples
for renames): status token, then path(s). Status `X###` (e.g. copy,
if ever reported) and unknown two-letter statuses are mapped
defensively: unknown statuses return `{:error ...}` rather than being
silently dropped, so the output can never be misleading. Note `-M`
reports copies as `C` only with `-C`; without it, only A/D/M/R appear.

**Time/garbage.** One subprocess plus git's own tree walk; output is
trimmed once and split once. No retention beyond the result vector.

## Error handling (R6)

All errors are `{:error msg}` maps, matching existing conventions:

- path is not a git repository → `"…: not a git repository"` (same
  message shape as `checkout-revision`).
- repo-path is not a string → `"repo-path must be a string, got: …"`
  (added round 12; keeps the "never throws" promise symmetric with
  the non-string revision guard).
- revision unresolvable → whatever `resolve-revision` returns (this
  includes the abbreviated-SHA rejection message).
- unexpected git failure or unparsable output → error naming the git
  stderr/exit, never thrown.

## Trade-offs made explicitly

1. **Plumbing (`diff-tree`) over porcelain (`git diff --name-status`).**
   `-z` on `diff-tree` gives raw NUL-delimited paths without quoting;
   porcelain v1 quotes and needs a dequote parser; porcelain v2 is
   not present in all target git versions. Plumbing also avoids
   pager/textconv surprises. Cost: we handle rename records ourselves
   (trivial: split on `\0`).

2. **Reuse `resolve-revision` by making it public, rather than
   duplicating regex logic or widening revision syntax.** This keeps
   one source of truth for the rules (constraint from 003 design D3)
   and zero behaviour change. The refactor is name visibility only.

3. **Rename detection on, at git's default similarity**, exposed via
   `:similarity`. Alternatives: off (worse — AC1 expects explicit
   renames), or configurable similarity (extra surface, no current
   consumer; excluded per requirements).

4. **Function in `structdelta.core` delegating to a query in
   `structdelta.git`,** rather than putting parsing in core. Keeps
   git knowledge in one module (existing architecture) and leaves
   room for the eventual richer revision-comparison API (R-01,
   working-tree comparisons) reusing the same resolution.

5. **No tree-equality short-circuit.** `git diff-tree` with identical
   commits already returns empty output at negligible cost; adding a
   SHA comparison first would be an optimization with no measured
   need.

## Requirement and acceptance-criterion coverage

- R1 → public `changed-files-between` in core, delegates to git query. AC1.
- R2 → `diff-tree sha1 sha2` is tree-to-tree by construction. AC1
  (fixture comparison; superseded: oracle is the `-z` plumbing
  `git diff-tree -r --name-status -M -z` call, not plain
  `git diff --name-status -M`).
- R3 → record shape with closed keyword statuses; renames carry
  `:from`/`:to`. AC1.
- R4 → no filtering of any kind in the query or parse. AC1 (fixture
  includes non-Clojure files).
- R5 → resolution delegated to `resolve-revision`; abbreviated SHA
  rejection inherited unchanged. AC2.
- R6 → repository check, resolution errors, and unexpected git
  failures all map to `{:error msg}`; parse never throws on unexpected
  records (unknown status becomes an error value). AC3.
- R7 → plain maps/vectors/keywords/strings/ints only; result is
  deterministic (sorted). AC4.
- R8 → no new deps; uses existing `run-git`/babashka.process pattern;
  exercised by `bb test`. AC5.

Gaps: none known. One stated assumption (not a blocker): the fixture
for AC1 will be built in-test with `git mv`-style content-preserving
renames so git reports them as R records, not delete+add (a rename
with changed content is genuinely two entries; tests must keep this
distinction visible).

## Project decisions vs task-execution decisions

Inherited project decisions honoured: D-01 (bb + JVM), D-04/D-08
(babashka.process/fs, git-only source), D-05 (core/cli split — no CLI
change here).

New decisions for `project-decisions.md` during implementation:

- Plumbing-first convention for reading git state (`-z`, raw paths)
  with quoted porcelain output avoided.
- Closed status keyword vocabulary and the unknown-status-is-error
  rule, as a candidate convention for future revision features.

Task-execution decisions (belong in `task-decisions.md`): exact
private function names, parser shape, fixture helper layout.

## Ready to plan

All acceptance criteria are covered by named design choices; no open
choices block planning.
