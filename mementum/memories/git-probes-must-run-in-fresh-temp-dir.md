❌ Git capability probes run inside an existing repo silently give wrong answers

`git init --object-format=sha256` fails (exit 128, "attempt to reinitialize repository with different hash") when run in a sha1 repo. Task 008's `git-supports-sha256?` probed "." inside the project repo, so it always returned false and the sha256 acceptance test silently took its skip path for many review passes — even after implementation.md claimed "sha256 ran for real".

Rules:
- Never probe git options against the project repo or ambient cwd; init-style probes belong in a fresh temp dir (`fs/with-temp-dir`). Probing cwd could also litter the worktree.
- A green suite proves nothing about which branches ran. Capability-skip paths must print a visible WARNING and assert nothing (no placeholder `(is true "skipped: ...")` — that counts as a passing assertion). After fixing the probe, both runtimes reported zero skips and the 64-hex assertions finally executed.

Generalises: any environment-detection predicate should be sabotage-verified — break the guarded branch deliberately and confirm the test notices.