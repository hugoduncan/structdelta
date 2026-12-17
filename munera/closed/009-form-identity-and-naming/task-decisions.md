# Task decisions: task 009

Execution-internal decisions for this task only. Not candidates for
project promotion unless stated otherwise.

- TD-01: Represent top-level forms internally as pairs (converted value,
  description) from `top-level-forms` onward, rather than computing
  descriptions in a second pass over the source string. Rationale: one
  traversal keeps position, name, type and doc aligned with the exact
  node the value came from, avoiding index-matching bugs after filtering.

- TD-02: Encode `:meta` nodes as
  `[:structdelta.core/meta <metadata-form> <annotated-form>]` instead of
  stripping. The sentinel vector follows the existing `:fn` / `:eval`
  convention and keeps metadata visible to equality; a map-based shape
  would be more natural but collides with real map forms unless namespaced,
  and the vector form is uniformly collision-resistant like the others.

- TD-03: Leading-string doc extraction applies only to
  `defn` / `defn-` / `defmacro`, the head set where Clojure semantics put
  a leading string in the docstring position. For every other head a
  leading string is content, not doc, so reading it would misreport;
  narrowing the convention keeps "absent" precise (R4's never-silently-
  dropped obligation).

- TD-04: Type sentinels (`:vector`, `:map`, `:set`, `:literal`,
  `:reader-macro`, `:meta`, `:unknown-head`) are fixed keywords, not
  namespaced values. They live only in output entries (not compared
  values), so there is no collision surface with user symbols; this
  keeps the EDN entry schema plain. Amended 2026-12-15 by TD-08 to add
  `:reader-conditional`.

- TD-05: The occurrence label counts identical unnamed forms within each
  output list separately (`:added` counted among `:added`, `:removed`
  among `:removed`). QA6 makes labels weak and per-list, so this is the
  simplest reading; cross-list correlation is explicitly not promised.

- TD-06: The ns form itself appears in entries as a typed named entry
  (`:type :ns`, name from its first argument) like any other definition,
  rather than being suppressed. Uniform treatment avoids a special-case
  hole in the output; R1's redefinition rule already covers duplicates.

- TD-07: `:incomplete` ns-analysis status is triggered by the presence of
  any top-level reader-conditional node (not only conditional `ns`), per
  QA4's degrade-through-conditionals ruling and the enumerable degrade
  rule from review finding F8; a finer-grained check inside conditionals
  would need nested traversal for no acceptance-criteria benefit.

- TD-08: rewrite-clj 1.3.59 has no dedicated reader-conditional node tag
  (verified): `#?(:clj ...)` and splicing `#?@(...)` both parse as
  `:reader-macro` nodes whose first child is the token `?` or `?@`, same
  tag as `#foo x`. Reader conditionals are therefore detected by that
  marker (first child token `?` or `?@`), typed `:reader-conditional`
  in entries (a distinct sentinel from `:reader-macro`, which stays for
  tagged literals), unnamed per QA7; a tagged literal literally named `?`
  would misreport — accepted edge case. TD-07's "reader-conditional node"
  uses the same marker. Position metadata note: top-level nodes carry
  `{:row :col :end-row :end-col}` in metadata (`:start-pos` keys do not
  exist), so R4's line range reads those keys directly.

- TD-09 (2026-12-16, owner ruling; implements review finding TS-01):
  docstring claiming for `defn`/`defn-`/`defmacro` adopts the real
  Clojure position — a post-name string is claimed and wins over an
  explicit `^{:doc}` (the compiler's own order). A legacy pre-name
  string is kept as a fallback below `^{:doc}`; when both exist,
  post-name wins. Concept 2/4, the Naming section, PD-02/PD-03 and
  docs/architecture.md updated to match. This closes the open owner
  flag from the Slice 2 implementation note about docstring position.
  Amendment (2026-12-17, task 012 TD-10): when both a legacy pre-name
  string and a pre-name `^{:doc}` exist, the leading string wins — the
  original wording above implied metadata first, but the code (and now
  the tests and docs) state the reverse. Ruling: keep the code; amend
  the documents. See task 012's task-decisions.md TD-10.

- TD-10 (2026-12-16, owner ruling; implements review finding F3):
  a leading run of multiple metadata headings before the name merges —
  read the first heading, then treat the remaining headings recursively.
  rewrite-clj nests each heading with what follows it, so the reader
  descends wrapper chains: maps contribute their string `:doc` (first
  wins), and the innermost plain-symbol tail is the name.
  `(def ^:dynamic ^{:doc "m"} v 1)` now yields `{:name "v" :type :def
  :doc "m"}`. Non-symbol tails still degrade to unnamed. Supersedes the
  old trailing-name-node single-heading rule; regression coverage added
  in compare-metadata-region-boundaries-succeeds.
