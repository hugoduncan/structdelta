# Plan: Human-readable text output format

## Approach

Four additive changes across three namespaces, then verification.
No existing behaviour changes beyond the accepted additive schema keys
(`:revisions` on `diff-revision-range`, unknown-status entries in
`:files`).

1. Revision identity data (D2/D2a, PD-01). `git/resolve-pair` gains
   per-side input tokens: each side's map carries `:ref-a` / `:ref-b`
   alongside today's `:sha-a` / `:sha-b` (side-key naming fixed by this
   plan; design leaves it open, additive either way).
   `core/diff-revision-range` conj-s a `:revisions` key onto its
   success map at the location pinned in D2a ("Assembly path"), built
   directly from the in-scope `resolved` map. No new git calls.
   `changed-files*` are untouched.

2. Open status vocabulary (D5, PD-02). The `(nil? kind)` branch of
   `git/parse-name-status` stops erroring: unknown letters become
   `{:status :unknown :raw-status <full-token> :path ...}` entries,
   with `:from`/`:to` when two path tokens follow. Malformed records
   and empty status tokens remain errors.

3. Text renderer (D4/D6/D7/D8/D9, PD-03). New namespace
   `structdelta.text` — definitive alias `[structdelta.text :as text]`
   for CLI use. Public: `render-result` (whole result map → single
   newline-joined string, no trailing newline) and `render-entry`
   (one file entry's lines, for fixture-level test pinning). Pure
   leaf: consumes only its argument map; group headers sorted by plain
   `(compare a b)` with file-path tiebreak;
   the D8 marker table is one private structure. All uncertainty
   conditions (D8) render as visible lines/header suffixes, never
   silence.

4. CLI format selection (D3). Flag parsing uses
   `org.babashka/cli {:mvn/version "0.12.92"}` — built into Babashka,
   added to `deps.edn` for JVM runs. One spec key accepts `-f`,
   `--format <v>`, `--format=<v>`; positionals must be exactly two;
   `-h`/`--help` usage comes from cli's built-in help support. Format
   validation precedes repository discovery. Help returns 0 only when
   the rest of the invocation validates; a help flag with a malformed
   invocation prints the error and exits 1 (D3, TD-08). Absent flag →
   `edn`, output byte-identical to today apart from additive
   `:revisions` (AC1). Dispatch: `pr-str` vs
   `(text/render-result result)`. `run` keeps its never-throws
   contract.

Verification obligations: both runtimes (`clj -M:test` and
`bb test`) after every slice that changes code. ~~Babashka compatibility
of `java.text.Collator` (risks note) is verified early, in slice 1's
recon step~~ — done 2026-12-16: the recon **failed** (Collator stripped
from the native image); ordering revised to plain `compare`, Q9/Q10 and
D9 amended. See implementation.md blocker record.

Implementation order: slice 1 (data), slice 2 (parser), slice 3
(renderer — the largest slice, unit-testable independently of git),
slice 4 (CLI wiring + integration fixture per the design test
outline), slice 5 (doc sweep and final both-runtimes verification).
Each slice keeps the suite green.

## Slice 1: revision identity in the structured result

Steps:

1. Recon: ~~confirm `java.text.Collator` works under Babashka~~ —
   done 2026-12-16, **failed**: Collator is stripped from the bb v1.13.231
   native image (interop fails at analysis; reflection finds an empty
   stub; classpath ICU4J fallbacks also fail). Blocker recorded in
   implementation.md; ordering revised to plain `compare` per human
   decision (Q9/Q10 amendment). No further recon needed.
2. Extend `git/resolve-pair` per D2a: add `:ref-a` / `:ref-b` carrying
   the user input strings verbatim (PD-01/TD-10). Additive; existing
   callers read only `:sha-a`/`:sha-b`. Update the doc string. Update
   `changed-files`'s internal use of `resolve-pair` if its tests pin
   the map shape. Check: existing git tests green plus new assertion
   that `resolve-pair` carries both refs verbatim (including a raw-SHA
   input, per TD-10).
3. Add `:revisions` to the `diff-revision-range` success map at the
   D2a assembly point, from `resolved` in scope:
   `{:before {:sha (:sha-a resolved) :ref (:ref-a resolved)}
     :after  {:sha (:sha-b resolved) :ref (:ref-b resolved)}}`.
   `:error` results unchanged. Update the doc string. Check: new test
   pins the key shape and verbatim refs on success (both a ref-style
   input and a raw-SHA input); existing core tests green after the
   accepted re-pointing — pins on today's success-map shape (e.g. the
   empty-range `{:files []}` expectation) are updated for the additive
   `:revisions` key per AC1/AC8, so "green" means green post-update;
   default EDN output now contains only the additive key (AC1). This
   step is also where AC8 (revision identity on both endpoints,
   existing tests passing with only additive schema changes) lands.

## Slice 2: open status vocabulary in the entry parser

Steps:

1. Change the `(nil? kind)` branch of `git/parse-name-status` per D5 /
   PD-02: carry unknown letters through as
   `{:status :unknown :raw-status <full-token> :path ...}` with
   `:from`/`:to` when two path tokens follow; keep malformed-record and
   empty-token errors exactly as today. Update the doc string (drop the
   "unknown statuses error" wording in `changed-files` and the
   namespace docs). Check: unit tests on synthetic diff-tree output —
   unknown single-path letter parses without error, two-token copy-like
   record carries both paths, malformed rename records and empty status
   tokens still error. Existing git tests green after the accepted
   re-pointing — `parse-name-status-unknown-status-gives-error` and
   `parse-name-status-two-letter-unknown-status-gives-error` pin the
   error behaviour that R8/AC9 reverses, so their expectations are
   inverted to carry-through assertions per AC9; "green" means green
   post-update (R8/AC9).

