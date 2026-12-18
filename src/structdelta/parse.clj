(ns structdelta.parse
  "Parsing and conversion layer: rewrite-clj syntax tree to EDN-level
  data. Owns all rewrite-clj interaction; exposes a minimal public API
  for structdelta.core."
  (:require [clojure.string :as str]
            [rewrite-clj.node :as node]
            [rewrite-clj.parser :as p]))

(defn- one-line
  "Trim s and collapse any runs of newlines to single spaces, so a
  surfaced error message stays on one line."
  [s]
  (str/replace (str/trim s) #"\n+" " "))

(defn- parse-root
  "Parse a Clojure source string.
  Returns the parsed root, or an error value {:error msg}.
  Never evaluates the source."
  [source]
  (try
    (p/parse-string-all source)
    (catch Exception e
      {:error (one-line (ex-message e))})))

(def ^:private tagged-literal-discriminator #{:structdelta/tagged-literal})

(defn- filtered-children
  "Get non-whitespace, non-comment, non-reader-discarded children."
  [n]
  (->> (node/children n)
       (remove (some-fn node/whitespace? node/comment?))
       (remove #(= :uneval (node/tag %)))
       vec))

(defn- form-value
  "Recursively convert a rewrite-clj node to EDN-compatible data.

  Anonymous function nodes (:fn) are converted to
  [:structdelta/fn converted-children] to avoid non-deterministic
  gensym names that node/sexpr produces (e.g. p1__2937# vs p1__2939#).
  This ensures deterministic results for identical source containing
  anonymous functions, whether top-level or nested.

  Tagged literals become [#{:structdelta/tagged-literal} tag form],
  using a set discriminator that is practically impossible for user
  code to produce as a top-level form.

  Syntax-quote nodes (:syntax-quote) use
  [:structdelta/syntax-quote form] to avoid collision with :quote,
  which node/sexpr would convert to the same (quote ...) shape.

  Eval nodes (:eval) use [:structdelta/eval form] to avoid collision
  with user-written (eval (quote ...)). #=(+ 1 2) is read-time
  evaluation, structurally different from the runtime form.

  Metadata on forms becomes
  [:structdelta/meta <metadata-form> <annotated-form>], so it is part
  of the form value and participates in change detection.

  Known limitation: user-written vectors of the same sentinel shape
  would collide. Accepted as extreme edge cases."
  [n]
  (case (node/tag n)
    :fn
    [:structdelta/fn (mapv form-value (filtered-children n))]

    :reader-macro
    (let [[tag-node & rest-nodes] (filtered-children n)
          tag (node/sexpr tag-node)
          forms (mapv form-value rest-nodes)]
      (into [tagged-literal-discriminator tag] forms))

    :meta
    ;; Metadata participates in change detection: keep both parts.
    (let [children (filtered-children n)
          vals (mapv form-value children)]
      (into [:structdelta/meta] vals))

    :list
    (apply list (mapv form-value (filtered-children n)))

    :vector
    (vec (mapv form-value (filtered-children n)))

    :map
    (let [vals (mapv form-value (filtered-children n))]
      ;; Pad odd-length child lists with nil so hash-map never throws.
      (apply hash-map (if (odd? (count vals))
                        (conj vals nil)
                        vals)))

    :set
    (into #{} (mapv form-value (filtered-children n)))

    ;; Prefix operator nodes with single child operand
    :deref
    (list 'clojure.core/deref (form-value (first (filtered-children n))))

    :unquote
    (list 'clojure.core/unquote (form-value (first (filtered-children n))))

    :unquote-splicing
    (list 'clojure.core/unquote-splicing (form-value (first (filtered-children n))))

    :eval
    ;; Use a sentinel to avoid collision with user-written
    ;; (eval (quote ...)). #=(+ 1 2) is read-time evaluation, not the
    ;; runtime form (eval (quote (+ 1 2))).
    [:structdelta/eval (form-value (first (filtered-children n)))]

    :quote
    (list 'quote (form-value (first (filtered-children n))))

    :var
    (list 'var (form-value (first (filtered-children n))))

    :syntax-quote
    ;; Always use a sentinel to avoid collision with :quote.
    ;; node/sexpr converts `(a b) to (quote (a b)), which is identical
    ;; to the representation of '(a b), violating R4.
    [:structdelta/syntax-quote (form-value (first (filtered-children n)))]

    ;; Default: tokens and other simple nodes
    (node/sexpr n)))

;;; Form identity: descriptions, naming, namespace context

(def ^:private reader-conditional-markers
  "First-child tokens that mark a :reader-macro node as a reader
  conditional (a reader conditional, or a splicing variant)."
  #{'? (symbol "?@")})

(defn- top-level-reader-conditional?
  "True when n is a :reader-macro node whose first filtered child
  token is `?` or `?@`."
  [n]
  (and (= :reader-macro (node/tag n))
       (let [[first-child & _] (seq (filtered-children n))]
         (boolean (and first-child
                       (contains? reader-conditional-markers
                                  (node/sexpr first-child)))))))

(defn- token-sexpr
  "The sexpr of a plain token node, or nil for any other node kind."
  [c]
  (when (= :token (node/tag c))
    (node/sexpr c)))

(defn- safe-sexpr
  "The sexpr of any node, or nil when reading throws."
  [n]
  (try (node/sexpr n)
       (catch Exception _ nil)))

(defn- doc-from-map-sexpr
  "The string :doc of an already-read map sexpr, or nil."
  [s]
  (when (string? (:doc s)) (:doc s)))

(def ^:private value-binding-heads
  "Recognised heads whose first argument is a plain symbol bound by
  the form."
  '#{def defonce defmulti defprotocol deftype defrecord})

(def ^:private plain-definition-heads
  "Definition heads that take a name but never a string docstring."
  '#{deftest})

(def ^:private docstring-definition-heads
  "Definition heads taking optional metadata, then a plain-symbol name,
  then an optional post-name string docstring."
  '#{defn defn- defmacro})

(def ^:private named-heads
  "Union of heads recognised for entry naming."
  (into (into value-binding-heads plain-definition-heads)
        (conj docstring-definition-heads 'ns)))

(defn- scan-meta-node-for-doc
  "Scan a metadata node and its nested metadata children for a map
  form with a string :doc key, in child order; return the first such
  doc or nil."
  [meta-node]
  (some (fn [k]
          (case (node/tag k)
            :meta (scan-meta-node-for-doc k)
            :map  (doc-from-map-sexpr (safe-sexpr k))
            nil))
        (filtered-children meta-node)))

(defn- meta-region-tail
  "The last non-metadata child of a metadata node, or nil."
  [meta-node]
  (->> meta-node
       filtered-children
       (remove (fn [k] (= :meta (node/tag k))))
       last))

(defn- read-meta-region
  "Read the leading metadata run of a child sequence and return
  [name-node doc]."
  [children]
  (when (= :meta (node/tag (first children)))
    (loop [region (first children)]
      (let [tail (meta-region-tail region)
            nested (->> region filtered-children
                        (filter (fn [k] (= :meta (node/tag k))))
                        last)]
        (cond
          ;; A deeper wrapper carries the rest of the run: recurse.
          nested
          (recur nested)

          ;; A plain-symbol tail is the name; any other tail degrades
          ;; to unnamed.
          (and tail (symbol? (token-sexpr tail)))
          [tail (scan-meta-node-for-doc region)]

          :else
          [nil (scan-meta-node-for-doc region)])))))

(defn- pre-name-walk
  "Walk the children after a head node and return [name-node doc]."
  [children docstring-take?]
  (loop [[c & cs] children name-node nil doc nil string-seen? false]
    (cond
      ;; A doc candidate is claimed only when a plain-symbol name
      ;; follows it; an unnamable form claims no doc.
      (nil? c)
      [name-node (when (and docstring-take? name-node) doc)]

      (= :meta (node/tag c))
      (if name-node
        (recur cs name-node doc string-seen?)
        ;; read-meta-region merges the run and finds the tail name.
        (let [[inner-name inner-doc] (read-meta-region (list* c cs))]
          [inner-name
           (when inner-name
             (or (when docstring-take? inner-doc) doc))]))

      ;; At most one leading plain string; only for docstring-taking
      ;; heads. The doc is claimed later, only if a plain symbol
      ;; follows as the name. Plain definition heads tolerate
      ;; a string here without claiming it: skip past it.
      (and (not string-seen?)
           (= :token (node/tag c)) (string? (node/sexpr c)))
      (recur cs name-node doc true)

      ;; The name position: a plain symbol closes the walk.
      (and (= :token (node/tag c)) (symbol? (node/sexpr c)))
      [c (when (and docstring-take? string-seen?) doc)]

      ;; Anything else before any name: unnamed, no doc claimed.
      :else
      [nil nil])))

(defn- pre-name-region
  "The leading children of a form up to and including the name."
  [children]
  (loop [[c & cs] children acc [] string-seen? false]
    (cond
      (nil? c) acc
      (= :meta (node/tag c)) (recur cs (conj acc c) string-seen?)
      (and (not string-seen?)
           (= :token (node/tag c))
           (string? (safe-sexpr c)))
      (recur cs (conj acc c) true)
      ;; The name itself: a plain symbol closes the region.
      (and (= :token (node/tag c))
           (symbol? (safe-sexpr c)))
      (conj acc c)
      :else acc)))

(defn- explicit-meta-doc
  "Explicit ^{:doc \"...\"} doc from a node's leading metadata region."
  [children]
  (some (fn [c]
          (when (= :meta (node/tag c))
            (scan-meta-node-for-doc c)))
        children))

(defn- post-name-docstring
  "For docstring-taking heads, claim the one plain string child that
  follows the name as the docstring."
  [children]
  (loop [[c & cs] children]
    (cond
      (nil? c) nil
      ;; Structural children end the candidate region.
      (contains? #{:list :vector} (node/tag c)) nil
      ;; A metadata node may carry nested metadata; skip without
      ;; claiming a doc through it.
      (= :meta (node/tag c)) (recur cs)
      ;; The first plain string in the candidate region is the doc.
      (and (= :token (node/tag c)) (string? (safe-sexpr c)))
      (node/sexpr c)
      :else (recur cs))))

(defn- describe-node
  "Derive {:name :type :doc} from one top-level form node by structure
  alone. Never throws."
  [n]
  (let [tag (node/tag n)]
    (cond
      ;; Reader conditional, including splicing.
      (top-level-reader-conditional? n)
      {:name nil :type :reader-conditional :doc nil}

      (= :list tag)
      (let [[head & children] (filtered-children n)]
        (if (and head (symbol? (token-sexpr head)))
          (let [head-sym       (token-sexpr head)
                type           (keyword head-sym)
                docstring-take? (contains? docstring-definition-heads
                                           head-sym)]
            (if (contains? named-heads head-sym)
              (let [[name-node doc] (pre-name-walk children docstring-take?)
                    meta-doc (explicit-meta-doc (pre-name-region
                                                 children))
                    post-doc (when (and docstring-take? name-node)
                               (post-name-docstring children))]
                {:name (when name-node (str (node/sexpr name-node)))
                 :type type
                 :doc  (or post-doc meta-doc doc)})
              ;; Unrecognised head: unnamed, typed by the head keyword.
              {:name nil :type type :doc nil}))
          ;; List with no head or a non-symbol head: never named.
          {:name nil :type :unknown-head :doc nil}))

      ;; Tagged literal (#foo ...).
      (= :reader-macro tag)
      {:name nil :type :reader-macro :doc nil}

      ;; Top-level metadata form.
      (= :meta tag)
      {:name nil :type :meta
       :doc  (when-let [[m & _] (seq (filtered-children n))]
               (when (= :map (node/tag m))
                 (doc-from-map-sexpr (safe-sexpr m))))}

      ;; Token shapes are literals.
      (= :token tag)
      {:name nil :type :literal :doc nil}

      ;; Closed sentinel set for the remaining node shapes.
      :else
      {:name nil
       :type (let [prefix-node?
                   (contains? #{:quote :var :deref :unquote
                                :unquote-splicing :eval
                                :syntax-quote}
                              tag)]
               (if prefix-node?
                 (let [[operand & _] (filtered-children n)
                       operand-tag   (node/tag operand)]
                   ({:vector       :vector
                     :map          :map
                     :set          :set
                     :token        :literal
                     :meta         :meta
                     :reader-macro :reader-macro}
                    operand-tag
                    :unknown-head))
                 ({:vector :vector :map :map :set :set}
                  tag :unknown-head)))
       :doc  nil})))

(defn- form-location
  "Source position of a node as an always-present nested map."
  [n]
  (let [m (meta n)]
    {:start-row (:row m) :start-col (:col m)
     :end-row   (:end-row m) :end-col (:end-col m)}))

(defn- describe-top-level-forms
  "One description map per already-filtered top-level form node."
  [children]
  (mapv (fn [child]
          (merge (describe-node child)
                 {:location (form-location child)}))
        children))

(defn ns-context
  "Per-side namespace context: find the first top-level ns form and
  return {:namespace str-or-nil :ns-analysis :plain|:incomplete|:absent}."
  [root]
  (let [children (filtered-children root)
        ns-form (some (fn [c]
                        (when (and (= :list (node/tag c))
                                   (let [[h & _] (filtered-children c)]
                                     (and h (= 'ns (token-sexpr h)))))
                          c))
                      children)]
    (if ns-form
      (let [[_ & kids] (filtered-children ns-form)
            [name-node _] (pre-name-walk kids false)]
        (if name-node
          {:namespace   (str (node/sexpr name-node))
           :ns-analysis :plain}
          {:namespace   nil
           :ns-analysis :incomplete}))
      (if (some top-level-reader-conditional? children)
        {:namespace   nil
         :ns-analysis :incomplete}
        {:namespace   nil
         :ns-analysis :absent}))))

(defn top-level-forms
  "Extract top-level forms as [value description] pairs.
  One traversal of the filtered children."
  [root]
  (let [children (filtered-children root)
        descs    (describe-top-level-forms children)]
    (mapv (fn [child desc] [(form-value child) desc])
          children descs)))

(defn parse-or-error
  "Parse source; on failure return {:error msg} tagged with input-name."
  [input-name source]
  (let [result (parse-root source)]
    (if (find result :error)
      {:error (str input-name ": " (:error result))}
      result)))