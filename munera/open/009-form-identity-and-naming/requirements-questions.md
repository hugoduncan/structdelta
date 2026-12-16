# Requirements questions — 009 form identity and naming

Unanswered human choices from the requirements review. Only a human answers or checks these entries.

- [ ] REQUIREMENTS_QUESTION: Is doc string display in diff entries required, or does Q1 (metadata is content for change detection) already satisfy the need? R4 currently mandates entries carry "doc string when present" and its acceptance row demands absence be reported explicitly, while the Purpose hedges ("potentially its doc string") and Q3's settled trade-off says callers needing content re-read the source. If display stays required, note that R5's uniformity rule (change detection) and R4's display projection must be stated as separate obligations.
  Answer:

- [ ] REQUIREMENTS_QUESTION: What does "output can say which occurrence changed" (Q5/R1) oblige? Option A (weak): unnamed-form labels are unique within a single output list, satisfying Q3's content-free entries with no stability promise. Option B (strong): a caller can correlate a removed occurrence with its added counterpart across versions, which requires labels derived from source position or content and interacts with the Q2 ruling that line ranges carry no change meaning. Pick one; the choice fixes whether the label basis is an order index among identical forms or a position-derived value, and it will be promoted to Systura as part of the form identity scheme.
  Answer:

- [ ] REQUIREMENTS_QUESTION: Should a definition wrapped in a top-level reader conditional (e.g. `#?(:clj (defn a ...) :cljs ...)`, one rewrite-clj `:reader-macro` node) be named by seeing through the conditional, or degrade to unnamed per the failure-handling rule? Q6 excludes reader-conditional fidelity work only for `ns`; docs/requirements.md lists "preservation of reader conditionals and evaluation-relevant distinctions" in functional scope. Confirm which reading binds: extend Q6's exclusion from `ns` to all reader conditionals, or commit naming-through the conditional for definitions.
  Answer: