# structdelta

A structural diff tool for source code.

## Problem

Text-based diffs show line changes. They do not say which namespaces or
top-level forms changed, so automated analysis must re-derive structure
from diff hunks.

`structdelta` identifies structural changes to namespaces and top-level
forms between Git revisions and reports them as EDN data. Structural
comparison does not imply semantic equivalence.

``` sh
bb diff --format text 9f6634e 0f659f8
structdelta: 9f6634e (9f6634e2) .. 0f659f8 (0f659f8d)

code changes:

structdelta.cli-test test/structdelta/cli_test.clj
  ~ text-format-integration-over-full-fixture-succeeds :deftest 269–314 → 269–314
structdelta.text src/structdelta/text.clj
  ~ range-text :defn- 47–56 → 47–55
  ~ form-line :defn- 137–153 → 136–149
  ~ updated-line :defn- 155–181 → 151–175
  ~ render-code-entry :defn- 183–209 → 177–203
  + range-summary :defn- 249–260
  - lines-tail :defn- 262–276
```

## AI usage disclaimer

This project is developed with AI assistance. Code, documentation, and
design decisions are produced collaboratively by a human developer and AI
coding agents.

## Installation

Install the `structdelta` command with [bbin](https://github.com/babashka/bbin):

```sh
bbin install hugoduncan/structdelta
```

To install from a local clone instead:

```sh
bbin install /path/to/structdelta
```

As a Clojure library, add the Git coordinate to your `deps.edn`:

```clojure
io.github.hugoduncan/structdelta
 {:git/url "https://github.com/hugoduncan/structdelta"
  :sha "<commit-sha>"}
```

## Usage

Change into a git repository (or a subdirectory), then run:

```sh
# Staged (index) content vs working tree (no arguments)
structdelta

# One revision vs working tree
structdelta <rev>

# Two revisions
structdelta <before> <after>   # e.g. structdelta main feature/x

# Range tokens
structdelta main..feature/x    # same as two arguments
structdelta main...feature/x   # merge-base(main, feature/x) vs feature/x

# Staged content (index vs HEAD or index vs a specific revision)
structdelta --cached
structdelta --cached <rev>
```

Revision arguments may be any git revision that names one commit, such as
a commit SHA, tag, branch, or HEAD.

Select the output format with `--format` or `-f`:

```sh
structdelta -f text <before> <after>
```

The formats are `edn` (the default) and `text`. The EDN output describes
changed files under a `:files` key; each changed Clojure file carries an
added/removed/updated analysis of its top-level forms. Non-Clojure files
get changed-line records. The text output is a human-readable report.

The same command is available under Clojure:

```sh
clojure -M -m structdelta.cli <before> <after>
```

On failure (wrong arguments, outside a git repository, an unknown
revision, or an invalid format), it prints one error line starting with
`structdelta:` to standard error and exits 1.

For the full EDN output schema and library API, see
[docs/architecture.md](docs/architecture.md).

## Maturity

Early stage. The API may change between versions. It works for its core
use case: diffing Clojure source between git revisions. Known limitation:
revision names that move between the start of a run and revision
resolution can yield results inconsistent with the requested range.

## Development

```sh
bb test           # or: clojure -M:test
clj -A:dev        # start a REPL, then connect an nREPL client
```
