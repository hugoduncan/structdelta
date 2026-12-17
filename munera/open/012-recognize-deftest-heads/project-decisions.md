# Project decisions: task 012

Decisions from this task for promotion to the project's Systura model.

## PD-05 (extends PD-02): `deftest` joins the docstring-definition head set

PD-02 declared the recognised head-symbol set fixed and closed, with
extension as a documentation-level change. This task exercises that
clause: `deftest` is added to the docstring-taking head set
(`defn`, `defn-`, `defmacro`) with no schema change.

Rationale (scope decision D1 in requirements.md): Midje's real
`(deftest name "optional docstring" ...)` shape mirrors `defn`, so
`deftest` is treated as a docstring-taking head — optional metadata,
then a plain-symbol name, then an optional post-name string docstring.
Non-docstring treatment would silently drop valid Midje docstrings,
violating the never-silently-dropped rule (task 012 requirements,
failure semantics).

Consequences: `named-heads` derives from this set, so `(deftest foo
...)` forms in test namespaces become named entries typed `:deftest`,
with doc claiming under exactly the existing precedence (post-name
string, else pre-name `^{:doc}`, else a legacy leading string; where a
leading string coexists with a pre-name `^{:doc}`, the leading string
wins — task 012 TD-10 ruling) and the existing degrade rules. Other common test heads remain out of scope (D2).
## PD-06 (supersedes PD-05): `deftest` is a named head that claims no string doc

Owner ruling 2026-12-17, reopening scope decision D1. Verified facts
that invalidate PD-05's rationale:
- clojure.test's `(deftest name "doc" body)` compiles but the string
  becomes description metadata; the var has no `:doc` (verified on
  Clojure 1.12.8). There is no post-name docstring position.
- Midje defines no `deftest` at all — its docstring-carrying head is
  `fact`, whose string becomes `:description`/`:name` metadata, not a
  doc (verified by loading midje from Maven and enumerating
  `midje.sweet`'s public vars).

Decision: `deftest` stays a recognised named head (test forms still
appear as entries typed `:deftest`) but joins a new **plain definition
head** set alongside the docstring definition heads. Strings anywhere
in the pre/post-name region are tolerated but never claimed; only
pre-name `^{:doc}` metadata supplies a doc. Malformed forms keep the
existing degrade rules.

Consequences: resolves review finding TRR-A1 (the leading-vs-post-name
string contest cannot occur for a head with no string-doc leg). TD-10's
leading-string precedence remains in force for `defn`/`defn-`/`defmacro`
only. D1's "never silently drop" concern is preserved: nothing valid is
dropped, because no valid `deftest` docstring form exists. The task 012
requirements' AC1–AC3 wording was written under the false premise; the
tests were re-cut to PD-06 semantics and this record supersedes PD-05.
