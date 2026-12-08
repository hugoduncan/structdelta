# Design: CLI end-to-end diff of two Clojure files

## Summary

Turn `structdelta.cli` from a placeholder into a working command-line
entry point. The CLI accepts exactly two file paths, reads both files,
delegates comparison to the existing
`structdelta.core/compare-top-level-forms`, and prints the result map
as EDN on standard output. Failures (wrong argument count, unreadable
file, parse error) print one message to standard error and exit
non-zero with nothing on standard output. A `bb diff` task in
`bb.edn` invokes the same `-main`, so Babashka and Clojure share one
implementation with no code changes between them (R6).

## Interface

```clojure
(structdelta.cli/-main & args)
;; entry point for `clojure -M -m structdelta.cli <before> <after>`
;; and for the `bb diff` task. Exits via System/exit.

(structdelta.cli/run args out err)
;; pure-ish core of the CLI: returns an integer exit status (0 or 1),
;; writes the diff to `out` on success, or one error line to `err` on
;; failure. Never throws for bad input. Tests call this directly with
;; java.io.StringWriter buffers.
```

Behaviour of `run`:

1. If `(count args)` is not 2: write a usage line to `err`, return 1.
2. For each path in order (before, then after): if the path is not a
   regular file (`(.isFile (java.io.File p))`), write
   `structdelta: <path>: not a readable file` to `err`, return 1.
   Otherwise `slurp` it inside `try/catch`; on exception write
   `structdelta: <path>: <exception message>` to `err`, return 1.
3. Call `(compare-top-level-forms before-source after-source)`. If the
   result contains `:error`, write `structdelta: <message>` to `err`
   (the core message already names `before` or `after`), return 1.
4. Otherwise write `(pr-str result)` followed by a newline to `out`,
   return 0.

`-main` is `(System/exit (run *command-line-args* *out* *err*))`.

## Algorithm and data flow

No new algorithms. The design is argument handling, file reading, one
delegation call, printing, and exit status:

- Argument count check: `count` on a vector, O(1).
- File reading: `slurp` to a string; the regular-file pre-check makes
  missing-path and directory failures deterministic instead of relying
  on platform-specific exception behaviour.
- Comparison: unchanged task 001 function; result shape is not
  reshaped (requirements constraint).
- Printing: `pr-str` produces one line of EDN; a single `println` to
  the supplied stream.

## Design decisions

### D1. Logic lives in `run`, `-main` is a thin exit wrapper

`run` takes args and both streams as data and returns an exit status.
This makes every acceptance case testable in-process: tests supply
temp files and `StringWriter`s, call `run`, and assert on the returned
status and captured output. No process spawning, no global stream
capture, no `System/exit` interception.

Alternative considered: put all logic in `-main` and test by spawning
processes. Rejected: slow, and Babashka/Clojure process differences
would make tests runtime-specific, working against R6.

### D2. Exit status is 0 or 1 only; `System/exit` for termination

The requirements fix zero/non-zero granularity (fine-grained codes are
out of scope). `run` returns the status as a value; `-main` converts it
to a process exit with `System/exit`, which behaves identically under
Clojure and Babashka. On success `-main` exits 0 explicitly, so both
runtimes terminate the same way regardless of what follows in a task
wrapper.

### D3. Regular-file pre-check plus `try/catch` for reading

`(when-not (.isFile f) ...)` covers both "does not exist" and "is a
directory" (and other non-regular files) with one deterministic check;
the `try/catch` around `slurp` covers remaining IO errors (permissions,
IO failures). `java.io.File` is available in both Clojure and Babashka.

Alternative considered: rely on exceptions from `slurp` alone. Rejected:
whether reading a directory throws, and with what message, varies by
platform; the acceptance criteria include a directory case that must
fail reliably.

### D4. Output is `(pr-str result)` plus newline, unreshaped

The requirements forbid reshaping the task 001 result. `pr-str` on the
result map prints exactly `{:added [...], :removed [...]}` as in the
requirements example. Determinism: `:added`/`:removed` are vectors in
source order (task 001 D3); the two-key map's print order is fixed by
the hash-map implementation, which is identical in Clojure and
Babashka, so repeated runs and both runtimes produce byte-identical
output.

