# Task decisions: task 001

Internal execution decisions for this task. Created during design;
revised during execution if needed.

## Design decisions

- The comparison function is `structdelta.core/compare-top-level-forms`
  (core namespace, not a new diff namespace).
- Result shape: `{:added [...] :removed [...]}` on success;
  `{:error msg}` on parse failure. Failure is a value, not an
  exception; the function is total.
- Added/removed forms are vectors in source order (deterministic
  without a total order over arbitrary EDN values).
- Multiset difference computed by frequency counting with structural
  equality (`=`) as the equivalence relation.
- Forms converted to EDN-compatible values via `rewrite-clj` zip/of;
  fallback `node/sexp` if a construct is not representable (internal
  detail, no scope change).