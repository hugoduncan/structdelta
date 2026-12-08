(ns structdelta.cli
  "The command-line entry point for structdelta."
  (:require [structdelta.core :refer [compare-top-level-forms]])
  (:import (java.io File)))

(defn- print-line!
  "Write one line of text to w, followed by a newline."
  [stream s]
  (binding [*out* stream]
    (println s)))

(defn- read-source
  "Read the file at path as a string.
  Returns {:source s} or {:error msg}. Never throws."
  [path]
  (let [f (File. path)]
    (if-not (.isFile f)
      {:error (str path ": not a readable file")}
      (try
        {:source (slurp f)}
        (catch Exception e
          {:error (str path ": " (ex-message e))})))))

(defn- fail!
  "Print error message to err and return exit status 1."
  [err msg]
  (print-line! err (str "structdelta: " msg))
  1)

(defn run
  "Run the CLI. Returns an exit status (0 or 1).
  On success, prints the diff as EDN to out and returns 0.
  On failure, prints one error line to err and returns 1.
  Never throws for bad input."
  [args out err]
  (if (not= 2 (count args))
    (fail! err "usage: structdelta <before> <after>")
    (let [[before-path after-path] args
          before-result (read-source before-path)]
      (if (:error before-result)
        (fail! err (:error before-result))
        (let [after-result (read-source after-path)]
          (if (:error after-result)
            (fail! err (:error after-result))
            (let [result (compare-top-level-forms (:source before-result)
                                                  (:source after-result))]
              (if (:error result)
                (fail! err (:error result))
                (do (print-line! out (pr-str result))
                    0)))))))))

(defn -main
  "Entry point. Accepts any arguments; only exactly two are used.
  Exits with the status returned by run."
  [& args]
  (System/exit (run args *out* *err*)))
