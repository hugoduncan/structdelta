❌ A bare keyword as a cond test matches every value

Found in task 010's `structdelta.text` status dispatch: writing `(cond (:added status) ...)` — a bare keyword used as the test expression — is truthy for *any* value, so the first branch swallows everything and all later branches are dead. The bug hid because single-status inputs still rendered "correctly" per the wrong marker.

Fix: use equality tests `(= :added status)`, or ensure every cond test expression actually evaluates to a boolean/keyword-as-predicate. Watch for this whenever dispatching on small keyword vocabularies (:status, :diff, :type); `core.logic`-style truthiness surprises apply in plain Clojure and bb alike.