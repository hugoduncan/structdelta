# Steps: Extract rewrite-clj parsing from structdelta.core

## Slice 1: Create `structdelta.parse` and move code

- [x] Create `src/structdelta/parse.clj` with `(ns structdelta.parse ...)` including `rewrite-clj.node` and `rewrite-clj.parser` requires.
- [x] Move private data definitions from core: `tagged-literal-discriminator` (change `::tagged-literal` to explicit `:structdelta/tagged-literal`), `reader-conditional-markers`, `value-binding-heads`, `plain-definition-heads`, `docstring-definition-heads`, `named-heads`.
- [x] Move all private parsing/conversion functions from core (lines ~9–520): `one-line`, `parse-root`, `filtered-children`, `form-value`, `top-level-reader-conditional?`, `token-sexpr`, `safe-sexpr`, `doc-from-map-sexpr`, `scan-meta-node-for-doc`, `meta-region-tail`, `read-meta-region`, `pre-name-walk`, `pre-name-region`, `explicit-meta-doc`, `post-name-docstring`, `describe-node`, `form-location`, `describe-top-level-forms`.
- [x] Make three functions public: `parse-or-error`, `top-level-forms`, `ns-context`. Keep everything else private.
- [x] Rename all conversion keywords in moved code: `::fn` → `:structdelta/fn`, `::syntax-quote` → `:structdelta/syntax-quote`, `::eval` → `:structdelta/eval`, `::meta` → `:structdelta/meta`.
- [x] Verify the new namespace compiles (`clojure -e "(require 'structdelta.parse)"`).

## Slice 2: Rewire core and update tests

- [x] In `structdelta.core`: remove all moved functions and data definitions; remove rewrite-clj requires.
- [x] Add `(require [structdelta.parse :as parse])` to `structdelta.core`.
- [x] Keep private `one-line` in core (duplicate per TD-015.03).
- [x] In `compare-top-level-forms`: replace `parse-or-error` with `parse/parse-or-error`, `top-level-forms` with `parse/top-level-forms`, `ns-context` with `parse/ns-context`.
- [x] Verify AC 1: `rg -l rewrite-clj src` lists only `structdelta.parse`.
- [x] Verify AC 2: confirm four public functions (`compare-top-level-forms`, `changed-files-between`, `diff-revision-range`, `diff`) remain in core with unchanged arities.
- [x] In `test/structdelta/core_test.clj`: update `#'structdelta.core/parse-root` → `#'structdelta.parse/parse-root`; update direct calls from `structdelta.core/top-level-forms` → `structdelta.parse/top-level-forms` (public function, no var dereference).
- [x] Update keyword assertions: `:structdelta.core/meta` → `:structdelta/meta`, `:structdelta.core/fn` → `:structdelta/fn`, etc.
- [x] Update fixture source strings containing `structdelta.core/tagged-literal` → `structdelta/tagged-literal` (lines ~603, 611, 723–735).
- [x] Run full test suite on Clojure (`clojure -M:test`). Verify AC 3.
- [x] Run full test suite on Babashka (`bb test`). Verify AC 3.
- [x] CLI smoke check: run structdelta on the structdelta repository itself, comparing two existing commits that contain Clojure changes (e.g. `bb diff HEAD~1 HEAD`); confirm equal output before and after. Verify AC 4.

## Slice 3: Systura entity and decisions

- [x] Create `systura/entities/structdelta/entities/SD-parse.md` with Definition, Boundary, Identity rationale, Kind labels (implementation), Source locators (`src/structdelta/parse.clj`), and Relationships to `SD-core-interface`.
- [x] Add row to `systura/entities/structdelta/entities-index.tsv`.
- [x] Record extraction decision in `project-decisions.md` (update PD-015.01 status from Proposed to Decided).
- [x] Run Systura entities validation checks per AC 5.
- [x] Run `python3 .psi/skills/systura/scripts/systura.py decisions review validate`.
## Post-review fixes (assessment batch)

- [x] D1 (Material): Create `systura/decisions/structdelta/decisions/D-10-extract-parse-namespace.md` recording the parse-namespace extraction as a systura decision. Verified: `validate` passes.
- [x] TS-01 (Advisory): Add `[structdelta.parse]` to `core_test.clj` `:require` vector to make the dependency explicit. Verified: all tests pass.
