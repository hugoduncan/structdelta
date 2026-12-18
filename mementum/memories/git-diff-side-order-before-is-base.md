❌ Staged comparisons must place the base side as `before` (git diff direction)

Task 014 shipped `:index-vs-head` and `:index-vs-commit` with index as
`:before` and commit as `:after`, so a staged add reported `:removed`.
Review caught it (BL-01): git diff semantics are old-tree = before,
new-tree = after, so for any `<commit> vs index` comparison the commit
is `:before` and the index is `:after`. Fix in core.clj swapped the two.

Rule: whenever a new comparison kind maps onto git's `--cached` /
tree-ish ordering, assert added-vs-removed direction against real staged
fixtures (staged add AND staged delete), not just that files are listed.
Marker/side assertions alone do not pin content direction.