# 💡 babashka.process :env nil does not remove a host variable

Expected behavior (documented in some places): a `nil` value in the
`:env` map passed to `babashka.process/shell`/`process` removes the
variable from the child environment.

Actual on babashka/process 0.6.x (verified on both bb and JVM clj,
2026-12-13): nil becomes an **empty string** in the child environment.
For git that means `GIT_DIR=""` → `fatal: not a git repository: ''`.

So you cannot neutralize inherited GIT_DIR (or similar) by putting nil
in `:env`. Options that do work: unset it before spawning (not exposed),
override with a value computed at runtime, or accept the host env and
document the limitation. If env hermiticity matters, prefer passing
explicit `GIT_CONFIG_GLOBAL=""`-style overrides over relying on nil
removal semantics.
