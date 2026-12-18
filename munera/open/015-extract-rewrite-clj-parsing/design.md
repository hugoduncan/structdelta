# Design — 015: Extract rewrite-clj parsing from structdelta.core

## Chosen design

Extract a single new namespace `structdelta.parse` that owns all
rewrite-clj interaction and syntax-tree-to-EDN conversion.
`structdelta.core` keeps its four public functions and delegates to the
new namespace via one entry point.

### New namespace: `structdelta.parse`

Moves from `structdelta.core`:

| Function | Visibility in new ns | Notes |
|----------|---------------------|-------|
| `one-line` | private (used by `parse-or-error`) | Also used by `compare-top-level-forms` for error wrapping — see seam below |
| `parse-root` | private | Internal to parse |
| `parse-or-error` | **public** | Called from core's `compare-top-level-forms` |
| `filtered-children` | private | |
| `form-value` | private | |
| `top-level-reader-conditional?` | private | |
| `token-sexpr` | private | |
| `safe-sexpr` | private | |
| `doc-from-map-sexpr` | private | |
| `scan-meta-node-for-doc` | private | |
| `meta-region-tail` | private | |
| `read-meta-region` | private | |
| `pre-name-walk` | private | |
| `pre-name-region` | private | |
| `explicit-meta-doc` | private | |
| `post-name-docstring` | private | |
| `describe-node` | private | |
| `form-location` | private | |
| `describe-top-level-forms` | private | |
| `ns-context` | **public** | Called directly from core's `compare-top-level-forms` (lines 680–681) |
| `tagged-literal-discriminator` | private (const) | |

### Public API of `structdelta.parse`

Three public functions:

```clojure
(parse-or-error ^String input-name ^String source)
;; → <rewrite-clj root node> | {:error msg}

(top-level-forms root)
;; → [[form-value desc-map] ...]

(ns-context root)
;; → {:namespace str-or-nil, :ns-analysis :plain|:incomplete|:absent}
```

This is the minimal seam: `compare-top-level-forms` calls these three.
User ruling (2026-12-18): any function core needs after the extraction
must be public here. Verified against the call graph — core's only
other dependency on moving code is `one-line`, which is duplicated in
core rather than exported (see below), so no fourth public function is
needed. `ns-context` must be public because core reads it directly
(lines 680–681) after calling `top-level-forms`; it uses rewrite-clj
helpers internally, so it cannot stay in core without leaking parsing
concerns there.

### The `one-line` duplication problem

`one-line` is used in two places inside core's orchestration (wrapping
exceptions at lines ~760 and ~889). Two options:

1. Make `one-line` public from `structdelta.parse`.
2. Keep a private copy of `one-line` in core.

**Decision:** keep `one-line` as a private function in both namespaces.
It is one line of logic, already noted as intentionally duplicated with
`git.clj`, and widening the public API for it would leak parsing concerns.
This matches D4's acceptance of small duplication.

### Keyword rename

All conversion keywords change namespace:

| Old | New |
|-----|-----|
| `:structdelta.core/fn` | `:structdelta/fn` |
| `:structdelta.core/syntax-quote` | `:structdelta/syntax-quote` |
| `:structdelta.core/eval` | `:structdelta/eval` |
| `:structdelta.core/meta` | `:structdelta/meta` |
| `::tagged-literal` | `:structdelta/tagged-literal` (via explicit namespace qualification in the set discriminator) |

The `tagged-literal-discriminator` set currently uses `::tagged-literal`,
which resolves to `:structdelta.core/tagged-literal`. After extraction it
lives in `structdelta.parse`, so `::tagged-literal` would become
`:structdelta.parse/tagged-literal`. To keep the keyword clean and stable,
replace with an explicit qualified keyword: `:structdelta/tagged-literal`.

### Changes to `structdelta.core`

- Remove all functions listed above.
- Remove `rewrite-clj.node` and `rewrite-clj.parser` requires.
- Add `(require [structdelta.parse :as parse])`.
- In `compare-top-level-forms`: replace `parse-or-error` with
  `parse/parse-or-error`, replace `top-level-forms` with
  `parse/top-level-forms`, replace `ns-context` with
  `parse/ns-context`.
- Keep the private `one-line` (unchanged).

### Test updates

- Replace any `#'structdelta.core/form-value` etc. var references with
  `#'structdelta.parse/...`.
- Replace pinned keywords (`:structdelta.core/fn` → `:structdelta/fn`,
  etc.) in test assertions.

### Systura entity

Create a new entity `SD-PARSE` (or similar ID per the model's existing
naming scheme) representing the parsing/conversion layer. Add it to the
`structdelta` (SD) entities model. Record extraction as a decision in
the decisions model and in `project-decisions.md`.

## Rejected alternatives

- **Two namespaces** (parse vs describe): rejected for now — requirements
  suggest one namespace, and splitting further without evidence of pain
  adds churn. Single ns first; split if it earns its keep.
- **Widening visibility** (making `form-value`, `describe-node` public):
  rejected — no consumer outside core needs them today; only the three
  entry points above are called by orchestration.

## Interface contracts

`structdelta.parse/parse-or-error`: same signature and return shape as
the current private `parse-or-error`. On success returns the raw
rewrite-clj root node directly (no envelope); on parse failure returns
`{:error msg}`, message one-line. Callers distinguish the two by
checking for `:error`.

`structdelta.parse/top-level-forms`: takes a parsed root (the raw root
node returned by `parse-or-error` on success), returns the same vector
of `[form-value desc-map]` pairs as today. The desc-map keys (`:type`,
`:name`, `:doc`, `:occurrence`) are unchanged; only internal keyword
namespaces shift per the table above.

`structdelta.parse/ns-context`: takes a parsed root (the raw root node
returned by `parse-or-error` on success), returns the same map as
today: `{:namespace str-or-nil, :ns-analysis
:plain|:incomplete|:absent}`. No behaviour change; signature and return
shape are identical to the current private function in core.

## Risks and mitigations

- **Keyword collision**: user-authored vectors shaped like
  `[:structdelta/fn ...]` would collide. Same accepted edge case as
  before; just a namespace rename, not a semantic change.
- **Babashka compatibility**: no new dependencies; pure namespace move.