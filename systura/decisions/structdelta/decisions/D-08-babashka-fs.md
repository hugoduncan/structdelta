# D-08 babashka.fs for path and filesystem operations

Revision: 1

**Subject:** Library for path manipulation and filesystem operations in structdelta.

**Model:** structdelta

**Alternatives:** java.io.File directly; java.nio.file.Files/Paths directly; ad-hoc string concatenation of paths.

**Chosen alternative:** babashka.fs (`babashka/fs`) as the preferred library for all path and filesystem functionality: existence/type checks, canonicalisation, path joining, and directory creation.

**Rationale:** structdelta runs under both Clojure and Babashka from one codebase (D-01), so a runtime-portable library is required; babashka.fs is portable and idiomatic in both. It also aligns with the existing dependency choice of babashka.process for subprocesses (D-04, src/structdelta/git.clj). String concatenation of paths is error-prone across platforms; java.io.File and java.nio.file APIs are verbose relative to babashka.fs equivalents.

**Consequences:** Expected: shorter, cross-platform path code with one filesystem idiom across modules. Limits: new dependency (`babashka/fs`) must be added to deps.edn (available built-in in Babashka); existing `java.io.File` uses in cli.clj and git.clj should migrate opportunistically, not as a dedicated refactor.

## Evidence

- src/structdelta/git.clj and src/structdelta/cli.clj currently use `java.io.File` for `.isFile`, `.isDirectory`, and canonicalisation (candidate migration sites).
- deps.edn already depends on babashka/process; Babashka provides babashka.fs built-in.

## Relationships

- Constrained by: [D-01 — Clojure implementation](D-01-clojure-implementation.md)
- Related to: [D-04 — Git revision source](D-04-git-revision-source.md)