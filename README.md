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

Scaffolding stage only. No analysis functionality is implemented yet.
The tool is not usable for diffing.

## AI usage disclaimer

This project is developed with AI assistance. Code, documentation, and
design decisions are produced collaboratively by a human developer and
AI coding agents.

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