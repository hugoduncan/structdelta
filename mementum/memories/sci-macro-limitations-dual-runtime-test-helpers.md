💡 babashka (sci) macro pitfalls in dual-runtime test helpers

Writing test macros that must compile on both babashka and JVM Clojure hits sci-specific limits (task 006):

- `let`-binding a macro parameter's value is unreliable; bind to locals explicitly first (splicing a literal `(nil opts#)` also fails JVM compilation, and `if ~handler` mis-resolves).
- Auto-gensym (`x#`) in a template creates one symbol per occurrence — each use is a distinct binding. Build fns via an explicit gensym or a named def instead; an inline `fn [& _]` inside quasiquote made the clj-kondo/-M checker fail fn-spec validation nondeterministically.
- Prefer dynamic vars bound per expansion over positional binds slots for macro internals (unified `with-git-diff-shim` / `with-isolated-temp-area` idiom, D25).

Root-cause suspected "toolchain" claims before recording them: one D20 regex failure turned out to be a pattern-shape bug (git prints "new file mode", not "new mode"), not sci.