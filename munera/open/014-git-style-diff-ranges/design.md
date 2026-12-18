# Design: Git-style diff ranges

## Chosen design

Extend the CLI argument grammar to accept zero, one, or two positional
revisions (plus `..` / `...` range tokens), add a `--cached`/`--staged`
flag, and generalize the library and git layers to compare commits,
the index, and the working tree. The per-file analysis pipeline (Clojure
diff vs line ranges) stays unchanged; only how each side's content is
obtained varies.

### D1. Argument grammar and dispatch (CLI layer)

The CLI parses positionals into a *comparison request* before calling
the library:

```
0 args             → {:kind :index-vs-worktree}
1 arg  <rev>       → {:kind :commit-vs-worktree :base <rev>}
2 args <a> <b>     → {:kind :commit-vs-commit :a <a> :b <b>}
1 arg  a..b        → same as two-arg a b
1 arg  a...b       → resolve merge-base, then commit-vs-commit(mbase, b)
--cached           → moves "worktree" to "index" in the above table
--cached 0 args    → {:kind :index-vs-head}
--cached 1 arg     → {:kind :index-vs-commit :base <rev>}
                     (git direction: index against <rev>)
--cached 2+ args   → error
```

Range token splitting happens on positional strings before any git
resolution. `..` and `...` are detected by regex split on the token; a
token containing neither is a single revision.

The `cli-spec` gains `:cached {:alias :s :coerce :boolean :desc "..."}`
(`--staged` as an explicit additional alias).

Positional-count validation replaces the current "exactly two" check
with grammar-aware dispatch. The usage text and help describe every
accepted form (R2a).

**Rejected alternative:** pass raw positionals to the library and let it
infer the comparison kind. This would couple the library to CLI arg
parsing semantics and make programmatic use awkward.

### D2. Side-kind representation in `:revisions` (answers Q1)

Each side of `:revisions` gains a `:side` keyword identifying how its
content is obtained:

```
{:before {:side :commit  :sha "abc..." :ref "main"}
 :after  {:side :worktree}}

{:before {:side :index}
 :after  {:side :commit :sha "abc..." :ref "HEAD"}}
```

`:side` values: `:commit`, `:index`, `:worktree`. Commit sides keep
their existing `:sha` and `:ref` keys. Non-commit sides carry only
`:side` (no `:sha`, no `:ref`). This is honest — no fake SHA, no
invented ref. The key is always present on every side map so consumers
can switch on it without nil checks.

**Rejected alternative:** omit the entire side entry or use a sentinel
SHA string. Both lose information; a marker keyword is explicit and
serializes cleanly to EDN.

### D3. Text rendering of non-commit sides (R7)

`render-side` in `structdelta.text` gains branches for each side kind:

- `:commit` → existing `<ref> (<short-sha>)` or degraded forms.
- `:index` → `"(index)"`.
- `:worktree` → `"(working tree)"`.

These are human-readable labels, not revision identities. The markers
map gains entries for them so wording stays in one place.

### D4. Library entry point

A new library function `structdelta.core/diff` accepts the comparison
request map (from D1) plus repo-path, and returns the same result shape
(`{:files [...] :revisions {...}}` or `{:error msg}`). The existing
`diff-revision-range` is preserved as-is for backward compatibility;
the new function generalizes it internally.

For commit-vs-commit, `diff` delegates to `diff-revision-range`. For
all other kinds, it uses the generalized file-listing and content-reading
paths described below.

### D5. File listing via git diff (R3)

Commit-only listings use the existing `diff-tree -r --name-status -M -z`
path unchanged (two resolved SHAs, no new code needed). All other
comparisons use `git diff` with appropriate tree-ish arguments, because
only git understands the index and working tree.

The file listing must match what `git diff` would show for each
comparison:

| Kind | Git command | Meaning |
|------|-------------|---------|
| index-vs-worktree (no args) | `git diff --name-status -M -z` | unstaged changes in tracked files |
| commit-vs-worktree `<rev>` | `git diff --name-status -M -z <rev>` | working tree vs `<rev>` |
| index-vs-HEAD (`--cached`) | `git diff --cached --name-status -M -z` | staged changes vs HEAD |
| index-vs-commit (`--cached <rev>`) | `git diff --cached --name-status -M -z <rev>` | staged changes vs `<rev>` |

The output format of `git diff --name-status -z` is identical to
`diff-tree -r --name-status -z`, so `parse-name-status` reuses without
modification.

New function: `structdelta.git/changed-files-diff repo-path args` that
runs `git diff --name-status -M -z` with the caller-supplied git args
and parses the output via existing `parse-name-status`.

### D6. Content reading per side (R4)

Currently `diff-revision-range` checks out both SHAs into temp dirs and
reads from those. The generalized design selects a content reader per
side:

| Side kind | Reader |
|-----------|--------|
| `:commit` | Shallow checkout into temp dir (existing mechanism). |
| `:index`  | `git show :<path>` (no checkout; returns staged blob content). |
| `:worktree` | Read from disk at `<repo-root>/<path>`. |

