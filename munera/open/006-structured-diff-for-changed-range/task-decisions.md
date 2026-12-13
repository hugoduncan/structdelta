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
## D8 — Rename old-side path resolution (execution decision, slice 1)

- Context: design says "path joined onto checkout root"; for renames
  the old tree holds the file under `:from`, not `:to`. Review found
  comparing `:to` on both sides would report all forms removed+added
  for a content-preserving rename, defeating the structural diff.
- Decision: `entry-old-path` = `(or (:path entry) (:from entry))` and
  `entry-new-path` = `(or (:path entry) (:to entry))`; the old checkout
  is read via the former, the new via the latter. D6's
  missing-side-as-empty applies only to genuinely added/deleted files.
- Justification: a pure rename with identical content must report no
  form changes; pin with a slice-3 test (AC2).

## D9 — Temp-dir handling details (execution decision, slice 1)

- Context: `fs/create-temp-dir` returns a java.nio Path;
  `checkout-revision` rejects non-string destination dirs.
- Decision: stringify temp dirs at creation; cleanup via best-effort
  `delete-temp-tree!` (`{:must-exist? false}` plus catch, honouring the
  never-throws convention). Checkout errors are checked as
  `(or (:error ca) (:error cb))` — checking only the first result would
  silently swallow a second-checkout failure (review finding).
- Justification: keeps every public entry point throw-free per D7 and
  matches the design's "return the error after cleanup".

## D10 — Hunk-less non-empty diff output is an error (execution decision, slice 2)

- Context: review found the promised `{:error msg}` for "output cannot
  be parsed" was dead by construction: binary changes print "Binary
  files ... differ" with no `@@` lines and exit 0, so `keep` silently
  dropped them and reported `{:lines []}` — indistinguishable from "no
  changes", contradicting R6/D3's error-isolation contract.
- Decision: `changed-lines-result` returns
  `{:error "no hunk headers in diff output for <path>"}` when the diff
  output is non-empty but contains no `@@` header lines; otherwise
  parses records. Empty diff output still yields `{:lines []}`.
- Justification: makes the designed error trigger reachable and pins
  binary behaviour with a test (uses `fx/create-binary-fixture!`).

## D11 — Renamed non-Clojure files report whole-new-file ranges (execution decision, slice 2)

- Context: `git diff -U0 <sha-a> <sha-b> -- <to-path>` does not track
  renames without `-M`, so a renamed file reads as an addition
  (`@@ -0,0 +1,N @@`). Design D5 says from/to is "descriptive only"
  and line ranges are computed against the range endpoints; review
  asked that this consequence be recorded explicitly.
- Decision: accept single-pathspec whole-new-file semantics for
  renames; no `-M` plumbing. Recorded here and pinned by a test.
- Justification: matches the design's accepted cost/simplicity trade-off
  (per-file invocation, trivial parsing); rename-aware matching would
  need both paths in one diff and header decoding — out of scope.
