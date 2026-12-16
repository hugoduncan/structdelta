# Task decisions: task 008

Execution-internal decisions for this task only. Not candidates for
project promotion unless stated otherwise.

- TD-01: Use `git rev-parse --verify <revision>^{commit} --` (revision
  and peel as one argument, trailing `--`) as the single resolution
  call. Chosen over plain `git rev-parse -- <rev>` because `--` before
  the revision is echoed as a revision token by git (verified
  empirically), and over hand-written grammar handling per the no-
  hand-rolled-validation rule. The trailing `--` neutralises
  option-looking inputs without parsing their grammar.

- TD-02: On failure, return a summarising one-line message that names
  the input (working wording: "cannot resolve revision: <input>"); do
  not pass git's stderr through. Rationale: git's bad-ref diagnostics
  are cryptic and locale-dependent, and passing them through would need
  extra reduction to satisfy D-07's one-line rule. This resolves the
  Competing requirements trade-off in favour of the summarising option;
  both were acceptable to R3 as long as the input appears in the message.

- TD-03: Git warnings on success (partial ambiguity) are dropped
  silently by reusing `run-git`'s stdout-only result handling — this is
  specified behaviour (R6 / Failure semantics), not incidental
  tolerance.

- TD-04: Ambiguity tests default to the delegation pattern (expected
  outcome taken from live git in the same test run). The alternative
  pinning form is still an open human question; the design does not
  depend on it and the assertion style can change without touching
  implementation code.

- TD-05: Locale is not pinned on the production path (per the human
  Q8 ruling); only tests may set C locale when pinning expected text.
  With TD-02 (no stderr pass-through), production messages are
  structdelta-authored and locale-independent anyway.