Alternative considered: hand-built output with explicit key ordering.
Rejected: unnecessary complexity and a reshaping risk for no gain; the
map has exactly two keys whose order is already stable.

### D5. Error messages: one line on stderr, prefixed `structdelta:`

Wording was left to design (requirements open question). Format:
`structdelta: <detail>`, where detail names the path or carries the
core parse-error message. One line per failure, always to `err`, never
accompanied by stdout output. No stack traces: failures are expected
user errors, and the criticality assessment (low consequence) justifies
the simplest handling.

### D6. Babashka wiring: a `diff` task in `bb.edn` calling `-main`

Add to `bb.edn`:

```edn
:requires ([structdelta.cli])   ;; added to the existing task requires
diff {:doc "Diff two Clojure files: bb diff <before> <after>"
      :task (apply structdelta.cli/-main *command-line-args*)}
```

Babashka strips the task name from `*command-line-args*`, so `bb diff
a.clj b.clj` passes exactly `["a.clj" "b.clj"]`. The task adds no logic;
it is a call into the shared implementation (R5, R6).

Alternative considered: shelling out to `clojure -M -m ...` from the bb
task. Rejected: requires a JVM and Clojure install, defeating the point
of Babashka support.

### D7. Tests in a new `structdelta/cli_test.clj`, registered in the runner

Tests use `create-temp-file`/temp dirs for inputs and `StringWriter`
for streams, calling `run` directly (per D1). The test-runner requires
and runs the new namespace alongside `core-test`. This covers all
test-marked acceptance cases including exit statuses, without process
spawning.

## Coverage of acceptance criteria

| Criterion | Covered by |
|---|---|
| Added form → EDN map on stdout, exit 0 (R1–R3) | Interface step 4; D4 |
| Removed form → `:removed` populated, exit 0 (R2, R3) | Step 4 delegates to core, which returns both sides unchanged |
| Identical files → empty `:added`/`:removed`, exit 0 | Step 4; core returns empty vectors for equal inputs |
| No / one / three arguments → stderr, no stdout, non-zero (R4) | Step 1; D2; tested via `run` with 0/1/3 args (D7) |
| Path does not exist → error, non-zero (R4) | Step 2 `.isFile` check; D3 |
| Path is a directory → error, non-zero (R4) | Step 2 `.isFile` check; D3 (deterministic, platform-independent) |
| Invalid Clojure in one file → error, non-zero (R4) | Step 3: core returns `{:error msg}` naming before/after; D5 |
| `bb diff` runs from repo root, same output as Clojure (MV, R5/R6) | D6: task calls the same `-main`; D2/D4 make both runtimes identical |
| README documents `bb diff` (MV, R7) | Plan adds a README section showing `bb diff <before> <after>`, EDN-on-stdout output, and stderr/non-zero-exit failure behaviour; existing `bb test`/`bb install` text untouched |
| Deterministic output across runs (MV) | D4: source-order vectors + stable map print order |
| No evaluation of file content (test) | The CLI only calls `compare-top-level-forms`, which parses via rewrite-clj without evaluation (task 001 D6); no reader with eval, no `load-file`. Test: a file containing `(throw (Exception. "boom"))` as a top-level form diffs successfully (exit 0) — evaluation would throw, parsing does not |

No acceptance criterion is left uncovered. No design choice blocks
planning.

## Invariants

- `run` is total: it never throws for any argument list or file state;
  every failure path returns 1 with exactly one line on `err`.
- Standard output receives the diff if and only if the exit status is 0.
- The result map printed on success is byte-for-byte the `pr-str` of
  the core result; no key is added, removed, or reordered by the CLI.
- `-main` performs no logic beyond delegating to `run` and exiting.

## Assumptions

- Any two arguments that are not exactly two in count are treated as a
  usage error; there is no flag parsing (`--help` etc.) in this task,
  consistent with the out-of-scope list.
- Error message wording (`structdelta: ...`) is a design choice, not a
  requirement; tests assert on presence of the path or core message,
  not exact wording, to keep wording changeable.

## Out of scope (unchanged from requirements)

Git/revision input, stdin, directories/namespaces as inputs, formatted
or coloured output, fine-grained exit codes, versioned public EDN
schema.

Ready to plan.