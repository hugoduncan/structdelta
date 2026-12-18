# Requirements questions

- [x] REQUIREMENTS_QUESTION: R2 states `--cached` with one revision `<rev>` means "`<rev>` against the index (`git diff --cached <rev>`)", but git's real semantics are the reverse: `git diff --cached <rev>` diffs the index against `<rev>` (verified: modern git 2.56 rejects even two positionals with `--cached`, and its usage lists only `--cached [<commit>]`). Which meaning is required: actual git behaviour, or the literal wording of R2? The X7 example ("`structdelta --cached main` reports staged-vs-main changes") follows the R2 wording and contradicts both "matching git" (R1/R2 purpose) and git's acceptance rules; if git's rule wins, an index-vs-commit form is unreachable via a single revision argument.
  Answer: actual git behaviour
