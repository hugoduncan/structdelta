# Implementation log

- Ambiguity review: no actionable feedback. Design is complete and consistent with all requirements (R1–R8) and resolves Q1/Q2.
- TD-02 resolved: extracted `parse-hunk-records` shared by `changed-lines-by-sha` and `changed-lines-by-diff`.
- babashka.cli does not support vector `:alias`; `--staged` added as a separate spec key, merged in `parse-args`.
- `show-index-path` uses `process/shell` directly (not `run-git`) because `run-git` trims stdout, which would alter file content.
- CLI tests updated: 0 and 1 positional args are now valid forms; only 3+ args without `--cached` trigger the argument-count error. The `--help` test updated to reflect that help succeeds with any valid arg count.
- Fixed follow-up items: `diff` now self-resolves commit SHAs from `:base request` when `:resolved-sha` is absent (library callers no longer need to pre-resolve). `:index-vs-head` resolves HEAD at call time with proper error handling. Error check extended to cover `(:error after)` in addition to `(:error before)`.