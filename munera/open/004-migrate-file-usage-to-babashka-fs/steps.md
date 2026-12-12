# Steps: migrate file and path usage to babashka.fs

## Slice 1: dependency

- [ ] Add `babashka/fs {:mvn/version "0.5.34"}` to deps.edn; verify
      `clj -Sforce -M:test` resolves (AC4 evidence)

## Slice 2: src migration

- [ ] Migrate cli.clj read-source to `fs/regular-file?`; drop File
      import; suites green under both runtimes
- [ ] Migrate git.clj run-git directory check to `fs/directory?`;
      suites green
- [ ] Migrate canonicalisation in prepare-checkout-dir and
      perform-checkout to `(str (fs/canonicalize p))`; suites green
- [ ] Replace `File/separator` with `fs/file-separator` in the
      inside-repo prefix check; sibling-directory test green
- [ ] Migrate non-empty check to
      `(and (fs/directory? ...) (seq (fs/list-dir ...)))`; both
      non-empty/empty dir tests green
- [ ] Migrate `.mkdirs` to guarded `fs/create-dirs` preserving the
      "could not create checkout directory" error map; suites green;
      `grep -rn "java.io.File" src/` empty (AC1)

## Slice 3: test helpers, verification, artifacts

- [ ] Migrate git_test helpers to fs/create-temp-dir and fs/delete-tree;
      delete hand-rolled recursive delete; mechanical .mkdirs/.exists
      swaps only; suites green
- [ ] Verify AC3 via CLI runs (missing path, directory path) under both
      runtimes; confirm no weakened assertions via git diff of tests;
      cljfmt and clj-kondo clean
- [ ] Update steps.md, implementation.md, task-decisions.md; commit