(ns structdelta.cli
  "The command-line entry point for structdelta."
  (:require [clojure.string :as str]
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

(def ^:private usage-text
  "Usage listing. Lists both output formats and the flag syntax
  (task 010 R1); printed on --help success and named by argument
  errors."
  ["usage: structdelta [--format edn|text] <before> <after>"
   ""
   "  Analyze changes between two git revisions of the current repository."
   ""
   "Options:"
   "  -f, --format <edn|text>   Output format (default: edn)"
   "                            edn  one machine-readable EDN form"
   "                            text human-readable rendering"
   "  -h, --help                Print this usage and exit"])

(defn- parse-error
  "Wrap one argument-validation failure as a result map."
  [msg]
  {:error msg})

(defn- format-value-error
  "The shared unknown/invalid-format error message (R1)."
  [v]
  (str "unknown format: \"" v "\" (valid formats: edn, text)"))

(defn- split-args
  "Extract the optional format and help flags from args (task 010 D3).

  Accepts `--format <v>`, `--format=<v>` and `-f <v>` in any position.
  The remaining positional args must be exactly two. Format values are
  validated against valid-formats here, so format mistakes surface
  before any git work (R1). Help (-h/--help) is reported as a flag on
  the result; run decides its status: help succeeds only when the rest
  of the invocation validates (TD-08).

  Returns {:format <string> :args [before after] :help? boolean} on
  success, or {:error msg} on a validation failure. A repeated format
  flag takes the last value, like most command-line parsers."
  [args]
  )

(defn- print-usage!
  "Print the usage listing, one line at a time, to out."
  [out]
  (binding [*out* out]
    (doseq [line usage-text]
      (println line))))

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
   (let [parsed (split-args args)]
     (if (:error parsed)
       (fail! err (:error parsed))
       (if (:help? parsed)
         ;; Well-formed help: usage to stdout, exit 0.
         (do (print-usage! out)
             0)
         (let [[before after] (:args parsed)]
           (if-let [repo (git/repo-root dir)]
             (let [result (diff-revision-range repo before after)]
               (if (:error result)
                 (fail! err (:error result))
                 (do (emit-result! out (:format parsed) result)
                     0)))
             (fail! err (git/not-a-repo-error dir)))))))))

(defn -main
  "Entry point. Expects two revision arguments, <before> <after>, and
  optional --format/-f and --help flags. Any invalid invocation exits
  with the error line on stderr. Exits with the status returned by
  run."
  [& args]
  (System/exit (run args *out* *err*)))
