# structdelta

## Problem

structdelta is a structural diff tool for source code. It identifies
structural changes to namespaces and top-level forms between Git
revisions. It represents these changes as EDN data. Structural
comparison does not imply semantic equivalence.

## Approach

- Clojure implementation.
- rewrite-clj for parsing.
- EDN output.
- Git as the revision source.
- Usable as a Clojure library and as a Babashka command-line tool.
  Both share the same implementation.

## Maturity

Early stage. The `bb diff` command diffs two git revisions and reports
structural changes as EDN. Known limitation: revision names that move
between the start of a run and revision resolution can yield results
inconsistent with the requested range.

## AI usage disclaimer

This project is developed with AI assistance. Code, documentation, and
design decisions are produced collaboratively by a human developer and
AI coding agents.

## Usage

Diff two revisions of the current git repository. Run from inside a
repository or any subdirectory. Each revision may be any git revision
that names one commit, such as a commit SHA, tag, branch, or HEAD:

```sh
bb diff <before> <after>
# e.g. bb diff main feature/x
```

On success, the tool prints one EDN map with `:files` — one entry per
changed file — to standard output and exits 0. Each changed Clojure
file's entry carries a `:diff` key with four parts:

- `:before` and `:after` — the per-side namespace context:
  `{:namespace ns-or-nil :ns-analysis status}`. The namespace string,
  or explicit `nil` when absent; status is `:plain`, `:absent`, or
  `:incomplete` when reader conditionals block plain extraction.
- `:added` and `:removed` — description entries that report name,
  type, doc, source line range, and an occurrence label for unnamed
  forms. A change to any form part — including metadata or a
  docstring — is one removal plus one addition, like any code edit.
  Full form text is never included.

Non-Clojure files get changed-line records instead. On failure (wrong
number of arguments, outside a git repository, or an unknown revision),
it prints one error line starting with `structdelta:` to standard
error, writes nothing to standard output, and exits 1.

The same command is available under Clojure:

```sh
clojure -M -m structdelta.cli <before> <after>
```

## Installation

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

You can also build a native executable from a local clone with
`bb install`. This compiles the project's Babashka tasks into a single
binary.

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
