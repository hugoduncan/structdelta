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
nodes to plain EDN data (now in `structdelta.parse`, extracted from
core in task 015). Task 001 (`compare-top-level-forms`) showed that
the obvious conversion paths all have traps. These lessons apply to
any future node-to-data conversion in this project.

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
   - Keyword sentinels like `[[:structdelta/tagged-literal] tag form]`
     can collide with user vectors; a set discriminator
     (`[#{:structdelta/tagged-literal} tag form]`) is practically
     uncollidable.
   - Residual collisions (user-written vector of the exact sentinel
     shape) are accepted as documented limitations, not solved.

4. **Odd-length map children** must be padded with nil before
   `hash-map`, or conversion throws.

## Extraction trap: auto-resolved keywords follow their namespace (task 015)

All conversion keywords were renamed from `:structdelta.core/...` to
`:structdelta/...` during the extraction into `structdelta.parse`.
The reason generalises to any future move of parsing code: self-qualified
keywords like `::tagged-literal` resolve against the namespace where the
code *lives*, so moving a definition silently rewrites its sentinel
value (`:structdelta.core/tagged-literal` →
`:structdelta.parse/tagged-literal`). Rule: write conversion sentinels
as explicitly qualified keywords (`:structdelta/...`) tied to a stable
project namespace, not to whichever namespace hosts the implementation.
These keywords are internal change-detection values and never appear in
output entries, so the rename was safe — verify such visibility before
renaming pinned vocabulary.

## Pattern

When a node type has no clean EDN representation, convert it to an
explicitly-namespaced sentinel vector (stable namespace, not
`::auto-resolve`) and document the collision limitation in the
docstring. Prefer recursive hand-rolled conversion over `node/sexpr`
for anything that may contain `:fn`, `#_`, or reader conditionals;
reserve `node/sexpr` for leaf nodes only.

## Verification approach that worked

Demonstrate "no evaluation" by parsing source with an unregistered tag
reader (`#foo ...`) and reader conditionals (`#?(:clj ...)`) — an
evaluating pipeline would throw. Round-trip EDN compatibility via
`(= (edn/read-string (pr-str result)) result)`.