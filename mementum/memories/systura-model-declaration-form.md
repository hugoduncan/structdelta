💡 Systura model declaration form

In Systura Decisions definitions, the optional model grouping declaration has two forms:

- `## Model` heading: its value must be the single nonblank line before the next heading. Any field sections after it (Subject, Alternatives, ...) become part of the declaration value and fail validation with "grouping declaration must match".
- Labelled form `**Model:** structdelta`: a single line, safe to place among other labelled fields.

Use the labelled form when a definition has multiple fields. The heading form only works as the last section before end of file or another heading.

Hit while initialising the structdelta Decisions model (2026-12-07); `decisions review validate` reports the failing line, which makes this easy to diagnose once known.