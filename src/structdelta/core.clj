(ns structdelta.core
  "The library entry point for structdelta."
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [rewrite-clj.node :as node]
            [rewrite-clj.parser :as p]
            [structdelta.git :as git]))

(defn- one-line
  "Trim s and collapse any runs of newlines to single spaces, so a
  surfaced error message stays on one line. Mirrors git.clj's inline
  idiom (D4 accepts this small duplication)."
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

(def ^:private tagged-literal-discriminator #{::tagged-literal})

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
  [:structdelta.core/fn converted-children] to avoid non-deterministic
  gensym names that node/sexpr produces (e.g. p1__2937# vs p1__2939#).
  This ensures deterministic results for identical source containing
  anonymous functions, whether top-level or nested.

  Tagged literals become [#{::tagged-literal} tag form], using a set
  discriminator that is practically impossible for user code to produce
  as a top-level form.

  Syntax-quote nodes (:syntax-quote) use
  [:structdelta.core/syntax-quote form] to avoid collision with
  :quote, which node/sexpr would convert to the same (quote ...) shape.

  Eval nodes (:eval) use [:structdelta.core/eval form] to avoid
  collision with user-written (eval (quote ...)). #=(+ 1 2) is
  read-time evaluation, structurally different from the runtime form.

  Metadata on forms (for example, metadata maps before a definition)
  becomes
  [:structdelta.core/meta <metadata-form> <annotated-form>], so it is
  part of the form value and participates in change detection.

  Known limitation: a user-written vector of the exact shape
  [#{:structdelta.core/tagged-literal} tag form] would collide with
  the tagged-literal representation. Similarly, [:structdelta.core/fn
  ...], [:structdelta.core/syntax-quote ...], [:structdelta.core/eval
  ...], and [:structdelta.core/meta ...] could collide with
  user-written vectors of the same shape. All are accepted as extreme
  edge cases unlikely in real Clojure code."
  [n]
  (case (node/tag n)
    :fn
    [:structdelta.core/fn (mapv form-value (filtered-children n))]

    :reader-macro
    (let [[tag-node & rest-nodes] (filtered-children n)
          tag (node/sexpr tag-node)
          forms (mapv form-value rest-nodes)]
      (into [tagged-literal-discriminator tag] forms))

    :meta
    ;; Metadata participates in change detection: keep both parts.
    (let [children (filtered-children n)
          vals (mapv form-value children)]
      (into [:structdelta.core/meta] vals))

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
    [:structdelta.core/eval (form-value (first (filtered-children n)))]

    :quote
    (list 'quote (form-value (first (filtered-children n))))

    :var
    (list 'var (form-value (first (filtered-children n))))

    :syntax-quote
    ;; Always use a sentinel to avoid collision with :quote.
    ;; node/sexpr converts `(a b) to (quote (a b)), which is identical
    ;; to the representation of '(a b), violating R4.
    [:structdelta.core/syntax-quote (form-value (first (filtered-children n)))]

    ;; Default: tokens and other simple nodes
    (node/sexpr n)))

;;; Form identity: descriptions, naming, namespace context

(def ^:private reader-conditional-markers
  "First-child tokens that mark a :reader-macro node as a reader
  conditional (a reader conditional, or a splicing variant)."
  #{'? (symbol "?@")})

(defn- top-level-reader-conditional?
  "True when n is a :reader-macro node whose first filtered child
  token is `?` or `?@`. rewrite-clj gives reader conditionals the same
  node tag as tagged literals, so only this marker distinguishes them
  (TD-08). A tagged literal with the literal name `?` misreports; an
  accepted edge case consistent with the other sentinel notes."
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
  "The sexpr of any node, or nil when reading throws (CS-A1). Some
  malformed shapes — for example a metadata node wrapped around a
  non-metadata value — throw on read; the never-throws contract routes
  every read through this guard instead of open-coding try/catch."
  [n]
  (try (node/sexpr n)
       (catch Exception _ nil)))

(defn- doc-from-map-sexpr
  "The string :doc of an already-read map sexpr, or nil when the value
  is absent or not a string. The single home of this projection rule
  (CS-A2), shared by every :doc reader."
  [s]
  (when (string? (:doc s)) (:doc s)))

(def ^:private value-binding-heads
  "Recognised heads whose first argument is a plain symbol bound by
  the form (design Naming section; closed set)."
  '#{def defonce defmulti defprotocol deftype defrecord})

(def ^:private plain-definition-heads
  "Definition heads that take a name but never a string docstring:
  optional metadata, then a plain-symbol name. A string anywhere
  claims no doc (TD-11). clojure.test's deftest is here: its second
  argument is description metadata, not a docstring, and Midje defines
  no deftest at all (task 012 PD-06; verified 2026-12-17)."
  '#{deftest})

(def ^:private docstring-definition-heads
  "Definition heads taking optional metadata, then a plain-symbol name,
  then an optional post-name string docstring (the real Clojure
  position; 2026-12-16 ruling). Also the only scope of string doc
  extraction (TD-03)."
  '#{defn defn- defmacro})

(def ^:private named-heads
  "Union of heads recognised for entry naming: value-binding heads,
  plain definition heads, docstring definition heads, and ns (TD-06)."
  (into (into value-binding-heads plain-definition-heads)
        (conj docstring-definition-heads 'ns)))

(defn- scan-meta-node-for-doc
  "Scan a metadata node and its nested metadata children for a map
  form with a string :doc key, in child order; return the first such
  doc or nil. The single home of this recursive metadata scan (CS-S1),
  shared by every metadata-region doc reader."
  [meta-node]
  (some (fn [k]
          (case (node/tag k)
            :meta (scan-meta-node-for-doc k)
            :map  (doc-from-map-sexpr (safe-sexpr k))
            nil))
        (filtered-children meta-node)))

(defn- meta-region-tail
  "The last non-metadata child of a metadata node, or nil: rewrite-clj
  groups each heading with what follows it, so the run's tail — the
  name — sits at the end of the innermost wrapper."
  [meta-node]
  (->> meta-node
       filtered-children
       (remove (fn [k] (= :meta (node/tag k))))
       last))

(defn- read-meta-region
  "Read the leading metadata run of a child sequence and return
  [name-node doc] (TD-10, owner ruling 2026-12-16). The run's maps are
  merged: read the first heading, then treat the remaining headings
  recursively. rewrite-clj groups each heading with what follows it, so
  a run like `^a ^b v` nests as (^a (^b v)); the reader descends to the
  innermost wrapper, where a plain-symbol tail is the name and any map
  on the way down contributes its string :doc. A non-symbol tail ends
  the region unnamed; never guess. Returns [nil nil] when no metadata
  run exists."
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
  "Walk the children after a head node and return [name-node doc].
  The leading metadata run is read by read-meta-region (merged maps, TD-10):
  its tail symbol is the name. For docstring-taking heads accept at most
  one leading plain string as a legacy pre-name doc candidate; a string
  not followed by a plain symbol, or any other non-metadata child before
  a name, degrades the whole form to unnamed and claims no doc — a vector
  in the name position (malformed input only) is never misread as a name.
  For plain definition heads (TD-11) strings are tolerated but never
  claimed: a string not followed by a plain symbol still degrades to
  unnamed; otherwise the form stays named with no doc."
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
      ;; follows as the name. Plain definition heads (TD-11) tolerate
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
  "The leading children of a form up to and including the name: all
  metadata nodes and at most one leading string, stopping before any
  other child. Metadata after the name belongs to a later form part
  (an arity vector, a value), not to the definition head."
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
  "Explicit ^{:doc \"...\"} doc from a node's leading metadata region,
  scanned position-independently (design concept 4): every direct
  top-level :meta child in the pre-name region is read for a map form
  with a string :doc key, descending through nested metadata forms.
  Returns the first such doc or nil."
  [children]
  (some (fn [c]
          (when (= :meta (node/tag c))
            (scan-meta-node-for-doc c)))
        children))

(defn- post-name-docstring
  "For docstring-taking heads (defn, defn- and friends), claim the one
  plain string child that follows the name as the docstring — Clojure's
  actual position: (defn foo \"doc\" ...). The scan stops at the first
  list or vector child (an arity vector or the body): only flat prefix
  children between head and first structural child are candidates. A
  post-name string wins over an explicit ^{:doc} in describe-node, as
  the compiler does for defn. Returns the doc string or nil."
  [children]
  (loop [[c & cs] children]
    (cond
      (nil? c) nil
      ;; Structural children end the candidate region.
      (contains? #{:list :vector} (node/tag c)) nil
      ;; A metadata node may carry nested metadata; skip without
      ;; claiming a doc through it (explicit ^{:doc} is read separately).
      (= :meta (node/tag c)) (recur cs)
      ;; The first plain string in the candidate region is the doc.
      (and (= :token (node/tag c)) (string? (safe-sexpr c)))
      (node/sexpr c)
      :else (recur cs))))

(defn- describe-node
  "Derive {:name :type :doc} from one top-level form node by structure
  alone. Never throws: any unrecognised shape degrades to an unnamed
  entry rather than failing. Location and occurrence are added by the
  callers."
  [n]
  (let [tag (node/tag n)]
    (cond
      ;; Reader conditional, including splicing: derived via the
      ;; ?/?@ marker before any other dispatch; always unnamed (QA7
      ;; degrade rule covers both markers).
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
                    ;; Doc reading stays inside the pre-name region:
                    ;; metadata after the name belongs to a later form
                    ;; part (an arity vector, a value), not to the
                    ;; definition head.
                    meta-doc (explicit-meta-doc (pre-name-region
                                                 children))
                    ;; Clojure puts defn docstrings after the name and
                    ;; claims that position over any ^{:doc}; mirror it.
                    post-doc (when (and docstring-take? name-node)
                               (post-name-docstring children))]
                {:name (when name-node (str (node/sexpr name-node)))
                 :type type
                 ;; Post-name string wins, then explicit metadata, then
                 ;; a legacy pre-name string — per the 2026-12-16 ruling.
                 :doc  (or post-doc meta-doc doc)})
              ;; Unrecognised head: unnamed, typed by the head keyword.
              {:name nil :type type :doc nil}))
          ;; List with no head or a non-symbol head: never named.
          {:name nil :type :unknown-head :doc nil}))

      ;; Tagged literal (#foo ...): the reader-conditional marker
      ;; above already claimed conditionals, so any remaining
      ;; :reader-macro node is a tagged literal.
      (= :reader-macro tag)
      {:name nil :type :reader-macro :doc nil}

      ;; Top-level metadata form: type :meta; project the doc from the
      ;; leading metadata map (concept 4's positional-independent
      ;; rule). A bare top-level metadata form is never named.
      (= :meta tag)
      {:name nil :type :meta
       :doc  (when-let [[m & _] (seq (filtered-children n))]
               (when (= :map (node/tag m))
                 (doc-from-map-sexpr (safe-sexpr m))))}

      ;; Token shapes are literals.
      (= :token tag)
      {:name nil :type :literal :doc nil}

      ;; Closed sentinel set for the remaining node shapes (TD-04).
      ;; Prefix-operator nodes (:quote, :var, :deref, :unquote,
      ;; :unquote-splicing, :eval, :syntax-quote) wrap one operand;
      ;; reporting them as :unknown-head hides that operand's real
      ;; shape. The type therefore follows the wrapped form: nested
      ;; sentinel shapes get their own type (`'[0]` reports :vector);
      ;; everything list-like and any unenumerated shape keeps
      ;; :unknown-head (TD-14). Change detection is untouched —
      ;; converted values stay distinct, so quoted and bare forms
      ;; never collide. Any other unenumerated shape still degrades to
      ;; :unknown-head rather than throwing.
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
                   ;; Only the nested sentinel shapes get their own
                   ;; type; lists and anything unenumerated keep
                   ;; :unknown-head.
                   ({:vector       :vector
                     :map          :map
                     :set          :set
                     :token        :literal
                     :meta         :meta
                     :reader-macro :reader-macro}
                    operand-tag
                    :unknown-head))
                 ;; Non-prefix, unenumerated shapes (TD-04).
                 ({:vector :vector :map :map :set :set}
                  tag :unknown-head)))
       :doc  nil})))

(defn- form-location
  "Source position of a node as an always-present nested map, from the
  project's only position source (rewrite-clj node metadata; keys
  :row/:col/:end-row/:end-col, verified on rewrite-clj 1.3.59).
  Display-only."
  [n]
  (let [m (meta n)]
    {:start-row (:row m) :start-col (:col m)
     :end-row   (:end-row m) :end-col (:end-col m)}))

