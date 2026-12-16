(ns structdelta.cli
  "The command-line entry point for structdelta."
  (:require [structdelta.core :refer [diff-revision-range]]
            [structdelta.git :as git]))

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

(defn run
  "Run the CLI. Returns an exit status (0 or 1).
  On success, prints the diff-revision-range result as one EDN form
  to out and returns 0.
  On failure, prints one error line to err and returns 1.
  Repository discovery starts from dir; it defaults to the JVM's
  current working directory (user.dir).
  Never throws for bad input."
  ([args out err]
   (run args out err (System/getProperty "user.dir")))
  ([args out err dir]
   (if (not= 2 (count args))
     (fail! err "usage: structdelta <before> <after>")
     (let [[before after] args]
       (if-let [repo (git/repo-root dir)]
         (let [result (diff-revision-range repo before after)]
           (if (:error result)
             (fail! err (:error result))
             (do (print-line! out (pr-str result))
                 0)))
         (fail! err (str dir ": not a git repository")))))))

(defn -main
  "Entry point. Expects two revision arguments, <before> <after>.
  Any other arity exits with the usage message. Exits with the status
  returned by run."
  [& args]
  (System/exit (run args *out* *err*)))
