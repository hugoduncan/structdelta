(ns structdelta.core-test
  (:require
   [clojure.edn :as edn]
   [clojure.test :refer [deftest is testing]]
   [structdelta.core]))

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
    (is (= ['(defn foo [] 1) '(def bar 2)]
           (#'structdelta.core/top-level-forms
            (#'structdelta.core/parse-root
             "\n;; leading comment\n(defn foo [] 1)\n\n#_ignored\n(def bar 2)\n;; trailing\n"))))))

(deftest compare-identical-source-no-changes
  (is (= {:added [] :removed []}
         (structdelta.core/compare-top-level-forms
          "(defn foo [] 1)\n(defn bar [] 2)"
          "(defn foo [] 1)\n(defn bar [] 2)"))))

(deftest compare-whitespace-changes-no-changes
  (is (= {:added [] :removed []}
         (structdelta.core/compare-top-level-forms
          "(defn foo [] 1)"
          "\n\n  (defn   foo []\n  1)  \n"))))

(deftest compare-comment-changes-no-changes
  (is (= {:added [] :removed []}
         (structdelta.core/compare-top-level-forms
          ";; before comment\n(defn foo [] 1)"
          "(defn foo [] 1)\n;; after comment\n"))))

(deftest compare-added-form
  (is (= {:added ['(def baz 3)] :removed []}
         (structdelta.core/compare-top-level-forms
          "(def foo 1)"
          "(def foo 1)\n(def baz 3)"))))

(deftest compare-removed-form
  (is (= {:added [] :removed ['(def foo 1)]}
         (structdelta.core/compare-top-level-forms
          "(def foo 1)\n(def bar 2)"
          "(def bar 2)"))))

(deftest compare-modified-form-is-removal-plus-addition
  (is (= {:added ['(defn foo [] 3)]
          :removed ['(defn foo [] 1)]}
         (structdelta.core/compare-top-level-forms
          "(defn foo [] 1)"
          "(defn foo [] 3)"))))

(deftest compare-duplicate-form-added-once
  (is (= {:added ['(def x 1)] :removed []}
         (structdelta.core/compare-top-level-forms
          "(def x 1)"
          "(def x 1)\n(def x 1)"))))

(deftest compare-empty-source-valid
  (testing "empty vs empty"
    (is (= {:added [] :removed []}
           (structdelta.core/compare-top-level-forms "" ""))))
  (testing "empty vs non-empty"
    (is (= {:added ['(def x 1)] :removed []}
           (structdelta.core/compare-top-level-forms "" "(def x 1)"))))
  (testing "non-empty vs empty"
    (is (= {:added [] :removed ['(def x 1)]}
           (structdelta.core/compare-top-level-forms "(def x 1)" "")))))

(deftest compare-invalid-source-reports-error
  (testing "invalid before names before"
    (let [r (structdelta.core/compare-top-level-forms "(def x" "(def y 1)")]
      (is (find r :error))
      (is (re-find #"before" (:error r)))))
  (testing "invalid after names after"
    (let [r (structdelta.core/compare-top-level-forms "(def x 1)" "(def y")]
      (is (find r :error))
      (is (re-find #"after" (:error r)))))
  (testing "both invalid reports before only"
    (let [r (structdelta.core/compare-top-level-forms "(bad (" "(also bad)")]
      (is (find r :error))
      (is (re-find #"before" (:error r))))))

(deftest compare-no-evaluation-of-reader-constructs
  (testing "tagged literal and reader conditional parse without evaluation"
    (let [r (structdelta.core/compare-top-level-forms
             "#foo {:x 1}\n#?(:clj 1 :cljs 2)"
             "#foo {:x 1}\n#?(:clj 1 :cljs 2)\n(def y 2)")]
      (is (find r :added))
      (is (= ['(def y 2)] (:added r))))))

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
      (is (= {:added [] :removed []} r)))))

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
    (let [src "(defn foo [] #(inc %))"]
      (is (= {:added [] :removed []}
             (structdelta.core/compare-top-level-forms src src)))))
  (testing "nested anonymous functions are deterministic"
    (let [src "(defn foo [] (map #(inc %) [1 2 3]))"]
      (is (= {:added [] :removed []}
             (structdelta.core/compare-top-level-forms src src)))))
  (testing "anonymous function in vector is deterministic"
    (let [src "[#(inc %) #(dec %)]"]
      (is (= {:added [] :removed []}
             (structdelta.core/compare-top-level-forms src src)))))
  (testing "anonymous function in map is deterministic"
    (let [src "{:f #(inc %)}"]
      (is (= {:added [] :removed []}
             (structdelta.core/compare-top-level-forms src src)))))
  (testing "changed anonymous function reports addition and removal"
    (let [r (structdelta.core/compare-top-level-forms
             "(defn foo [] #(inc %))"
             "(defn foo [] #(dec %))")]
      (is (= 1 (count (:added r))))
      (is (= 1 (count (:removed r)))))))

(deftest compare-nested-reader-discarded-forms
  (testing "reader-discarded form inside a list is ignored"
    (is (= {:added [] :removed []}
           (structdelta.core/compare-top-level-forms
            "(+ 1 #_2 3)"
            "(+ 1 #_2 3)"))))
  (testing "reader-discarded form inside a vector is ignored"
    (is (= {:added [] :removed []}
           (structdelta.core/compare-top-level-forms
            "[1 #_2 3]"
            "[1 #_2 3]"))))
  (testing "reader-discarded form inside a map key is ignored"
    (is (= {:added [] :removed []}
           (structdelta.core/compare-top-level-forms
            "{(fn [] #_2 %) :a}"
            "{(fn [] #_2 %) :a}"))))
  (testing "reader-discarded form does not affect structural equality"
    ;; "(+ 1 #_2 3)" and "(+ 1 3)" should compare equal since #_ is discarded
    (is (= {:added [] :removed []}
           (structdelta.core/compare-top-level-forms
            "(+ 1 #_2 3)"
            "(+ 1 3)")))))

(deftest compare-syntax-quote-does-not-collide-with-quote
  (testing "syntax-quote `(a b) differs from quote '(a b)"
    (let [r (structdelta.core/compare-top-level-forms
             "`(a b)"
             "'(a b)")]
      ;; They should be different forms, so one removal and one addition
      (is (= 1 (count (:removed r))))
      (is (= 1 (count (:added r))))))
  (testing "identical syntax-quote reports no changes"
    (let [src "`(a b)"]
      (is (= {:added [] :removed []}
             (structdelta.core/compare-top-level-forms src src)))))
  (testing "syntax-quote with anonymous function is deterministic"
    (let [src "`(#(inc %))"]
      (is (= {:added [] :removed []}
             (structdelta.core/compare-top-level-forms src src))))))

(deftest compare-eval-does-not-collide-with-user-code
  (testing "#=(+ 1 2) differs from (eval (quote (+ 1 2)))"
    (let [r (structdelta.core/compare-top-level-forms
             "#=(+ 1 2)"
             "(eval (quote (+ 1 2)))")]
      ;; They should be different forms, so one removal and one addition
      (is (= 1 (count (:removed r))))
      (is (= 1 (count (:added r))))))
  (testing "identical eval reports no changes"
    (let [src "#=(+ 1 2)"]
      (is (= {:added [] :removed []}
             (structdelta.core/compare-top-level-forms src src))))))

(deftest compare-odd-map-does-not-throw
  (testing "odd-length map is handled without exception"
    (is (= {:added [] :removed []}
           (structdelta.core/compare-top-level-forms
            "{:a 1 :b}"
            "{:a 1 :b}"))))
  (testing "odd-length map detects changes correctly"
    (let [r (structdelta.core/compare-top-level-forms
             "{:a 1 :b}"
             "{:a 1 :b :c}")]
      (is (= 1 (count (:added r))))
      (is (= 1 (count (:removed r)))))))
