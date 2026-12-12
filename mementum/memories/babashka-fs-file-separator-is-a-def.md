💡 `babashka.fs/file-separator` is a def of the separator string, not a function — use the bare symbol, never `(fs/file-separator)`, which throws ClassCastException on both Clojure CLI and Babashka.

Learned during task 004's babashka.fs migration (2026-12). Two related lessons for this dual-runtime project:

- Before using any `babashka/fs` call, verify it exists on both runtimes. `fs/file?` and `fs/subpath?` do NOT exist in the API; only the calls in upstream API.md are safe (e.g. `regular-file?`, `directory?`, `canonicalize`, `create-dirs`, `create-temp-dir`, `delete-tree`, `list-dir`).
- When replacing a prefix/path-containment check (`starts-with? p (str base File/separator)`), `(str repo-canonical fs/file-separator)` is the direct equivalent; verified equal to `java.io.File/separator` on both runtimes.

Also note: `fs/create-dirs` throws on failure where `.mkdirs` returns a boolean, so guard it when mapping onto an existing error-map branch.