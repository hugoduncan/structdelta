# SD-core-interface Core interface

## Definition

The programmatic entry point for structdelta (`structdelta.core`). Consumers invoke it with comparison inputs (Git revisions or a revision and the working tree, plus configuration) and receive structural change results as data. The public API shape is a deferred design decision; this entity names the abstraction, not its final signature.

## Boundary

Covers the library-facing capability: accepting comparison inputs and returning analysis results. Excludes argument parsing, terminal output formatting, Git plumbing details, and the internal parsing/comparison pipeline.

## Identity rationale

Library consumers reference this entry point independently of the CLI; its input and output contracts need a stable identity while the API is still being designed.

## Kind labels

- interface

## Source locators

- src/structdelta/core.clj

## Relationships

### returns SD-delta-report

Can return structural change results described by the delta report abstraction; success and completeness are not guaranteed, and uncertainty is part of the result contract.

### uses SD-parse

Relies on the parsing layer for syntax-tree conversion: calls `parse-or-error`, `top-level-forms`, and `ns-context` to convert source strings into comparable form data and namespace context.