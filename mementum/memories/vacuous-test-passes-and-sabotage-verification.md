🔁 Vacuous test passes: the recurring shape, and sabotage as the fix

Across task 006's review passes, most "robustness" findings were tests that could pass without exercising production code. Recurring shapes seen:

- Asserting agreement between two layers where both can regress together (facade error test comparing against a call into the same broken layer) — pin against the oracle directly and additionally assert the expected property at each layer.
- Helpers that pass on nil results (`(is (:error result))` is false for nil, but `contains?`-style checks after non-map regressions throw obscurely) — guard `(map? result)` before field access; share one map-guard helper.
- Redef/shim tests where the shim never fires — assert a fired-count (positive and exact) inside the shim itself, matched by content not argument position.
- Oracles comparing a run to the same run (determinism tests) pass on unsorted output — pin order invariants explicitly with `sort`/key equality.

Verification technique that caught every case: sabotage/mutation — disable the production behaviour and confirm the test fails, then restore. Also drop regexes matching third-party error wording in favour of stable structural markers.