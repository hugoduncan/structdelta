# Implementation notes

- design review: added 1 actionable follow-up in design-steps.md (repo-root helper must spell out reuse of structdelta.git run-git spawn mechanism — env hygiene + never-throw on non-zero git exits); no scope issues
- resolved design-step: repo-root duplicates `run-git`'s spawn options (`:continue true`, `GIT_CONFIG_GLOBAL`/`GIT_CONFIG_SYSTEM` neutralisation) rather than reusing `run-git`; rationale: `run-git` takes a `dir` arg (irrelevant for cwd-based discovery) and is private; never-throw guarantee satisfied structurally via `:continue true`- design re-review: added 2 actionable follow-ups in design-steps.md (README/bb.edn stale-consumer scope inconsistency; X4 exact stderr substring ambiguity); no scope issues
