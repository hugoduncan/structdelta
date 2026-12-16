# Steps: form identity and naming in diff output

## Slice 1: metadata participates in change detection

- [x] Rewrite `form-value`'s `:meta` case to emit
      `[:structdelta.core/meta <metadata-form> <annotated-form>]`
      (design concept 1, TD-02); update doc string — delete the "strip
      metadata" note, document the sentinel and its accepted collision
      edge case alongside `:fn`/`:eval`/tagged-literal notes. Remove
      stale strip wording from namespace docs if any.

## Slice 2: descriptions, namespace context, new envelope

- [x] Inventory every existing test asserting on `compare-top-level-
      forms` or `diff-revision-range :diff` output; record in
      implementation.md (done; see implementation.md 2026-12-15/16 entry)
- [x] Implemented as `describe-node` (+ helpers): closed type-sentinel set including
      derived `:reader-conditional` via the `?`/`?@` first-child marker
      (TD-04, TD-08); recognised head-symbol naming with metadata
      skipping and unnamed degrade for non-symbol name positions
      (PD-02); doc extraction — node `:meta` map `:doc`, else leading
      string for `defn`/`defn-`/`defmacro` only (TD-03); location from
      node `:row/:col/:end-row/:end-col`
- [x] Implemented per-side namespace context
      (`{:namespace ns-or-nil :ns-analysis plain|absent|incomplete}`;
      TD-07), using the same reader-conditional marker
- [x] Rewired `top-level-forms` to (value, description) pairs (TD-01)
      and `compare-top-level-forms` to return
      `{:before :after :added :removed}` with entry maps carrying
      always-present `:name :type :doc :location :occurrence`;
      per-list occurrence indexing among identical unnamed forms
      (TD-05); keep the `{:error msg}` path untouched; update doc
      strings
- [x] Updated all inventoried tests to the new shape and added acceptance
      tests: named-defn entry fields with no full text (R1, R2, R4);
      body-only / doc-only / metadata-only edits report removal +
      addition (R5, R7); reformatting-only reports nothing (Q2);
      unnamed-form occurrence labels incl. repeated identical forms
      (R1, Q5); redefinitions all reported (R1); recognised head beyond
      defn/def named (R1, R2, Q4); non-symbol head `:unknown-head`,
      never named (R2); no-ns file `:absent`; `.cljc` reader-conditional
      ns absent + `:incomplete` (R3, Q6); multi-line line ranges match
      source; repeated calls equal incl. ordering (R7/QA5); invalid
      source keeps existing convention (R6). Suite green under both
      `clj -M:test` and `bb test` (146 tests, 701 assertions, both runtimes)

## Slice 3: diff-revision-range coverage and doc sweep

- [x] Add `diff-revision-range` test: same form name in two files is
      distinguished by the enclosing entry's `:path`, not by description
      fields (R3, R6); propagated `:diff` shape confirmed via the
      literal-diff test updated in slice 2. Added
      `diff-revision-range-same-form-name-in-two-files-is-distinguished-
      by-path-succeeds`: two files with identically-changed `(def dup ..)`
      produce identical `:diff`s, so only `:path` separates the entries;
      description key set pinned to `#{:name :type :doc :location
      :occurrence}` (no file identity) after test review
- [x] Sweep user-facing text: `core.clj` `diff-revision-range` doc
      string documents the description-entry shape and `:path`
      distinguishability; README usage section describes the output
      entries; docs/architecture.md gains a "Form identity and
      labelling" section and Deferred now lists only cross-revision
      matching (plus conditional naming) as follow-on. Doc bullet
      scoped to recognised heads / top-level metadata forms per review

## Slice 4: verification and artifacts

- [x] `clj -M:test` and `bb test` both green (exit 0) — 147 tests,
      720 assertions, both runtimes; cljfmt check and clj-kondo clean
- [x] Update this file's checkboxes, implementation.md, and commit

## Review follow-up: authorised advisory batch (2026-12-16)

- [x] MERGED-009-SENTINEL — sentinel `:type`/`:doc` assertions via
      `compare-top-level-forms` (`^{:doc "d"} 42` → `:meta` + doc,
      `#foo …` → `:reader-macro`, `[1]`/`{:a 1}`/`#{1 2}` collection
      sentinels); no new fixtures
- [x] MERGED-009-SPLICING — splicing conditional (`#?@`) pins both
      marker-rule branches: entry typed `:reader-conditional`; top-level
      `#?@(...)` without a plain ns → `:incomplete`
- [x] ADV-009-NS-SIDES — one case with `(ns foo)` vs `(ns bar)`: per-side
      contexts differ, pinning design concept 5's per-side claim
- [x] ADV-009-README — Usage section names the four `:diff` keys
      (`:added`, `:removed`, `:before`, `:after`) instead of "two parts"
- [x] ADV-009-DUPDOC — merge `meta-doc-in-node`/`meta-heading-doc` into
      one recursive scan (`scan-meta-node-for-doc`); update both call
      sites; no behaviour change intended
- [x] Verify: full suite green (`clj -M:test`, `bb test`), cljfmt,
      clj-kondo; commit as one batch; record results in implementation.md
