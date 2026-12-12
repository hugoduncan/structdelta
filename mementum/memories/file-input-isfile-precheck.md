💡 Deterministic file rejection: regular-file pre-check before `slurp`

Whether reading a directory throws (and with what message) varies by platform, so relying on `slurp` exceptions alone gives non-deterministic failure behaviour. Pattern from task 002: run a single deterministic "is a regular file" check first — one check covers missing path, directory, and other non-regular files — then wrap `slurp` in `try/catch` for remaining IO errors.

Since task 004 the check is `(fs/regular-file? p)` (babashka.fs, D-08), which replaced `java.io.File/.isFile`; it is the exact semantic equivalent (false for missing paths, directories, special files) and behaves identically under Clojure CLI and Babashka.