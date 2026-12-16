# Design follow-up steps — task 010

Actionable design-review findings. Check off when addressed.

- [x] **PD-01 stale `:ref`-nil rule contradicts TD-10/D2**: project-decisions.md
  PD-01 still defines `:ref` as "the user-supplied revision string (`nil`
  when the input was already a raw SHA)". D2 and TD-10 fixed the opposite
  rule: `:ref` carries the input token verbatim in all cases, never nil on
  success, with no SHA-vs-ref classification. PD-01 is the systura-promotion
  record, so a consumer reading only it would implement the discarded rule.
  Update PD-01's rationale to match TD-10 (keep both values; drop the nil
  clause and any implication of input classification).
  → Resolved: PD-01 rewritten to the verbatim rule with rationale matching
  TD-10, plus a revision note recording the discarded nil clause. Swept all
  task artifacts for other occurrences of the stale rule — none remain
  (only historical references inside resolved design-steps entries and the
  TD-10 record itself).

- [x] **D2a threading gap**: D2a extends `git/resolve-pair` to carry
  per-side `:ref`, but `core/diff-revision-range` calls
  `resolve-pair` then `changed-files-by-sha`, so the user-input strings
  are available in scope yet no design step says how they reach
  `:revisions {:before {:sha :ref} ...}`. Name the code location that
  assembles `:revisions` from the already-resolved pair (design.md D1
  mentions "the `:revisions` key assembly" only abstractly).
  → Resolved: TD-05; assembly pinned to diff-revision-range's success
  map inside `with-two-checkouts`, sourced from `resolved` (D2a).
- [x] **D5 copy-status handling inconsistent with Q14**: copy statuses
  (`C`, e.g. `C100`) parse as unknown but carry two paths; the risks
  note says "treats them like renames for path display". That contradicts
  Q14, which forbids presenting such whole-new-file data as change/range
  information — and with no range rendering at all there is nothing a
  rename-style line adds. Decide: render unknown two-path entries with a
  `? [status X]` marker plus both paths only (no similarity claim), and
  record it in D5/D8 instead of the risks note.
  → Resolved: TD-06; bare `? [status C100] from → to`, no ranges or
  similarity; recorded in D5/D8, risks note withdrawn (D2a follow-up).
- [x] **Short-SHA collision determinism**: D4's header uses `<short-sha>`
  without fixing its length or source; a full SHA abbreviated by prefix
  can collide within one result, silently naming the wrong endpoint.
  Pin the abbreviation (length and rule, e.g. first 7 chars of each
  resolved `:sha`) in D4 so determinism (AC6) and correctness hold.
  → Resolved: TD-07; first 8 characters of each resolved full SHA,
  fixed length for AC6 byte-stability; positioned labels prevent
  mislabelling on identical prefixes.
- [x] **`--help` exit status unspecified**: AC2 only pins the usage text;
  D3 says `-h`/`--help` "prints usage to stdout and returns 0", which
  reads like success after a malformed invocation. State whether help is
  treated as success (0) or failure (1), or leave it open explicitly for
  the plan.
  → Resolved: TD-08; help exits 0 only when otherwise well-formed,
  exits 1 when combined with a malformed invocation.

- [x] **Renderer function name inconsistent (re-review)**: the Summary
  exposes `(render result) -> string` and D9 says "`render` never
  inspects anything outside its argument map", but D1 pins the public
  API as `render-result`/`render-entry`. The renderer is a library seam
  (R6), so pin one name consistently across Summary, D4, and D9.
  → Resolved: TD-09; unified to `render-result` (full map) /
  `render-entry` (one file) in Summary, D4 and D9 per user decision.
- [x] **`:ref` for raw-SHA input contradicts itself (re-review)**: D2's
  example shows `:ref nil` "input was a SHA", but D2a says
  `resolve-pair` records `:ref <user-input-string>` per side — under
  that, a raw-SHA input yields a non-nil `:ref`. Pin the rule: does
  `:revisions` set `:ref nil` when the user supplied a raw SHA, or carry
  the input token verbatim in all cases? Either is fine for R7; the
  design currently states both.
  → Resolved: TD-10; input token verbatim in all cases, no SHA-vs-ref
  classification; `:ref` non-nil on every successful resolution. Any
  collapse of ref==SHA is renderer presentation policy (D2).

- [x] **Renderer behaviour when `:revisions` is absent**: AC7 says the
  header shows both revisions "when the result carries revision
  identity", implying hand-built maps may omit `:revisions`. D4's
  header rule assumes it is always present (short-SHA read from it),
  and nothing states what `render-result` does when the key is missing:
  skip the header, render an explicit marker (consistent with R4's
  no-silent-degradation), or treat it as malformed. Pin the rule in D4
  and reflect it in the renderer test outline (hand-built fixtures).
  → Resolved: TD-11; `render-result` stays total — missing key renders
  `structdelta: (no revision identity)` in the header position, partial
  `:revisions` applies the same placeholder per missing slot. Added to
  D4, D8 marker table, and renderer test fixtures.