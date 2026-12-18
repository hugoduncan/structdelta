# Implementation log — 015

## Review

- ambiguity review added 1 new design step (ns-context seam: listed as moving to parse but not covered by the declared two-function public API; core's compare-top-level-forms calls it directly)
- ambiguity review added 1 new design step (interface contract misrepresents parse-or-error return shape as {:root ...} when it returns the raw rewrite-clj node; top-level-forms and ns-context argument descriptions affected)- ambiguity review: no new actionable feedback (requirements + design reviewed; prior findings already resolved)

## Implementation pass 1 (2026-12-18)

All three slices implemented in a single pass:

- Slice 1: Created `src/structdelta/parse.clj` with all moved functions and data. Keywords renamed to `:structdelta/...`. Three public functions: `parse-or-error`, `top-level-forms`, `ns-context`.
- Slice 2: Stripped `structdelta.core` down to orchestration (467 lines, from 973). Calls qualified via `parse/`. Tests updated: var references, keyword assertions, fixture strings. All 229 tests pass on both Clojure and Babashka. CLI smoke check passes.
- Slice 3: Created entity `SD-parse`, added relationship `SD-core-interface uses SD-parse` (with index row). Updated project decisions PD-015.01 and PD-015.03 to Decided. Systura validation clean; decisions validate clean.

## Post-review fixes

- D1 (Material): Created `systura/decisions/structdelta/decisions/D-10-extract-parse-namespace.md`. Content drawn from PD-015.01, TD-015.02, and design.md interface contracts. Validated with `systura.py decisions review validate` — outcome: complete, no diagnostics.
- TS-01 (Advisory): Added `[structdelta.parse]` to `test/structdelta/core_test.clj` require vector. Tests pass on both Clojure (229 tests, 0 failures) and Babashka.
