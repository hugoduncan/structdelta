(ns structdelta.core
  "The library entry point for structdelta."
  (:require [rewrite-clj.node :as node]
            [rewrite-clj.parser :as p]))

(defn- parse-root
  "Parse a Clojure source string.
  Returns the parsed root, or an error value {:error msg}.
  Never evaluates the source."
  [source]
  (try
    (p/parse-string-all source)
    (catch Exception e
      {:error (ex-message e)})))

(defn- top-level-forms
  "Extract top-level forms as Clojure values.
  Discard whitespace, comments and reader-discarded forms."
  [root]
  (->> (node/children root)
       (filter node/sexpr-able?)
       (mapv node/sexpr)))

(defn- parse-or-error
  "Parse source; on failure return {:error msg} tagged with input-name."
  [input-name source]
  (let [result (parse-root source)]
    (if (find result :error)
      {:error (str input-name ": " (:error result))}
      result)))

(defn- excess
  "Return occurrences in forms exceeding the supplied counts,
  preserving source order."
  [forms counts]
  (second
   (reduce
    (fn [[remaining result] form]
      (if (pos? (get remaining form 0))
        [(update remaining form dec) result]
        [remaining (conj result form)]))
    [counts []]
    forms)))

(defn compare-top-level-forms
  "Compare two Clojure source strings and report top-level form changes.
  Returns {:added [...] :removed [...]} in source order,
  or {:error msg} naming the failing input."
  [before after]
  (let [br (parse-or-error "before" before)
        ar (parse-or-error "after" after)]
    (cond
      (:error br) br
      (:error ar) ar
      :else
      (let [bf (top-level-forms br)
            af (top-level-forms ar)]
        {:added   (excess af (frequencies bf))
         :removed (excess bf (frequencies af))}))))
