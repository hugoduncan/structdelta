# Q-04 Extensibility

Revision: 1

**Subject:** structdelta design.

**Characteristic:** Extensibility to additional source languages and structural entity types, while remaining compatible with both Clojure and Babashka.

**Assessment method:** Qualitative rubric: review whether language-specific parsing and entity handling are separated behind stable interfaces, so a new language or entity type can be added without rewriting the comparison core; verify the code runs under both Clojure and Babashka (CI task execution).