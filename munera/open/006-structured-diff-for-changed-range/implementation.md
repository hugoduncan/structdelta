# Implementation: 006 structured diff for a changed range

## Review notes

- 2026-12-13: design review added 2 new design steps (AC5 failure-path
  cleanup test; run-git invocation wording contradiction). Requirements
  R1-R8 / AC1-AC7 otherwise all addressed; no scope issues.

## Notes for implementation

- 2026-12-13: both design-review follow-up items resolved in design.md:
  - AC5 test now requires a failure *after* the first checkout (e.g.
    force the second `checkout-revision` to fail); non-repository path
    is explicitly inadequate since it fails pre-checkout.
  - Git invocation settled as direct `babashka.process/shell`
    (`run-git` is private; duplication risk noted, per D4). Design does
    not adopt a hunk-header helper in `structdelta.git`.

- 2026-12-13: second design review added 1 new design step (invalid API
  reference `babashka.fs/slurp` → use `clojure.core/slurp`; see
  design-steps.md). R1-R8 / AC1-AC7 otherwise covered; no scope issues.

- 2026-12-13: third design review (full R1-R8 / AC1-AC7 pass against
  current code) — no new actionable feedback; all prior design steps
  resolved, no scope issues.

## Implementation notes

- Clojure file reads: use `clojure.core/slurp`, not a `babashka.fs`
  function (none exists); decide explicitly whether UTF-8 needs an
  explicit charset or default encoding is accepted.
- 2026-12-13: remaining design step resolved — design.md now specifies
  `clojure.core/slurp` with platform default encoding (no forced UTF-8);
  non-default-encoding files fall through to per-entry error, consistent
  with the open question. All design-steps.md items are done; no
  `SCOPE_QUESTION:` items were present.