(ns structdelta.core-test
  (:require
   [babashka.fs :as fs]
   [clojure.edn :as edn]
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

(deftest changed-files-between-delegates-to-git-query-succeeds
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

(deftest changed-files-between-abbreviated-sha-gives-error
  (testing "AC2: abbreviated SHA error passes through unchanged"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            result                    (structdelta.core/changed-files-between
                                       repo (subs sha1 0 7) sha2)]

        (fx/assert-error-matching result
                                  #"abbreviated commit SHAs are not accepted")))))

(deftest changed-files-between-non-repo-dir-gives-error
  (testing "AC3: non-repository directory returns {:error ...}, no throw"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [non-repo (str temp-dir "/not-a-repo")
            _        (fs/create-dirs non-repo)
            result   (structdelta.core/changed-files-between
                      non-repo "abc" "def")]

        (fx/assert-error-matching result #"not a git repository")))))

(deftest changed-files-between-unknown-revision-gives-error
  (testing "AC3: unknown revision in either argument returns {:error ...}"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1]} (fx/create-changed-files-fixture! temp-dir)]

        (fx/assert-error-matching
         (structdelta.core/changed-files-between repo sha1 "no-such-ref")
         #"revision not found")
        (fx/assert-error-matching
         (structdelta.core/changed-files-between repo "no-such-ref" sha1)
         #"revision not found")))))

(defn- create-clj-change-fixture!
  "Create a git repo in dir with two commits for diff-revision-range
  tests. Returns {:repo path :sha1 s :sha2 s}.

  Commit 1 contains src.clj ('(def x 1)') and README.md.
  Commit 2 edits src.clj ('(def x 1)' -> '(def x 2)' plus a new
  '(def y 3)') and adds notes.txt (non-Clojure)."
  [dir]
  (let [repo-dir (fx/init-repo! (str dir "/repo"))]
    (fx/write-file! repo-dir "src.clj" "(def x 1)\n")
    (fx/write-file! repo-dir "README.md" "# readme\n")
    (fx/run-git! repo-dir "add" ".")
    (fx/run-git! repo-dir "commit" "-q" "-m" "first commit")
    (let [sha1 (fx/run-git! repo-dir "rev-parse" "HEAD")]
      (fx/write-file! repo-dir "src.clj" "(def x 2)\n(def y 3)\n")
      (fx/write-file! repo-dir "notes.txt" "note\n")
      (fx/run-git! repo-dir "add" ".")
      (fx/run-git! repo-dir "commit" "-q" "-m" "second commit")
      (let [sha2 (fx/run-git! repo-dir "rev-parse" "HEAD")]
        {:repo repo-dir :sha1 sha1 :sha2 sha2}))))

(deftest diff-revision-range-unknown-revision-gives-listing-error
  (testing "listing error passes through unchanged from changed-files-between"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha2]} (fx/create-changed-files-fixture! temp-dir)
            via-range  (structdelta.core/diff-revision-range repo "no-such-ref" sha2)
            via-listing (structdelta.core/changed-files-between repo "no-such-ref" sha2)]

        (fx/assert-error-matching via-range #"revision not found")
        (is (= via-listing via-range))))))

(deftest diff-revision-range-empty-range-gives-no-files
  (testing "same revision twice yields {:files []}"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1]} (fx/create-changed-files-fixture! temp-dir)]

        (is (= {:files []}
               (structdelta.core/diff-revision-range repo sha1 sha1)))))))

(deftest diff-revision-range-edited-clojure-file-gives-diff
  (testing "the entry's :diff equals compare-top-level-forms of the file contents"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (create-clj-change-fixture! temp-dir)
            result (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        (let [clj-entry (first (filter #(= "src.clj" (:path %))
                                       (:files result)))]
          (is clj-entry "expected an entry for src.clj")
          (is (= {:status :modified :path "src.clj"
                  :diff    {:added   ['(def x 2) '(def y 3)]
                            :removed ['(def x 1)]}}
                 clj-entry)))))))

(deftest diff-revision-range-non-clojure-entry-passes-through-unchanged
  (testing "non-Clojure entries pass through unchanged: no :diff, no :lines"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (create-clj-change-fixture! temp-dir)
            result                    (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        (let [txt-entry (first (filter #(= "notes.txt" (:path %))
                                       (:files result)))]
          (is txt-entry "expected an entry for notes.txt")
          (is (= {:status :added :path "notes.txt"} txt-entry)))))))

(deftest diff-revision-range-deleted-clojure-file-gives-all-removed-diff
  (testing "a file deleted in revision B reads as empty string on that side, so its forms all report :removed"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [repo (fx/init-repo! (str temp-dir "/repo"))]
        (fx/write-file! repo "gone.clj" "(def x 1)\n")
        (fx/run-git! repo "add" ".")
        (fx/run-git! repo "commit" "-q" "-m" "first commit")
        (let [sha1 (fx/run-git! repo "rev-parse" "HEAD")]
          (fx/run-git! repo "rm" "-q" "gone.clj")
          (fx/write-file! repo "keep.txt" "still here\n")
          (fx/run-git! repo "add" ".")
          (fx/run-git! repo "commit" "-q" "-m" "second commit")
          (let [sha2   (fx/run-git! repo "rev-parse" "HEAD")
                result (structdelta.core/diff-revision-range repo sha1 sha2)]

            (fx/assert-success result)
            (let [entry (first (filter #(= "gone.clj" (:path %))
                                       (:files result)))]
              (is entry "expected an entry for gone.clj")
              (is (= {:status  :deleted
                      :path    "gone.clj"
                      :diff    {:added [] :removed ['(def x 1)]}}
                     entry)))))))))
