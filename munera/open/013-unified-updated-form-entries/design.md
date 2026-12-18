# Design: unified entries for updated top-level forms

## Chosen design

A bounded correlation pass inside `compare-top-level-forms`, after the
existing excess computation, plus a matching render path in
`structdelta.text`. No new functions outside these two namespaces; no
new dependencies; no similarity heuristics.

### D1. Pairing rule: unique [name type] match within each comparison

After `excess` produces the changed forms on each side, partition the
description maps by identity key `[name type]`:

- Pairing operates on the description maps regardless of occurrence
  labelling: `label-occurrences` runs on every entry and keeps named
  entries too (attaching `:occurrence nil`). The only exclusion is by
  name — unnamed entries (`name` nil) never pair (T-Q2 ruling; R4).
  Occurrence labels stay as today on `:added` / `:removed`.
- For each key where exactly one removed entry and exactly one added
  entry exist, the two forms pair into one unified entry. The type must
  be equal (`defn foo` before, `defmacro foo` after does not pair).
- Every other key — no counterpart, or more than one candidate on
  either side (redefinitions, duplicate names) — leaves all its entries
  unpaired in `:added` / `:removed`. Position, order, value similarity,
  and doc equality are never used to choose between multiple candidates
  or to force a pairing.

This is the confidence bar R4 requires: identity is claimed only when
name and type give a one-to-one match; every ambiguous case degrades to
today's removal + addition reporting. The redefinition acceptance row
therefore has the deterministic outcome "unpaired", with identical
inputs giving identical output (R5).

Rejected alternative: pairing min(m, n) candidates per key in source
order. It would pair some redefinitions but needs a candidate-ordering
rule that invents continuity between arbitrary pairs; R4's asymmetry
(false pairing hides two facts, missed pairing hides nothing) makes the
conservative rule strictly preferable.

### D2. Schema: new `:updated` key on the per-file envelope

Per the T-Q5 ruling (a), the result gains a third entry list:

```
{:before {...} :after {...}
 :added [...]        ; unchanged shape
 :removed [...]      ; unchanged shape
 :updated [...]}     ; new; always present, empty vector when no pairs
```

Paired entries move out of `:added` / `:removed`, so each changed form
appears exactly once. Pure additions and pure removals read exactly as
today (additive in effect, R3). Consumers that ignore `:updated` degrade
to missing the update signal but never misread the existing keys.

### D3. Unified entry shape

One map per unified entry, following the always-present-keys convention
(nil where absent; PD-04 — no form text anywhere):

```
{:name   "foo"            ; string; never nil (unnamed never pairs)
 :type   :defn            ; keyword; equal on both sides by D1
 :before {:doc <str|nil> :location <loc>}
 :after  {:doc <str|nil> :location <loc>}}
```

Each side carries its own `:doc` and its own `:location` (the same
`:start-row :start-col :end-row :end-col` map entries carry today), so a
doc-string-only or metadata-only edit shows both sides' descriptions and
consumers can display what changed — R1, R3, PD-03, PD-04. `:location`
stays display-only per the task 009 Q2 ruling; it plays no part in D1.

### D4. Ordering

`:updated` is sorted by `[before start-row before start-col name type]`,
then source position on each side breaks any remaining tie
(deterministic total order; R5). The nested sides keep their own rows, so
the sort key cannot depend on hash iteration or runtime state.
`:added` / `:removed` keep today's source order, untouched.

### D5. Where the code goes

In `src/structdelta/core.clj`, one private helper (conceptually
`pair-updated removed added -> [updated pairs removed-added]`) called
from `compare-top-level-forms` between excess computation and result
assembly. The function operates only on the already-computed description
maps; it cannot throw new shapes into existence, and any unexpected map
shape fails closed to unpaired entries (no pairing attempted) per the
failure semantics.

### D6. Text renderer (`structdelta.text`)

The acceptance table requires unified entries to render as one updated-
form presentation. `render-code-entry` gains a third section between
additions and removals: one line per `:updated` entry,

```
  ~ foo :defn old lines 10–14 → after lines 10–15
```

(marker `~`, both sides' ranges via the existing `range-text`). The
renderer reads only the unified entry's own fields — no identity is
re-derived (task 010 contract stays literally true and unamended). A
missing or foreign `:updated` value renders nothing extra, degrading to
today's output; a present one with an unexpected shape falls back to the
existing total-on-anything rule rather than throwing.

### D7. Consumers and CLI

`diff-revision-range` inherits the change automatically (it embeds the
per-file `:diff`). The CLI convention (D-07) is unchanged: no new failure
modes, parse errors short-circuit before pairing is considered.

## Documentation changes (R6)

- `docs/architecture.md`: promote "Cross-revision form matching" from
  Deferred decisions to a decided section covering the within-file case
  (unique [name type] pairing, unnamed forms excluded, redefinitions
  unpaired); name cross-file and rename detection as still deferred.
  Amend the PD-03-derived sentence in "Form identity and labelling":
  detection stays uniform per PD-03, reporting unifies when a unique
  [name type] match exists, so no governing document contradicts the
  delivered behaviour for doc-only or metadata-only edits.
- `src/structdelta/core.clj`: update the `compare-top-level-forms`
  docstring and the public-API summary to describe the new always-
  present `:updated` key (empty vector when no pairs), that paired
  entries move out of `:added` / `:removed`, and the unified entry
  shape per D3 — so the code's stated contract matches R3/D2.

## Test changes

Add tests for each acceptance row: body-only edit → one `:updated`
entry; doc-only and metadata-only edits → unified with per-side docs;
pure add/remove unchanged; unnamed vector stays unpaired; redefinition
stays unpaired deterministically; identical sources and reformatting
untouched; parse error short-circuits; `diff-revision-range` shows the
unified entry in a file's `:diff`; text renders one updated line; equal-
value determinism across runs.

Update, not work around, the task 009 tests that pin "one body-only edit
to a named defn" as removal + addition (requirements: a test still
passing on old behaviour is a missed update). Same for text tests that
assume every change lands in `:added`/`:removed`.

## Rejected alternatives

- Body-similarity or fuzzy matching to catch renames: ruled out (T-Q1);
  also against the "bounded rule set, not a general matching engine"
  guidance from task 009.
- Tagging entries with a `:status` discriminator instead of a third
  list: would reshape `:added`/`:removed` entry maps and contradict the
  T-Q5 ruling (a) that pure add/remove entries keep their exact current
  shape; can be revisited by a later task without contradiction.
- Reordering pairing to prefer nearest-position candidates for
  redefinitions: rejected with D1 — invents continuity from position,
  which R4 forbids as an identity signal.

## Open questions (non-blocking)

None blocking design or implementation. Noted for the record: if future
tasks admit renamed-form detection, the unique-[name type] pairing rule
and the redefinition "unpaired" outcome are the two decision points a
rename rule must slot into.