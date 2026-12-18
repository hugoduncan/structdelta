# SD-parse Parsing layer

## Definition

The parsing and conversion layer (`structdelta.parse`). Owns all rewrite-clj interaction: syntax-tree parsing, node traversal, form-value conversion (including special-node sentinels for anonymous functions, tagged literals, syntax-quote, eval, and metadata), and description extraction (type/name/doc rules). Exposes a minimal public API consumed by the core interface.

## Boundary

Covers rewrite-clj dependency, syntax-to-EDN conversion, node classification, and identity-description derivation. Excludes diff orchestration, comparison logic, pairing, labelling, Git plumbing, CLI, and output formatting.

## Identity rationale

The parsing seam is a stable architectural boundary: it defines the interface between raw syntax trees and structdelta's EDN-level representation. Its conversion rules and sentinel shapes need a stable identity independent of the orchestration that consumes them.

## Kind labels

- interface

## Source locators

- src/structdelta/parse.clj

## Relationships