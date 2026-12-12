# Implementation notes

- Design phase: probed babashka.fs availability on both runtimes;
  found `fs/file?`, `fs/subpath?` absent, resolved separator naming
  against upstream API.md (`file-separator`, a def not a function —
  used without parens), pinned babashka/fs 0.5.34 in D1.
- Slice 1: added babashka/fs dep; `clj -Sforce -M:test` resolves
  (AC4).
- Slice 2: migrated cli.clj (`fs/regular-file?`) then git.clj site by
  site (directory?, canonicalize ×2, file-separator prefix check,
  directory?/list-dir non-empty check, guarded create-dirs). Dropped
  java.io.File imports from both src namespaces. `grep -rn
  "java.io.File" src/` empty (AC1). Discovered `fs/file-separator` is
  a def of the separator string, not a function — `(fs/file-separator)`
  throws ClassCastException on both runtimes; correct use is the bare
  symbol. Fixed in prefix check.
- Slice 3: migrated git_test helpers to fs/create-temp-dir and
  fs/delete-tree; deleted hand-rolled recursive delete and java.io/
  java.nio imports; mechanical .mkdirs/.exists swaps only; no
  assertion changes (verified via git diff). cli_test untouched
  (java.io.StringWriter is stream use, out of scope).
- Verification: 58 tests / 142 assertions pass under both clj and bb;
  cljfmt and clj-kondo clean. AC3 verified by running the CLI with a
  missing path and with a directory path under both runtimes: one
  `structdelta:` stderr line, empty stdout, exit 1 in each case.