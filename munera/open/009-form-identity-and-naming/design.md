# Design: Form identity and naming in diff output

## Summary

`compare-top-level-forms` stops returning raw converted form values
and starts returning descriptive entries: each `:added` / `:removed`
entry is a shallow map carrying name, type, doc (where present),
source line range, and an occurrence label for unnamed forms — never
the full form text (Q3). The comparison itself still keys on whole-
form structural equality; the change is that converted values now
include metadata (R5: metadata participates in change detection), so
the conversion pipeline's `:meta` handling changes from "strip" to
"convert uniformly".

On top of that, each side of the comparison gains an explicit namespace
context block (`:before` / `:after`) reporting the file's `(ns ...)`
name plus a plain/absent/incomplete analysis status (R3, Q6, QA4).

This design promotes the deferred "Form identity and matching rules"
architecture decision as far as *labelling* goes. Cross-revision form
matching (updated/renamed detection) is follow-on work and is not
built here; it is named below.

## Concepts and ownership

1. **Conversion with metadata (changed)** — owns R5, R7.
   `form-value` in `structdelta.core` changes for `:meta` nodes only:
   instead of discarding the metadata and converting the annotated
   form alone, a `:meta` node converts to
   `[:structdelta.core/meta <metadata-form> <annotated-form>]`, where
   both parts are converted by the same recursive rules. Metadata is
   therefore part of the form value like any other content: an
   `^{:doc "..."}` edit changes the value and reports as one removal
   plus one addition, at top level and nested alike. A leading string
   docstring needs no special handling — it was always an ordinary
   child node (R5). Everything else about conversion is unchanged:
   whitespace/comment/reader-discarded filtering (task 001), the
   `:fn` / syntax-quote / eval sentinels, tagged literals. The "strip
   metadata" docstring note in `form-value` is deleted; configurable
   metadata *treatment* remains out of scope.

2. **Identity extraction (new)** — owns R1, R2, Q4, Q5, QA6, QA7.
   A new private layer over the parsed rewrite-clj root, producing one
   description per top-level form from node structure alone (no
   evaluation, no loading). Given a top-level form node it derives:

   - **Type** (`R2`). For a list form whose head is a plain symbol, the
     type is that head as a keyword (`defn` → `:defn`). Non-list and
     non-symbol-head forms get fixed sentinel keywords, one per rewrite-
     clj top-level node shape: `:vector`, `:map`, `:set`, `:literal`
     (all token kinds), `:reader-macro` (`#foo ...` tagged literals —
     but see the note below), `:meta` (a top-level metadata form), and
     `:unknown-head` for a list whose head is not a plain symbol (e.g.
     `((fn [] 1))`).

     Verified against rewrite-clj 1.3.59: it does NOT expose reader
     conditionals as their own node tag — a top-level `#?(:clj ...)` and
     a splicing `#?@(...)` are both `:reader-macro` nodes whose first
     child token is `?` or `?@` respectively, the same tag tagged
     literals (`#foo x`) carry. A dedicated `:reader-conditional`
     sentinel therefore cannot be keyed on node tag alone; it is derived
     from that marker (a top-level `:reader-macro` node whose first child
     token is the symbol `?` or `?@`). Tagged literals with a literal name
     `?` would then misreport as reader conditionals — an accepted edge
     case, consistent with the existing sentinel-collision notes. Top-level
     reader conditionals (including `#?(:clj (defn ...))`, so also
     definition-guarding conditionals per QA7) get type `:reader-conditional`
     and are unnamed; naming through conditionals stays out of scope
     (QA7), and QA7's degrade-to-unnamed rule applies identically to
     splicing conditionals. The
     same marker drives the concept-5 `:incomplete` ns status, which
     likewise keys on top-level reader-conditional nodes regardless of
     node tag.

     The sentinel set is enumerated,
     closed, and documented; any node shape outside it degrades to
     unnamed with its tag's sentinel rather than throwing. Keyword-
     conversion of user symbols cannot collide with the fixed sentinels
     in practice (sentinels are never used as head symbols in analysed
     code); the possibility is a known, accepted edge case, consistent
     with existing sentinel documentation for `:fn`/`:eval`.

   - **Name** (`R1`, Q4). Recognised definition-like heads (fixed set,
     documented as a project decision — see the Naming section below).
     For value-binding heads (`def` and friends) the name is the first
     argument after the head, skipping intervening metadata nodes: a
     plain symbol child is taken as the name. For definition heads with
     optional docstring (`defn`, `defn-`, `defmacro`) the name is the
     first plain symbol after any intervening metadata and an optional
     legacy pre-name string; for valid Clojure that is simply the first
     symbol after the head (2026-12-16 ruling: docstrings are claimed in
     their real Clojure position, after the name — see concept 4). For
     `ns` the name is the first-argument symbol (after any
     intervening metadata nodes), so an `ns` form appears as an ordinary
     named entry of type `:ns` (TD-06); a non-symbol or absent name
     position degrades to unnamed, consistent with the other heads. This
     naming rule is separate from concept 5's per-file namespace-context
     rule. In valid Clojure these heads always take a plain symbol as
     their name (arity vectors follow the name); a vector in the name
     position (only possible in malformed forms such as `(defn ([x] x))`)
     means the form degrades to unnamed — it is never misreported as
     named with a parameter symbol (R2 failure semantics). If the name
     position holds anything else, or the head is unrecognised or
     non-symbolic, the form is likewise unnamed.

   - **Occurrence label** (`R1`, Q5, QA6). For unnamed forms only: a
     1-based index among *identical* unnamed forms within one output
     list (`:added` or `:removed`), counted in source order. "Identical"
     means equal descriptive fields (name, type) plus equal converted
     form value; this makes the label unique within its list without
     promising any cross-version correlation. Named entries carry no
     occurrence label (their name plus position is the identifier).

   Redefinitions (same name twice at top level) need no resolution: all
   occurrences are labelled with their own names and both appear in
   output if they change (R1).

