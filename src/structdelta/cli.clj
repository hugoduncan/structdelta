(ns structdelta.cli
  "The command-line entry point for structdelta."
  (:require [babashka.cli :as cli]
            [structdelta.core :refer [diff-revision-range]]
            [structdelta.git :as git]
            [structdelta.text :as text]))

(defn- print-line!
  "Write one line of text to w, followed by a newline."
  [stream s]
  (binding [*out* stream]
    (println s)))

(defn- fail!
  "Print error message to err and return exit status 1."
  [err msg]
  (print-line! err (str "structdelta: " msg))
  1)

(def ^:private valid-formats
  "The closed set of accepted format values (task 010 R1)."
  #{"edn" "text"})

(defn- format-value-error
  "The shared unknown/invalid-format error message (R1). Defined once
  and used as the spec's :ex-msg, so the parse-layer failure and any
  future caller cannot drift apart."
  [v]
  (str "unknown format: \"" v "\" (valid formats: edn, text)"))

(def ^:private cli-spec
  "The babashka.cli spec for the whole CLI (task 010 D3/TD-12). One
  key per flag: `:format` takes `-f <v>`, `--format <v>` and
  `--format=<v>` in any position; `:help` is a boolean flag handled by
  cli itself (`-h`, `--help`). The `:desc` strings feed both
  validation errors and the usage listing rendered by
  `cli/format-command-help`, so there is exactly one source of flag
  documentation."
  {:format {:alias    :f
            :coerce   :string
            :desc     "Output format: edn or text (default: edn)"
            :validate {:pred valid-formats
                       :ex-msg (fn [{:keys [value]}]
                                 (format-value-error value))}}
   :help   {:alias    :h
            :coerce   :boolean
            :desc     "Print this help"}})

(def ^:private cli-opts
  "The babashka.cli parse configuration. `:restrict true` turns any
  token outside the spec into a parse error, so an unknown flag can
  never be silently dropped or passed through as a revision."
  {:spec cli-spec
   :restrict true})

(defn- parse-args
  "Parse args with babashka.cli, returning {:format s :args positionals
  :help? boolean} or {:error msg}. Positionals come from the parse
  result's metadata under :org.babashka/cli. cli owns every flag form
  (`-f`, `--format <v>`, `--format=<v>`; `-h`, `--help`), and reports
  invalid invocations by throwing; any throw maps to the one-line
  error contract (D3/TD-12). A repeated format flag takes the last
  value, like most command-line parsers."
  [args]
  (try
    (let [result (cli/parse-opts args cli-opts)
          positional (vec (get-in (meta result) [:org.babashka/cli :args]))]
      {:format (:format result "edn")
       :args   positional
       :help?  (boolean (:help result))})
    (catch Exception e
      ;; cli's exceptions carry :msg in their data; fall back to the
      ;; message for safety.
      {:error (or (:msg (ex-data e)) (.getMessage e))})))

(defn- usage-text
  "The conventional help listing rendered by babashka.cli from the
  spec's :desc strings (D3): no hand-written usage text."
  []
  (cli/format-command-help
   {:prog "structdelta"
    :doc  ["Analyse changes between two git revisions of the current repository."
           ""
           "Takes exactly two revision arguments, <before> <after>."]
    :table [{:cmds [] :fn nil :spec cli-spec}]}))

(defn- validate-positionals!
  "Check the parsed positional count; returns an error map naming the
  signature when it is not exactly two revisions."
  [positional]
  (when-not (= 2 (count positional))
    {:error "usage: structdelta <before> <after>"}))

(defn- emit-result!
  "Write the analysis result to out in the selected format: `edn` is
  one EDN form; `text` is structdelta.text's rendering (R6 dispatch)."
  [out format result]
  (print-line! out
               (if (= "text" format)
                 (text/render-result result)
                 (pr-str result))))

(defn run
  "Run the CLI. Returns an exit status (0 or 1).

  Arguments: exactly two revisions, <before> <after>, plus optional
  flags in any position: `--format edn|text` / `--format=...` /
  `-f ...` selects the output format (default edn), and -h/--help
  prints the usage listing to out.

  On success, prints the diff-revision-range result to out in the
  selected format and returns 0. On failure, prints one error line to
  err and returns 1. A help flag succeeds only when the rest of the
  invocation validates; combined with a malformed invocation it takes
  the error path (TD-08). Format validation precedes repository
  discovery. Repository discovery starts from dir; it defaults to the
  JVM's current working directory (user.dir). Never throws for bad
  input."
  ([args out err]
   (run args out err (System/getProperty "user.dir")))
  ([args out err dir]
   (let [parsed (parse-args args)]
     (if (:error parsed)
       (fail! err (:error parsed))
       ;; TD-08: help succeeds only when the rest of the invocation
       ;; validates; a malformed invocation takes the error path. The
       ;; format value is already validated by cli's :validate, so
       ;; only the positional count remains to check.
       (let [shape-error (validate-positionals! (:args parsed))]
         (cond
           shape-error     (fail! err (:error shape-error))
           (:help? parsed) (do (print-line! out (usage-text))
                               0)
           :else           (let [[before after] (:args parsed)]
                             (if-let [repo (git/repo-root dir)]
                               (let [result (diff-revision-range repo before after)]
                                 (if (:error result)
                                   (fail! err (:error result))
                                   (do (emit-result! out (:format parsed) result)
                                       0)))
                               (fail! err (git/not-a-repo-error dir))))))))))

(defn -main
  "Entry point. Expects two revision arguments, <before> <after>, and
  optional --format/-f and --help flags. Any invalid invocation exits
  with the error line on stderr. Exits with the status returned by
  run."
  [& args]
  (System/exit (run args *out* *err*)))
