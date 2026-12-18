❌ `keep` over a map calls f with key and value as two arguments

Task 013's pairing pass hit this silently: `(keep (fn [[k desc]] ...) some-map)`
did not fail — seq functions over a map invoke the function twice per entry
with the key and value as separate args, so a destructuring fn saw `nil`s and
produced an empty result with no error.

Danger: the failure is silent emptiness, not an exception, so downstream code
just sees "no pairs" / "no matches". In structdelta's map-heavy EDN pipeline
this shape recurs whenever `keep`/`map`/`remove` may receive either a vector or
a map. Fix pattern: build entries explicitly with `(vec [k v])` and combine via
`into {}`, or use `for`/`doseq` destructuring. When a seq function's input could
be a map, make the intent explicit before it ships an empty collection.