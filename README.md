# structdelta

## Problem

structdelta is a structural diff tool for source code. It identifies
structural changes to namespaces and top-level forms between Git
revisions. It represents these changes as EDN data. Structural
comparison does not imply semantic equivalence.

## Approach

- Clojure implementation.
- rewrite-clj for parsing.
- Two output formats: structured EDN (default) and human-readable text.
- Git as the revision source.
- Usable as a Clojure library and as a Babashka command-line tool.
  Both share the same implementation.

## Maturity

Early stage. The `bb diff` command analyses structural changes in a
git repository — between two commits, a commit and the working tree,
or staged (index) content and a base revision — and reports them as EDN
or human-readable text. Known limitation: revision names that move
between the start of a run and revision resolution can yield results
inconsistent with the requested range.

## AI usage disclaimer

This project is developed with AI assistance. Code, documentation, and
design decisions are produced collaboratively by a human developer and
AI coding agents.

## Usage

Analyse changes in the current git repository. Run from inside a
repository or any subdirectory. Revision arguments may be any git
revision that names one commit, such as a commit SHA, tag, branch, or
HEAD:

```sh
# Staged (index) content vs working tree (no arguments)
bb diff

# One revision vs working tree
bb diff <rev>

# Two revisions
bb diff <before> <after>
# e.g. bb diff main feature/x

# Range tokens
bb diff main..feature/x        # same as two arguments
bb diff main...feature/x       # merge-base(main, feature/x) vs feature/x

# Staged content (index vs HEAD or index vs a specific revision)
bb diff --cached
bb diff --cached <rev>
```

Select the output format with `--format` or `-f`, accepted in any
argument position:

```sh
bb diff --format text <before> <after>
# same as: bb diff -f text <before> <after>
#          bb diff <before> <after> --format=text
```

The valid formats are `edn` (the default) and `text`. An unknown or
malformed format value prints one error line to standard error and
exits 1. `--help` (or `-h`) prints the usage listing, including the
format flag, and exits 0 when the rest of the invocation is well
formed; combined with a malformed invocation it takes the error path.

With the default `edn` format, the tool prints one EDN map with
`:files` — one entry per changed file — and a `:revisions` map carrying
each endpoint's side information. For commit sides, `:side :commit` is
accompanied by `:sha` (the resolved SHA) and `:ref` (the input revision
token verbatim). For non-commit sides, `:side :index` or `:side
:worktree` carries only the side keyword. Each changed Clojure file's
entry carries a `:diff` key with five parts:

- `:before` and `:after` — the per-side namespace context:
  `{:namespace ns-or-nil :ns-analysis status}`. The namespace string,
  or explicit `nil` when absent; status is `:plain`, `:absent`, or
  `:incomplete` when reader conditionals block plain extraction.
- `:added` and `:removed` — description entries that report name,
  type, doc, source line range, and an occurrence label for unnamed
  forms. A change to any form part — including metadata or a
  docstring — is one detected edit, like any code edit. Full form text
  is never included.
- `:updated` — always present; unified entries for changed forms whose
  name and type match exactly one removed and exactly one added
  candidate in the same comparison. Each entry carries both sides'
  descriptions (`{:name :type :before {:doc :location}
  :after {...}}`) and replaces its removal/addition pair, so a changed
  form appears exactly once. Unnamed forms never pair; ambiguous keys
  (redefinitions) stay as removal plus addition.

Non-Clojure files get changed-line records instead. File statuses are
an open vocabulary: entries with an unknown status letter carry it
through as `{:status :unknown :raw-status token}` for renderers to mark
explicitly, rather than failing the run.

With the `text` format, the tool prints a human-readable report: a
header naming both revisions, then a `code changes:` section with one
line per updated, added or removed top-level form under `ns-name file-path`
headers, then an `other changes:` section grouping non-Clojure files by
extension. Uncertain conditions (unknown namespace, per-file analysis
errors, unknown statuses) render as explicit markers — never silently
omitted. The renderer is also available to library code as
`structdelta.text/render-result`, which takes the result map directly
and needs no git repository.

On failure (wrong number of arguments, outside a git repository, an
unknown revision, or an invalid format), it prints one error line
starting with `structdelta:` to standard error, writes nothing to
standard output, and exits 1.

The same command is available under Clojure:

```sh
clojure -M -m structdelta.cli <before> <after>
```

## Installation

### bbin

Install the `structdelta` command with [bbin](https://github.com/babashka/bbin):

```sh
bbin install hugoduncan/structdelta
```

This puts a `structdelta` executable on your path. It runs against any
git repository: change into the repository you want to diff, then run
`structdelta <before> <after>`.

To install from a local clone instead:

```sh
bbin install /path/to/structdelta
```

### Babashka tool

Clone the repository:

```sh
git clone https://github.com/hugoduncan/structdelta.git
cd structdelta
```

Run tasks from the repository root:

```sh
bb test
```

### Clojure library

Add the Git coordinate to your `deps.edn`:

```clojure
io.github.hugoduncan/structdelta {:git/url "https://github.com/hugoduncan/structdelta"
                                  :sha "<commit-sha>"}
```

## Development

Run tests:

```sh
clojure -M:test
;; or
bb test
```

Start a REPL:

```sh
clj -A:dev
```

Then connect an nREPL client.
