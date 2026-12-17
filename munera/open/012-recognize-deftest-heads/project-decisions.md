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