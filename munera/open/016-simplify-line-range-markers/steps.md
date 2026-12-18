# Steps: Simplify line-range markers in text output

## Slice 1 — Formatting changes in text.clj (D1–D6)

- [ ] Strip `lines` prefix from `range-text`: emit bare `"7"` / `"12–15"` instead of `"lines 7"` / `"lines 12–15"`
- [ ] Remove `side-label` parameter from `form-line`; update call sites in `render-file-entry`
- [ ] Remove label argument from `updated-line`'s local `side-range` helper; drop `"old"`/`"after"` prefix
- [ ] Strip `lines` prefix from `range-summary`; remove the `str/replace-first` that prepends `"lines "`
- [ ] Remove em-dash separator and side labels (`"old"`/`"new"`) from non-Clojure file lines in `lines-tail`
- [ ] Confirm mode-only rendering produces bare marker text (e.g. `"A file.md mode only"`) with no separator

## Slice 2 — Test expectation updates (D7)

- [ ] Update all pinned expectations in `text_test.clj` to new bare-range wording
- [ ] Update all pinned expectations in `cli_test.clj` to new bare-range wording
- [ ] Grep test files for residual `"lines "` / `"old lines"` / `"after lines"` / em-dash strings; confirm none remain

## Slice 3 — Verification (AC7, AC8)

- [ ] Run full test suite; all tests pass
- [ ] Confirm degrade-and-marker tests pass unchanged (no wording in those assertions changed)