3. **Pairing values with descriptions (changed)** — owns R4, R7, Q2, Q3.
   `top-level-forms` returns each top-level form as a pair: the
   converted value (used for equality and multiset differencing exactly
   as today) and its description entry. Change detection compares only
   converted values; descriptions ride along on entries that survive
   into `:added` / `:removed`, in source order. Because line ranges are
   display-only (Q2), reformatting that moves numbers without changing
   any form value reports no changes, exactly as before.

4. **Doc extraction (new, output-only)** — owns R4, QA1, Q1.
   Doc is a projection computed when building an entry; it never feeds
   identity or change detection. Two fixed conventions only:

   - `^{:doc "..."}` metadata on the form: read the `:doc` key of the
     top-level `:meta` map(s) directly off the node. The convention is
     positional-independent (it reads metadata off the node, not by
     position relative to the name), so `(defn ^{:doc "d"} foo ...)`
     and `(defn ^:private ^{:doc "d"} foo ...)` both yield `:doc` "d".
     A leading run of several headings merges: read the first heading,
     then treat the remaining headings recursively (2026-12-16 ruling,
     TD-10), so `(def ^:dynamic ^{:doc "m"} v 1)` yields name "v" and
     `:doc` "m"; the innermost plain-symbol tail is the name.
   - Post-name string docstring (2026-12-16 ruling): present for forms
     whose head is a recognised *docstring-taking* definition symbol
     (`defn`, `defn-`, `defmacro`). Clojure's actual position for the
     docstring is after the name — `(defn foo "doc" ...)` — so the
     design claims the first plain string child following the name,
     stopping at the first list or vector child (an arity vector or the
     body). A post-name string wins over an explicit `^{:doc}`, as the
     compiler does. It is deliberately NOT read
     for other heads (for example `(def x "doc" 1)`, where the string is
     the value), so an absent doc never stands in for an unexamined
     one: absent means "no doc by these conventions", which is precise,
     not silently lossy. A legacy pre-name string (a form Clojure does
     not write this way, only reachable via hand-crafted input) is
     claimed as a fallback below `^{:doc}`; when both a pre-name and a
     post-name string are present, the post-name one wins.

   The entry always carries a `:doc` key; its value is the doc string or
   explicit `nil`. It is reported as absent, never dropped (R4).

5. **Namespace context (new)** — owns R3, Q6, QA4, QA7.
   Per source side, the comparison result gains a `:before` / `:after`
   key holding a small map `{:namespace ns-or-nil :ns-analysis status}` —
`ns-or-nil` is the namespace string or explicit `nil` when absent, so
absence is never silent (R3); `status` is `:plain`, `:absent`, or
`:incomplete`.
   Extraction rule, fixed and plain: find the first top-level list form
   whose head is the plain symbol `ns`; if its name position holds a
   plain symbol, that symbol's name (as a string) is the namespace and
   status is `:plain`. If no such form exists: when the file contains
   any top-level reader conditional (the same marker as concept 2 — a
   top-level `:reader-macro` node starting with `?` or `?@`), status is `:incomplete`
   (the ns may be hidden inside one — QA4); otherwise status is
   `:absent`. A candidate `ns` whose name position is not a plain
   symbol likewise degrades to absent namespace with `:incomplete`
   status. Namespace appears per side, so an `ns` rename is visible as
   two differing contexts. Form descriptions carry no file identity; in
   `diff-revision-range`, per-file context remains the enclosing entry's
   `:path` (QA3, R6).

