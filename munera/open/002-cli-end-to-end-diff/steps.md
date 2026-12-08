# Steps: CLI end-to-end diff of two Clojure files

## Slice 1: CLI implementation and tests

- [x] Implement `structdelta.cli/run` per design Interface steps 1–4:
      argument count check; `.isFile` pre-check + `slurp` in `try/catch`
      per path (before, then after); delegate to
      `compare-top-level-forms`; success prints `(pr-str result)` +
      newline to `out`, returns 0; failure prints one
      `structdelta: <detail>` line to `err`, returns 1 (D1–D5)
- [x] Verify with a quick REPL check: `run` on a temp file pair returns
      0 and prints the expected map; `run` with wrong arg count returns
      1 with a stderr line
- [x] Replace placeholder `-main` with
      `(System/exit (run *command-line-args* *out* *err*))` (D1, D2)
- [x] Manual check: `clojure -M -m structdelta.cli` with no args exits
      non-zero with usage on stderr; with two valid files prints the
      diff and exits 0
- [x] Add `test/structdelta/cli_test.clj` (temp files/dirs,
      `StringWriter`s, call `run` directly — D7) and register it in
      `structdelta.test-runner`: require `[structdelta.cli-test]` and
      add `'structdelta.cli-test` to the existing `t/run-tests` call
      in `-main` (there is no separate `run-tests` function)
- [x] Success-path tests: added form; removed form; identical files →
      status 0, stdout is the expected `pr-str` map + newline (R1–R3)
- [x] Argument-count tests: 0, 1, and 3 args → status 1, empty stdout,
      one stderr line (R4)
- [x] File-failure tests: missing path (both positions); directory as a
      path → status 1, stderr names the path (R4, D3)
- [x] Parse-failure tests: invalid `before` and invalid `after` →
      status 1, stderr contains the core error message naming the
      failing input (R4)
- [x] No-evaluation test: file with `(throw (Exception. "boom"))` as a
      top-level form diffs successfully, status 0
- [x] Determinism test: two `run` calls with equal inputs produce
      identical stdout strings
- [x] Run `clj -M:test`; full suite green
- [x] Run `bb test` after Slice 1 (the shared test runner changed);
      confirm it is still green

## Slice 2: Babashka wiring, end-to-end verification, README

- [x] Add `diff` task to `bb.edn`: extend task `:requires` with
      `[structdelta.cli]`; task body
      `(apply structdelta.cli/-main *command-line-args*)` (D6, R5)
- [x] Check `bb diff` with no args exits non-zero with usage on stderr;
      `bb test` still green
- [x] MV: run the requirements example under both `bb diff` and
      `clojure -M -m structdelta.cli`; confirm byte-identical stdout,
      exit 0 (R5, R6)
- [x] MV: run one failure case (e.g. missing file) under both runtimes;
      confirm non-zero exit, stderr-only output (R4, R6)
- [x] Update README with a Usage section: `bb diff <before> <after>`,
      EDN on stdout, error on stderr + non-zero exit on failure; also
      document the Clojure invocation; leave `bb test`/`bb install`
      docs unchanged (R7); update the Maturity section so it no longer
      claims the tool is unusable for diffing (task-decisions.md)
- [x] Run `bb fmt check` and `bb lint`; confirm both pass on the new
      files (`src/structdelta/cli.clj`, `test/structdelta/cli_test.clj`)
- [x] Record verification outcomes in implementation.md

## Follow-up: test-shaper review

- [x] Replace `.contains` with `str/includes?` in `directory-as-path`
      test (line 84 of `cli_test.clj`) to match the assertion style
      used everywhere else in the file

## Follow-up: docs review

- [x] Update `docs/requirements.md` "Current scope note" — it still
      claims "no functionality is implemented", which is stale after
      tasks 001 and 002 delivered working comparison and CLI

## Follow-up: code-shaper review

- [x] Extract a `fail` helper in `cli.clj` to reduce nesting depth in
      `run`: the error-handling pattern `(do (print-line! err (str
      "structdelta: " msg)) 1)` is repeated four times, producing four
      levels of nested `let`/`if`. A small private helper like
      `(defn- fail [err msg] (print-line! err (str "structdelta: "
      msg)) 1)` would flatten each branch to a single call and make the
      happy path easier to follow

## Follow-up: code-shaper review (second pass)

- [ ] Rename `fail` to `fail!` in `cli.clj`: `fail` writes to the error
      stream (side effect) but lacks the bang suffix, while `print-line!`
      — which also writes to a stream — has one. The Clojure convention
      is to use a bang for functions with side effects. Rename the
      function and update all call sites in `run`