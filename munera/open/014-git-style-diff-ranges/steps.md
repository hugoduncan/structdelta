# Steps: Git-style diff ranges

## Slice 1: Git-layer additions

- [ ] Add `changed-files-diff` to `structdelta.git`: accepts repo-path and a vector of git args, runs `git diff --name-status -M -z` with those args, parses via existing `parse-name-status`. Returns `{:files [...]}` or `{:error msg}`.
- [ ] Add `show-index-path` to `structdelta.git`: runs `git show :<path>` in repo; returns `{:content s}` (or `{:content ""}` on non-zero exit).
- [ ] Add `read-worktree-path` to `structdelta.git`: reads `<repo-root>/<path>` from disk; returns `{:content s}` or `{:content ""}` if missing.
- [ ] Add `merge-base` to `structdelta.git`: runs `git merge-base <rev-a> <rev-b>`; returns `{:sha s}` or `{:error msg}` ("no merge base" on non-zero exit).
- [ ] Extract shared hunk-record parser from `changed-lines-by-sha`; add `changed-lines-by-diff` using it with caller-supplied git args and a single path scoped via `:(literal)`.

## Slice 2: Side-kind representation

- [ ] In `diff-revision-range`, add `:side :commit` to both `:before` and `:after` in the `:revisions` map.
- [ ] Add `:index-label` and `:worktree-label` entries to `markers` map in `structdelta.text`.
- [ ] Extend `render-side` (or equivalent side-rendering function) in `structdelta.text` to branch on `:side`: `:commit` uses existing logic, `:index` renders the index marker, `:worktree` renders the worktree marker. Sides without `:side` fall through to existing logic (backward compat).

## Slice 3: Library entry point

- [ ] Create `structdelta.core/diff` accepting a comparison request map and repo-path.
- [ ] For `:commit-vs-commit`: delegate to `diff-revision-range`.
- [ ] For other kinds: implement file listing via `changed-files-diff`, content reading per side kind (checkout for `:commit`, `show-index-path` for `:index`, `read-worktree-path` for `:worktree`), and line ranges via `changed-lines-by-diff` when either side is non-commit.
- [ ] Build `:revisions` map with correct `:side` values per comparison kind.
- [ ] Add tests: index-vs-worktree, commit-vs-worktree, index-vs-head (`--cached`), index-vs-commit.

## Slice 4: CLI grammar and dispatch

- [ ] Add `:cached` to `cli-spec` with alias `[:s :staged]`, coerce `:boolean`, desc describing staged/index mode.
- [ ] Implement range-token splitting on positionals (regex split on `..` / `...`).
- [ ] Replace `validate-positionals!` with grammar-aware parse producing a comparison request map; error on invalid arg counts per D1 table.
- [ ] Update usage text and `--help` to describe all accepted forms.
- [ ] Wire `run` to call `structdelta.core/diff` instead of `diff-revision-range`.
- [ ] Add CLI integration tests for acceptance examples X1–X8.

## Slice 5: Scope note amendment

- [ ] Update "Current scope note" in `docs/requirements.md` to describe all delivered argument forms.