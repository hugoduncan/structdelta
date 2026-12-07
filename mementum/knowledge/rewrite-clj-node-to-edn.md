---
title: "Converting rewrite-clj nodes to comparable EDN values"
status: active
category: technique
tags: [rewrite-clj, edn, determinism, structural-diff, clojure]
related: []
depends-on: []
---

# Converting rewrite-clj nodes to comparable EDN values

structdelta compares Clojure source structurally by converting parsed
nodes to plain EDN data. Task 001 (`compare-top-level-forms`) showed
that the obvious conversion paths all have traps. These lessons apply
to any future node-to-data conversion in this project.

## Traps found (each cost a review round)

1. **`node/sexpr` is not deterministic for anonymous functions.**
   `:fn` nodes convert with gensym names (`p1__2937#` vs `p1__2939#`),
   so identical source can produce unequal values. Fix: handle `:fn`
   recursively with a sentinel vector, never via `node/sexpr`.

2. **Reader-discarded forms (`#_...`) throw.** They parse to `:uneval`
   nodes whose `node/sexpr` throws. Filter them out alongside
   whitespace and comment nodes — at every level, not just top level
   (nested `#_` inside lists/vectors/maps was a separate bug).

3. **Sentinel collisions are a recurring design pressure.** Each
   special node type needs a representation that cannot collide with
   user-written data:
   - `:syntax-quote` and `:quote` both become `(quote ...)` via
     `node/sexpr` — always use a distinct sentinel for syntax-quote.
   - `:eval` (`#=(...)`) collides with user-written `(eval (quote ...))`
     — use a sentinel, not the natural shape.
   - Keyword sentinels like `[:structdelta.core/tagged-literal ...]`
     can collide with user vectors; a set discriminator
     (`[#{::tagged-literal} tag form]`) is practically uncollidable.
   - Residual collisions (user-written vector of the exact sentinel
     shape) are accepted as documented limitations, not solved.

4. **Odd-length map children** must be padded with nil before
   `hash-map`, or conversion throws.

## Pattern

When a node type has no clean EDN representation, convert it to a
namespaced sentinel vector and document the collision limitation in
the docstring. Prefer recursive hand-rolled conversion over
`node/sexpr` for anything that may contain `:fn`, `#_`, or reader
conditionals; reserve `node/sexpr` for leaf nodes only.

## Verification approach that worked

Demonstrate "no evaluation" by parsing source with an unregistered tag
reader (`#foo ...`) and reader conditionals (`#?(:clj ...)`) — an
evaluating pipeline would throw. Round-trip EDN compatibility via
`(= (edn/read-string (pr-str result)) result)`.