(defn- describe-top-level-forms
  "One description map per already-filtered top-level form node, in
  source order. The keys :name :type :doc :location are always present,
  values nil where absent so absence is explicit and never silent;
  :occurrence (nil for named forms) is added by compare-top-level-forms."
  [children]
  (mapv (fn [child]
          (merge (describe-node child)
                 {:location (form-location child)}))
        children))

(defn- ns-context
  "Per-side namespace context (design concept 5): find the first
  top-level list form whose head is the plain symbol ns; a plain
  symbol in its name position gives the namespace string and status
  :plain. Such a candidate without a plain-symbol name degrades to
  nil + :incomplete. With no usable ns: any top-level reader
  conditional means the ns may hide inside one (:incomplete);
  otherwise :absent."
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

(defn- top-level-forms
  "Extract top-level forms as [value description] pairs, where value is
  the converted Clojure data and description is the identity entry.
  One traversal of the filtered children (TD-01). Discard whitespace,
  comments and reader-discarded forms."
  [root]
  (let [children (filtered-children root)
        descs    (describe-top-level-forms children)]
    (mapv (fn [child desc] [(form-value child) desc])
          children descs)))

(defn- parse-or-error
  "Parse source; on failure return {:error msg} tagged with input-name."
  [input-name source]
  (let [result (parse-root source)]
    (if (find result :error)
      {:error (str input-name ": " (:error result))}
      result)))

(defn- excess
  "Return items in entries exceeding the supplied counts, preserving
  source order. Entries are [value description] pairs; counts key on
  converted values."
  [entries counts]
  (second
   (reduce
    (fn [[remaining result] [value desc]]
      (if (pos? (get remaining value 0))
        [(update remaining value dec) result]
        [remaining (conj result [value desc])]))
    [counts []]
    entries)))

(defn- label-occurrences
  "Attach :occurrence to each [value description] pair: a 1-based
  index, in source order, among identical unnamed forms within one
  output list. Identical means equal name and type plus an equal
  converted value; the label is unique within its list and makes no
  cross-version promise (TD-05). Named entries carry nil."
  [entries]
  (loop [[pair & rest-p] entries counts {} result []]
    (let [[value desc] pair]
      (cond
        (nil? pair) (mapv second result)
        (nil? (:name desc))
        (let [k [(:type desc) value]
              n (inc (get counts k 0))]
          (recur rest-p (assoc counts k n)
                 (conj result [value (assoc desc :occurrence n)])))
        :else
        (recur rest-p counts
               (conj result [value (assoc desc :occurrence nil)]))))))

(defn- identity-key
  "The [name type] pairing key of a description map, or nil when the
  shape is unexpected or the name is absent — both cases mean never
  pair (fail closed per D5; unnamed excluded per R4/T-Q2)."
  [desc]
  (when (and (map? desc) (string? (:name desc)))
    [(:name desc) (:type desc)]))

(defn- paired-key-counts
  "Count removed-candidates and added-candidates per identity key, so
  the pairing decision can demand exactly one on each side."
  [removed-pairs added-pairs]
  (letfn [(count-by [pairs]
            (reduce (fn [m desc]
                      (if-let [k (identity-key desc)]
                        (update m k (fnil inc 0))
                        m))
                    {}
                    pairs))]
    [(count-by removed-pairs) (count-by added-pairs)]))

(defn- unified-entry
  "One D3 unified entry map from a paired description pair; see PD-08."
  [rdesc adesc]
  {:name   (:name rdesc)
   :type   (:type rdesc)
   :before {:doc      (:doc rdesc)
            :location (:location rdesc)}
   :after  {:doc      (:doc adesc)
            :location (:location adesc)}})

(defn- pair-updated
  "Correlate changed forms within one before/after comparison.
  (task 013 D1/D5; PD-07). Takes the two excess description lists —
  one per side, in source order — and returns

  [updated kept-removed kept-added]

  `updated` is a vector of unified entry maps, sorted by
  [before start-row before start-col name type] per D4; the kept lists
  carry the surviving description maps in source order. Any unexpected
  shape degrades that entry to unpaired (fail closed, PD-10)."
  [removed-pairs added-pairs]
  (let [[rc ac]   (paired-key-counts removed-pairs added-pairs)
        pairable? (fn [k]
                    (when (and k (= 1 (get rc k 0)) (= 1 (get ac k 0)))
                      k))
        ;; Uniquely keyed added descriptions, by identity key: a
        ;; duplicate key stays out (ac guard), so no entry collapses.
        added-by-name (->> added-pairs
                           (keep (fn [desc]
                                   (when-let [k (identity-key desc)]
                                     (when (= 1 (get ac k 0))
                                       (vec [k desc])))))
                           (into {}))
        pairs     (keep (fn [rdesc]
                          (when-let [k (pairable? (identity-key rdesc))]
                            (when-let [adesc (get added-by-name k)]
                              (unified-entry rdesc adesc))))
                        removed-pairs)
        sorted    (sort-by (fn [u]
                             [(-> u :before :location :start-row)
                              (-> u :before :location :start-col)
                              (:name u)
                              (:type u)])
                           pairs)
        keep-fn   (fn [desc]
                    ;; Keep when unpairable: no identity key, or the
                    ;; key has no unique 1-to-1 counterpart.
                    (nil? (pairable? (identity-key desc))))]
    [(vec sorted)
     (vec (filter keep-fn removed-pairs))
     (vec (filter keep-fn added-pairs))]))

(defn compare-top-level-forms
  "Compare two Clojure source strings and report top-level form changes.

  Returns {:before {...} :after {...} :added [...] :removed [...]
  :updated [...]}:

  - :before/:after hold each side's namespace context, a map
    {:namespace ns-or-nil :ns-analysis plain|absent|incomplete}.
  - :added/:removed carry description entries in source order. Each
    entry is a map with always-present keys: :name (string or nil when
    unnamed), :type (keyword), :doc (string or nil), :location (nested
    map of :start-row :start-col :end-row :end-col, 1-based,
    display-only), and :occurrence (a per-list index among identical
    unnamed forms, or nil for named entries). Full form text is never
    included in an entry.
  - :updated is always present — an empty vector when nothing pairs.
    A changed form whose [name type] identity matches exactly one
    removed and one added candidate here reports as one unified entry
    {:name :type :before {:doc :location} :after {...}} instead, with
    always-present keys and no form text; the paired entries move out
    of :added/:removed, so each changed form appears exactly once.
    Unnamed forms never pair; ambiguous keys leave their entries in
    :added/:removed.

  Change detection keys on whole-form converted values only; the
  descriptions ride along on the entries that survive into :added /
  :removed or into a unified entry's sides. Reformatting that changes
  no form value reports no changes. Invalid source keeps the
  {:error msg} convention, naming the failing input; no pairing is
  attempted."
  [before after]
  (let [br (parse-or-error "before" before)]
    (if (:error br)
      br
      (let [ar (parse-or-error "after" after)]
        (cond
          (:error ar) ar
          :else
          (let [bf (top-level-forms br)
                af (top-level-forms ar)
                bf-counts (frequencies (mapv first bf))
                af-counts (frequencies (mapv first af))
                removed-pairs (label-occurrences (excess bf af-counts))
                added-pairs   (label-occurrences (excess af bf-counts))
                ;; Task 013: pair uniquely matched forms into unified
                ;; entries; paired forms move out of :added/:removed.
                [updated kept-removed kept-added]
                (pair-updated removed-pairs added-pairs)]
            {:added   kept-added
             :removed kept-removed
             :updated updated
             :before  (ns-context br)
             :after   (ns-context ar)}))))))

(defn changed-files-between
  "List files changed between two revisions of a local git repository.

  Delegates to structdelta.git/changed-files: tree-to-tree comparison
  with rename detection. Each revision may be any git revision that
  names one commit (for example a SHA, tag, branch, HEAD, or main~1).
  Returns {:files [...]} on success (entries carry
  :status and :path, or :from/:to/:similarity for renames; unknown
  status letters carry through as {:status :unknown :raw-status
  token}), or {:error msg} on expected failure. Never throws."
  [repo-path revision-a revision-b]
  (git/changed-files repo-path revision-a revision-b))

(def ^:private clojure-extensions
  "File extensions (without the leading dot, matching fs/extension)
  that identify a Clojure source file."
  #{"clj" "cljc" "cljs"})

(defn- entry-new-path
  "Path of the entry's file in the newer tree; renames use :to."
  [entry]
  (or (:path entry) (:to entry)))

(defn- entry-old-path
  "Path of the entry's file in the older tree; renames use :from.
  A pure rename therefore compares content across both names, so
  identical content reports no changes (D6's missing-side-as-empty
  applies only to genuinely added/deleted files)."
  [entry]
  (or (:path entry) (:from entry)))

(defn- clojure-file?
  "True when the entry's newer-tree path has a Clojure source extension."
  [entry]
  (contains? clojure-extensions (fs/extension (entry-new-path entry))))

(defn- analyse-non-clojure-entry
  "Report changed line ranges for the non-Clojure file behind entry.
  The diff runs against the original repository's two resolved SHAs
  and the :to path for renames; no file text or parsed forms ever
  appear in the result."
  [entry repo-path sha-a sha-b]
  (let [{:keys [error lines]} (git/changed-lines-by-sha
                               repo-path sha-a sha-b
                               (entry-new-path entry))]
    (if error
      (assoc entry :lines {:error error})
      (assoc entry :lines lines))))

(defn- delete-temp-tree!
  "Best-effort removal of a temporary directory; never throws."
  [dir]
  (try
    (fs/delete-tree dir {:must-exist? false})
    (catch Exception _e nil)))

(defn- read-checkout-source
  "Read path from a checkout directory. A missing side reads as empty
  string, so added files report all forms as :added and deleted files
  all as :removed."
  [checkout-root path]
  (let [f (fs/file checkout-root path)]
    (if (fs/exists? f)
      (slurp f)
      "")))

(defn- analyse-clojure-entry
  "Compare the Clojure file behind entry across the two checkouts.
  Unexpected per-file exceptions become {:error msg} under :diff,
  never aborting the range."
  [entry checkout-a checkout-b]
  (try
    (assoc entry :diff
           (compare-top-level-forms
            (read-checkout-source checkout-a (entry-old-path entry))
            (read-checkout-source checkout-b (entry-new-path entry))))
    (catch Exception e
      (assoc entry :diff {:error (one-line (ex-message e))}))))

(defn- with-two-checkouts
  "Create two temp dirs, check out sha-a and sha-b into them, and call
  f with {:path-a s :sha-a s :path-b s :sha-b s}. Cleans up both temp
  dirs on every return path. Returns f's result on success, or
  {:error msg} if a checkout fails."
  [repo-path sha-a sha-b f]
  (let [dir-a (volatile! nil)
        dir-b (volatile! nil)]
    (try
      (vreset! dir-a (str (fs/create-temp-dir)))
      (vreset! dir-b (str (fs/create-temp-dir)))
      (let [ca (git/checkout-revision repo-path sha-a @dir-a)
            cb (when-not (:error ca)
                 (git/checkout-revision repo-path sha-b @dir-b))]
        (if-let [err (or (:error ca) (:error cb))]
          {:error err}
          (f {:path-a (:path ca) :sha-a sha-a
              :path-b (:path cb) :sha-b sha-b})))
      (finally
        (when-let [d @dir-a] (delete-temp-tree! d))
        (when-let [d @dir-b] (delete-temp-tree! d))))))

(defn diff-revision-range
  "Analyse changes between two revisions of a local git repository,
  returning structured results per changed file.

  The file listing is delegated to changed-files-between; each
  endpoint is checked out into a fresh
  temporary directory (cleaned up on every return path). Clojure
  files (.clj, .cljc, .cljs) get a :diff key holding the result of
  compare-top-level-forms: description entries with name, type, doc,
  location and occurrence fields — never full form text. Form
  descriptions carry no file identity; the enclosing entry's :path is
  what tells two same-named forms in different files apart.
  Non-Clojure entries get a :lines key holding changed-range records
  from git diff -U0 against the two resolved SHAs.

  Returns {:files [...] :revisions {...}} in the sorted order of
  changed-files-between (empty range yields {:files []}), or
  {:error msg} on expected failure, reusing that function's error
  convention. Never throws.

  :revisions carries the revision identity per endpoint (task 010 D2 /
  PD-01): {:before {:sha <full SHA> :ref <input string verbatim>}
  :after {...}}. Every successful resolution records both sides; an
  error result carries no :revisions key.

  Both revisions are resolved once up front; the resulting SHAs are
  used for the file listing and for both checkouts, so concurrent
  writers cannot make the listed file set disagree with the checked-out
  commits."
  [repo-path revision-a revision-b]
  (if-not (git/repo-root repo-path)
    {:error (git/not-a-repo-error repo-path)}
    (let [resolved (git/resolve-pair repo-path revision-a revision-b)]
      (if-let [err (:error resolved)]
        {:error err}
        (let [sha-a (:sha-a resolved)
              sha-b (:sha-b resolved)
              ;; Use changed-files-by-sha to skip re-resolution.
              listed (git/changed-files-by-sha repo-path sha-a sha-b)]
          (if-let [err (:error listed)]
            {:error err}
            ;; Extract temp-dir/checkout lifecycle into helper.
            (with-two-checkouts repo-path sha-a sha-b
              (fn [{:keys [path-a path-b]}]
                {:revisions {:before {:side :commit
                                      :sha (:sha-a resolved)
                                      :ref  (:ref-a resolved)}
                             :after  {:side :commit
                                      :sha (:sha-b resolved)
                                      :ref  (:ref-b resolved)}}
                 :files (mapv
                         (fn [entry]
                           (if (clojure-file? entry)
                             (analyse-clojure-entry entry path-a path-b)
                             (analyse-non-clojure-entry entry repo-path
                                                        sha-a sha-b)))
                         (:files listed))}))))))))

(defn- read-side-content
  "Read file content for one side of a comparison. Dispatches on
  :side kind: :commit uses checkout, :index uses git show, :worktree
  reads from disk."
  [side-info repo-path path]
  (case (:side side-info)
    :commit
    (let [{:keys [sha]} side-info
          tmp (str (fs/create-temp-dir))]
      (try
        (let [co (git/checkout-revision repo-path sha tmp)]
          (if-let [err (:error co)]
            {:error err}
            {:content (read-checkout-source (:path co) path)}))
        (finally
          (delete-temp-tree! tmp))))

    :index
    (git/show-index-path repo-path path)

    :worktree
    (git/read-worktree-path repo-path path)))

(defn- analyse-entry-diff-based
  "Analyse one entry for non-commit comparison kinds. Reads content
  per side and produces :diff or :lines as appropriate."
  [entry before-info after-info repo-path diff-git-args]
  (let [old-path (entry-old-path entry)
        new-path (entry-new-path entry)]
    (if (clojure-file? entry)
      ;; Clojure file: compare structural forms.
      (try
        (let [before-result (read-side-content before-info repo-path old-path)
              after-result  (read-side-content after-info repo-path new-path)]
          (cond
            (:error before-result)
            (assoc entry :diff {:error (:error before-result)})

            (:error after-result)
            (assoc entry :diff {:error (:error after-result)})

            :else
            (assoc entry :diff
                   (compare-top-level-forms
                    (:content before-result)
                    (:content after-result)))))
        (catch Exception e
          (assoc entry :diff {:error (one-line (ex-message e))})))
      ;; Non-Clojure: line ranges via git diff.
      (let [{:keys [error lines]}
            (git/changed-lines-by-diff repo-path diff-git-args new-path)]
        (if error
          (assoc entry :lines {:error error})
          (assoc entry :lines lines))))))

(defn diff
  "Analyse changes between two sides of a comparison, dispatching on
  the comparison request kind. Returns the same result shape as
  diff-revision-range: {:files [...] :revisions {...}} or
  {:error msg}. Never throws.

  repo-path is the path to a local git repository directory.
  request is a comparison request map with at least a :kind key
  (see structdelta.cli for the grammar that produces these)."
  [repo-path request]
  (if-not (git/repo-root repo-path)
    {:error (git/not-a-repo-error repo-path)}
    (case (:kind request)
      :commit-vs-commit
      (diff-revision-range repo-path (:a request) (:b request))

      ;; All other kinds use git diff-based listing and content reading.
      (let [;; Determine git args for file listing and line ranges,
            ;; side descriptors, and revisions map.
            {:keys [git-args before after]}
            (case (:kind request)
              :index-vs-worktree
              {:git-args []
               :before   {:side :index}
               :after    {:side :worktree}}

              :commit-vs-worktree
              (let [r (or (when-let [rs (:resolved-sha request)]
                            {:sha rs})
                          (git/resolve-revision repo-path (:base request)))]
                (if-let [e (:error r)]
                  {:error e}
                  {:git-args [(str (:base request))]
                   :before   {:side :commit
                              :sha  (:sha r)
                              :ref  (:base request)}
                   :after    {:side :worktree}}))

              :index-vs-head
              (let [head-r (git/resolve-revision repo-path "HEAD")]
                (if-let [e (:error head-r)]
                  {:error e}
                  {:git-args ["--cached"]
                   :before   {:side :commit
                              :sha  (:sha head-r)
                              :ref  "HEAD"}
                   :after    {:side :index}}))

              :index-vs-commit
              (let [r (or (when-let [rs (:resolved-sha request)]
                            {:sha rs})
                          (git/resolve-revision repo-path (:base request)))]
                (if-let [e (:error r)]
                  {:error e}
                  {:git-args (concat ["--cached"] [(:base request)])
                   :before   {:side :commit
                              :sha  (:sha r)
                              :ref  (:base request)}
                   :after    {:side :index}}))

              ;; Unknown kind.
              {:error (str "unknown comparison kind: " (pr-str (:kind request)))})]

        (if-let [e (or (:error before) (:error after))]
          {:error e}
          (let [listed (git/changed-files-diff repo-path
                                               (vec git-args))]
            (if-let [err (:error listed)]
              {:error err}
              ;; For line ranges we need the same git args that were
              ;; used for listing, scoped per path.
              {:revisions {:before before :after after}
               :files (mapv
                       #(analyse-entry-diff-based % before after
                                                  repo-path
                                                  (vec git-args))
                       (:files listed))})))))))
