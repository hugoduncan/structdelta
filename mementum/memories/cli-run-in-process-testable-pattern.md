💡 CLI pattern: `run` returns exit status, `-main` is a thin exit wrapper

For structdelta's dual-runtime (Clojure + Babashka) CLIs, keep all logic in a function that takes args and both output streams as data and returns an exit status; make `-main` only `(System/exit (run *command-line-args* *out* *err*))`. Tests then call `run` directly with temp files and `StringWriter`s — no process spawning, no stream capture, no runtime-specific behaviour. Established in task 002 (`structdelta.cli/run`); reuse for any future CLI surface (e.g. Git/revision input).

Related: Babashka strips the task name from `*command-line-args*`, so a `bb.edn` task can call `-main` directly with no logic of its own.