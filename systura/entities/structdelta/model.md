# SD structdelta abstractions

## Purpose

Describe the core abstractions of structdelta: what the tool accepts, what it produces, and how its interfaces relate to the analysis capability. The model is intentionally minimal while the design is early; it gives stable references for decisions that are still deferred (public API, EDN schema, IR, form identity rules).

## Subject

The structdelta structural diff tool: its programmatic interface, command-line interface, and versioned delta report output.

## Scope

Includes the library entry point, the command-line entry point, and the delta report as a value abstraction. Excludes runtime objects, parameters, fields, expressions, call sites, individual Git revisions, and parsed source forms. The internal analysis pipeline (parsing, comparison, identity matching) is out of scope until its design decisions are made; those abstractions will be added to this model when designed.

## Membership criteria

Include an abstraction when independent references and relationships justify it: interfaces that consumers invoke or consume, and output contracts that multiple producers or consumers refer to. Exclude details that only prose needs to explain.