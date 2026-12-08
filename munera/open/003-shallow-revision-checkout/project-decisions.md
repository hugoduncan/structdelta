# Project decisions: task 003

Decisions from this task that may be promoted to the project's Systura
model. Format is suitable for later inclusion in a systura model.

## Candidate requirement refinement

- Task 003 instantiates part of R-01 at the revision-input level: a
  local git repository path plus one revision specifier produces a
  shallow checkout whose files match the committed state at that
  revision. This is the first concrete Git-facing capability; later
  tasks compose two such checkouts for diffing.

## Candidate decisions

- Git operations use `babashka.process/shell` with `:continue true`,
  which is built into Babashka and available to the Clojure CLI via
  the Maven dependency `babashka/process {:mvn/version "0.6.26"}`. One
  implementation serves both runtimes (D-01), verified identical by
  spike.
- Expected failures return `{:error msg}` maps, consistent with
  `structdelta.core`. Unexpected infrastructure failures propagate as
  exceptions. This keeps the library function total for user-facing
  error cases while not swallowing genuine runtime faults.
- Revision specifier validation is strict: only 40-hex commit SHAs,
  tag names resolvable via `refs/tags/<name>`, and branch names
  resolvable via `refs/heads/<name>` are accepted. HEAD and relative
  specifiers (`main~1`) are rejected by construction, matching the
  requirements terminology without special-case logic.
- Shallow checkout uses init + fetch-from-path (not clone), leaving no
  remote configuration in the result and producing a detached HEAD at
  exactly one commit.
- The namespace `structdelta.git` names the domain, not the operation,
  to accommodate future git-related functions without renaming.

## Candidate entity updates

- SD-core-interface: the model's "accepts revision arguments" wording
  now has a first concrete building block — `structdelta.git/checkout-revision`.
  The entity boundary may eventually include this as an input adapter,
  but the public API remains deferred.
- A new candidate entity or sub-entity for "revision checkout" could be
  considered if later tasks add more git-facing functions, but one
  function does not yet justify a separate entity.