A deleted file on one side reads as empty string (existing rule). For
`:index`, a path not in the index (new untracked-then-staged? No — if it
appears in the diff listing, it's tracked) would not occur for staged
content. For safety, missing content from `git show` returns "".

New functions in `structdelta.git`:

- `show-index-path repo-path path → {:content s}` or `{:error msg}`.
- `read-worktree-path repo-root path → {:content s}` or `{:error msg}`.

The per-file analysis dispatches on side kind: Clojure files compare
the two content strings via the existing `compare-top-level-forms`;
non-Clojure files compute changed line ranges — but here we need a
different approach since we no longer always have two SHAs.

**Line ranges for non-commit sides:** For non-Clojure files, use
`git diff -U0` with the appropriate arguments (same tree-ish args as
D5) scoped to the single path via `:(literal)` prefixing. This gives
hunk headers without needing SHA-vs-SHA comparison. The function
`changed-lines-by-diff` takes repo-path and git args (tree-ish pair or
flags) plus a path, and extracts hunk records identically to the
existing `changed-lines-by-sha`.

For commit-vs-commit, keep delegating to `changed-lines-by-sha` for
efficiency (two resolved SHAs already available).

### D7. Merge-base resolution (R6)

For `a...b`, resolve merge-base via `git merge-base <a> <b>` in the git
layer:

```clojure
(defn merge-base [repo-path rev-a rev-b]
  ;; Returns {:sha s} or {:error msg}.
```

The resolved base SHA is then used as `<a>` in a normal commit-vs-commit
diff. No temp checkout needed for the merge-base computation itself.

### D8. Working tree liveness (answers Q2)

The working tree is read live, matching git's own behaviour. This means
concurrent writes during analysis could produce inconsistent results.
This is accepted as a caveat consistent with `git diff` and the
exploratory nature of the tool. The design does not snapshot or lock.

### D9. Scope note amendment (R8)

The `docs/requirements.md` "Current scope note" will be amended to
describe the delivered argument forms: comparison of two revisions, a
revision against the working tree, the index against HEAD or a revision,
and the working tree against the index. This is an implementation step,
not deferred.

## Concepts

| Concept | Responsibility | Requirements covered |
|---------|---------------|---------------------|
| Comparison request (CLI dispatch) | Parse args into typed comparison kind + side descriptors | R1, R2, R2a, R6 |
| Side-kind keyword in `:revisions` | Honest identity for non-commit sides | R5, R7 |
| Content reader per side | Obtain file content without spurious checkouts | R4 |
| Git diff-based file listing | List changed files using index/worktree-aware commands | R3 |
| Merge-base resolution | Resolve `...` token to a commit SHA | R6 |

## Data values

- **Positional args:** untrusted strings, 0–2 items; each either a
  revision name or a range token (`..`, `...`). Bounded by git's own
  input limits. Split before resolution.
- **Comparison request:** bounded map (closed set of kinds: 5 variants).
  Constructed from trusted parsing logic, passed to library.
- **`:revisions` per side:** small fixed-map; commit sides carry SHA
  (40-char hex) + ref (user string); non-commit sides carry only a
  keyword.
- **File listing output:** vector of entries (same schema as today),
  potentially large for wide diffs but already handled by existing code.
- **Content strings:** untrusted, arbitrary size; passed to parser which
  never evaluates.

## Failure semantics

| Failure | Detection | Strategy |
|---------|-----------|----------|
| Too many positionals with `--cached` | CLI arg count check after parse | Error: usage message, exit 1 (R2) |
| Invalid range token (e.g. `a....b`) | Regex split yields empty parts | Error: "cannot parse range", exit 1 |
| Unresolvable revision in range | Existing `resolve-revision` failure | Existing error path; never throws |
| No merge-base (unrelated histories) | `git merge-base` exits non-zero | Error: "no merge base between X and Y" |
| `git show :<path>` fails (not in index) | Non-zero exit | Empty content "" (treated as added side) |
| Working tree file missing on disk | `fs/exists?` false | Empty content "" (treated as deleted) |
| `git diff` fails for listing | Non-zero exit | Error: surfaced, exit 1 |

All errors follow the existing convention: one `structdelta: <msg>` line
to stderr, exit 1. No exceptions escape to the caller.

## Review against requirements

| Requirement | Design coverage |
|-------------|----------------|
| R1 (argument forms) | D1 grammar table covers all five accepted forms |
| R2 (--cached flag) | D1 covers both cached forms + error on 2+ args |
| R2a (help text) | D1: usage text describes all forms |
| R3 (git-aware listing) | D5: `git diff --name-status` variants |
| R4 (no checkout for index/worktree) | D6: content readers per side kind |
| R5 (honest :revisions) | D2: side-kind keyword, no fake SHA |
| R6 (merge-base via git) | D7: `git merge-base` command |
| R7 (text format) | D3: render-side branches for each kind |
| R8 (scope note) | D9: amendment delivered |

Ready to plan.