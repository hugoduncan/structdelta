# D-09 Centralized git invocation

Revision: 1

**Subject:** Placement of git query capability and single ownership of git invocation infrastructure in structdelta.

**Alternatives:** Keep the changed-lines query as a private function in `structdelta.core` (optionally delegating to a public git-module function); expose or generalize the private `run-git` helper into a public invocation API; extract small shared helpers (e.g. the `one-line` string utility) into a shared util namespace.

**Chosen alternative:** All read-only git queries live in `structdelta.git`; the private `run-git` helper is the single construction point for git spawn options and environment hygiene (GIT_CONFIG_GLOBAL/GIT_CONFIG_SYSTEM cleared, LC_ALL/LC_MESSAGES=C forced, `:continue true`, output trimming, NUL-byte and missing-directory guards). `structdelta.core` does not construct its own git invocations or require `babashka.process`. `run-git` stays private; same-namespace reuse needs no exposure. Small string helpers may be duplicated per namespace rather than motivating a shared util namespace.

**Rationale:** Two copies of spawn options and environment hygiene had drifted in one respect (`run-git` trims output; the core copy did not), so centralizing removes the duplication risk instead of extending it. Behavioural constraints — forced C locale for English git wording classifiers (D24) and `:(literal)` pathspec prefixing for repo-controlled paths (D15) — travel with the code in one place, where callers cannot forget them. Reusing `run-git` from within its own namespace delivers the convergence with zero interface churn to shipped, tested code; exposing or generalizing it would add churn for no consumer need.

**Consequences:** Expected: any new git query reuses `run-git` and adds no second copy of spawn options or environment hygiene. Observed (task 011): the changed-lines query moved into `structdelta.git` as public `changed-lines-by-sha`; core lost its `babashka.process` require; grep confirms `src/` builds git spawn options only in `run-git`. Limits: a two-line private `one-line` helper is duplicated across namespaces — the anti-duplication scope is spawn options and environment hygiene, not small string utilities; error text at environment-level failures (e.g. missing repository directory) may use `run-git`'s wording, so only the one-line `{:error msg}` shape is guaranteed, not byte-identical text; `run-git` remains a private helper, not a general-purpose public invocation API.

## Evidence

- munera/closed/011-move-changed-lines-to-git-module: requirements.md (purpose: "All read-only git queries live in structdelta.git"; R1, R3), design.md D1–D4, task-decisions.md TD-01, TD-04, TD-05.
- Commit 838bfad ("Task 011 slice 1-4: move changed-lines querying to structdelta.git as changed-lines-by-sha"); closed by fcee2cd.
- src/structdelta/git.clj: private `run-git` (single spawn-options construction point) and public `changed-lines-by-sha` built on it; core no longer requires `babashka.process`.

## Relationships

- Related to: [D-04 — Git revision source](D-04-git-revision-source.md)