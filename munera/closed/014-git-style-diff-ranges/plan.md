# Plan: Git-style diff ranges

## Overview

Five slices, ordered so each builds on the previous and can be tested
independently. Slices 1–2 add git-layer primitives; slice 3 adds library
dispatch; slice 4 wires CLI; slice 5 updates docs.

## Slice 1: Git-layer additions (D5, D6, D7)

New functions in `structdelta.git`:

- `changed-files-diff repo-path args` — runs `git diff --name-status -M -z`
  with caller-supplied git args; parses output via existing
  `parse-name-status`. Returns `{:files [...]}` or `{:error msg}`.
- `show-index-path repo-path path` — runs `git show :<path>`; returns
  `{:content s}` or `{:error msg}` (missing path → empty content per
  failure semantics table).
- `read-worktree-path repo-root path` — reads from disk; missing file →
  `{:content ""}`.
- `merge-base repo-path rev-a rev-b` — runs `git merge-base <a> <b>`;
  returns `{:sha s}` or `{:error msg}`.
- `changed-lines-by-diff repo-path git-args path` — runs
  `git diff -U0 <git-args> -- :(literal)<path>`, extracts hunk records.
  Extract a shared hunk-record parser from existing `changed-lines-by-sha`
  to avoid duplication (TD-02).

**Prerequisites:** none.  
**Artifacts:** `src/structdelta/git.clj`.  
**Verification:** unit tests for each function against fixture repos;
confirm output format matches expectations.

## Slice 2: Side-kind representation (D2, D3)

- Add `:side` keyword to `:revisions` side maps in core results. For
  existing `diff-revision-range`, both sides gain `:side :commit`.
- Extend `structdelta.text/render-side` with branches for `:index` →
  `"(index)"` and `:worktree` → `"(working tree)"`. Add corresponding
  marker entries in `markers` map.

**Prerequisites:** none (can parallel Slice 1).  
**Artifacts:** `src/structdelta/core.clj`, `src/structdelta/text.clj`.  
**Verification:** existing tests still pass (additive change); new text
tests verify rendered output for each side kind.

## Slice 3: Library entry point (D4, D6)

New function `structdelta.core/diff` accepting a comparison request map
(from CLI dispatch shape in D1) plus repo-path. Dispatch logic:

- `:commit-vs-commit` → delegate to `diff-revision-range`.
- All other kinds → use `changed-files-diff` for listing, content
  readers per side (D6 table), and `changed-lines-by-diff` for
  non-Clojure files on non-commit sides.

The per-file analysis pipeline is factored: extract a helper that takes
two content-reading functions (one per side) and produces the same
`:diff` / `:lines` entries. The commit-vs-commit path keeps using
checkouts; new paths use `show-index-path` / `read-worktree-path`.

**Prerequisites:** Slice 1, Slice 2.  
**Artifacts:** `src/structdelta/core.clj`.  
**Verification:** tests for each comparison kind (index-vs-worktree,
commit-vs-worktree, index-vs-head, index-vs-commit) using fixture repos
with known staged/unstaged states.

## Slice 4: CLI grammar and dispatch (D1)

- Add `:cached` / `:staged` to `cli-spec`.
- Replace `validate-positionals!` with grammar-aware parse: split range
  tokens, count positionals after splitting, build comparison request map.
- Update usage text to describe all accepted forms (R2a).
- Wire CLI to call `structdelta.core/diff` instead of directly calling
  `diff-revision-range`.

**Prerequisites:** Slice 3.  
**Artifacts:** `src/structdelta/cli.clj`.  
**Verification:** CLI integration tests for each argument form (X1–X8
from acceptance examples). Confirm `--help` lists all forms.

## Slice 5: Scope note amendment (D9)

Update `docs/requirements.md` "Current scope note" to describe delivered
behaviour: comparison of two revisions, revision against working tree,
index against HEAD or a revision, working tree against index.

**Prerequisites:** Slice 4 (delivered behaviour stable).  
**Artifacts:** `docs/requirements.md`.  
**Verification:** manual inspection; text matches accepted forms.

## Verification coverage

| Requirement | Slice(s) |
|-------------|----------|
| R1 (argument forms) | 4 |
| R2 (--cached flag) | 4 |
| R2a (help text) | 4 |
| R3 (git-aware listing) | 1, 3 |
| R4 (no checkout for index/worktree) | 1, 3 |
| R5 (honest :revisions) | 2 |
| R6 (merge-base via git) | 1 |
| R7 (text format) | 2, 4 |
| R8 (scope note) | 5 |

## Ambiguities noted (not blocking)

- **D6 `:(literal)` prefix:** design specifies `:(literal)` for path
  scoping in `changed-lines-by-diff`. This is a git pathspec magic
  prefix; confirm it works with the `git diff` invocation form chosen.
  Low risk — git documents this behaviour.
- **Slice 3 factoring depth:** how much to extract from the existing
  checkout-based analysis path vs duplicating. Plan delegates this to
  implementation judgment (code-shaper / refactoring skills apply).