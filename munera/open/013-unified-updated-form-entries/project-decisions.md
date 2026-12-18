# Project decisions: task 013

Decisions from this task for promotion to the project's Systura model.

## PD-07: within-file form pairing on unique [name type]

`compare-top-level-forms` correlates changed forms within one
before/after file comparison. The pairing rule is bounded and
conservative (design D1):

- Pairing operates on description maps only, after `label-occurrences`
  has run; occurrence labels are never an identity signal.
- Entries with nil `name` never pair (unnamed forms carry weak
  occurrence labels per PD-01).
- A key `[name type]` with exactly one removed and one added candidate
  pairs into one unified entry; every other key (no counterpart, or ≥2
  candidates on either side — redefinitions, duplicate names) leaves all
  its entries unpaired. Position, order, value similarity and doc
  equality are never used to choose between candidates.

Rationale: R4's soundness bias — a false pairing hides two real facts
behind fabricated continuity; a missed pairing hides nothing. Ambiguity
degrades to today's removal + addition reporting.

## PD-08: unified entries live under an always-present `:updated` key

The per-file `:diff` envelope gains `:updated`, always present (empty
vector when no pairs). Paired entries move out of `:added`/`:removed`,
so each changed form appears exactly once (design D2; owner T-Q5
ruling). Pure additions and pure removals read field-for-field as
today, so the change is additive in effect.

Unified entry shape (D3), always-present keys, no form text anywhere
(PD-04 inherited):

```
{:name "foo" :type :defn
 :before {:doc <str|nil> :location <loc>}
 :after  {:doc <str|nil> :location <loc>}}
```

`:occurrence` is not carried: a paired named entry's occurrence is nil
by construction.

## PD-09: `:updated` ordering is a deterministic total order

`:updated` sorts by `[before start-row before start-col name type]`,
with source position on each side breaking any remaining tie (design
D4; R5 equal-value determinism). `:added`/`:removed` keep source order,
untouched. The sort key uses only always-present nested locations, so
no hash-iteration or clock dependence exists.

## PD-10: pairing is fail-closed and renderer-silent on foreign shapes

Pairing operates on already-computed description maps inside
`compare-top-level-forms`; unexpected map shapes degrade that entry to
unpaired (design D5). Parse errors short-circuit before pairing, so the
`{:error msg}` convention is untouched. The text renderer reads only a
unified entry's own fields — identity is never re-derived in rendering
(design D6; task 010 contract stays unamended) — and missing/foreign
`:updated` values render nothing extra or fall back to the existing
total-on-anything rule, never throwing.