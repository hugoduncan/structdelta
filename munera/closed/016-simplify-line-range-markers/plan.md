# Plan: Simplify line-range markers in text output

## Approach

All changes are local to `src/structdelta/text.clj` (formatting) and test expectation strings in `text_test.clj` and `cli_test.clj`. No logic, keys, or signatures change. We apply the design decisions D1–D6 in order, then update pinned test expectations (D7), then verify full suite passes (AC7/AC8).

## Slices

### Slice 1: Formatting changes in text.clj

Apply D1–D6 to `text.clj`:

1. **Strip `lines` prefix from `range-text`** (D1): emit bare numbers/spans.
2. **Remove `side-label` from `form-line`** (D2): simplify arity and call sites in `render-file-entry`.
3. **Remove label from `updated-line`'s `side-range`** (D3): drop `"old"`/`"after"` prefix.
4. **Strip `lines` prefix from `range-summary`** (D4): remove the `str/replace-first` prepending `"lines "`.
5. **Remove em-dash and side labels from non-Clojure lines** (D5): simplify `lines-tail`.
6. **Mode-only marker wording** (D6): no change to markers map; confirm rendering is bare marker text (e.g. `"A file.md mode only"`).

### Slice 2: Test expectation updates

Update all pinned strings in `text_test.clj` and `cli_test.clj` that assert old wording (`"lines N"`, `"old lines"`, `"after lines"`, `"— "`) to bare-range wording. These are mechanical string replacements (D7).

### Slice 3: Full-suite verification

Run the full test suite. Confirm all text/CLI tests pass with new expectations and that degrade/marker tests still pass unchanged (AC8). Confirm no stale old-wording assertions remain via grep.