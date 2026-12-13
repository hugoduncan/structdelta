# Task decisions: 006 structured diff for a changed range

Format: each decision names the context, the decision, and the
justification. Suitable for later Systura promotion under "decision".

## D1 — Public entry point

- Context: R1 requires one public function; no name is fixed by
  requirements or prior tasks.
- Decision: `structdelta.core/diff-revision-range` returning
  `{:files [...]}`, matching the envelope shape of
  `changed-files-between`; empty range yields `{:files []}`.
- Justification: reuses the established result convention; consumers
  unwrap `:files` for both listing and analysis results.

## D2 — Checkout destination

- Context: requirements left caller-supplied vs self-created temp dirs
  open (ambiguity).
- Decision: function creates two temporary directories via
  `babashka.fs/create-temp-dir`; no destination parameter; cleanup in
  `finally`.
- Justification: smaller public API; `checkout-revision`'s contract
  (fresh empty dir) is trivially satisfied; R3 cleanup is mandatory
  anyway.

## D3 — Per-file error isolation shape

- Context: R6 requires per-file failures to be recorded, not thrown;
  exact key is a design decision.
- Decision: errors live inside the result key — `{:error msg}` under
  `:diff` for Clojure files (identical to parse-error output of
  `compare-top-level-forms`), under `:lines` for non-Clojure files.
- Justification: zero extra keys; unparseable-input case already has
  this shape, so no special-casing needed.

## D4 — Non-Clojure line-range source and shape

- Context: R5 requires git-supplied line ranges, exact shape open.
- Decision: `git diff -U0 <sha-a> <sha-b> -- <path>` per file; parse
  only hunk headers; entry carries `:lines` as a vector of
  `{:old-start :old-count :new-start :new-count}` records (omitted
  counts default to 1).
- Justification: `-U0` eliminates context lines, so each header is an
  exact changed range; per-file single-pathspec invocation avoids
  multi-file rename/quoting parsing in this layer. Linear cost is
  accepted (exploratory tool).

## D5 — Renamed non-Clojure files

- Context: requirements ambiguity on whether renamed non-Clojure
  entries report from/to or to-only.
- Decision: report `:from`/`:to` (identity), with ranges computed
  across the range endpoints (`-- <to-path>`).
- Justification: keeps rename identity uniform across file types;
  git's own rename detection in diff output is not relied upon here.

## D6 — One-sided Clojure files

- Context: R4/user decision: added/deleted `.clj` files compared
  against empty content.
- Decision: missing side reads as `""`; no special case in the
  pipeline beyond reading a possibly absent path.
- Justification: minimal code; `compare-top-level-forms` already
  handles empty input, yielding all-added/all-removed forms.

## D7 — Reuse over re-derivation

- Context: constraints forbid forking revision resolution or error
  guards.
- Decision: the pipeline calls `changed-files-between`,
  `checkout-revision`, and `compare-top-level-forms` unchanged; no new
  validation logic beyond string type checks.
- Justification: satisfies R2 by construction; single source for
  wording of resolution errors.