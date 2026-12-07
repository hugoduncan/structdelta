# Project decisions: task 001

Decisions from this task that may be promoted to the project's Systura
model. Format is suitable for later inclusion in a systura model.

## Candidate requirement refinement

- The core comparison capability (task 001) instantiates part of R-03
  (top-level form changes) at string level: added/removed top-level
  forms as a multiset difference, with updates represented as one
  removal plus one addition until identity rules exist.

## Candidate decisions

- Structural equality is the equivalence relation for top-level forms;
  semantic equivalence is excluded.
- Top-level forms are compared as a multiset; ordering changes are not
  reported (initially).
- Parsing failures are reported explicitly rather than silently
  skipped or treated as empty input.