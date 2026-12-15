(ns structdelta.cli
  "The command-line entry point for structdelta."
  (:require [babashka.process :as process]
            [clojure.string :as str]
            [structdelta.core :refer [diff-revision-range]]))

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

(defn- repo-root
  "Return the git repository root for dir, or nil when dir is not
  inside a git repository. Never throws on a non-zero git exit."
  [dir]
  ;; Spawn options are duplicated from structdelta.git/run-git:
  ;; :continue true suppresses the throw on non-zero exit, and the
  ;; GIT_CONFIG_* neutralisation keeps results independent of host
  ;; configuration (rationale lives in structdelta.git).
  (let [{:keys [exit out]}
        (process/shell {:dir dir :out :string :err :string
                        :continue true
                        :env {"GIT_CONFIG_GLOBAL" ""
                              "GIT_CONFIG_SYSTEM" ""}}
                       "git" "rev-parse" "--show-toplevel")]
    (when (zero? exit)
      (str/trim out))))

(defn run
  "Run the CLI. Returns an exit status (0 or 1).
  On success, prints the diff-revision-range result as one EDN form
  to out and returns 0.
  On failure, prints one error line to err and returns 1.
  Never throws for bad input."
  [args out err]
  (if (not= 2 (count args))
    (fail! err "usage: structdelta <before> <after>")
    (let [[before after] args]
      (if-let [repo (repo-root (System/getProperty "user.dir"))]
        (let [result (diff-revision-range repo before after)]
          (if (:error result)
            (fail! err (:error result))
            (do (print-line! out (pr-str result))
                0)))
        (fail! err "not inside a git repository")))))

(defn -main
  "Entry point. Expects two revision arguments, <before> <after>.
  Any other arity exits with the usage message. Exits with the status
  returned by run."
  [& args]
  (System/exit (run args *out* *err*)))