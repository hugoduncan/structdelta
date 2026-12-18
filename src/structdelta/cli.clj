(ns structdelta.cli
  "The command-line entry point for structdelta."
  (:require [babashka.cli :as cli]
            [clojure.string :as str]
            [structdelta.core :refer [diff diff-revision-range]]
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
   :cached {:alias    :s
            :coerce   :boolean
            :desc     "Compare staged/index content instead of working tree"}
   :staged {:coerce   :boolean
            :desc     "Alias for --cached (compare staged/index content)"}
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
  :help? boolean :cached boolean} or {:error msg}. Positionals come from
  the parse result's metadata under :org.babashka/cli. cli owns every flag
  form (`-f`, `--format <v>`, `--format=<v>`; `-h`, `--help`;
  `--cached`, `--staged`), and reports invalid invocations by throwing; any
  throw maps to the one-line error contract (D3/TD-12). A repeated format
  flag takes the last value, like most command-line parsers."
  [args]
  (try
    (let [result (cli/parse-opts args cli-opts)
          positional (vec (get-in (meta result) [:org.babashka/cli :args]))]
      {:format (:format result "edn")
       :args   positional
       :help?  (boolean (:help result))
       :cached (or (boolean (:cached result))
                   (boolean (:staged result)))})
    (catch Exception e
      ;; cli's exceptions carry :msg in their data; fall back to the
      ;; message for safety.
      {:error (or (:msg (ex-data e)) (.getMessage e))})))

(defn- split-range-token
  "Split a positional argument that contains '..' or '...' into its
  parts. Returns {:a s :b s} for `a...b` (merge-base), {:a s :b s} for
  `a..b`, {:error msg} for malformed tokens (e.g. four dots), or nil
  when the token contains no range separator."
  [tok]
  (cond
    ;; Four or more consecutive dots is malformed.
    (re-find #"\.{4,}" tok)
    {:error "cannot parse range"}

    (str/includes? tok "...")
    (let [[a b] (str/split tok #"\.\.\." 2)]
      (when (and (seq a) (seq b))
        {:a a :b b :merge-base? true}))

    (str/includes? tok "..")
    (let [[a b] (str/split tok #"\.\." 2)]
      (when (and (seq a) (seq b))
        {:a a :b b :merge-base? false}))

    :else nil))

(defn- build-request
  "Build a comparison request map from positionals and cached flag.
  Returns the request map or {:error msg}."
  [positional cached]
  (let [;; Expand range tokens in positionals. Collect args vector
        ;; and detect merge-base mode.
        expanded
        (reduce
         (fn [[acc merge?] tok]
           (if-let [r (split-range-token tok)]
             (if (:error r)
               (reduced {:error (:error r)})
               [(into acc [(:a r) (:b r)])
                (or merge? (boolean (:merge-base? r)))])
             [(conj acc tok) merge?]))
         [[] false] positional)
        [args merge-mode?] (if (:error expanded)
                             [nil nil]
                             expanded)]

    (cond
      ;; Range token parse error.
      (:error expanded)
      expanded

      ;; Merge-base needs resolution before building request.
      merge-mode?
      {:merge-base args}

      cached
      (case (count args)
        0 {:kind :index-vs-head}
        1 {:kind :index-vs-commit :base (first args)}
        {:error "--cached accepts at most one revision argument"})

      :else
      (case (count args)
        0 {:kind :index-vs-worktree}
        1 {:kind :commit-vs-worktree :base (first args)}
        2 {:kind :commit-vs-commit :a (nth args 0) :b (nth args 1)}
        {:error "usage: structdelta [<before> <after>] or range token"}))))


(defn- resolve-merge-base-request
  "When the request carries :merge-base, resolve it via git and return
  the resulting commit-vs-commit request map, or an error."
  [repo-path args]
  (let [[a b] args
        mb    (git/merge-base repo-path a b)]
    (if-let [err (:error mb)]
      {:error err}
      {:kind :commit-vs-commit :a (:sha mb) :b b})))

(defn- usage-text
  "The conventional help listing rendered by babashka.cli from the
  spec's :desc strings (D3): no hand-written usage text."
  []
  (cli/format-command-help
   {:prog "structdelta"
    :doc  ["Analyse changes in a git repository."
           ""
           "Accepted argument forms:"
           "  structdelta                     index vs working tree"
           "  structdelta <rev>               <rev> vs working tree"
           "  structdelta <a> <b>             commit <a> vs commit <b>"
           "  structdelta <a>..<b>            same as two arguments"
           "  structdelta <a>...<b>           merge-base(a,b) vs b"
           "  structdelta --cached            index vs HEAD"
           "  structdelta --cached <rev>      index vs <rev>"
           ""
           "Flags:"
           ""]
    :table [{:cmds [] :fn nil :spec cli-spec}]}))

(defn- emit-result!
  "Write the analysis result to out in the selected format: `edn` is
  one EDN form; `text` is structdelta.text's rendering (R6 dispatch)."
  [out format result]
  (print-line! out
               (if (= "text" format)
                 (text/render-result result)
                 (pr-str result))))

(defn- diff-and-emit!
  "Run diff on repo-path with the given request, emit the result or
  fail. Returns exit status 0 or 1."
  [repo-path request format out err]
  (let [result (diff repo-path request)]
    (if (:error result)
      (fail! err (:error result))
      (do (emit-result! out format result)
          0))))

(defn run
  "Run the CLI. Returns an exit status (0 or 1)."
  ([args out err]
   (run args out err (System/getProperty "user.dir")))
  ([args out err dir]
   (let [parsed (parse-args args)]
     (if (:error parsed)
       (fail! err (:error parsed))
       (let [request (build-request (:args parsed) (:cached parsed))]
         (cond
           (:merge-base request)
           (if-let [repo (git/repo-root dir)]
             (let [resolved (resolve-merge-base-request repo (:merge-base request))]
               (if (:error resolved)
                 (fail! err (:error resolved))
                 (diff-and-emit! repo resolved (:format parsed) out err)))
             (fail! err (git/not-a-repo-error dir)))

           (:error request)
           (fail! err (:error request))

           (:help? parsed)
           (do (print-line! out (usage-text))
               0)

           :else
           (if-let [repo (git/repo-root dir)]
             (let [req (case (:kind request)
                         :commit-vs-worktree
                         (let [r (git/resolve-revision repo (:base request))]
                           (if (:error r) r
                               (assoc request :resolved-sha (:sha r))))
                         :index-vs-commit
                         (let [r (git/resolve-revision repo (:base request))]
                           (if (:error r) r
                               (assoc request :resolved-sha (:sha r))))
                         request)]
               (if (:error req)
                 (fail! err (:error req))
                 (diff-and-emit! repo req (:format parsed) out err)))
             (fail! err (git/not-a-repo-error dir)))))))))


(defn -main
  "Entry point for the structdelta CLI. Accepts zero or more revision
  arguments with optional --cached, --format/-f, and --help flags. Any
  invalid invocation exits with the error line on stderr. Exits with the
  status returned by run."
  [& args]
  (System/exit (run args *out* *err*)))
