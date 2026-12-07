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

(def ^:private tagged-literal-discriminator #{::tagged-literal})

(defn- form-value
  "Convert a form node to an EDN-compatible value.
  Tagged literals become [#{::tagged-literal} tag form], using a set
  discriminator that is practically impossible for user code to produce
  as a top-level form; other nodes use node/sexpr.

  Known limitation: a user-written vector of the exact shape
  [#{:structdelta.core/tagged-literal} tag form] would collide with
  the tagged-literal representation. This is accepted as an extreme
  edge case unlikely in real Clojure code.

  Note: metadata on forms (e.g. ^{:doc \"...\"}) is stripped by
  node/sexpr. This is intentional scope exclusion per requirements,
  which list configurable metadata treatment as out of scope."
  [n]
  (if (= :reader-macro (node/tag n))
    (let [[tag-node & rest-nodes] (->> (node/children n)
                                       (remove node/whitespace?)
                                       vec)
          tag (node/sexpr tag-node)
          forms (mapv form-value rest-nodes)]
      (into [tagged-literal-discriminator tag] forms))
    (node/sexpr n)))

(defn- top-level-forms
  "Extract top-level forms as Clojure values.
  Discard whitespace, comments and reader-discarded forms."
  [root]
  (->> (node/children root)
       (remove (some-fn node/whitespace? node/comment?))
       (remove #(= :uneval (node/tag %)))
       (mapv form-value)))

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
  (let [br (parse-or-error "before" before)]
    (if (:error br)
      br
      (let [ar (parse-or-error "after" after)]
        (cond
          (:error ar) ar
          :else
          (let [bf (top-level-forms br)
                af (top-level-forms ar)]
            {:added   (excess af (frequencies bf))
             :removed (excess bf (frequencies af))}))))))
