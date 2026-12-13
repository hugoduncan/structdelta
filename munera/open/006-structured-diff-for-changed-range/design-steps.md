# Design steps: 006 structured diff for a changed range

Follow-up items from the requirements/design review. Checked off as resolved.

## 2026-12-13 design review

- [x] Strengthen the AC5 failure scenario so it fails *after* at least
  one checkout has been created (e.g. force the second `checkout-revision`
  to fail). The current example — a non-repository path — fails before any
  temp dir exists, so it does not verify cleanup on the "failure path where
  a checkout was created" that R3 requires.
- [x] Fix the wording contradiction about git invocation: "Line ranges for
  non-Clojure files" says `run-git` is private and git is invoked directly
  via `babashka.process/shell`, but "Composition and reuse" claims
  `babashka.process` is used "(via run-git)". Settle on one (direct
  invocation, noting the duplication risk already acknowledged in D4).

## 2026-12-13 design review (second pass)

- [x] Fix the API reference "read as UTF-8 text via `babashka.fs/slurp`":
  there is no `slurp` in `babashka/fs`. Use `clojure.core/slurp` (as
  `structdelta.cli` already does) and adjust the wording so the UTF-8
  claim reflects what `slurp` actually guarantees (platform default
  encoding, or explicit charset handling if UTF-8 is truly required).