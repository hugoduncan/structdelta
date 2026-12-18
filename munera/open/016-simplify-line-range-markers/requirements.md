# Requirements: Simplify line-range markers in text output

Status: draft.

## Purpose

The text report's range wording suggests the wrong meaning. Labels such
as `after lines 12–15`, `old lines 30–44` and `— new lines 2, 4` read
like instructions to add or remove those lines, but they only say where
the change is. The line marker (`+`, `-`, `~`) or status letter
(`A`, `M`, `D`) already carries direction, so the repeated side labels
and separators are noise that can mislead readers.

## Context

- Task 010 defined the text report; task 013 added the `~` updated-form
  line. Both are closed. Their pinned test expectations and design
  documents describe the current wording; this task changes delivered
  output, so the pins must change with it.
- The renderer is `structdelta.text/render-result` (also reachable via
  `--format text`). It is pure: it consumes only the in-memory result
  map, never throws on foreign shapes, and double render is
  byte-identical (task 010 D8/AC6). Those properties are not up for
  revision.
- The EDN format and every non-rendering part of the result map are out
  of scope and must not change.
- This is an exploratory analysis tool; failure consequences are low,
  but ambiguous output on a diff tool actively misleads, so correct
  direction signalling matters more than usual here.
- An uncommitted prototype of this change exists in git stash on the
  repository (`git stash list`; saved as "uncommitted text.clj format
  change"). It is a starting hint only, not agreed design.

## Requirements

- R1. Code-section form lines carry no side-label word and no `lines`
  prefix. Direction is carried by the marker alone:
  - Additions (`+`) show the newer-side range:
    `  + foo :defn 12–15`.
  - Removals (`-`) show the older-side range:
    `  - bar :defn- 30–44`.
- R2. Updated-form lines keep the `~` marker and render both bare
  ranges separated by an arrow, older side first:
  `  ~ foo :defn 10–14 → 12–15`.
- R3. Named forms keep name and type after the marker. Unnamed forms
  keep their `(type)` rendering with a bare range (task 010 Q6: no
  occurrence claim).
- R4. Single-line ranges render as one number (`7`), spans with an
  en-dash (`12–15`). The existing degrade rules hold: a missing
  endpoint degrades to the one present; no range is ever invented.
- R5. Non-Clojure file lines drop the `—` separator and the `old`/`new`
  label. The status letter carries direction:
  - `  D gone.md 1–3` (older-side ranges)
  - `  M notes.md 2, 4` (newer-side ranges)
- R6. A non-Clojure file with no changed lines keeps an explicit
  marker rather than silence; the design must adapt its wording now
  that the `— ...` framing is gone (e.g. a bare parenthesised note),
  and it must remain greppable and unambiguous.
- R7. The pure, total, never-guess properties are unchanged: foreign or
  malformed shapes still render as explicit markers, never throw;
  double render stays byte-identical.

## Failure semantics

- There is no new failure mode: the renderer consumes only in-memory
  data and cannot fail on well-formed or malformed input alike
  (R7). A contract failure would be a regression of R7 itself.
- No behaviour is assumed recoverable or unrecoverable; nothing here
  touches process-level error handling, which stays as in task 010/014.

## Scope and exclusions

In scope:

- `src/structdelta/text.clj` rendering changes.
- Test expectations pinned to the old wording (`text_test.clj`,
  `cli_test.clj`).
- User-facing documentation showing text output, if any shows ranges
  (check README; task design documents are historical records and are
  not edited).

Out of scope:

- Any change to the EDN result format or result-map keys.
- Any change to how ranges are computed, matched, or sourced from git
  (tasks 011/013/014 territory).
- Marker-letter changes (`+`, `-`, `~`, `A`, `M`, `D`, `R`) themselves.
- Reordering or regrouping of sections; that wording is unchanged apart
  from the range text.

## Inputs and outputs

- Input: the in-memory diff-revision-range result map (type unchanged,
  cardinality one per run, arbitrary nesting depth as today). No new
  inputs, no streaming considerations.
- Output: newline-joined text lines (a vector of strings from
  `render-entry`; a single string from `render-result`). Same shape as
  today; only wording inside lines changes.

## Acceptance criteria

- AC1. A code addition renders `  + <name> <type> <range>` with no
  side label and no `lines` word (R1, R3).
- AC2. A code removal renders `  - <name> <type> <range>` likewise
  (R1, R3).
- AC3. An updated form renders `  ~ <name> <type> <old-range> →
  <new-range>` (R2).
- AC4. A non-Clojure modified/added file renders `<letter> <path>
  <ranges>` with no separator or label; a deleted file likewise, using
  older-side ranges (R5).
- AC5. A mode-only non-Clojure change renders the explicit
  marker-of-R6 wording, never silence (R6).
- AC6. Single-line spans render one number everywhere (R4).
- AC7. Full-suite text and CLI pins updated to the new wording pass;
  no test asserts the old `lines`/label/separator wording anymore
  (verification of R1–R6 at integration level).
- AC8. Rendering remains total: existing degrade-and-marker tests for
  foreign shapes still pass unchanged in behaviour (R7).
- AC9. Documentation showing text output matches the new format, if
  any such documentation exists (scope check above).