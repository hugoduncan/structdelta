# SD-delta-report Delta report

## Definition

The versioned EDN result of a structdelta analysis. Describes the value contract: revision identities, structural changes (files, namespaces, top-level forms), source locations, diagnostics and uncertainties. The concrete schema is a deferred design decision; this entity names the output abstraction and its meaning, not its final shape.

## Boundary

Covers the result as a value contract produced by analysis. Excludes any particular report instance, the EDN encoding mechanics, and the internal representation used during comparison.

## Identity rationale

Both interfaces produce this output and downstream consumers depend on its contract; it needs an independent reference while the schema is still being designed.

## Kind labels

- value-contract