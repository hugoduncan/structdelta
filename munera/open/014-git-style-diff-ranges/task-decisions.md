# Task decisions

## TD-01: Reuse parse-name-status for git diff --name-status output (D5)

`git diff --name-status -M -z` produces the same NUL-delimited format as
`diff-tree -r --name-status -M -z`. The existing parser handles both
without modification. Verified by inspection of git documentation and
output format; no new parser needed.

## TD-02: Line ranges via changed-lines-by-diff for non-commit sides (D6)

Rather than checking out to get SHAs, use `git diff -U0` with the same
tree-ish arguments used for file listing, scoped to one path. The hunk
parsing logic is identical to `changed-lines-by-sha`; extract a shared
hunk-record extraction helper to avoid duplication.