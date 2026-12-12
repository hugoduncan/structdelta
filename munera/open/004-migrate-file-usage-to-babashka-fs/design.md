# Design: Migrate file and path usage to babashka.fs

## Summary

Replace all `java.io.File` path and filesystem operations in `src/`
with `babashka/fs` equivalents, one call site at a time, with no
behaviour change. Add `babashka/fs {:mvn/version "0.5.27"}` to
deps.edn for the JVM side; Babashka already provides babashka.fs
built in (v1.13.231 verified). Migrate test temp-directory helpers to
`fs/create-temp-dir` and `fs/delete-tree`, which removes the hand
rolled recursive-delete helper entirely.

This is an equivalence refactor: same validation order, same error
messages, same edge-case semantics. The migration sites are small and
mechanical once the call mapping below is fixed.

## Dependency decision (D1)

Pin `babashka/fs {:mvn/version "0.5.34"}` in deps.edn, next to
`babashka/process`. Both runtimes verified against these semantics:

- `fs/regular-file?`, `fs/directory?`, `fs/canonicalize`,
  `fs/create-temp-dir`, `fs/delete-tree`, `fs/list-dir`,
  `fs/exists?`, and `fs/file-separator` exist and behave identically on
  Clojure CLI (via the Maven artifact) and Babashka (built in).
- `fs/file?` and `fs/subpath?` do NOT exist on either runtime, nor in
  the upstream API. The design uses only verified calls.

Alternative considered: `java.nio.file.Files/Paths`. Rejected — more
verbose, no simplification over File, and not the D-08 choice.

## Call mapping (src/)

The complete inventory of src sites and their replacements. Error
messages and control flow are unchanged at every site.

### structdelta.cli/read-source (D-07 contract)

- `(File. path)` + `(.isFile f)` → `(fs/regular-file? path)`.
- `regular-file?` is the exact equivalent of `isFile`: false for
  missing paths, directories, and special files, so the deterministic
  pre-check that D-07 depends on is preserved. Alternative considered:
  catching the read exception — rejected, D-07 requires the pre-check.

### structdelta.git/run-git

- `(if-not (.isDirectory (File. dir)) ...)` →
  `(if-not (fs/directory? dir) ...)` with the same `{:exit 128 ...}`
  error map.

### structdelta.git/prepare-checkout-dir and perform-checkout

- `(.getCanonicalPath (File. p))` → `(str (fs/canonicalize p))`.
  Canonicalisation semantics match: both resolve symlinks, and both
  succeed for paths that do not exist yet (resolved through the
  deepest existing ancestor) — verified against a non-existent path on
  Babashka. This matters because checkout-dir validation runs before
  the directory is created.
- The inside-repo prefix test currently does
  `(str/starts-with? checkout-canonical (str repo-canonical File/separator))`.
  `File/separator` must go (R1). Probed against both runtimes and the
  upstream API.md: the correct symbol is `fs/file-separator`,
  documented as "via File/separator". Verified
  `(= fs/file-separator java.io.File/separator)` true on Babashka and
  Clojure CLI. Replacement: `(str/starts-with? checkout-canonical
  (str repo-canonical fs/file-separator))`. Note: `file-separator` is a
  def of the separator string, not a function — use the bare symbol,
  never `(fs/file-separator)` (throws ClassCastException on both
  runtimes; confirmed during implementation). The sibling-prefix false
  positive (repo vs repo-other) stays excluded by the separator-
  terminated prefix check; the existing test
  `sibling-directory-with-shared-prefix-succeeds` pins this. Alternative
  considered: walking parents with `fs/parent` to root — rejected as
  more code for identical behaviour on this platform pair.

### structdelta.git/prepare-checkout-dir non-empty check

- `(and (.exists f) (.isDirectory f) (seq (.list f)))` →
  `(and (fs/directory? checkout-dir) (seq (fs/list-dir checkout-dir)))`.
  `fs/list-dir` on an existing directory is non-nil and empty when the
  directory has no entries, so `seq` preserves "non-empty" meaning.

### structdelta.git/prepare-checkout-dir creation

- `(.mkdirs f)` → `(fs/create-dirs checkout-dir)`. `create-dirs`
  returns the directory File object and throws on failure, unlike
  `mkdirs` which returns a boolean. To keep the current total-for-
  expected-errors contract without adding a new error path, treat any
  exception from `create-dirs` as the existing
  `{:error "could not create checkout directory: ..."}` branch (a
  guarded call returning that error map). This is the only site where
  control-flow shape changes slightly; observable behaviour is
  unchanged.

## Test migration (test/)

- `temp-dir!` + `delete-recursively!` + `with-temp-dir`/
  `with-checkout-fixture` cleanup → `fs/create-temp-dir` and
  `fs/delete-tree`. `delete-tree` returns nil for non-existent paths,
  so the `(when (.exists f) ...)` guard disappears. The hand-rolled
  recursion is deleted. No assertion changes (R2).
- `.mkdirs` calls in fixtures → `fs/create-dirs`.
- `(.exists (File. checkout-dir))` assertions → `(fs/exists? ...)`.
- Path string building `(str dir "/repo")` → keep as-is or use
  `fs/path`; either is fine, no convention forces a change here.
- `java.io.StringWriter` in cli_test stays: it is a stream, not a
  filesystem path (out of scope per requirements).

## Design coverage

- AC1 (no java.io.File in src/): the call mapping above enumerates
  every current site; completion is grep-verifiable.
- AC2 (all tests pass unmodified): behaviour-preserving mapping plus
  the two pinned edge cases (sibling prefix, regular-file? pre-check)
  have named tests that must keep passing.
- AC3 (D-07 contract): `regular-file?` ≡ `isFile` preserves the
  deterministic rejection of missing paths and directories.
- AC4 (dependency resolves): D1 pins 0.5.27, verified to resolve and
  run on the JVM during design.
- R3/D6 remote-free and all git behaviour: untouched by this design —
  no site touches process execution or refs.

No part of any acceptance criterion is uncovered. No choice blocks
planning.

Ready to plan.