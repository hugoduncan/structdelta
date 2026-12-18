# Steps: Extract rewrite-clj parsing from structdelta.core

## Slice 1: Create `structdelta.parse` and move code

- [ ] Create `src/structdelta/parse.clj` with `(ns structdelta.parse ...)` including `rewrite-clj.node` and `rewrite-clj.parser` requires.
- [ ] Move private data definitions from core: `tagged-literal-discriminator` (change `::tagged-literal` to explicit `:structdelta/tagged-literal`), `reader-conditional-markers`, `value-binding-heads`, `plain-definition-heads`, `docstring-definition-heads`, `named-heads`.
- [ ] Move all private parsing/conversion functions from core (lines ~9–520): `one-line`, `parse-root`, `filtered-children`, `form-value`, `top-level-reader-conditional?`, `token-sexpr`, `safe-sexpr`, `doc-from-map-sexpr`, `scan-meta-node-for-doc`, `meta-region-tail`, `read-meta-region`, `pre-name-walk`, `pre-name-region`, `explicit-meta-doc`, `post-name-docstring`, `describe-node`, `form-location`, `describe-top-level-forms`.
- [ ] Make three functions public: `parse-or-error`, `top-level-forms`, `ns-context`. Keep everything else private.
- [ ] Rename all conversion keywords in moved code: `::fn` → `:structdelta/fn`, `::syntax-quote` → `:structdelta/syntax-quote`, `::eval` → `:structdelta/eval`, `::meta` → `:structdelta/meta`.
- [ ] Verify the new namespace compiles (`clojure -e "(require 'structdelta.parse)"`).

## Slice 2: Rewire core and update tests

- [ ] In `structdelta.core`: remove all moved functions and data definitions; remove rewrite-clj requires.
- [ ] Add `(require [structdelta.parse :as parse])` to `structdelta.core`.
- [ ] Keep private `one-line` in core (duplicate per TD-015.03).
- [ ] In `compare-top-level-forms`: replace `parse-or-error` with `parse/parse-or-error`, `top-level-forms` with `parse/top-level-forms`, `ns-context` with `parse/ns-context`.
- [ ] Verify AC 1: `rg -l rewrite-clj src` lists only `structdelta.parse`.
- [ ] Verify AC 2: confirm four public functions (`compare-top-level-forms`, `changed-files-between`, `diff-revision-range`, `diff`) remain in core with unchanged arities.
- [ ] In `test/structdelta/core_test.clj`: update `#'structdelta.core/parse-root` → `#'structdelta.parse/parse-root`; update direct calls from `structdelta.core/top-level-forms` → `structdelta.parse/top-level-forms` (public function, no var dereference).
- [ ] Update keyword assertions: `:structdelta.core/meta` → `:structdelta/meta`, `:structdelta.core/fn` → `:structdelta/fn`, etc.
- [ ] Update fixture source strings containing `structdelta.core/tagged-literal` → `structdelta/tagged-literal` (lines ~603, 611, 723–735).
- [ ] Run full test suite on Clojure (`clojure -M:test`). Verify AC 3.
- [ ] Run full test suite on Babashka (`bb test`). Verify AC 3.
- [ ] CLI smoke check: run structdelta on the structdelta repository itself, comparing two existing commits that contain Clojure changes (e.g. `bb diff HEAD~1 HEAD`); confirm equal output before and after. Verify AC 4.

## Slice 3: Systura entity and decisions

- [ ] Create `systura/entities/structdelta/entities/SD-parse.md` with Definition, Boundary, Identity rationale, Kind labels (implementation), Source locators (`src/structdelta/parse.clj`), and Relationships to `SD-core-interface`.
- [ ] Add row to `systura/entities/structdelta/entities-index.tsv`.
- [ ] Record extraction decision in `project-decisions.md` (update PD-015.01 status from Proposed to Decided).
- [ ] Run Systura entities validation checks per AC 5.
- [ ] Run `python3 .psi/skills/systura/scripts/systura.py decisions review validate`.