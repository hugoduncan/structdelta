(ns structdelta.core-test
  (:require
   [babashka.fs :as fs]
   ;; Required bare so babashka.process/shell resolves for with-redefs.
   [babashka.process]
   [clojure.edn :as edn]
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [structdelta.core]
   [structdelta.git]
   [structdelta.git-fixtures :as fx]))

(deftest top-level-forms-extraction
  (testing "empty string yields no forms"
    (is (= [] (#'structdelta.core/top-level-forms
               (#'structdelta.core/parse-root "")))))
  (testing "whitespace-only source yields no forms"
    (is (= [] (#'structdelta.core/top-level-forms
               (#'structdelta.core/parse-root "\n\n   \n")))))
  (testing "comment-only source yields no forms"
    (is (= [] (#'structdelta.core/top-level-forms
               (#'structdelta.core/parse-root ";; just a comment\n")))))
  (testing "mixed forms with interleaved comments and blank lines"
    ;; top-level-forms returns [value description] pairs; the values
    ;; must be in source order. Descriptions are asserted elsewhere.
    (is (= ['(defn foo [] 1) '(def bar 2)]
           (map first
                (#'structdelta.core/top-level-forms
                 (#'structdelta.core/parse-root
                  "\n;; leading comment\n(defn foo [] 1)\n\n#_ignored\n(def bar 2)\n;; trailing\n")))))))

(deftest compare-identical-source-no-changes
  ;; Explicit key selection keeps the assertion readable now that the
  ;; result also carries :before/:after namespace context.
  (let [r (structdelta.core/compare-top-level-forms
           "(defn foo [] 1)\n(defn bar [] 2)"
           "(defn foo [] 1)\n(defn bar [] 2)")]
    (is (= [] (:added r)))
    (is (= [] (:removed r)))))

(deftest compare-whitespace-changes-no-changes
  ;; Reformatting-only edits change no form value: no entries.
  (let [r (structdelta.core/compare-top-level-forms
           "(defn foo [] 1)"
           "\n\n  (defn   foo []\n  1)  \n")]
    (is (= [] (:added r)))
    (is (= [] (:removed r)))))

(deftest compare-comment-changes-no-changes
  (let [r (structdelta.core/compare-top-level-forms
           ";; before comment\n(defn foo [] 1)"
           "(defn foo [] 1)\n;; after comment\n")]
    (is (= [] (:added r)))
    (is (= [] (:removed r)))))

(deftest compare-added-form
  ;; Full shape: the addition is an entry describing the new form;
  ;; its location spans row 2 only, and no full form text appears.
  (is (= {:added   [{:name "baz" :type :def :doc nil
                     :location {:start-row 2 :start-col 1
                                :end-row 2 :end-col 12}
                     :occurrence nil}]
          :updated []
          :removed []
          :before  {:namespace nil :ns-analysis :absent}
          :after   {:namespace nil :ns-analysis :absent}}
         (structdelta.core/compare-top-level-forms
          "(def foo 1)"
          "(def foo 1)\n(def baz 3)"))))

(deftest compare-removed-form
  (is (= {:added   []
          :updated []
          :removed [{:name "foo" :type :def :doc nil
                     :location {:start-row 1 :start-col 1
                                :end-row 1 :end-col 12}
                     :occurrence nil}]
          :before  {:namespace nil :ns-analysis :absent}
          :after   {:namespace nil :ns-analysis :absent}}
         (structdelta.core/compare-top-level-forms
          "(def foo 1)\n(def bar 2)"
          "(def bar 2)"))))

(deftest compare-modified-form-reports-one-unified-entry
  ;; Task 013 supersedes task 009's removal-plus-addition reporting: a
  ;; body-only edit to a uniquely named form reports one unified entry
  ;; (design D3), and the paired form appears exactly once.
  (let [r (structdelta.core/compare-top-level-forms
           "(defn foo [] 1)"
           "(defn foo [] 3)")]
    (is (= [{:name "foo" :type :defn
             :before {:doc nil
                      :location {:start-row 1 :start-col 1
                                 :end-row 1 :end-col 16}}
             :after  {:doc nil
                      :location {:start-row 1 :start-col 1
                                 :end-row 1 :end-col 16}}}]
           (:updated r))
        "one unified entry, name and type equal on both sides")
    (is (= [] (:added r)))
    (is (= [] (:removed r)))
    "the paired form moved out of both lists"))

(deftest compare-type-mismatch-does-not-pair-succeeds
  ;; Task 013 D1/PD-07: the type must be equal on both sides, so a
  ;; `defn foo` vs `defmacro foo` change stays unpaired.
  (let [r (structdelta.core/compare-top-level-forms
           "(defn foo [] 1)"
           "(defmacro foo [] 1)")]
    (is (= [] (:updated r)))
    (is (= [:defn] (map :type (:removed r))))
    (is (= [:defmacro] (map :type (:added r))))))

(deftest compare-unified-updated-entries-succeeds
  ;; Task 013 acceptance rows: the :updated key is always present;
  ;; unnamed forms never pair (T-Q2); parse errors short-circuit with
  ;; no pairing attempted; :updated ordering is a deterministic total
  ;; order independent of source order on either side.
  ;; Structure: one doseq + four testing blocks, closed below.
  (testing "the key is always present, empty when nothing pairs"
    ;; Pure removal: no counterpart exists, so nothing pairs.
    (let [r (structdelta.core/compare-top-level-forms "(def x 1)" "")]
      (is (= [] (:updated r)))
      (is (vector? (:updated r)))))
  (testing "changed unnamed bare vector stays unpaired"
    ;; Occurrence labels are weak (PD-01); position alone cannot pair.
    (let [r (structdelta.core/compare-top-level-forms "[1 2]" "[3 4]")]
      (is (= [] (:updated r)))
      (is (= [:vector] (map :type (:removed r))))
      (is (= [:vector] (map :type (:added r))))))
  (testing "identical sources report no unified entries"
    (let [r (structdelta.core/compare-top-level-forms
           "(defn foo [] 1)" "(defn foo [] 1)")]
      (is (= [] (:updated r)))
      (is (= [] (:added r)))
      (is (= [] (:removed r)))))
  (testing "unparseable side yields {:error msg} with no pairing"
    ;; An error result carries no :updated key at all.
    (let [r (structdelta.core/compare-top-level-forms "(def x" "(def x 2)")]
      (is (str/includes? (:error r) "before"))
      (is (not (contains? r :updated)))))
  (testing ":updated sorts by before start-row, then name and type"
    ;; Entries are supplied in a non-source order across two forms; the
    ;; sort key is source position on the before side.
    (let [r (structdelta.core/compare-top-level-forms
             "(defn b [] 1)\n(defn a [] 2)"
             "(defn b [] 9)\n(defn a [] 8)")]
      ;; b sits on before row 1, a on row 2: the sort key is before-side
      ;; source position, not the after side or name.
      (is (= ["b" "a"] (map :name (:updated r)))
          ":updated follows [before start-row ...], not name order")
      (let [r2 (structdelta.core/compare-top-level-forms
                "(defn z [] 1)\n(defn y [] 1)"
                "(defn z [] 9)\n(defn y [] 9)")]
        ;; Both forms sit on different before rows (row 1, row 2), so
        ;; source position — not name order — decides.
        (is (= ["z" "y"] (map :name (:updated r2)))
            "before-side start-row beats name order in the sort")))))

(deftest compare-unified-updated-entries-deterministic-succeeds
  ;; R5: identical inputs give equal results including all orderings —
  ;; the sort key depends only on the parsed sources.
  (let [b "(defn b [] 1)\n(defn a [] 2)\n(def c [1])\n(defn a [] 3)"
        a "(defn b [] 9)\n(defn a [] 8)\n(def c [2])"]
    (is (= (structdelta.core/compare-top-level-forms b a)
           (structdelta.core/compare-top-level-forms b a)))))

(deftest compare-duplicate-form-added-once
  ;; The added duplicate is a named form, so no occurrence label.
  (is (= [{:name "x" :type :def :doc nil :occurrence nil}]
         (map #(select-keys % [:name :type :doc :occurrence])
              (:added (structdelta.core/compare-top-level-forms
                       "(def x 1)"
                       "(def x 1)\n(def x 1)")))))
  (is (= [] (:removed (structdelta.core/compare-top-level-forms
                       "(def x 1)"
                       "(def x 1)\n(def x 1)")))))

(deftest compare-named-defn-entry-carries-identity-fields-succeeds
  ;; Slice 2 acceptance: a named defn add and remove carry name, type,
  ;; doc and location — an entry map never contains form text. The
  ;; explicit ^{:doc "d"} metadata doc is projected onto :doc; the
  ;; multi-line form spans exactly its source rows.
  (testing "added defn with metadata doc"
    (is (= [{:name "foo" :type :defn :doc "d"
             :location {:start-row 1 :start-col 1
                        :end-row 1 :end-col 28}
             :occurrence nil}]
           (:added (structdelta.core/compare-top-level-forms
                    "" "(defn ^{:doc \"d\"} foo [] 1)")))))
  (testing "removed defn with metadata doc"
    ;; The untouched first form cancels out; only foo is removed.
    (is (= [{:name "foo" :type :defn :doc "d"
             :location {:start-row 2 :start-col 1
                        :end-row 2 :end-col 28}
             :occurrence nil}]
           (:removed (structdelta.core/compare-top-level-forms
                      "(def keep 0)\n(defn ^{:doc \"d\"} foo [] 1)"
                      "(def keep 0)")))))
  (testing "a multi-line form's location covers its source rows"
    (is (= [{:name "foo" :type :defn :doc nil
             :location {:start-row 1 :start-col 1
                        :end-row 3 :end-col 5}
             :occurrence nil}]
           (:added (structdelta.core/compare-top-level-forms
                    "" "(defn foo\n  []\n  1)")))))
  (testing "no key in an entry holds the form text"
    ;; The full form string appears nowhere in any entry value.
    (let [src   "(defn identity-carrier [] :the-form-text)"
          r     (structdelta.core/compare-top-level-forms "" src)
          strs  (map str (:added r))]
      (is (every? #(not (.contains % "the-form-text")) strs)))))

(deftest compare-docstring-only-and-metadata-only-edits-succeeds
  ;; A doc-string-only edit (post-name string, the Clojure position)
  ;; and a metadata-only edit each report exactly one removal + one
  ;; addition with equal descriptive fields otherwise. The design
  ;; claims docs post-name for docstring heads, with that position
  ;; winning over an explicit ^{:doc} (as the compiler does).
  (testing "doc-string-only edit after the name claims each doc"
    ;; Task 013: a uniquely keyed named defn reports one unified entry
    ;; carrying each side's own doc (PD-03).
    (let [r (structdelta.core/compare-top-level-forms
             "(defn foo \"old doc\" [] 1)"
             "(defn foo \"new doc\" [] 1)")
          u (first (:updated r))]
      (is (= {:name "foo" :type :defn}
               (select-keys u [:name :type]))
            "name and type equal on both sides")
      (is (= "old doc" (get-in u [:before :doc])))
      (is (= "new doc" (get-in u [:after :doc])))))
  (testing "post-name string wins over ^{:doc} metadata"
    (is (= [{:name "foo" :type :defn :doc "s"}]
           (map #(select-keys % [:name :type :doc])
                (:added (structdelta.core/compare-top-level-forms
                         "" "(defn ^{:doc \"m\"} foo \"s\" [] 1)"))))))
  (testing "^{:doc} metadata is claimed when no post-name string"
    (is (= [{:name "foo" :type :defn :doc "m"}]
           (map #(select-keys % [:name :type :doc])
                (:added (structdelta.core/compare-top-level-forms
                         "" "(defn ^{:doc \"m\"} foo [] 1)"))))))
  (testing "post-name scan stops at structural children"
    ;; A string inside an arity vector or body is a value, not a doc.
    (is (= [{:name "foo" :type :defn :doc nil}]
           (map #(select-keys % [:name :type :doc])
                (:added (structdelta.core/compare-top-level-forms
                         "" "(defn foo [] \"in body\")"))))))
  (testing "non-docstring heads never claim post-name strings"
    ;; In (def x "s" 1) the string is the value.
    (is (= [{:name "x" :type :def :doc nil}]
           (map #(select-keys % [:name :type :doc])
                (:added (structdelta.core/compare-top-level-forms
                         "" "(def x \"s\" 1)"))))))
  (testing "metadata-only edit"
    ;; Task 013: metadata is content (PD-03); the uniquely keyed def
    ;; reports one unified entry.
    (let [r (structdelta.core/compare-top-level-forms
             "(def x 1)"
             "(def ^:private x 1)")]
      (is (= 1 (count (:updated r))))
      (is (= [] (:added r)))
      (is (= [] (:removed r))))))

(deftest compare-recognized-head-beyond-defn-def-succeeds
  ;; The head keyword types the entry; value-binding heads beyond
  ;; def/defn and docstring heads like defmacro are named by their
  ;; first plain symbol argument.
  (testing "defmacro is named by its first argument"
    (is (= [{:name "m" :type :defmacro :doc nil}]
           (map #(select-keys % [:name :type :doc])
                (:added (structdelta.core/compare-top-level-forms
                         "" "(defmacro m [] 1)"))))))
  (testing "an unrecognised symbol head is unnamed and typed by the head"
    (is (= [{:name nil :type :widget :doc nil}]
           (map #(select-keys % [:name :type :doc])
                (:added (structdelta.core/compare-top-level-forms
                         "" "(widget 1 2)"))))))
  (testing "a non-symbol head reports :unknown-head, never a name"
    (is (= [{:name nil :type :unknown-head :doc nil}]
           (map #(select-keys % [:name :type :doc])
                (:added (structdelta.core/compare-top-level-forms
                         "" "((fn [] 1))")))))))

(deftest compare-deftest-is-a-named-head-succeeds
  ;; Ruling PD-06/TD-11 (2026-12-17, reopens D1): clojure.test's
  ;; deftest takes no docstring — its second argument becomes
  ;; description metadata, not :doc — and Midje defines no deftest at
  ;; all. deftest is a named head that claims no string doc; only
  ;; ^{:doc} metadata supplies one. Resolves TRR-A1: with no string
  ;; doc leg, the leading/post-name string contest cannot occur.
  (testing "post-name string claims neither name loss nor doc"
    (is (= [{:name "foo" :type :deftest :doc nil}]
           (map #(select-keys % [:name :type :doc])
                (:added (structdelta.core/compare-top-level-forms
                         "" "(deftest foo \"doc\" (is (= 1 1)))"))))))
  (testing "pre-name ^{:doc} metadata is still claimed"
    (is (= [{:name "foo" :type :deftest :doc "m"}]
           (map #(select-keys % [:name :type :doc])
                (:added (structdelta.core/compare-top-level-forms
                         "" "(deftest ^{:doc \"m\"} foo body)"))))))
  (testing "any string never claims a doc; ^{:doc} still does"
    ;; A bare leading string before the name is skipped, never claimed.
    ;; When pre-name ^{:doc} also exists it remains claimable — only
    ;; the string itself is unclaimed (TD-11).
    (doseq [src ["(deftest \"lead\" foo body)"
                 "(deftest \"lead\" foo \"post\" body)"]]
      (let [entries (map #(select-keys % [:name :type :doc])
                         (:added (structdelta.core/compare-top-level-forms
                                  "" src)))]
        (is (= [{:name "foo" :type :deftest :doc nil}] entries) src)))
    (doseq [src ["(deftest \"lead\" ^{:doc \"m\"} foo body)"
                 "(deftest ^{:doc \"m\"} foo body)"
                 "(deftest ^{:doc \"m\"} foo \"post\" body)"]]
      (let [entries (map #(select-keys % [:name :type :doc])
                         (:added (structdelta.core/compare-top-level-forms
                                  "" src)))]
        (is (= [{:name "foo" :type :deftest :doc "m"}] entries) src))))
  (testing "plain-head string-skip branch in isolation (TTR-A1)"
    ;; Metadata without a doc key: the walk names from the meta run,
    ;; no string is involved — only the skip/claim machinery.
    (is (= [{:name "bar" :type :deftest :doc nil}]
           (map #(select-keys % [:name :type :doc])
                (:added (structdelta.core/compare-top-level-forms
                         "" "(deftest ^:foo bar body)")))))
    ;; Two strings before the name: only one leading string may be
    ;; skipped, so the second falls to the :else degrade → unnamed.
    (is (= [{:name nil :type :deftest :doc nil}]
           (map #(select-keys % [:name :type :doc])
                (:added (structdelta.core/compare-top-level-forms
                         "" "(deftest \"a\" \"b\" foo body)"))))))
  (testing "malformed forms degrade to unnamed, no doc"
    (doseq [src ["(deftest [a b] (is (= 1 1)))"
                 "(deftest \"x\" (is (= 1 1)))"]]
      (let [entries (map #(select-keys % [:name :type :doc])
                         (:added (structdelta.core/compare-top-level-forms
                                  "" src)))]
        (is (= [{:name nil :type :deftest :doc nil}] entries) src)))))

(deftest compare-prefix-node-types-follow-the-wrapped-form-succeeds
  ;; Task 010 follow-up (TD-14): prefix-operator nodes report the
  ;; type of their wrapped form, so `'[0]` is not misreported as
  ;; :unknown-head. Change detection must stay value-keyed: a quoted
  ;; vector and the same bare vector are different forms and still
  ;; report a removal + an addition.
  (let [type-of (fn [src]
                  (:type (first (:added
                                 (structdelta.core/compare-top-level-forms
                                  "" src)))))]
    (testing "nested sentinel shapes use their own type"
      (is (= :vector (type-of "'[0]")))
      (is (= :map (type-of "'{:a 1}")))
      (is (= :set (type-of "'#{1}")))
      ;; deref chains wrap the same way.
      (is (= :vector (type-of "@[0]"))))
    (testing "list-like operands keep :unknown-head"
      (is (= :unknown-head (type-of "'(a b)")))
      ;; A quoted list of lists: nested prefixes degrade, not recurse
      ;; into named types.
      (is (= :unknown-head (type-of "'((a b))"))))
    (testing "quoted and unquoted forms never collide"
      (let [r (structdelta.core/compare-top-level-forms "'[42]" "[42]")]
        (is (= [:vector] (map :type (:removed r)))
            "the quoted form is reported removed as a vector")
        (is (= [:vector] (map :type (:added r)))
            "the bare form is reported added as a vector")))))

(deftest compare-redefinitions-of-one-name-stay-unpaired-succeeds
  ;; Task 013 D1: pairing keys on the excess lists only. When both
  ;; sides change a duplicate name, each side's excess carries two
  ;; [dup def] candidates, so nothing pairs — deterministically (R4).
  (testing "changing both of two identically named definitions"
    (let [r (structdelta.core/compare-top-level-forms
             "(def dup 1)\n(def dup 1)"
             "(def dup 2)\n(def dup 3)")]
      (is (= [] (:updated r))
          "duplicated keys on both sides never pair")
      (is (= ["dup" "dup"] (map :name (:removed r)))
          "both old definitions report removals, named")
      (is (= [1 2] (map (comp :start-row :location) (:added r)))
          "both new definitions report additions on their source rows"))))

(deftest compare-single-changed-duplicate-of-one-name-pairs
  ;; The other half of D1: when only one definition changes, each
  ;; excess list carries exactly one [dup def] candidate, so the pair
  ;; correlates into one unified entry (position never consulted).
  (testing "changing the second of two identically named definitions"
    (let [r (structdelta.core/compare-top-level-forms
             "(def dup 1)\n(def dup 1)"
             "(def dup 1)\n(def dup 2)")]
      (is (= [] (:removed r))
          "the changed duplicate reports no removal")
      (is (= [] (:added r))
          "the changed duplicate reports no addition")
      (is (= [{:name "dup" :type :def}]
             (map #(select-keys % [:name :type]) (:updated r)))
          "one unified entry keyed [dup def] on both sides"))))

(deftest compare-metadata-region-boundaries-succeeds
  ;; Review regression coverage: a metadata node may carry the name as
  ;; its nested leaf child; only a plain symbol there is ever a name,
  ;; explicit ^{:doc} reading stays inside the pre-name region, and
  ;; token shapes report the :literal type sentinel.
  (testing "non-symbol trailing children of a metadata region degrade to unnamed"
    (doseq [src ["(def ^{:m 1} [1 2])"
                 "(def ^:private \"oops\" 1)"
                 "(defn ([x] x))"]]
      (let [r (structdelta.core/compare-top-level-forms "" src)]
        (is (= [nil] (map :name (:added r)))
            (str "expected unnamed entry for: " src)))))
  (testing "plain symbol inside a metadata region is the name"
    (let [r (structdelta.core/compare-top-level-forms
             "" "(defn ^{:doc \"d\"} foo [] 1)")]
      (is (= [{:name "foo" :type :defn :doc "d"}]
             (map #(select-keys % [:name :type :doc]) (:added r))))))
  (testing "metadata after the name does not claim a doc"
    ;; The ^{:doc} here annotates the arity vector, not the definition.
    (let [r (structdelta.core/compare-top-level-forms
             "" "(defn foo ^{:doc \"wrong\"} [] 1)")]
      (is (= [nil] (map :doc (:added r)))
          "post-name metadata is outside the pre-name doc region")))
  (testing "token shapes report the :literal type sentinel"
    (doseq [src ["42" "\"hello\""]]
      (let [r (structdelta.core/compare-top-level-forms "" src)]
        (is (= [:literal] (map :type (:added r)))
            (str "expected :literal for: " src)))))
  (testing "a doc candidate with no following name claims no doc"
    (let [r (structdelta.core/compare-top-level-forms "" "(defn \"just a string\")")]
      (is (= [{:name nil :type :defn :doc nil}]
             (map #(select-keys % [:name :type :doc]) (:added r))))))
  (testing "a multi-metadata run merges maps and keeps the tail name"
    ;; F3 regression (TD-10): several headings before the name nest as
    ;; rewrite-clj wrapper chains; the merged run yields the tail symbol
    ;; as the name and the first ^{:doc} map's string as the doc.
    (doseq [src ["(def ^:dynamic ^{:doc \"m\"} v 1)"
                 "(def ^:dynamic\n  ^{:doc \"m\"}\n  v\n  1)"
                 "(def ^:dynamic ^:immediate ^{:doc \"m\"} v 1)"]]
      (is (= [{:name "v" :type :def :doc "m"}]
             (map #(select-keys % [:name :type :doc])
                  (:added (structdelta.core/compare-top-level-forms "" src))))
          (str "expected merged-run entry for: " src)))
    (is (= [{:name "foo" :type :defn :doc "d"}]
           (map #(select-keys % [:name :type :doc])
                (:added (structdelta.core/compare-top-level-forms
                         "" "(defn ^:private ^{:doc \"d\"} foo [] 1)")))))))

(deftest compare-type-sentinels-covered-succeeds
  ;; Sentinel-pinning coverage (RTI-009-A1 / TS-A1): design concept 2
  ;; declares a closed :type sentinel set with explicit representation
  ;; and no silent fall-through, so every sentinel is pinned at the
  ;; public API. A rename or drop of any sentinel fails here.
  (testing "top-level metadata form reports :meta and projects :doc"
    (is (= [{:name nil :type :meta :doc "d"}]
           (map #(select-keys % [:name :type :doc])
                (:added (structdelta.core/compare-top-level-forms
                         "" "^{:doc \"d\"} 42"))))))
  (testing "tagged literal reports :reader-macro"
    (is (= [{:name nil :type :reader-macro :doc nil}]
           (map #(select-keys % [:name :type :doc])
                (:added (structdelta.core/compare-top-level-forms
                         "" "#foo {:x 1}"))))))
  (testing "collection shapes report their closed sentinels"
    (doseq [[src sentinel] [["[1]" :vector]
                            ["{:a 1}" :map]
                            ["#{1 2}" :set]]]
      (is (= [sentinel] (map :type (:added
                                    (structdelta.core/compare-top-level-forms
                                     "" src))))
          (str "expected sentinel " sentinel " for: " src)))))

(deftest compare-unnamed-form-occurrence-labels-succeeds
  ;; Unnamed forms carry a per-list occurrence label: identical
  ;; unnamed forms in one output list get distinct 1-based labels in
  ;; source order, so repeated identical unnamed forms are still
  ;; distinguishable.
  (testing "repeated identical unnamed forms get distinct labels"
    ;; The label keys on type plus converted value, so the two equal
    ;; [1] forms are occurrence 1 and 2 while [2] restarts at 1.
    (let [r (structdelta.core/compare-top-level-forms
             "[1]\n[2]\n[1]"
             "[3]")]
      (is (= [[1 1] [2 1] [3 2]]
             (map (fn [e] [(-> e :location :start-row)
                           (:occurrence e)])
                  (:removed r)))
          "repeated identical unnamed forms are distinguishable")))
  (testing "named forms never carry an occurrence label"
    (let [r (structdelta.core/compare-top-level-forms
             "(def x 1)\n(def x 1)" "")]
      (is (= [nil nil] (map :occurrence (:removed r)))
          "named entries keep :occurrence nil"))))

(deftest compare-namespace-context-succeeds
  ;; :before/:after report each side's namespace context: a plain ns
  ;; form names the namespace, reader conditionals without a plain ns
  ;; make analysis incomplete, and their absence is explicit.
  (testing "plain (ns foo) first form reports the name and :plain"
    (let [r (structdelta.core/compare-top-level-forms "(ns foo)" "")]
      (is (= {:namespace "foo" :ns-analysis :plain} (:before r)))
      (is (= [{:name "foo" :type :ns}]
             (map #(select-keys % [:name :type]) (:removed r))))))
  (testing "no ns form reports :absent on both sides"
    (let [r (structdelta.core/compare-top-level-forms "(def x 1)" "")]
      (is (= {:namespace nil :ns-analysis :absent} (:before r)))
      (is (= {:namespace nil :ns-analysis :absent} (:after r)))))
  (testing "reader conditional without a plain ns reports :incomplete"
    ;; .cljc-style source: the ns may hide inside a reader conditional.
    (let [r (structdelta.core/compare-top-level-forms
             "#?(:clj (ns foo) :cljs (ns bar))\n(def x 1)" "")]
      (is (= {:namespace nil :ns-analysis :incomplete} (:before r))))
    ;; The conditional itself is an unnamed :reader-conditional entry.
    (let [r (structdelta.core/compare-top-level-forms "" "#?(:clj 1 :cljs 2)")]
      (is (= [{:name nil :type :reader-conditional :doc nil}]
             (map #(select-keys % [:name :type :doc]) (:added r))))))
  (testing "splicing conditional (#?@) follows both marker rules"
    ;; TD-08 / seventh design pass: the ?/?@ marker set holds for
    ;; splicing conditionals too — a regression narrowing the marker
    ;; set to ? fails here.
    ;; Entry typing: an unnamed :reader-conditional entry.
    (let [r (structdelta.core/compare-top-level-forms "" "#?@(1 2)")]
      (is (= [{:name nil :type :reader-conditional :doc nil}]
             (map #(select-keys % [:name :type :doc]) (:added r)))))
    ;; NS status: without a plain ns, the splicing conditional makes
    ;; analysis incomplete.
    (let [r (structdelta.core/compare-top-level-forms
             "#?@(ns foo)\n(def x 1)" "")]
      (is (= {:namespace nil :ns-analysis :incomplete} (:before r)))))
  (testing "namespace context is per side"
    ;; Design concept 5: the ns appears per side, so a rename shows as
    ;; two differing contexts. A context-merging regression fails here.
    (let [r (structdelta.core/compare-top-level-forms "(ns foo)" "(ns bar)")]
      (is (= {:namespace "foo" :ns-analysis :plain} (:before r)))
      (is (= {:namespace "bar" :ns-analysis :plain} (:after r))))))

(deftest compare-entry-order-is-deterministic-succeeds
  ;; Repeated calls return equal values including entry ordering: the
  ;; lists compare with vector semantics, so order is part of the pin.
  (let [b "[1]\n[2]\n[1]\n(def a 1)"
        a "(def z 9)"]
    (is (= (structdelta.core/compare-top-level-forms b a)
           (structdelta.core/compare-top-level-forms b a)))
    (let [r (structdelta.core/compare-top-level-forms b a)]
      (is (= [[1 1] [2 1] [3 2] [4 nil]]
             (map (fn [e] [(-> e :location :start-row) (:occurrence e)])
                  (:removed r)))
          "source order and occurrence labels are stable"))))

(deftest compare-empty-source-valid
  ;; Entries describe forms, never carry form text.
  (testing "empty vs empty"
    (let [r (structdelta.core/compare-top-level-forms "" "")]
      (is (= [] (:added r)))
      (is (= [] (:removed r)))))
  (testing "empty vs non-empty"
    (is (= [{:name "x" :type :def :doc nil
             :location {:start-row 1 :start-col 1
                        :end-row 1 :end-col 10}
             :occurrence nil}]
           (:added (structdelta.core/compare-top-level-forms "" "(def x 1)")))))
  (testing "non-empty vs empty"
    (is (= [{:name "x" :type :def :doc nil
             :location {:start-row 1 :start-col 1
                        :end-row 1 :end-col 10}
             :occurrence nil}]
           (:removed (structdelta.core/compare-top-level-forms "(def x 1)" ""))))))

(deftest compare-invalid-source-gives-error
  (testing "invalid before names before"
    (fx/assert-error-matching
     (structdelta.core/compare-top-level-forms "(def x" "(def y 1)")
     #"before"))
  (testing "invalid after names after"
    (fx/assert-error-matching
     (structdelta.core/compare-top-level-forms "(def x 1)" "(def y")
     #"after"))
  (testing "both invalid reports before only"
    (fx/assert-error-matching
     (structdelta.core/compare-top-level-forms "(bad (" "(also bad)")
     #"before")))

(deftest compare-no-evaluation-of-reader-constructs
  (testing "tagged literal and reader conditional parse without evaluation"
    (let [r (structdelta.core/compare-top-level-forms
             "#foo {:x 1}\n#?(:clj 1 :cljs 2)"
             "#foo {:x 1}\n#?(:clj 1 :cljs 2)\n(def y 2)")]
      (is (find r :added))
      (is (= [{:name "y" :type :def :doc nil}]
             (map #(select-keys % [:name :type :doc]) (:added r)))))))

(deftest compare-tagged-literal-does-not-collide-with-quote
  (testing "tagged literal #foo bar differs from (quote foo bar)"
    (let [r (structdelta.core/compare-top-level-forms
             "#foo bar"
             "(quote foo bar)")]
      ;; They should be different forms, so one removal and one addition
      (is (= 1 (count (:removed r))))
      (is (= 1 (count (:added r)))))))

(deftest compare-tagged-literal-does-not-collide-with-user-vector
  (testing "set discriminator does not collide with keyword-based vector"
    ;; A user-written vector with a keyword element does not collide.
    (let [r (structdelta.core/compare-top-level-forms
             "#foo {:x 1}"
             "[structdelta.core/tagged-literal :foo {:x 1}]")]
      (is (= 1 (count (:removed r))))
      (is (= 1 (count (:added r))))))
  (testing "set discriminator collision is a known limitation"
    ;; A user-written vector with the exact set discriminator shape
    ;; DOES collide — this is documented as an accepted edge case.
    (let [r (structdelta.core/compare-top-level-forms
             "#foo bar"
             "[#{:structdelta.core/tagged-literal} foo bar]")]
      ;; They compare equal, so no changes are reported.
      (is (= [] (:added r)))
      (is (= [] (:removed r))))))

(deftest compare-result-is-edn-compatible
  (testing "result round-trips through pr-str/edn/read-string"
    (let [r (structdelta.core/compare-top-level-forms
             "#foo {:x 1}"
             "#foo {:x 2}")]
      (is (= r (edn/read-string (pr-str r)))))))

(deftest compare-is-deterministic
  (testing "repeated calls return equal results"
    (let [b "(def a 1)\n(def b 2)"
          a "(def a 9)\n(def c 3)"]
      (is (= (structdelta.core/compare-top-level-forms b a)
             (structdelta.core/compare-top-level-forms b a))))))

(deftest compare-anonymous-functions-are-deterministic
  (testing "identical source with anonymous functions reports no changes"
    (let [r (structdelta.core/compare-top-level-forms
             "(defn foo [] #(inc %))"
             "(defn foo [] #(inc %))")]
      (is (= [] (:added r)))
      (is (= [] (:removed r)))))
  (testing "nested anonymous functions are deterministic"
    (let [r (structdelta.core/compare-top-level-forms
             "(defn foo [] (map #(inc %) [1 2 3]))"
             "(defn foo [] (map #(inc %) [1 2 3]))")]
      (is (= [] (:added r)))
      (is (= [] (:removed r)))))
  (testing "anonymous function in vector is deterministic"
    (let [r (structdelta.core/compare-top-level-forms
             "[#(inc %) #(dec %)]"
             "[#(inc %) #(dec %)]")]
      (is (= [] (:added r)))
      (is (= [] (:removed r)))))
  (testing "anonymous function in map is deterministic"
    (let [r (structdelta.core/compare-top-level-forms
             "{:f #(inc %)}"
             "{:f #(inc %)}")]
      (is (= [] (:added r)))
      (is (= [] (:removed r)))))
  (testing "changed anonymous function reports one unified entry"
    ;; Task 013: the uniquely keyed named defn pairs into one entry.
    (let [r (structdelta.core/compare-top-level-forms
             "(defn foo [] #(inc %))"
             "(defn foo [] #(dec %))")]
      (is (= 1 (count (:updated r))))
      (is (= [] (:added r)))
      (is (= [] (:removed r))))))

(deftest compare-nested-reader-discarded-forms
  (testing "reader-discarded form inside a list is ignored"
    (let [r (structdelta.core/compare-top-level-forms
             "(+ 1 #_2 3)"
             "(+ 1 #_2 3)")]
      (is (= [] (:added r)))
      (is (= [] (:removed r)))))
  (testing "reader-discarded form inside a vector is ignored"
    (let [r (structdelta.core/compare-top-level-forms
             "[1 #_2 3]"
             "[1 #_2 3]")]
      (is (= [] (:added r)))
      (is (= [] (:removed r)))))
  (testing "reader-discarded form inside a map key is ignored"
    (let [r (structdelta.core/compare-top-level-forms
             "{(fn [] #_2 %) :a}"
             "{(fn [] #_2 %) :a}")]
      (is (= [] (:added r)))
      (is (= [] (:removed r)))))
  (testing "reader-discarded form does not affect structural equality"
    ;; "(+ 1 #_2 3)" and "(+ 1 3)" should compare equal since #_ is discarded
    (let [r (structdelta.core/compare-top-level-forms
             "(+ 1 #_2 3)"
             "(+ 1 3)")]
      (is (= [] (:added r)))
      (is (= [] (:removed r))))))

(deftest compare-syntax-quote-does-not-collide-with-quote
  (testing "syntax-quote `(a b) differs from quote '(a b)"
    (let [r (structdelta.core/compare-top-level-forms
             "`(a b)"
             "'(a b)")]
      ;; They should be different forms, so one removal and one addition
      (is (= 1 (count (:removed r))))
      (is (= 1 (count (:added r))))))
  (testing "identical syntax-quote reports no changes"
    (let [r (structdelta.core/compare-top-level-forms "`(a b)" "`(a b)")]
      (is (= [] (:added r)))
      (is (= [] (:removed r)))))
  (testing "syntax-quote with anonymous function is deterministic"
    (let [r (structdelta.core/compare-top-level-forms "`(#(inc %))" "`(#(inc %))")]
      (is (= [] (:added r)))
      (is (= [] (:removed r))))))

(deftest compare-eval-does-not-collide-with-user-code
  (testing "#=(+ 1 2) differs from (eval (quote (+ 1 2)))"
    (let [r (structdelta.core/compare-top-level-forms
             "#=(+ 1 2)"
             "(eval (quote (+ 1 2)))")]
      ;; They should be different forms, so one removal and one addition
      (is (= 1 (count (:removed r))))
      (is (= 1 (count (:added r))))))
  (testing "identical eval reports no changes"
    (let [r (structdelta.core/compare-top-level-forms "#=(+ 1 2)" "#=(+ 1 2)")]
      (is (= [] (:added r)))
      (is (= [] (:removed r))))))

(deftest form-value-metadata-participates-in-conversion
  ;; Task 009 slice 1: metadata on a top-level form is no longer
  ;; stripped; it becomes [:structdelta.core/meta <metadata-form>
  ;; <annotated-form>]. Reaching through the private vars matches the
  ;; established pattern used by top-level-forms-extraction.
  ;; top-level-forms now returns [value description] pairs, so the
  ;; assertions project out the converted values with `map first`;
  ;; the descriptions themselves are covered by the entry-shape tests.
  (testing "top-level metadata converts to the meta sentinel"
    (is (= [[:structdelta.core/meta {:doc "d"} 42]]
           (map first
                (#'structdelta.core/top-level-forms
                 (#'structdelta.core/parse-root "^{:doc \"d\"} 42"))))))
  (testing "nested metadata is retained at its nested position"
    (is (= [(list 'def [:structdelta.core/meta :private 'x] 1)]
           (map first
                (#'structdelta.core/top-level-forms
                 (#'structdelta.core/parse-root "(def ^:private x 1)"))))))
  (testing "R5: an edit that changes only metadata is visible"
    ;; Two otherwise identical sources differing only in metadata
    ;; convert to different values, so change detection sees the edit.
    ;; Slice 2: entries carry no form text, so the edit surfaces as a
    ;; named :def removal and addition whose locations differ (the
    ;; annotated source spans more columns).
    (let [r (structdelta.core/compare-top-level-forms
             "(def x 1)"
             "(def ^:private x 1)")]
      ;; Task 013: uniquely keyed named def pairs into one unified entry.
      (is (= 1 (count (:updated r)))
          "the metadata-only edit reports one unified entry")
      (is (= [] (:removed r)))
      (is (= [] (:added r))))))

(deftest compare-odd-map-does-not-throw
  (testing "odd-length map is handled without exception"
    (let [r (structdelta.core/compare-top-level-forms "{:a 1 :b}" "{:a 1 :b}")]
      (is (= [] (:added r)))
      (is (= [] (:removed r)))))
  (testing "odd-length map detects changes correctly"
    (let [r (structdelta.core/compare-top-level-forms
             "{:a 1 :b}"
             "{:a 1 :b :c}")]
      (is (= 1 (count (:added r))))
      (is (= 1 (count (:removed r)))))))

(deftest changed-files-between-is-a-passthrough-to-the-git-query-succeeds
  ;; Explicit wiring guard, not a behaviour test: the public facade is
  ;; defined as a pass-through to structdelta.git/changed-files, so
  ;; full-result equality pins that delegation by design. A future
  ;; content-equal reimplementation of the facade must keep this
  ;; equivalence deliberate — if it is dropped, replace this test with
  ;; content assertions on the documented entry shapes instead.
  (testing "facade result equals the git-level result and carries entries"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            via-facade                (structdelta.core/changed-files-between
                                       repo sha1 sha2)
            via-git                   (structdelta.git/changed-files
                                       repo sha1 sha2)]

        (fx/assert-success via-facade)
        (is (= via-git via-facade))
        (is (seq (:files via-facade)))))))

(deftest changed-files-between-round-trips-edn-succeeds
  (testing "AC4: success value survives pr-str/read-string unchanged"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            result                    (structdelta.core/changed-files-between
                                       repo sha1 sha2)]

        (fx/assert-success result)
        (is (= result (edn/read-string (pr-str result))))))))

(deftest changed-files-between-tag-resolves-succeeds
  (testing "AC2: tag input resolves like the full SHA"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            by-sha                    (structdelta.core/changed-files-between
                                       repo sha1 sha2)
            by-tag                    (structdelta.core/changed-files-between
                                       repo "v1.0" sha2)]

        (fx/assert-success by-sha)
        (fx/assert-success by-tag)
        (is (= (:files by-sha) (:files by-tag)))))))

(deftest changed-files-between-abbreviated-sha-resolves-succeeds
  (testing "AC2: abbreviated SHA passes through as a success"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            abbrev  (fx/abbrev sha1)
            result  (structdelta.core/changed-files-between repo abbrev sha2)
            by-sha  (structdelta.core/changed-files-between repo sha1 sha2)]

        (fx/assert-success result)
        (is (= (:files by-sha) (:files result))
            "abbreviated SHA input gives the same listing as the full SHA")))))

(deftest changed-files-between-non-repo-dir-gives-error
  (testing "AC3: non-repository directory returns {:error ...}, no throw"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [non-repo (str temp-dir "/not-a-repo")
            _        (fs/create-dirs non-repo)
            result   (structdelta.core/changed-files-between
                      non-repo "abc" "def")
            via-git  (structdelta.git/changed-files non-repo "abc" "def")]

        (fx/assert-error-equals-git result via-git "non-repo dir")
        ;; A4: the one error names the offending repo path.
        (fx/assert-error-mentions-path result non-repo)))))

(deftest changed-files-between-unknown-revision-gives-error
  (testing "AC3: unknown revision in either argument returns {:error ...}"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1]} (fx/create-changed-files-fixture! temp-dir)

            result-1  (structdelta.core/changed-files-between repo "no-such-ref" sha1)
            via-git-1 (structdelta.git/changed-files repo "no-such-ref" sha1)

            result-2  (structdelta.core/changed-files-between repo sha1 "no-such-ref")
            via-git-2 (structdelta.git/changed-files repo sha1 "no-such-ref")]

        (testing "bad revision as the first endpoint"
          (fx/assert-error-equals-git result-1 via-git-1 "first endpoint"))

        (testing "bad revision as the second endpoint"
          (fx/assert-error-equals-git result-2 via-git-2 "second endpoint"))))))

(deftest diff-revision-range-non-repo-dir-gives-error
  ;; Step 1 follow-up: diff-revision-range guards with repo check
  ;; before resolving revisions, so a non-repo directory yields the
  ;; standard "<path>: not a git repository" error instead of the
  ;; misleading "cannot resolve revision" from resolve-revision.
  (testing "non-repository directory returns {:error ...} naming the path"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [non-repo (str temp-dir "/not-a-repo")
            _        (fs/create-dirs non-repo)
            result   (structdelta.core/diff-revision-range non-repo "abc" "def")]

        (fx/assert-error-present result "non-repo dir for diff-revision-range")
        (fx/assert-error-mentions-path result non-repo)
        (is (str/includes? (:error result) "not a git repository")
            "the error names the failure class")))))

(deftest diff-revision-range-bad-endpoint-revisions-give-listing-errors-fails
  ;; AC6 (R2): an unresolvable revision as either endpoint returns the
  ;; same {:error ...} as changed-files-between. Abbreviated SHAs are
  ;; no longer a bad class — they resolve like the full SHA (covered by
  ;; changed-files-between-abbreviated-sha-resolves-succeeds); here only
  ;; genuinely unresolvable input exercises the error path. The function
  ;; errors before any checkout, so file content is irrelevant: a
  ;; lightweight fixture suffices.
  (testing "AC6: invalid revisions fail before any checkout, like the listing"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)

            ;; Error wording belongs to structdelta.git, so only assert that
            ;; an error is present; the equality checks below pin its content.
            via-range   (structdelta.core/diff-revision-range repo "no-such-ref" sha1)
            via-listing (structdelta.core/changed-files-between repo "no-such-ref" sha1)]

        (fx/assert-error-present via-range "unknown revision")
        ;; Either endpoint position; error ≡ the listing's error.
        (is (= via-listing via-range)
            "range error passes through unchanged from changed-files-between")
        (is (= via-listing
               (structdelta.core/diff-revision-range repo sha1 "no-such-ref"))
            "same error when the bad revision is the second endpoint")))))

(deftest diff-revision-range-empty-range-gives-no-files-succeeds
  ;; Task 010 AC1/AC8 re-pointing: the success map gained the additive
  ;; :revisions key; this pin now checks the empty-range files against
  ;; that shape instead of the bare {:files []} map.
  (testing "same revision twice yields {:files []} plus :revisions"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1]} (fx/create-changed-files-fixture! temp-dir)
            result (structdelta.core/diff-revision-range repo sha1 sha1)]

        (fx/assert-success result)
        (is (= [] (:files result)))
        (is (= {:before {:side :commit :sha sha1 :ref sha1}
                :after  {:side :commit :sha sha1 :ref sha1}}
               (:revisions result)))))))

(deftest diff-revision-range-broadened-form-equals-full-sha-succeeds
  (testing "A2 at library level: HEAD~1 gives the same result as the full SHA"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-clj-change-fixture! temp-dir)
            via-full  (structdelta.core/diff-revision-range repo sha1 sha2)
            via-broad (structdelta.core/diff-revision-range repo "HEAD~1" sha2)]
        (fx/assert-success via-full)
        (fx/assert-success via-broad)
        ;; Task 010 note: full-map equality no longer holds because the
        ;; additive :revisions key records each invocation's input refs
        ;; verbatim (TD-10); "HEAD~1" and the full SHA legitimately
        ;; differ there. Equivalence is on :files plus the resolved
        ;; SHAs, which spelling cannot change.
        (is (= (:files via-full) (:files via-broad))
            "broadened form produces identical files to the full SHA")
        (is (= (mapv :sha ((juxt :before :after) (:revisions via-full)))
               (mapv :sha ((juxt :before :after) (:revisions via-broad))))
            "resolved SHAs identical across revision spellings")))))

(deftest diff-revision-range-edited-clojure-file-gives-literal-diff-succeeds
  ;; Literal-content guard: unlike AC1, which checks the entry's :diff
  ;; against compare-top-level-forms (the oracle), this test pins the
  ;; literal expected map. Its purpose is to catch oracle drift in
  ;; compare-top-level-forms itself, so it must not be read as a
  ;; duplicate of AC1.
  (testing "the entry's :diff equals the literal expected forms"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-clj-change-fixture! temp-dir)
            result (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        (is (= 2 (count (:files result)))
            "both changed files appear as entries")
        (let [clj-entry ((fx/entries-by-path result) "src.clj")]
          (is clj-entry "expected an entry for src.clj")
          (is (= {:status :modified :path "src.clj"
                  :diff    {:before  {:namespace nil :ns-analysis :absent}
                            :after   {:namespace nil :ns-analysis :absent}
                            ;; Task 013: the edited def x pairs into one
                            ;; unified entry; the new def y stays added.
                            :added   [{:name "y" :type :def :doc nil
                                       :location {:start-row 2 :start-col 1
                                                  :end-row 2 :end-col 10}
                                       :occurrence nil}]
                            :removed []
                            :updated [{:name "x" :type :def
                                       :before {:doc nil
                                                :location {:start-row 1
                                                           :start-col 1
                                                           :end-row 1
                                                           :end-col 10}}
                                       :after  {:doc nil
                                                :location {:start-row 1
                                                           :start-col 1
                                                           :end-row 1
                                                           :end-col 10}}}]}},
                 clj-entry)))))))

(deftest diff-revision-range-same-form-name-in-two-files-is-distinguished-by-path-succeeds
  ;; R3/R6, slice 3: two files carry the same form name and change in
  ;; the same way, so the descriptions are identical. Only the
  ;; enclosing entry's :path can tell the entries apart.
  (testing "same form name in two files is distinguished by :path"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]}
            (fx/create-two-commit-fixture!
             temp-dir
             #(do (fx/write-file! % "a.clj" "(def dup 1)\n")
                  (fx/write-file! % "b.clj" "(def dup 1)\n"))
             #(do (fx/write-file! % "a.clj" "(def dup 2)\n")
                  (fx/write-file! % "b.clj" "(def dup 2)\n")))
            result (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        (is (= 2 (count (:files result)))
            "exactly two entries appear")
        (let [by-path  (fx/entries-by-path result)
              a-entry  (by-path "a.clj")
              b-entry  (by-path "b.clj")]
          (is a-entry "expected an entry for a.clj")
          (is b-entry "expected an entry for b.clj")
          (doseq [[label entry] [["a.clj" a-entry] ["b.clj" b-entry]]]
            (is (= {:status :modified :path label}
                   (select-keys entry [:status :path])))
            (let [diff    (:diff entry)
                  updated (filter #(= "dup" (:name %)) (:updated diff))]
              ;; Task 013: each file's edited dup pairs into one unified
              ;; entry, so no removal/addition remains for it.
              (is (= [] (:removed diff))
                  (str label ": the paired form reports no removal"))
              (is (= [] (:added diff))
                  (str label ": the paired form reports no addition"))
              (is (= 1 (count updated))
                  (str label ": expected one unified entry named dup"))
              ;; Pin the unified-entry field set: entries carry no file
              ;; identity, so a per-file stamp would show up here.
              (doseq [u updated]
                (is (= #{:name :type :before :after}
                       (set (keys u)))
                    (str label ": unified entry carries only the documented fields"))
                (is (= :def (:type u))
                    (str label ": the unified form is :def"))
                ;; Each side carries its own doc and location.
                (is (= #{:doc :location} (set (keys (:before u))))
                    (str label ": :before carries doc and location only"))
                (is (= #{:doc :location} (set (keys (:after u))))
                    (str label ": :after carries doc and location only")))
          ;; The diffs are equal, so only :path separates the entries.
            (is (= (:diff a-entry) (:diff b-entry))
                "the diffs are equal, so only :path separates them"))))))))

(deftest diff-revision-range-added-non-clojure-entry-has-single-line-hunk-succeeds
  ;; An added non-Clojure file reports one changed range covering all
  ;; its lines; no text or forms ever appear in the entry.
  (testing "non-Clojure entries get :lines with hunk records, not :diff"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-clj-change-fixture! temp-dir)
            result                    (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        (is (= 2 (count (:files result)))
            "both changed files appear as entries")
        (let [txt-entry ((fx/entries-by-path result) "notes.txt")]
          (is txt-entry "expected an entry for notes.txt")
          (is (= {:status :added :path "notes.txt"
                  :lines [{:old-start 0 :old-count 0
                           :new-start 1 :new-count 1}]}
                 txt-entry)))))))

(deftest diff-revision-range-modified-non-clojure-entry-has-hunk-headers-only-succeeds
  ;; git diff -U0 gives exact hunk headers; the entry reports them and
  ;; never the file text or a :diff. The insertion hunk shows an omitted
  ;; count defaulting to 1.
  (testing "non-Clojure modification yields :status :modified with precise :lines"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]}
            (fx/create-non-clojure-modification-fixture! temp-dir)
            result (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        ;; Path-keyed lookup plus a count assertion: git's listing order
        ;; is an implementation detail. Entries must carry exactly these
        ;; keys, so no file text or stray :diff can slip through.
        (is (= 2 (count (:files result)))
            "both changed files appear as entries")
        (let [by-path (fx/entries-by-path result)]
          (is (= {:status :modified :path "notes.md"
                  :lines  [{:old-start 2 :old-count 1
                            :new-start 2 :new-count 1}
                           {:old-start 3 :old-count 0
                            :new-start 4 :new-count 1}]}
                 (by-path "notes.md"))
              "non-Clojure entry carries only :lines, no file text")
          (is (= {:status :modified :path "src.clj"
                  :diff   {:before  {:namespace nil :ns-analysis :absent}
                           :after   {:namespace nil :ns-analysis :absent}
                           ;; Task 013: the fixture's single edited def
                           ;; x reports as one unified entry.
                           :added   []
                           :removed []
                           :updated [{:name "x" :type :def
                                      :before {:doc nil
                                               :location {:start-row 1
                                                          :start-col 1
                                                          :end-row 1
                                                          :end-col 10}}
                                      :after  {:doc nil
                                               :location {:start-row 1
                                                          :start-col 1
                                                          :end-row 1
                                                          :end-col 10}}}]}},
                 (by-path "src.clj"))
              "Clojure entry carries only :diff"))))))

(deftest diff-revision-range-deleted-non-clojure-entry-has-empty-new-count-succeeds
  ;; A deleted file's only hunk has new-start 0 and zero counts.
  (testing "deletion yields one :lines record with :new-start 0 :new-count 0"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]}
            (fx/create-deleted-non-clojure-fixture! temp-dir)
            result (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        (is (= 1 (count (:files result)))
            "only the deleted file appears")
        (let [entry ((fx/entries-by-path result) "gone.md")]
          (is (= {:status  :deleted
                  :path    "gone.md"
                  :lines   [{:old-start 1 :old-count 3
                             :new-start 0 :new-count 0}]}
                 entry)
              ;; Full-map equality; excludes any extra :diff key.
              "deletion hunk: full old span, zero new span"))))))

(deftest diff-revision-range-renamed-non-clojure-entry-keeps-endpoints-and-lines-succeeds
  ;; A rename plus content edit keeps :from/:to; git diff <sha-a>
  ;; <sha-b> -- <to-path> does not track renames, so :lines covers the
  ;; whole new file (recorded as a task decision).
  (testing "renamed non-Clojure entry reports endpoints plus :lines, no file text"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]}
            (fx/create-renamed-non-clojure-fixture! temp-dir)
            result (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        ;; The similarity score depends on git's detection tuning, so
        ;; it is dissoc'd out; everything else is full-map equality.
        (let [entry ((fx/entries-by-path result) "renamed.md")]
          (is (= {:status :renamed :from "notes.md" :to "renamed.md"
                  :lines  [{:old-start 0 :old-count 0
                            :new-start 1 :new-count 2}]}
                 (dissoc entry :similarity))
              ;; git diff against two endpoints does not track renames,
              ;; so the new path reads as a whole new file: one hunk
              ;; covering every line of the newer revision. Full-map
              ;; equality also excludes any extra :diff key.
              "rename endpoints plus whole-file :lines; no file text"))))))

(deftest diff-revision-range-binary-non-clojure-entry-gives-error-under-lines-succeeds
  ;; A binary change produces "Binary files ... differ" with no hunk
  ;; headers, so line ranges cannot be parsed; the entry gets an error
  ;; under :lines instead of silently reporting no changes. The error
  ;; message embeds the path (like the git-failure and read-failure
  ;; tests below), so full-map equality is the canonical assertion for
  ;; "error under :lines/:diff" in this file: wording drift breaks all
  ;; of them, never some.
  (testing "binary non-Clojure change yields {:error msg} under :lines"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-binary-fixture! temp-dir)
            result                    (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        ;; Single-entry fixture pinned by path so the assertion holds
        ;; regardless of listing order.
        (is (= 1 (count (:files result)))
            "only the binary change appears")
        (let [by-path (fx/entries-by-path result)]
          (is (= {:status :modified :path "bin.dat"
                  :lines  {:error "no hunk headers in diff output for \"bin.dat\""}}
                 (by-path "bin.dat"))
              "binary modification: error under :lines, not empty ranges"))))))

(deftest diff-revision-range-binary-add-non-clojure-entry-gives-error-under-lines-succeeds
  ;; Review follow-up (D22): adding a non-empty binary file prints
  ;; "Binary files ... differ" with no hunk headers, but also carries a
  ;; "new file mode" header. Benign recognition must not treat that as
  ;; an empty-file add/delete; the entry gets an error under :lines,
  ;; matching binary modifications. Verified against real git: the diff
  ;; prints exactly a `diff --git` line, `new file mode`, an index line
  ;; and the binary marker line.
  (testing "binary add yields {:error msg} under :lines"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-binary-add-fixture! temp-dir)
            result                    (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        ;; Single-entry fixture pinned by path so the assertion holds
        ;; regardless of listing order: :lines carries the
        ;; no-hunk-headers error rather than [].
        (is (= 1 (count (:files result)))
            "only the binary add appears")
        (let [by-path (fx/entries-by-path result)]
          (is (= {:status :added :path "bin.dat"
                  :lines  {:error "no hunk headers in diff output for \"bin.dat\""}}
                 (by-path "bin.dat"))
              "binary add: error under :lines, not empty ranges"))))))

(deftest diff-revision-range-status-matrix-acceptance-cases-succeeds
  ;; AC1–AC4 (R1, R4, R5, R6): every read-only assertion over the full
  ;; status-matrix fixture. Nothing in this deftest mutates the repo, so
  ;; all cases share one fixture build and one range call instead of
  ;; rebuilding them per case. AC6 and AC7 make further calls and live
  ;; in their own deftests below.
  (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
    (let [{:keys [repo sha1 sha2]} (fx/create-status-matrix-fixture! temp-dir)
          result                    (structdelta.core/diff-revision-range repo sha1 sha2)
          by-path                   (fx/entries-by-path result)]

      ;; One shared assertion over the immutable result; the AC6/AC7
      ;; deftests below assert their own results separately.
      (fx/assert-success result)

      (testing "AC1: modified .clj :diff equals compare-top-level-forms of both contents"
        ;; Full-map equality against the oracle's output: no extra
        ;; keys can slip in.
        (is (= {:status :modified :path "edit.clj"
                :diff   (structdelta.core/compare-top-level-forms
                         "(def x 1)\n"
                         "(def x 2)\n(def added 'form)\n")}
               (by-path "edit.clj"))
            ":diff must equal the direct compare-top-level-forms result"))

      (testing "AC2: added, deleted, and renamed .clj entries carry one-sided or empty diffs"
        (is (= {:status :added :path "new.clj"
                :diff   {:before  {:namespace nil :ns-analysis :absent}
                         :after   {:namespace nil :ns-analysis :absent}
                         :added   [{:name "fresh" :type :def :doc nil
                                    :location {:start-row 1 :start-col 1
                                               :end-row 1 :end-col 14}
                                    :occurrence nil}]
                         :removed []
                         :updated []}}
               (by-path "new.clj"))
            "added .clj: every form reports :added")
        (is (= {:status :deleted :path "gone.clj"
                :diff   {:before  {:namespace nil :ns-analysis :absent}
                         :after   {:namespace nil :ns-analysis :absent}
                         :added   []
                         :updated []
                         :removed [{:name "gone" :type :def :doc nil
                                    :location {:start-row 1 :start-col 1
                                               :end-row 1 :end-col 14}
                                    :occurrence nil}]}}
               (by-path "gone.clj"))
            "deleted .clj: every form reports :removed")
        ;; Rename with identical content: full-map equality against the
        ;; oracle for :diff, endpoints and similarity pinned literally.
        (let [entry (by-path "dest/moved.clj")]
          (is (= {:status     :renamed
                  :from       "moved.clj"
                  :to         "dest/moved.clj"
                  :similarity 100
                  :diff       (structdelta.core/compare-top-level-forms
                               "(def moved 'content)\n"
                               "(def moved 'content)\n")}
                 entry)
              "content-preserving rename: endpoints kept, no form changes")))

      (testing "AC3: modified .md entry has exactly one hunk record"
        ;; Full-map equality: no :diff key, no text keys can slip in.
        (is (= {:status :modified :path "notes.md"
                :lines  [{:old-start 2 :old-count 1
                          :new-start 2 :new-count 1}]}
               (by-path "notes.md"))
            ":lines only; no text, no forms"))

      (testing "AC4: parse error stays inside the offending entry"
        ;; The overall call succeeds: one bad file does not abort it.
        (let [entry (by-path "bad.clj")]
          ;; Match the stable side marker and that it is an error at
          ;; all, not rewrite-clj's wording (bad.clj is the "after"
          ;; side; its parse failure names the after source).
          (fx/assert-error-matching (:diff entry) #"after: ")
          (is (= :modified (:status entry)))
          (is (= "bad.clj" (:path entry)))))

      (testing "the whole matrix appears in one successful result, sorted"
        ;; Pins the six-entry set so entries-by-path cannot silently
        ;; collapse a duplicate and still satisfy the case assertions.
        (is (= 6 (count (:files result)))
            "all six matrix files present in one result")
        (is (= #{"edit.clj" "new.clj" "gone.clj" "dest/moved.clj"
                 "bad.clj" "notes.md"}
               (set (keys by-path)))
            "exactly the six expected entries, keyed by path")
        ;; R7 stable-order contract: diff-revision-range returns
        ;; entries in the sorted order of changed-files-between
        ;; (:from for renames, :path otherwise). This pins the sorted
        ;; invariant itself, not git's emission order: AC7 only
        ;; compares two runs of the same code, so deterministic but
        ;; unsorted output would pass there. The key comes from
        ;; fx/entry-sort-key (mirroring structdelta.git's entry-key),
        ;; so a violation names the out-of-order entries in the
        ;; failure message.
        (let [listing-keys (map fx/entry-sort-key (:files result))]
          (is (= (sort listing-keys) (vec listing-keys))
              (str ":files carries the sorted listing order; keys: "
                   (vec listing-keys))))))))

(deftest diff-revision-range-tag-and-branch-resolve-like-shas-succeeds
  ;; AC6 (R2), split out of the status-matrix deftest: this case calls
  ;; diff-revision-range again with named refs instead of SHAs, which
  ;; the shared-fixture rationale (read-only assertions over one result)
  ;; does not cover, so it builds its own fixture.
  (testing "AC6: tag on commit 1 and branch at commit 2 give the same result as SHAs"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2 tag branch]} (fx/create-status-matrix-fixture! temp-dir)
            by-sha  (structdelta.core/diff-revision-range repo sha1 sha2)
            by-refs (structdelta.core/diff-revision-range repo tag branch)]

        (fx/assert-success by-sha)
        (fx/assert-success by-refs)
        (is (= (:files by-sha) (:files by-refs))
            "named refs resolve to the same diff as full SHAs")))))

(deftest diff-revision-range-determinism-and-edn-round-trip-succeeds
  ;; AC7, split out of the status-matrix deftest: two calls are compared
  ;; and round-tripped, which is not a read-only assertion over one
  ;; shared result, so it builds its own fixture.
  (testing "AC7: determinism across calls and EDN round-trip"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-status-matrix-fixture! temp-dir)
            result   (structdelta.core/diff-revision-range repo sha1 sha2)
            result-b (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        (fx/assert-success result-b)
        (is (= result result-b)
            "two identical calls produce equal results")
        (is (= result (-> result pr-str edn/read-string))
            "result round-trips through pr-str/edn-read-string unchanged")))))

(deftest diff-revision-range-renamed-clj-with-edits-diff-matches-compare-top-level-forms-succeeds
  ;; Review follow-up (D8, coverage gap G1): a .clj renamed AND edited
  ;; must compare old content under :from against new content under
  ;; :to. The status-matrix rename preserves content, so reading both
  ;; sides via entry-old-path could regress to :to on both sides and
  ;; still pass there; that bug would report every form here as
  ;; removed+added instead of a single addition.
  (testing "rename with an added form: only the added form appears"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-renamed-clj-fixture! temp-dir)
            before "(def keep-me 'content)\n"
            after  "(def keep-me 'content)\n(def extra 'form)\n"
            result (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        (is (= 1 (count (:files result)))
            "only the renamed .clj appears")
        (let [entry ((fx/entries-by-path result) "dest/moved.clj")]
          ;; The similarity score depends on git's detection tuning, so
          ;; it is asserted separately; everything else is full-map.
          (is (integer? (:similarity entry))
              "rename detected with a similarity score")
          (is (= {:status :renamed
                  :from   "moved.clj"
                  :to     "dest/moved.clj"
                  :diff   (structdelta.core/compare-top-level-forms
                           before after)}
                 (dissoc entry :similarity))
              ":diff equals compare-top-level-forms of old vs new content")
          ;; Guard the oracle itself: the wrong-side-read bug would
          ;; give all-removed + all-added, which this diff must not be.
          (is (= 1 (count (:added (:diff entry))))
              "exactly one form added")
          (is (= [] (:removed (:diff entry)))
              "no spurious removal"))))))

(deftest diff-revision-range-checkout-dirs-cleaned-up-after-failed-checkout-succeeds
  ;; AC5 (R3): temp dirs created by the function are removed on both
  ;; success and failure paths, including a failure after at least one
  ;; checkout succeeded. No natural git state makes only the second
  ;; endpoint's checkout fail after listing succeeds, so that failure is
  ;; forced test-only: redef structdelta.git/checkout-revision with a
  ;; counter that deletes the repo directory just before the second
  ;; call - with dir-a already checked out. Production code is not
  ;; modified; this is plan fallback (b).
  (testing "AC5: no stray temp directories remain from a failed call"
    ;; with-isolated-temp-area rebinds create-temp-dir so created dirs
    ;; land in an isolated area outside temp-dir: leftover entries are
    ;; unambiguously leaks, and the outer with-temp-dir teardown cannot
    ;; mask them.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-simple-fixture! temp-dir)]
        ;; *isolated-temp-dir-count* tracks the dir-creation count,
        ;; proving create-temp-dir actually fired.
        (fx/with-isolated-temp-area temp-dir nil
          ;; Successful call: cleanup on the success path.
          (let [ok-result (structdelta.core/diff-revision-range repo sha1 sha2)]
            (fx/assert-success ok-result)
            ;; Fired guard: two checkout dirs were created, so the
            ;; empty-area assertion below cannot pass vacuously if
            ;; production stops using create-temp-dir.
            (is (= 2 @fx/*isolated-temp-dir-count*)
                "the isolated create-temp-dir redef fired for both checkouts")
            (is (= #{} (fx/isolated-temp-area-entries))
                "no stray checkout directories after a successful call"))

          ;; Failed call: the shim lets the first checkout run for real,
          ;; then deletes the repo directory just before the second
          ;; checkout starts. The second checkout fails on its own;
          ;; dir-a is a checked-out temp dir outside the repo, so it
          ;; survives to exercise the finally-block cleanup - exactly
          ;; the R3 path under test. The fired-count guard and the
          ;; no-leak check live in the macro; the error assertion
          ;; lives here because its label is case-specific.
          (fx/with-failed-checkout-sabotage 2 repo
            (let [failed-result (structdelta.core/diff-revision-range repo sha1 sha2)]
              ;; Error wording belongs to structdelta.git's checkout
              ;; contract, so only assert that an error is present.
              (fx/assert-error-present failed-result
                                       "a failed checkout returns an error"))))))))

(deftest diff-revision-range-first-checkout-failure-cleans-up-succeeds
  ;; Review follow-up (fourteenth pass): the sibling AC5 test covers
  ;; only a *second* checkout failure. When the *first* checkout fails,
  ;; the second is never attempted and dir-b stays nil, exercising the
  ;; finally block's nil-tolerance path. The failure is forced by
  ;; deleting the repo directory just before the first checkout; the
  ;; shared fired-count guard pins that no second attempt follows.
  (testing "first-checkout failure: error returned, no leak, no second attempt"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-simple-fixture! temp-dir)]
        ;; Isolated temp area (D13/D17): leftover entries are
        ;; unambiguously leaks. The shim deletes the repo just before
        ;; the first checkout; no second attempt follows, which the
        ;; shared fired-count guard pins (= 1).
        (fx/with-isolated-temp-area temp-dir nil
          (fx/with-failed-checkout-sabotage 1 repo
            (let [failed-result (structdelta.core/diff-revision-range repo sha1 sha2)]
              ;; Error wording belongs to structdelta.git's checkout
              ;; contract, so only assert that an error is present.
              (fx/assert-error-present failed-result
                                       "a failed first checkout returns an error"))))))))

(deftest diff-revision-range-wildcard-and-colon-filenames-are-literal-succeeds
  ;; Review follow-up (D15): the pathspec is passed as :(literal)<path>
  ;; so names with glob metacharacters or a leading ':' are matched
  ;; literally. Without it, git silently treats such paths as globs or
  ;; magic syntax: another file's hunks can merge into one entry, or a
  ;; changed file reports empty ranges.
  (testing "each tricky filename reports exactly its own hunk"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-tricky-names-fixture! temp-dir)
            result (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        ;; Path-keyed lookup plus a count assertion: git's listing order
        ;; is an implementation detail. Entries carry only their own
        ;; changed-line records; without the :(literal) pathspec, an
        ;; unescaped `star*.txt` glob also matches start.txt, so its
        ;; entry merges hunks or reports wrong counts, and a ":..."
        ;; pathspec is mis-parsed as magic syntax and matches nothing.
        (is (= 3 (count (:files result)))
            "all three tricky-named files appear as entries")
        (let [by-path (fx/entries-by-path result)]
          (is (= {:status :modified :path ":colon.txt"
                  :lines  [{:old-start 2 :old-count 1
                            :new-start 2 :new-count 1}]}
                 (by-path ":colon.txt"))
              "':-prefixed name reports only its own hunk")
          (is (= {:status :modified :path "star*.txt"
                  :lines  [{:old-start 2 :old-count 1
                            :new-start 2 :new-count 1}
                           {:old-start 5 :old-count 1
                            :new-start 5 :new-count 1}]}
                 (by-path "star*.txt"))
              "'star*.txt reports its own two hunks, no cross-talk")
          (is (= {:status :modified :path "start.txt"
                  :lines  [{:old-start 1 :old-count 1
                            :new-start 1 :new-count 1}]}
                 (by-path "start.txt"))
              "glob-sibling start.txt reports only its own hunk"))))))

(deftest diff-revision-range-mode-only-change-reports-empty-lines-succeeds
  ;; Review follow-up (D16): a pure mode change (chmod, no content
  ;; change) changes no lines and reports {:lines []}, not an error.
  ;; It was previously conflated with binary changes under the
  ;; no-hunk-header guard.
  (testing "chmod-only non-Clojure entry yields empty :lines, no error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-mode-change-fixture! temp-dir)
            result (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        ;; Canonical idiom: count guard plus path-keyed full-map lookup.
        (is (= 1 (count (:files result)))
            "exactly one entry")
        (let [by-path (fx/entries-by-path result)]
          (is (= {:status :modified :path "notes.md" :lines []}
                 (by-path "notes.md"))
              "mode-only change: modified entry with no line ranges"))))))

(deftest diff-revision-range-second-temp-dir-creation-failure-does-not-leak-succeeds
  ;; Review follow-up (D17): both create-temp-dir calls live inside the
  ;; try. If the second creation throws, the first directory must still
  ;; be cleaned up. The IO error is unexpected and outside R6's
  ;; expected-failure scope, so propagation is acceptable; the
  ;; guarantee under test is that no checkout directory leaks.
  (testing "failed second temp-dir creation leaves the first cleaned up"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-simple-fixture! temp-dir)]
        ;; Same isolated-temp-area mechanism as AC5 (D13); the
        ;; before-create hook forces the second creation to throw.
        ;; Match the forced ex-info specifically: an unrelated bug
        ;; throwing would not satisfy thrown-with-msg?.
        (fx/with-isolated-temp-area temp-dir
          #(when (= 2 %) (throw (ex-info "forced temp-dir failure" {})))
          (is (thrown-with-msg? clojure.lang.ExceptionInfo
                                #"forced temp-dir failure"
                                (structdelta.core/diff-revision-range
                                 repo sha1 sha2))
              "unexpected IO failure propagates")
          (is (= #{} (fx/isolated-temp-area-entries))
              "no stray checkout directories when the second creation fails"))))))

(deftest diff-revision-range-git-diff-failure-gives-error-under-lines-succeeds
  ;; Review follow-up (coverage gap G2): a non-zero exit from the per
  ;; file `git diff` must surface as {:error msg} under :lines while
  ;; the overall call still succeeds. No natural git state fails only
  ;; that invocation, so fx/with-git-diff-shim rebinds
  ;; babashka.process/shell around a handler for matched calls; every
  ;; other shell call (listing, checkouts) passes through to the real
  ;; var. The shim's predicate matches by content (git + "diff"), not
  ;; argument position, so a changed call shape cannot mis-match.
  (testing "forced git-diff failure stays inside the entry"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-mode-change-fixture! temp-dir)]
        (fx/with-git-diff-shim
          ;; Handler receives the call's opts map; return value is the
          ;; forced failure result.
          (fn [_opts] {:exit 128 :out "" :err "forced git diff failure\n"})
          (let [result (structdelta.core/diff-revision-range repo sha1 sha2)]

            ;; The shim must actually have fired: a content-match
            ;; regression that stops matching any call would otherwise
            ;; fail downstream as an ambiguous "expected error, got
            ;; success".
            (is (pos? @fx/*git-diff-shim-fired*)
                "the forced git-diff failure shim matched at least one shell call")

            ;; The overall call succeeds: the failure is isolated.
            (fx/assert-success result)
            ;; Canonical idiom: count guard plus path-keyed full-map
            ;; lookup: one entry whose :lines carries an error naming
            ;; the path and quoting the forced stderr.
            (is (= 1 (count (:files result)))
                "exactly one entry")
            (let [by-path (fx/entries-by-path result)]
              (is (= {:status :modified :path "notes.md"
                      :lines  {:error "git diff failed for \"notes.md\": forced git diff failure"}}
                     (by-path "notes.md"))
                  "{:error ...} under :lines; overall call succeeds"))))))))

(deftest diff-revision-range-git-diff-runs-in-c-locale-succeeds
  ;; Review follow-up (D24): output classification keys on English git
  ;; wording ("new file mode", "Binary files ... differ"), so the per
  ;; file `git diff` must run under a forced C locale. Setting a
  ;; translated locale on the host is not reproducible across machines,
  ;; so this pins the guard directly: fx/with-git-diff-shim records the
  ;; opts of every git diff invocation and the test asserts the env map
  ;; carries LC_ALL=C and LC_MESSAGES=C. The handler passes through to
  ;; the real var, so behaviour is unchanged.
  (testing "git diff invocations carry the C locale in their env"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-binary-add-fixture! temp-dir)]
        ;; The shim records each matched call's opts map; the nil handler
        ;; makes it record-only, so every call still runs for real and
        ;; behaviour is unchanged. An under-matching shim surfaces via
        ;; the seq guard below, not as opaque nils.
        (fx/with-git-diff-shim
          nil
          (let [result (structdelta.core/diff-revision-range repo sha1 sha2)]
            (is (seq @fx/*git-diff-shim-calls*)
                "the locale-capturing shim matched at least one git diff call")
            (fx/assert-success result)
            (doseq [{:keys [opts]} @fx/*git-diff-shim-calls*]
              (is (= "C" (get-in opts [:env "LC_ALL"]))
                  "git diff runs with LC_ALL=C so its wording is English")
              (is (= "C" (get-in opts [:env "LC_MESSAGES"]))
                  "git diff runs with LC_MESSAGES=C as a belt-and-braces locale guard"))))))))

(deftest diff-revision-range-clojure-read-failure-gives-error-under-diff-succeeds
  ;; Review follow-up (coverage gap G2): R6's per-file exception guard
  ;; for the Clojure path is otherwise tested only via parse errors,
  ;; which take a different branch of compare-top-level-forms. A throw
  ;; from read-checkout-source must become {:error msg} under :diff in
  ;; that entry alone; the overall call still succeeds. Uses a .clj
  ;; fixture: empirical finding (D19) — rebinding read-checkout-source
  ;; only intercepts calls made during the Clojure analysis branch.
  (testing "forced per-file read throw stays inside the entry"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]}
            (fx/create-edited-clj-fixture! temp-dir)]
        ;; Every checkout read throws: both sides of the only entry.
        ;; All other code runs for real; only the source read is
        ;; forced, exercising analyse-clojure-entry's catch branch.
        (with-redefs [structdelta.core/read-checkout-source
                      (fn [_root _path]
                        (throw (ex-info "forced read failure" {})))]
          (let [result (structdelta.core/diff-revision-range repo sha1 sha2)]
            ;; The overall call succeeds: one bad file does not abort.
            (fx/assert-success result)
            ;; Canonical idiom: count guard plus path-keyed full-map
            ;; lookup: entry present, status/path intact, and the
            ;; guarded error under :diff naming the throw. The exact
            ;; map pins :status and :path untouched by the error.
            (is (= 1 (count (:files result)))
                "exactly one entry")
            (let [by-path (fx/entries-by-path result)]
              (is (= {:status :modified
                      :path   "edit.clj"
                      :diff   {:error "forced read failure"}}
                     (by-path "edit.clj"))
                  "guarded error under :diff; status/path intact"))))))))

(deftest diff-revision-range-empty-file-add-and-delete-report-empty-lines-succeeds
  ;; Review follow-up (third review, robustness): adding or deleting an
  ;; *empty* file prints "new file mode"/"deleted file mode" against an
  ;; empty blob with no hunk headers. A zero-line change alters no
  ;; ranges, so both entries must report {:lines []}, not the D10
  ;; no-hunk-header error (which is reserved for output that genuinely
  ;; cannot yield ranges, e.g. binary changes).
  (testing "added-empty and deleted-empty entries yield empty :lines"
    ;; One fixture per case: a commit holding both an added and a
    ;; deleted empty file lets git pair the two identical empty blobs as
    ;; a rename, hiding the individual add/delete diffs under test.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      ;; Each case gets its own repo root: building both at the same
      ;; path would re-init on top of the first case's committed
      ;; history and index, so case 2 would not start from a clean base.
      (doseq [[op file-name expected-status]
              [[:add    "new-empty.txt" :added]
               [:delete "gone-empty.txt" :deleted]]
              :let [case-dir (str temp-dir "/" (name op))]]
        (testing (str "empty " (if (= op :add) "add" "delete") " file")
          (let [{:keys [repo sha1 sha2]}
                (fx/create-empty-file-fixture! case-dir op file-name)
                result (structdelta.core/diff-revision-range repo sha1 sha2)]

            (fx/assert-success result)
            ;; Path-keyed lookup plus a count assertion: ordering is an
            ;; implementation detail, so positions are not asserted.
            (is (= 2 (count (:files result)))
                "only the empty-blob change and keep.txt appear")
            (let [by-path (fx/entries-by-path result)]
              (is (= {:status expected-status :path file-name :lines []}
                     (by-path file-name))
                  "empty-blob add/delete reports no ranges and no error"))))))))

(deftest diff-revision-range-cljs-and-cljc-entries-get-structural-diff-succeeds
  ;; Review follow-up (R4 dispatch): every Clojure-side test used a
  ;; .clj file, so narrowing clojure-extensions to #{"clj"} or
  ;; mis-dispatching .cljc/.cljs to the line-range branch would pass
  ;; the suite. One entry each pins both extensions on the structural
  ;; :diff path: :diff present (compare-top-level-forms result), no
  ;; :lines key.
  (testing ".cljs and .cljc edits dispatch to structural :diff"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-cljs-cljc-fixture! temp-dir)
            result                    (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        ;; Path-keyed lookup: both entries carry exactly the listing
        ;; keys plus a structural :diff matching
        ;; compare-top-level-forms; no :lines anywhere. Listing order
        ;; is an implementation detail, so positions are not asserted.
        (is (= 2 (count (:files result)))
            "both extension entries appear")
        (let [by-path (fx/entries-by-path result)]
          (is (= {:status :modified :path "app.cljs"
                  :diff   (structdelta.core/compare-top-level-forms
                           "(defn widget [] :old)\n"
                           "(defn widget [] :old)\n(def extra 'added)\n")}
                 (by-path "app.cljs"))
              ".cljs dispatches to structural :diff")
          (is (= {:status :modified :path "shared.cljc"
                  :diff   (structdelta.core/compare-top-level-forms
                           "(def shared 'before)\n"
                           "(def shared 'after)\n")}
                 (by-path "shared.cljc"))
              ".cljc dispatches to structural :diff"))))))

(deftest diff-revision-range-non-string-repo-path-gives-error-succeeds
  (testing "a non-string repo-path returns a not-a-repo error, never throws"
    ;; repo-root returns nil for non-string input, so
    ;; diff-revision-range surfaces the standard not-a-repo error.
    (let [result (structdelta.core/diff-revision-range :foo "a" "b")]
      (fx/assert-error-present result)
      (is (= {:error ":foo: not a git repository"} result)
          "the standard not-a-repo error names the path"))))

(deftest diff-revision-range-success-carries-revisions-succeeds
  ;; Task 010 D2/D2a, AC8: a successful result carries :revisions with
  ;; per-side {:sha :ref}; :ref records the input token verbatim in all
  ;; cases (TD-10), including raw-SHA inputs.
  ;; Each case builds its fixture in its own fresh temp dir: the
  ;; changed-files fixture renames into a kept/ subdirectory, so two
  ;; fixtures must never share one parent directory.
  (testing "ref-style endpoints record verbatim refs"
    (fs/with-temp-dir [td {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! (str td))
            via-refs (structdelta.core/diff-revision-range repo "HEAD~1" sha2)]
        (fx/assert-success via-refs)
        (is (= {:before {:side :commit :sha sha1 :ref "HEAD~1"}
                :after  {:side :commit :sha sha2 :ref sha2}}
               (:revisions via-refs))
            "refs recorded verbatim next to resolved SHAs")))))

(deftest diff-revision-range-success-carries-raw-sha-refs-succeeds
  ;; Raw-SHA inputs are still verbatim: no SHA-vs-ref classification.
  (testing "raw SHA endpoints record their own tokens"
    (fs/with-temp-dir [td {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! (str td))
            via-shas (structdelta.core/diff-revision-range repo sha1 sha2)]
        (fx/assert-success via-shas)
        (is (= {:before {:side :commit :sha sha1 :ref sha1}
                :after  {:side :commit :sha sha2 :ref sha2}}
               (:revisions via-shas))
            "raw SHA inputs recorded verbatim")))))

(deftest diff-revision-range-error-results-carry-no-revisions-succeeds
  ;; AC8 boundary: :error results are unchanged, with no :revisions.
  (testing "an unresolvable endpoint yields an error with no :revisions key"
    (fs/with-temp-dir [td {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1]} (fx/create-changed-files-fixture! (str td))
            via-error (structdelta.core/diff-revision-range repo sha1 "no-such-ref")]
        (fx/assert-error-present via-error "bad second endpoint")
        (is (not (contains? via-error :revisions))
            ":error results are unchanged, with no :revisions key")))))

;; ---------------------------------------------------------------------
;; Task 014: structdelta.core/diff tests for non-commit comparison kinds
;; ---------------------------------------------------------------------

(deftest diff-index-vs-worktree-reports-unstaged-changes
  (testing "diff with :index-vs-worktree reports unstaged edits"
    (fs/with-temp-dir [td {:prefix "structdelta-core-test"}]
      (let [{:keys [repo]} (fx/create-simple-fixture! td)
            _   (fx/write-file! repo "file.txt" "changed in worktree\n")
            result (structdelta.core/diff repo {:kind :index-vs-worktree})]
        (fx/assert-success result)
        (is (= [{:status :modified :path "file.txt"}]
               (map #(select-keys % [:status :path]) (:files result))))
        (is (= {:side :index} (:before (:revisions result))))
        (is (= {:side :worktree} (:after (:revisions result))))))))

(deftest diff-index-vs-worktree-clean-is-empty
  (testing "diff with :index-vs-worktree on a clean tree yields no files"
    (fs/with-temp-dir [td {:prefix "structdelta-core-test"}]
      (let [{:keys [repo]} (fx/create-simple-fixture! td)
            result (structdelta.core/diff repo {:kind :index-vs-worktree})]
        (fx/assert-success result)
        (is (= [] (:files result)))))))

(deftest diff-commit-vs-worktree-reports-changes
  (testing "diff with :commit-vs-worktree reports committed vs on-disk"
    (fs/with-temp-dir [td {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1]} (fx/create-clj-change-fixture! td)
            ;; Working tree is at sha2; compare against sha1.
            resolved (structdelta.git/resolve-revision repo sha1)
            result   (structdelta.core/diff
                      repo {:kind :commit-vs-worktree
                            :base sha1
                            :resolved-sha (:sha resolved)})]
        (fx/assert-success result)
        (is (= 2 (count (:files result))))
        (is (= :commit (:side (:before (:revisions result)))))
        (is (= :worktree (:side (:after (:revisions result)))))))))

(deftest diff-index-vs-head-succeeds
  (testing "diff with :index-vs-head reports staged changes"
    (fs/with-temp-dir [td {:prefix "structdelta-core-test"}]
      (let [{:keys [repo]} (fx/create-simple-fixture! td)
            _   (fx/write-file! repo "file.txt" "staged\n")
            _   (fx/run-git! repo "add" "file.txt")
            result (structdelta.core/diff repo {:kind :index-vs-head})]
        (fx/assert-success result)
        (is (= 1 (count (:files result))))
        (is (= :commit (:side (:before (:revisions result)))))
        (is (= :index (:side (:after (:revisions result)))))))))

(deftest diff-index-vs-head-clojure-staged-add-reports-added
  ;; BL-01: a staged Clojure addition reports in :added, not :removed.
  (fs/with-temp-dir [td {:prefix "structdelta-core-test"}]
    (let [{:keys [repo]} (fx/create-clj-change-fixture! td)
          ;; Stage a new Clojure file with a new form.
          _   (fx/write-file! repo "new.clj" "(def added-form 1)\n")
          _   (fx/run-git! repo "add" "new.clj")
          result (structdelta.core/diff repo {:kind :index-vs-head})]
      (fx/assert-success result)
      ;; The staged file should report the new form as :added.
      (let [file-entry (first (filter #(= "new.clj" (:path %))
                                      (:files result)))]
        (is (some? file-entry) "staged file appears in diff")
        (let [diff (:diff file-entry)]
          (is (seq (:added diff))
              "staged addition appears in :added, not :removed")
          (is (empty? (:removed diff))
              "no forms reported as removed"))))))

(deftest diff-index-vs-head-clojure-staged-delete-reports-removed
  ;; BL-01: a staged Clojure deletion reports all forms in :removed.
  (fs/with-temp-dir [td {:prefix "structdelta-core-test"}]
    (let [{:keys [repo]} (fx/create-clj-change-fixture! td)
          _   (fx/run-git! repo "rm" "-q" "src.clj")
          result (structdelta.core/diff repo {:kind :index-vs-head})]
      (fx/assert-success result)
      (let [file-entry (first (filter #(= "src.clj" (:path %))
                                      (:files result)))]
        (is (some? file-entry) "deleted file appears in diff")
        (let [diff (:diff file-entry)]
          (is (seq (:removed diff))
              "staged deletion reports forms in :removed")
          (is (empty? (:added diff))
              "no forms reported as added"))))))

(deftest diff-index-vs-commit-succeeds
  (testing "diff with :index-vs-commit reports staged vs a revision"
    (fs/with-temp-dir [td {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! td)
            ;; Stage a change.
            _   (fx/write-file! repo "file.txt" "new staged\n")
            _   (fx/run-git! repo "add" "file.txt")
            resolved (structdelta.git/resolve-revision repo sha1)
            result   (structdelta.core/diff
                      repo {:kind :index-vs-commit
                            :base sha1
                            :resolved-sha (:sha resolved)})]
        (fx/assert-success result)
        (is (= 1 (count (:files result))))
        (is (= :commit (:side (:before (:revisions result)))))
        (is (= :index (:side (:after (:revisions result)))))))))
