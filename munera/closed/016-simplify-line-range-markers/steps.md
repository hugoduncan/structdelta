# Steps: Simplify line-range markers in text output

## Slice 1 — Formatting changes in text.clj (D1–D6)

- [x] Strip `lines` prefix from `range-text`: emit bare `"7"` / `"12–15"` instead of `"lines 7"` / `"lines 12–15"`
- [x] Remove `side-label` parameter from `form-line`; update call sites in `render-file-entry`
- [x] Remove label argument from `updated-line`'s local `side-range` helper; drop `"old"`/`"after"` prefix
- [x] Strip `lines` prefix from `range-summary`; remove the `str/replace-first` that prepends `"lines "`
- [x] Remove em-dash separator and side labels (`"old"`/`"new"`) from non-Clojure file lines in `lines-tail`
- [x] Confirm mode-only rendering produces bare marker text (e.g. `"A file.md no changed lines (content identical)"`) with no separator

## Slice 2 — Test expectation updates (D7)

- [x] Update all pinned expectations in `text_test.clj` to new bare-range wording
- [x] Update all pinned expectations in `cli_test.clj` to new bare-range wording
- [x] Grep test files for residual `"lines "` / `"old lines"` / `"after lines"` / em-dash strings; confirm none remain

## Slice 3 — Verification (AC7, AC8)

- [x] Run full test suite; all tests pass (229 tests, 0 failures)
- [x] Confirm degrade-and-marker tests pass unchanged (no wording in those assertions changed)
## Slice 4 — Assessment corrections (Groups A–C)

- [x] Group A (RTI-01, TT-01, TT-02, TS-2, CS-1 partial): rename three `deftest` symbols and fix four stale comments in `text_test.clj`; no assertion changes
- [x] Group B (TT-03, TS-3, CS-1 partial): remove the em-dash separator from the `other-status-line` docstring in `text.clj`
- [x] Group C (TS-1): add one-sided degrade fixtures (`:start-row` only, `:end-row` only) pinned to `"  + foo :defn 7"`; no production code changes
- [x] Full suite green after all fixes (`clojure -M:test` and `bb test :dev`: 229 tests, 0 failures, 0 errors); grep for `labelled old` and `— ranges` returns no hits