## Slice 3: the text renderer

Steps:

1. Create `src/structdelta/text.clj` with the private marker table from
   D8 and a skeleton public `render-result` / `render-entry`; add
   hand-built fixture helpers (or literals) for the test outline's
   cases. Requires: nothing (pure module). Check: namespace compiles on
   both runtimes; `(text/render-result {})` returns the missing-
   identity placeholder header without throwing (D4/TD-11 — total
   renderer, AC7).
2. Implement the header rule (D4): short-SHA = first 8 chars of each
   endpoint's `:sha`; missing `:revisions` →
   `structdelta: (no revision identity)`; partial map → per-slot
   placeholder. Check: fixture pins header for full, missing-key, and
   single-side-present maps; 8-character length pinned (TD-07).
3. Implement the code section (D7): group headers with `(unknown ns)` /
   `[ns analysis incomplete]` variants and `<from> → <to>` renamed-file
   header (Q13); one line per added/removed entry — first-added-then-
   removed, `+`/`-` markers, named vs unnamed shape (`+ (:vector) after
   lines 40–45`, Q6), old-side label for removals sourced from the
   PD-04 `:location`, range rendering `lines n` / `lines n–m`;
   per-file `:diff {:error msg}` → `! error: <msg>`. Check: fixture pins
   each marker condition from D8; no form sorting (source order
   preserved, D9).
4. Implement the other-changes section (D6): extension groups with
   `(no extension)` sorted first; M/A/D lines with old/new-labelled
   ranges; renames render `R <from> → <to>` with no range text at all
   (Q14); mode-only/empty change → explicit marker line;
   `:lines {:error msg}` → `! error: <msg>`; unknown status →
   `? [status X]` and copy-style two-path unknowns →
   `? [status C100] from → to` (D5/D8). Files with no diff entries get
   a header plus explicit marker, never an empty group (D7 note/R4).
   Check: fixture pins each D6/D8 condition and the Q14 rename case.
5. Implement ordering (D9): plain `(compare a b)` on group labels with
   file-path tiebreak; code section
   before other-changes. Check: double render is byte-identical on a
   fixture exercising multiple extensions and namespaces (AC6).

## Slice 4: CLI format selection and integration coverage

Steps:

1. Wire `org.babashka/cli` into `structdelta.cli` per D3 (add the dep
   to `deps.edn`; bb has it built in): one spec key accepts `-f`,
   `--format <v>`, `--format=text`; remaining positionals must be
   exactly two; validate the format value against `#{edn text}` before
   repo discovery; help comes from cli's built-in support and returns 0
   only when the rest validates, else the error path exits 1 (TD-08).
   Map any invalid invocation to the one-line error + exit 1 contract.
   Check: CLI unit tests — both flag positions plus `--format=text`;
   unknown value → exit 1 with one stderr line; help well-formed vs
   help-with-malformed exit statuses (AC2/AC5); default invocation
   unchanged (AC1).
2. Wire format dispatch in `run`: absent flag prints today's EDN output
   (now including additive `:revisions`), `-f text` prints
   `(text/render-result result)` via the existing println; keep
   never-throws. Check: CLI tests cover both formats end-to-end against
   a real fixture repo.
3. Extend the integration fixture per the design test outline: two
   extensions, a mode-only change, a deletion, a rename, one renamed
   Clojure file, named and unnamed forms, one removal. Assert full text
   output section structure and that EDN output carries `:revisions`
   (AC3/AC4). Check: new integration tests green under both runtimes.

## Slice 5: doc sweep and final verification

Steps:

1. Sweep user-facing docs for the additive changes: README usage
   section documents `--format`/`-f`, `--help`, and both output formats;
   CLI doc string updated; any stale "unknown status is an error" or
   EDN-only wording removed. Check: grep sweep finds no stale wording.
2. Final verification: full suite green under `clj -M:test` and
   `bb test`; record counts in implementation.md. Check: both runtimes,
   zero failures.

## Review — plan coverage of requirements and decisions

- AC1 (default EDN unchanged + additive `:revisions`): slice 1 step 3,
  slice 4 steps 1–2.
- AC8 (revision identity on both endpoints; existing tests pass with
  only additive schema changes): slice 1 step 3 — the new shape pin
  plus the accepted re-pointing of shape-pinning core tests keep the
  suite green with only additive schema changes.
- AC2/AC5 (flag parsing, help, error exits): slice 4 step 1.
- AC3/AC4 (text rendering of a real diff): slice 4 step 3.
- AC6 (determinism / byte-stability): slice 3 step 5.
- AC7 (renderer as pure library seam, conditional revision identity):
  slice 3 steps 1–2.
- AC9 / R8 (open status vocabulary): slice 2.
- D2/D2a (revision identity shape): slice 1; `:ref-a`/`:ref-b` naming
  chosen here (design left open).
- D3: slice 4. D4–D9: slice 3. PD-01/PD-02/PD-03: slices 1, 2, 3.
- Q6/Q13/Q14 and all D8 markers: slice 3 steps 3–4 (explicitly pinned).
- Not covered by the plan: nothing identified; out-of-scope items per
  design ("Out of scope") are excluded intentionally.
