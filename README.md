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

Early stage. The `bb diff` command compares two Clojure files and
reports structural changes as EDN. As library functions, listing the
files changed between two git revisions
(`structdelta.core/changed-files-between`) and shallow checkout of a
single revision are available; end-to-end diffing of two revisions is
future work.

## AI usage disclaimer

This project is developed with AI assistance. Code, documentation, and
design decisions are produced collaboratively by a human developer and
AI coding agents.

## Usage

Diff two Clojure files:

```sh
bb diff before.clj after.clj
```

On success, the tool prints one EDN map with `:added` and `:removed`
collections to standard output and exits 0. On failure (wrong number of
arguments, unreadable file, or invalid Clojure), it prints one error
line to standard error, writes nothing to standard output, and exits
non-zero.

The same command is available under Clojure:

```sh
clojure -M -m structdelta.cli before.clj after.clj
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
