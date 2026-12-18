# Design: Simplify line-range markers in text output

Status: draft.

## Chosen design

The change is entirely local to `src/structdelta/text.clj`. No result-map
keys, no computation logic, and no section structure changes. An uncommitted
prototype exists in `refs/stash` ("uncommitted text.clj format change"); the
design below confirms and refines its approach.

### D1. Strip the `lines` prefix from `range-text`

`range-text` currently emits `"lines 7"` or `"lines 12–15"`. It will emit
bare ranges: `"7"`, `"12–15"`. The marker (`+`, `-`, `~`) and status letter
(`A`, `M`, `D`) carry direction, so the word `lines` is redundant.

- Single-line → one number (e.g. `7`).
- Span → en-dash (e.g. `12–15`).
- Missing endpoint → degrade to present side; neither present → no range text.

### D2. Remove `side-label` parameter from `form-line`

`form-line` currently takes `[marker side-label e]` where `side-label` is
`"after"` or `"old"`. The prototype drops the second argument entirely:

- Named forms: `+ foo :defn 12–15` (was `+ foo :defn after lines 12–15`).
- Unnamed forms: `+ (:defn) 12–15` (was `+ (:defn) after lines 12–15`).

Call sites (`render-file-entry`) simplify to `(form-line "+" %)`.

### D3. Remove label argument from `updated-line`'s `side-range`

`updated-line` builds a local `side-range` helper that currently prepends
`"old"` or `"after"`. The prototype removes the label, producing:

`~ foo :defn 10–14 → 12–15` (older side first, newer side second).

### D4. Strip `lines` prefix from `range-summary`

`range-summary` collects spans then prepends `"lines "`. The prototype
removes the prefix and the `str/replace-first` call, joining bare ranges:

`M notes.md 2, 10–12`.

### D5. Remove `—` separator and side labels from non-Clojure lines

`lines-tail` currently emits `"— old lines 30–44"` or
`"— new lines 2, 4"`. The prototype:

- Drops the em-dash separator.
- Drops the `old`/`new` label (the status letter carries direction).
- Emits bare range text: `D gone.md 1–3`, `M notes.md 2, 4`.
- For mode-only changes (empty `:lines` vector), emits just the marker
  string from `(markers :mode-only)` without any separator — e.g. if the
  marker is `"mode only"` that word appears bare on the line.

### D6. Mode-only marker wording (R6)

With the `— ...` framing removed, mode-only non-Clojure changes need an
unambiguous, greppable indicator. The existing `(markers :mode-only)` map
value is already distinct. If it is a bare string like `"mode only"`, it
renders as e.g. `A file.md mode only` — still a full line with status letter,
path, and explicit marker text. This satisfies R6/AC5.

No wording change to the markers map itself; only the surrounding formatting
drops the separator.

### D7. Test pin updates

All pinned expectations in `text_test.clj` and `cli_test.clj` that assert
the old `lines`, side-label, or em-dash wording must change to bare-range
wording. These are mechanical string replacements; no structural test
changes expected.

### D8. README check

README does not contain text-output range examples (confirmed by inspection).
No documentation change needed for AC9.

## What does not change

- `render-result` / `render-entry` signatures and return types.
- Pure, total, never-throw properties of the renderer.
- Byte-identical double render.
- EDN output format.
- Range computation or git sourcing logic.
- Section ordering and grouping logic.
- Marker characters themselves (`+`, `-`, `~`, `A`, `M`, `D`, `R`).

## Open questions (non-blocking)

None identified. The requirements are unambiguous and the prototype in stash
aligns with every acceptance criterion.