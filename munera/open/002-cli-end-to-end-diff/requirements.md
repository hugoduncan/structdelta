# Requirements: CLI end-to-end diff of two Clojure files

## Purpose

Make structdelta usable end to end for the first time. Connect the
existing comparison function (`structdelta.core/compare-top-level-forms`)
to a command-line entry point so a user can run:

```sh
bb diff before.clj after.clj
```

and receive the structural difference as EDN on standard output.

## Context

- Task 001 delivered `compare-top-level-forms` with full tests. The
  library side of the pipeline works.
- `structdelta.cli/-main` is a placeholder that prints "not yet
  implemented".
- The README already promises Babashka usability; this task delivers
  the first runnable path.

## Requirements

- R1. Accept exactly two file paths as command-line arguments: the
  before file, then the after file.
- R2. Read both files and compare them with
  `structdelta.core/compare-top-level-forms`.
- R3. Print the comparison result as EDN to standard output.
- R4. Exit with a non-zero status when: usage is wrong (not exactly
  two arguments), a file cannot be read, or parsing of either file
  fails. In these cases print an error message to standard error and
  no diff to standard output.
- R5. Be runnable from the repository root via a Babashka task
  (`bb diff <before> <after>`).
- R6. Work under both Clojure (`clojure -M -m structdelta.cli ...`)
  and Babashka, with no code changes between them.
- R7. Update the README to document the `bb diff` command. The README
  currently documents only `bb test` and `bb install`. The new
  documentation must show how to run `bb diff <before> <after>` and
  describe the output (EDN on standard output) and failure behaviour
  (error on standard error, non-zero exit status).

## Example

`before.clj`:

```clojure
(def foo 1)
```

`after.clj`:

```clojure
(def foo 1)
(def bar 2)
```

Run: `bb diff before.clj after.clj`

Output (standard output):

```edn
{:added [(def bar 2)] :removed []}
```

Exit status: 0.

## Domain and range

- Input domain: exactly two filesystem paths to files containing
  Clojure source text (any valid or invalid Clojure text).
- Output range: on success, one EDN map with `:added` and `:removed`
  collections on standard output, exit status 0. On failure, an error
  message on standard error, no diff on standard output, non-zero exit
  status.

## Constraints from the wider project

- No loading or evaluation of analysed code (project quality
  requirement). The CLI must not evaluate file contents; it relies on
  the existing parse-only comparison. This rules out approaches that
  read files with evaluation-enabled readers.
- Deterministic output (project quality requirement): the same two
  files must always produce byte-identical output.
- Compatibility with both Clojure and Babashka (project quality
  requirement) constrains R6: no JVM-only APIs in the CLI path.
- The comparison result shape is fixed by task 001; the CLI must not
  reshape it.

## Scope decisions (fixed for this task)

- File-vs-file only. Git revision input is deferred.
- Output is the raw EDN result map. A formatted or human-readable
  rendering is deferred.
- The public output schema (project R-06) remains deferred; this task
  emits the internal shape as-is.

## Out of scope

- Git integration (`bb diff HEAD~1 HEAD`, revision arguments).
- Reading from stdin, directory or namespace comparison.
- Human-readable or coloured output formats.
- Exit-status codes finer than zero/non-zero (for example distinct
  codes for parse error vs usage error).
- The versioned public EDN output schema.

These belong to later tasks.

## Criticality and maturity

structdelta is an early-stage tool with no users yet. Failure
consequences are low: a wrong exit status or message wastes a moment,
it cannot corrupt data. This justifies the simplest possible error
handling (non-zero exit plus stderr message) and defers fine-grained
exit codes. If this assessment is wrong, mark it here before design.

## Acceptance criteria

Each case is verified by a test where marked; manual verification is
marked MV.

| Case | Expected result | Verifies |
|---|---|---|
| Two valid files with one added form | EDN map with `:added` and empty `:removed` on stdout, exit 0 | R1–R3 |
| Two valid files with one removed form | EDN map with empty `:added` and `:removed` containing the removal on stdout, exit 0 (removal is half of the comparison contract; task 001 R5 and systura R-03) | R2, R3 |
| Two identical files | EDN map with empty `:added` and `:removed`, exit 0 | R2, R3 |
| No arguments given | Error on stderr, nothing on stdout, non-zero exit | R4 |
| One argument given | Error on stderr, nothing on stdout, non-zero exit | R4 |
| Three arguments given | Error on stderr, nothing on stdout, non-zero exit | R4 |
| A path does not exist | Error on stderr, nothing on stdout, non-zero exit | R4 |
| A path exists but cannot be read (for example a directory) | Error on stderr, nothing on stdout, non-zero exit | R4 |
| One file contains invalid Clojure | Error on stderr, nothing on stdout, non-zero exit | R4 |
| `bb diff` task runs from repo root (MV) | Same output as the Clojure invocation | R5, R6 |
| README documents `bb diff` usage (MV) | README shows the `bb diff <before> <after>` command and describes EDN output and failure behaviour; existing `bb test` and `bb install` documentation is unchanged | R7 |

Additional criteria:

- Output is deterministic across repeated runs (same inputs, same
  bytes) (MV; project quality requirement "Deterministic results",
  docs/requirements.md).
- No file content is evaluated during a run (test; project quality
  requirement "No loading or evaluation of analysed code",
  docs/requirements.md).

## Complexity and risks

Inherent complexity:

- Low. The comparison logic already exists; this task is argument
  handling, file reading, printing, and exit status.

Incidental complexity to avoid:

- Inventing output formatting or schema now (deferred).
- Adding git support now (deferred).
- Fine-grained exit codes (deferred).

Risks:

- Babashka/Clojure differences in argument handling or exit behaviour.
  Mitigated by R6 and the manual verification criterion.

## Open questions

None that change scope. Error message wording is left to design.