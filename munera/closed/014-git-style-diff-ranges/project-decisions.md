# Project decisions

## PD-01: Side-kind keyword in :revisions (D2)

Non-commit sides carry a `:side` keyword (`:index`, `:worktree`) and no
`:sha` or `:ref`. Commit sides keep `:sha` + `:ref` + gain `:side :commit`.
The key is always present. This extends the existing EDN result schema
without breaking consumers that already read `:sha`/`:ref` (they just see
missing keys on non-commit sides, which they should not have seen before).

## PD-02: New library entry point `diff` (D4)

A new public function generalizes the comparison dispatch. The existing
`diff-revision-range` is preserved unchanged for backward compatibility.
This avoids a breaking API change while adding git-style range support.

## PD-03: Working tree read live, not snapshotted (D8)

Matching git's own behaviour. Concurrent writers may cause inconsistency;
accepted as low-risk for an exploratory analysis tool.