6. **Output shape (changed, breaking by ruling)** — owns Q3, R4, R6, R7.
   Each added/removed entry is a shallow map with these keys, all
   always present so absence is explicit and never silent:

   - `:name` — string or `nil` (unnamed).
   - `:type` — keyword as per concept 2.
   - `:doc` — string or `nil`.
   - `:location` — nested map `{:start-row r :start-col c :end-row r
     :end-col c}`, taken from the form node's rewrite-clj metadata
     (the project's only position source). 1-based rows/cols as they
     appear in the analysed file. Display-only.
   - `:occurrence` — integer or `nil` (named forms, and per QA6 no
     cross-version promise for unnamed ones either way).

   All values are EDN-compatible; nothing is derived from map iteration
   order, gensyms, or locale (R7). Ordering contract: `:added` and
   `:removed` each stay in source order of their side. QA5's relaxation
   stands: equal values including contract ordering, not byte identity.

   `compare-top-level-forms` returns
   `{:before {...} :after {...} :added [...] :removed [...]}` (or the
   unchanged `{:error msg}` convention). `diff-revision-range` embeds
   this whole result under each Clojure entry's `:diff`, so its shape
   changes along with it; that propagation is accepted by R6's note and
   needs no extra work in that function. The CLI passes results through
   unchanged (Q7).

## Naming: the recognised head-symbol set

Fixed by design, recorded as a project decision (R1 requires the rules
be documented as such):

- **Value-binding heads** — first argument is a plain symbol bound by
  the form: `def`, `defonce`, `defmulti`, `defprotocol`, `deftype`,
  `defrecord`.
- **Definition heads with optional metadata and docstring** — head,
  then optional metadata, then a plain-symbol name; an optional string
  docstring follows the name in real Clojure (`defn`, `defn-`,
  `defmacro`; 2026-12-16 ruling). These are the same three heads as the
  docstring-taking sub-set, so this bullet is also the only scope of
  post-name string doc extraction. A vector in the
  name position (malformed input only) degrades to unnamed rather than
  having its first element taken as a name.
- **`ns`** — a recognised naming head: entry name is its first-argument
  symbol (after skipping metadata), so the ns form appears as an ordinary
  named entry of type `:ns` (TD-06); a non-symbol or absent name position
  degrades to unnamed. The per-file namespace context (`:before`/`:after`
  blocks) is derived separately by concept 5's rule, not through this
  naming machinery.

Explicitly excluded, with reasons: `declare` (introduces no binding, so
not definition-like), `defmethod`/`definline`/incubator variants (name
is not the first argument, or not a single binding; adding them would
require per-head arity rules without a demonstrated need). The set is
closed: an unrecognised head yields an unnamed entry of type = its head
keyword. Extending the set is a future documentation-level change, not
a schema change.

## Follow-on work (named, not implemented)

- **Updated/renamed/moved detection**: with per-file labels in hand, a
  future task can correlate labelled forms across revisions (name +
  type matching, with position as display evidence) and report an edit
  as one "updated" change instead of removal+addition. The weak
  occurrence labels built here are explicitly NOT that correlation key;
  the future work defines its own cross-version identity rules. This is
  the remaining half of the deferred "Form identity and matching
  rules" decision.
- **Naming through top-level reader conditionals** (QA7's documented
  known limitation): a fidelity task could name forms guarded by
  feature dispatch. The project requirement on preserving reader
  conditionals is met at parsing level today.
- **Public EDN schema**: entry shape above is a design commitment but
  the schema task stays deferred per docs/architecture.md.

## Failure semantics

Unchanged in kind: invalid source still returns `{:error msg}` naming
the failing input (task 001 convention); unnamable/untypable forms are
valid entries, never failures; a missing or unreadable `ns` is an
absent namespace with explicit status, never an error and never silence.
Identity extraction enumerates node tags and degrades rather than
throws; errors remain values, never exceptions.

## Testing orientation (per acceptance criteria)

Each acceptance row maps to one test on the public API surface
(`compare-top-level-forms` directly; `diff-revision-range` for the
`:path` distinguishability case), comparing returned values per QA5.
Tests needing fixtures construct small inline source strings. No new
test infrastructure is required.
