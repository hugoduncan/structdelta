# R-02 Clojure source analysis

Revision: 1

**Subject:** structdelta.

**Required outcome or constraint:** The tool must analyse `.clj`, `.cljs` and `.cljc` files, identifying added, removed, updated and renamed source files, and added, removed and updated namespaces including declaration and dependency changes.

**Rationale/source:** docs/requirements.md functional scope; initial scope is Clojure source code only.

**Satisfaction criterion:** For a pair of revisions containing changed Clojure sources, the report identifies file-level and namespace-level changes, including `:require`/`:use` dependency changes.