# Steps: Git-style diff ranges

## Slice 1: Git-layer additions

- [x] Add `changed-files-diff` to `structdelta.git`: accepts repo-path and a vector of git args, runs `git diff --name-status -M -z` with those args, parses via existing `parse-name-status`. Returns `{:files [...]}` or `{:error msg}`.
- [x] Add `show-index-path` to `structdelta.git`: runs `git show :<path>` in repo; returns `{:content s}` (or `{:content ""}` on non-zero exit).
- [x] Add `read-worktree-path` to `structdelta.git`: reads `<repo-root>/<path>` from disk; returns `{:content s}` or `{:content ""}` if missing.
- [x] Add `merge-base` to `structdelta.git`: runs `git merge-base <rev-a> <rev-b>`; returns `{:sha s}` or `{:error msg}` ("no merge base" on non-zero exit).
- [x] Extract shared hunk-record parser from `changed-lines-by-sha`; add `changed-lines-by-diff` using it with caller-supplied git args and a single path scoped via `:(literal)`.

## Slice 2: Side-kind representation

- [x] In `diff-revision-range`, add `:side :commit` to both `:before` and `:after` in the `:revisions` map.
- [x] Add `:index-label` and `:worktree-label` entries to `markers` map in `structdelta.text`.
- [x] Extend `render-side` (or equivalent side-rendering function) in `structdelta.text` to branch on `:side`: `:commit` uses existing logic, `:index` renders the index marker, `:worktree` renders the worktree marker. Sides without `:side` fall through to existing logic (backward compat).

## Slice 3: Library entry point

- [x] Create `structdelta.core/diff` accepting a comparison request map and repo-path.
- [x] For `:commit-vs-commit`: delegate to `diff-revision-range`.
- [x] For other kinds: implement file listing via `changed-files-diff`, content reading per side kind (checkout for `:commit`, `show-index-path` for `:index`, `read-worktree-path` for `:worktree`), and line ranges via `changed-lines-by-diff` when either side is non-commit.
- [x] Build `:revisions` map with correct `:side` values per comparison kind.
- [x] Add tests: index-vs-worktree, commit-vs-worktree, index-vs-head (`--cached`), index-vs-commit.

## Slice 4: CLI grammar and dispatch

- [x] Add `:cached` to `cli-spec` with alias `-s`, coerce `:boolean`, desc describing staged/index mode.
- [x] Add `:staged` as separate spec key (babashka.cli does not support vector aliases).
- [x] Implement range-token splitting on positionals (regex split on `..` / `...`).
- [x] Replace `validate-positionals!` with grammar-aware parse producing a comparison request map; error on invalid arg counts per D1 table.
- [x] Update usage text and `--help` to describe all accepted forms.
- [x] Wire `run` to call `structdelta.core/diff` instead of `diff-revision-range`.
- [x] Add CLI integration tests for acceptance examples X2–X8.

## Slice 5: Scope note amendment

- [x] Update "Current scope note" in `docs/requirements.md` to describe all delivered argument forms.

## Follow-up items

- [x] Review the `diff-commit-vs-worktree` and `diff-index-vs-head` flows end-to-end for correctness of the `:revisions` map shape when the commit side has a resolved SHA (the CLI resolves before calling diff; library callers must supply `:resolved-sha`). Fixed: `diff` now resolves internally via `:base request` when `:resolved-sha` is absent, and checks `(:error after)` in addition to `(:error before)`.
- [x] Consider whether `index-vs-head` should resolve HEAD at call time or accept an explicit SHA from the caller. Decision: resolve at call time (matches git semantics; HEAD is dynamic). Fixed: proper error handling when HEAD resolution fails.

## Assessment corrections

- [x] BL-01 — Swap before/after side ordering for `:index-vs-head` and `:index-vs-commit` in core.clj so before=commit (base) and after=index. Add Clojure-file tests for staged-add and staged-delete asserting correct `:added`/`:removed`.
- [x] M-01 — Add CLI integration test for triple-dot merge-base (`create-divergent-fixture!`) asserting file-set equivalence with explicit merge-base comparison.
- [x] M-02 — Add text_test.clj unit test rendering a result with `{:side :index}` and `{:side :worktree}`, asserting labels appear.
- [x] M-03 — Update README Maturity sentence, Usage examples (all argument forms including `--cached`), and `:revisions` paragraph to match delivered behaviour.
- [x] M-04 — Add CLI test for `["--cached" sha1]` asserting exit 0, correct side markers.
- [x] A-01 — Add validation for four-dot tokens in `split-range-token`, producing "cannot parse range". Add CLI test.
- [x] A-02 — Strengthen `changed-lines-by-diff-basic-succeeds` with content assertions. Add help-text substring assertion for `--cached`.
- [x] A-03 — Strengthen `cli-x7-staged-alias-succeeds` with `:side :index`/`:commit` assertions on before/after revisions.
- [x] A-04 — Remove dead `range-re` binding from cli.clj; update stale `-main` docstring.
- [x] CS-1 — Factor out `diff-and-emit!` helper to avoid triple-copying the emit/error tail in cli.clj.