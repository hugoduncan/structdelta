# Design follow-up steps — task 010

Actionable design-review findings. Check off when addressed.

- [ ] **D2a threading gap**: D2a extends `git/resolve-pair` to carry
  per-side `:ref`, but `core/diff-revision-range` calls
  `resolve-pair` then `changed-files-by-sha`, so the user-input strings
  are available in scope yet no design step says how they reach
  `:revisions {:before {:sha :ref} ...}`. Name the code location that
  assembles `:revisions` from the already-resolved pair (design.md D1
  mentions "the `:revisions` key assembly" only abstractly).
- [ ] **D5 copy-status handling inconsistent with Q14**: copy statuses
  (`C`, e.g. `C100`) parse as unknown but carry two paths; the risks
  note says "treats them like renames for path display". That contradicts
  Q14, which forbids presenting such whole-new-file data as change/range
  information — and with no range rendering at all there is nothing a
  rename-style line adds. Decide: render unknown two-path entries with a
  `? [status X]` marker plus both paths only (no similarity claim), and
  record it in D5/D8 instead of the risks note.
- [ ] **Short-SHA collision determinism**: D4's header uses `<short-sha>`
  without fixing its length or source; a full SHA abbreviated by prefix
  can collide within one result, silently naming the wrong endpoint.
  Pin the abbreviation (length and rule, e.g. first 7 chars of each
  resolved `:sha`) in D4 so determinism (AC6) and correctness hold.
- [ ] **`--help` exit status unspecified**: AC2 only pins the usage text;
  D3 says `-h`/`--help` "prints usage to stdout and returns 0", which
  reads like success after a malformed invocation. State whether help is
  treated as success (0) or failure (1), or leave it open explicitly for
  the plan.