# Requirements: Top-level structural comparison of Clojure source strings

## Purpose

Establish the core structural comparison capability that the rest of
structdelta depends on. Compare two Clojure source strings and report
which top-level forms were added and which were removed. This works on
plain strings, with no dependency on Git, files or namespaces.

## Context

- structdelta is at scaffolding stage: no analysis functionality exists.
- rewrite-clj is already a dependency and the chosen parser
  (docs/architecture.md).
- Project requirements R-01…R-06 (systura decisions model) describe the
  eventual tool. This task implements the first building block under
  R-03 (top-level form changes), without any Git, file or namespace
  handling.

## Requirements

- R1. Accept two strings containing Clojure source code.
- R2. Identify the top-level forms in each string without evaluating
  them.
- R3. Ignore whitespace and comments.
- R4. Identify structurally identical forms.
- R5. Identify added and removed forms, preserving multiplicity.
- R6. Return results as EDN-compatible data.
- R7. Report parsing failures explicitly.

## Example

Before:

```clojure
(defn foo [] 1)
(defn bar [] 2)
```

After:

```clojure
(defn foo [] 3)
(defn baz [] 4)
```

Result:

```edn
{:added   [(defn foo [] 3)
           (defn baz [] 4)]
 :removed [(defn foo [] 1)
           (defn bar [] 2)]}
```

An updated form is initially represented as one removal and one
addition. This avoids introducing form identity and matching rules
prematurely.

## Scope decisions (fixed for this task)

- Use structural equality, not semantic equivalence.
- Treat top-level forms as a multiset; ordering changes are outside
  scope.
- Defer configurable equivalence rules.
- Defer the public output schema.

## Domain and range

- Input domain: two strings of Clojure source code (any valid or
  invalid Clojure text).
- Output range: an EDN-compatible map with `:added` and `:removed`
  collections of forms, or an explicit failure value when parsing fails.
- The exact shape of the result map is a design decision for this task;
  the example above shows the intended content.

## Constraints from the wider project

- rewrite-clj must be used for parsing (architecture decision).
- No loading or evaluation of analysed code (project quality
  requirement). This rules out `read-string`/eval-based approaches that
  execute reader conditionals or tag readers; plain reading without
  evaluation is acceptable.
- Deterministic results (project quality requirement): the same inputs
  must always produce the same output, including collection order in
  results.
- Compatibility with both Clojure and Babashka (project quality
  requirement).

## Out of scope

- Git integration, file handling, namespace analysis.
- Form identity, matching, rename/update detection.
- Ordering-change detection.
- Configurable equivalence rules (comments/metadata treatment).
- The versioned public EDN output schema (R-06).
- CLI behaviour.

These belong to later tasks.

## Acceptance criteria

Each case is verified by a test.

| Input difference | Expected result | Verifies |
|---|---|---|
| Identical source | No changes | R4, R5 |
| Whitespace changes | No changes | R3 |
| Comment changes | No changes | R3 |
| Added form | One addition | R2, R5 |
| Removed form | One removal | R2, R5 |
| Modified form | One removal and one addition | R4, R5 |
| Duplicate form added | One addition (multiplicity preserved) | R5 |
| Empty source | Valid input, no changes against empty | R1 |
| Invalid source | Explicit failure | R7 |

Additional criteria:

- Results are EDN-compatible data (R6).
- No analysed code is evaluated during comparison.
- Repeated calls with the same inputs return equal results
  (determinism).

## Complexity and risks

Inherent complexity:

- Clojure source text contains reader-level constructs (reader
  conditionals, tagged literals, dispatch readers) that must survive
  parsing without evaluation. rewrite-clj handles these; naive
  `read-string` approaches do not.

Incidental complexity to avoid:

- Introducing form identity or matching rules now (explicitly deferred).
- Designing the full public output schema now (deferred).

Risks:

- Low. The task is a single pure function with a small test suite. The
  main risk is scope creep into identity/matching, which the scope
  decisions forbid.

## Open questions

None that change scope. The result map shape and failure representation
are left to design.