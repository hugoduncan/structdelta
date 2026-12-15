# Implementation notes

- design review: added 1 actionable follow-up in design-steps.md (repo-root helper must spell out reuse of structdelta.git run-git spawn mechanism — env hygiene + never-throw on non-zero git exits); no scope issues
- resolved design-step: repo-root duplicates `run-git`'s spawn options (`:continue true`, `GIT_CONFIG_GLOBAL`/`GIT_CONFIG_SYSTEM` neutralisation) rather than reusing `run-git`; rationale: `run-git` takes a `dir` arg (irrelevant for cwd-based discovery) and is private; never-throw guarantee satisfied structurally via `:continue true`
- design re-review: added 2 new items in design-steps.md: one SCOPE_QUESTION (README/bb.edn document the old CLI, but the scope of change says "one file changes") and one ambiguity follow-up (pin X4 exact stderr substring)
- resolved design-step: pinned X4 stderr to exact substring `"revision not found: no-such-ref"` from `resolve-revision`'s named-ref path; clarified abbreviated-SHA path is distinct and not exercised by X4 test
- SCOPE_QUESTION deferred to user: README/bb.edn may document old CLI signature; scope of change says "one file changes"; whether doc updates belong in this task is a human decision
- design re-review (pass 2): added 1 new ambiguity follow-up in design-steps.md (never-throw claim for "git absent" vs. IOException from babashka.process/shell); no scope issues; previous items verified resolved
- resolved design-step: git-absent IOException falls under R4's permitted unexpected-internal-error exception path (same assumption as existing `run-git`); updated never-throw claim in design.md to be precise about handled vs. unhandled failure modes
- design re-review (pass 3): no new actionable ambiguity or inconsistency feedback; all prior items resolved or deferred (SCOPE_QUESTION stands)
- design re-review (pass 4): added 1 new ambiguity follow-up in design-steps.md — README Maturity section staleness not covered by design's README revision plan; prior SCOPE_QUESTION resolved by human decision (README in scope), other items remain resolved
