# Task decisions — 015

## TD-015.01: Single extracted namespace, not split further

**Decision:** One new namespace (`structdelta.parse`), even if it remains
large. Split later only if evidence demands it.

**Rationale:** Requirements suggest single ns; premature splitting adds
churn without reducing cognitive load.

## TD-015.02: Minimal public seam (two functions)

**Decision:** Only `parse-or-error` and `top-level-forms` are public from
the new namespace. Everything else stays private.

**Rationale:** No consumer outside core needs intermediate functions;
widening visibility would leak parsing concerns into orchestration.

## TD-015.03: Duplicate `one-line` rather than export it

**Decision:** Keep a private `one-line` in both `structdelta.core` and
`structdelta.parse`. Do not make it public from the parse namespace.

**Rationale:** One line of logic; already accepted as duplicated with
`git.clj` (D4); widening API for it would couple orchestration to parsing.