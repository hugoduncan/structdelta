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
  keeps the EDN entry schema plain.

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
