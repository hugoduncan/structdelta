(ns structdelta.core-test
  (:require
   [babashka.fs :as fs]
   [babashka.process]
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

(deftest diff-revision-range-added-non-clojure-entry-has-single-line-hunk
  ;; An added non-Clojure file reports one changed range covering all
  ;; its lines; no text or forms ever appear in the entry.
  (testing "non-Clojure entries get :lines with hunk records, not :diff"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (create-clj-change-fixture! temp-dir)
            result                    (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        (let [txt-entry (first (filter #(= "notes.txt" (:path %))
                                       (:files result)))]
          (is txt-entry "expected an entry for notes.txt")
          (is (= {:status :added :path "notes.txt"
                  :lines [{:old-start 0 :old-count 0
                           :new-start 1 :new-count 1}]}
                 txt-entry)))))))

(defn- create-non-clojure-modification-fixture!
  ;; A repo with one non-Clojure modification and one Clojure edit, so
  ;; line-range expectations cannot be confused by another file's hunks.
  "Create a git repo in dir with two commits for diff-revision-range
  tests. Returns {:repo path :sha1 s :sha2 s}.

  Commit 1 contains notes.md (l1..l5) and src.clj ('(def x 1)').
  Commit 2 edits notes.md line 2 only (l2 -> L2, plus a pure
  single-line insertion after l3 whose omitted count is the default
  1), and src.clj ('(def x 1)' -> '(def x 2)') so the range also has
  a Clojure entry."
  [dir]
  (let [repo-dir (fx/init-repo! (str dir "/repo"))]
    (fx/write-file! repo-dir "notes.md" "l1\nl2\nl3\nl4\nl5\n")
    (fx/write-file! repo-dir "src.clj" "(def x 1)\n")
    (fx/run-git! repo-dir "add" ".")
    (fx/run-git! repo-dir "commit" "-q" "-m" "first commit")
    (let [sha1 (fx/run-git! repo-dir "rev-parse" "HEAD")]
      (fx/write-file! repo-dir "notes.md" "l1\nL2\nl3\nnew\nl4\nl5\n")
      (fx/write-file! repo-dir "src.clj" "(def x 2)\n")
      (fx/run-git! repo-dir "add" ".")
      (fx/run-git! repo-dir "commit" "-q" "-m" "second commit")
      (let [sha2 (fx/run-git! repo-dir "rev-parse" "HEAD")]
        {:repo repo-dir :sha1 sha1 :sha2 sha2}))))

(deftest diff-revision-range-modified-non-clojure-entry-has-hunk-headers-only
  ;; git diff -U0 gives exact hunk headers; the entry reports them and
  ;; never the file text or a :diff. The insertion hunk shows an omitted
  ;; count defaulting to 1.
  (testing "non-Clojure modification yields :status :modified with precise :lines"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]}
            (create-non-clojure-modification-fixture! temp-dir)
            result (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        ;; Full-map equality: the entries must carry exactly these
        ;; keys, so no file text or stray :diff can slip through.
        (is (= [{:status :modified :path "notes.md"
                 :lines  [{:old-start 2 :old-count 1
                           :new-start 2 :new-count 1}
                          {:old-start 3 :old-count 0
                           :new-start 4 :new-count 1}]}
                {:status :modified :path "src.clj"
                 :diff   {:added   ['(def x 2)]
                          :removed ['(def x 1)]}}]
               (:files result))
            "exact entries: no file text, no :diff on the non-Clojure entry")))))

(deftest diff-revision-range-deleted-non-clojure-entry-has-empty-new-count
  ;; A deleted file's only hunk has new-start 0 and zero counts.
  (testing "deletion yields one :lines record with :new-start 0 :new-count 0"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [repo (fx/init-repo! (str temp-dir "/repo"))]
        (fx/write-file! repo "gone.md" "x\ny\nz\n")
        (fx/run-git! repo "add" ".")
        (fx/run-git! repo "commit" "-q" "-m" "first commit")
        (let [sha1 (fx/run-git! repo "rev-parse" "HEAD")]
          (fx/run-git! repo "rm" "-q" "gone.md")
          (fx/run-git! repo "commit" "-q" "-m" "second commit")
          (let [sha2   (fx/run-git! repo "rev-parse" "HEAD")
                result (structdelta.core/diff-revision-range repo sha1 sha2)]

            (fx/assert-success result)
            (let [entry (first (:files result))]
              (is (= {:status  :deleted
                      :path    "gone.md"
                      :lines   [{:old-start 1 :old-count 3
                                 :new-start 0 :new-count 0}]}
                     entry)
                  "deletion hunk: full old span, zero new span")
              (is (not (contains? entry :diff))
                  "no :diff on a non-Clojure entry"))))))))

(deftest diff-revision-range-renamed-non-clojure-entry-keeps-endpoints-and-lines
  ;; A rename plus content edit keeps :from/:to; git diff <sha-a>
  ;; <sha-b> -- <to-path> does not track renames, so :lines covers the
  ;; whole new file (recorded as a task decision).
  (testing "renamed non-Clojure entry reports endpoints plus :lines, no file text"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [repo (fx/init-repo! (str temp-dir "/repo"))]
        (fx/write-file! repo "notes.md" "l1\n")
        (fx/run-git! repo "add" ".")
        (fx/run-git! repo "commit" "-q" "-m" "first commit")
        (let [sha1 (fx/run-git! repo "rev-parse" "HEAD")]
          (fx/run-git! repo "mv" "notes.md" "renamed.md")
          (fx/write-file! repo "renamed.md" "l1\nL2\n")
          (fx/run-git! repo "add" ".")
          (fx/run-git! repo "commit" "-q" "-m" "second commit")
          (let [sha2   (fx/run-git! repo "rev-parse" "HEAD")
                result (structdelta.core/diff-revision-range repo sha1 sha2)]

            (fx/assert-success result)
            (is (= 1 (count (:files result)))
                "rename detection gives one entry, not delete+add")
            (let [entry (first (:files result))]
              (is (= {:status :renamed :from "notes.md" :to "renamed.md"}
                     (select-keys entry [:status :from :to]))
                  "rename identity from the listing")
              ;; git diff against two endpoints does not track renames,
              ;; so the new path reads as a whole new file: one hunk
              ;; covering every line of the newer revision.
              (is (= [{:old-start 0 :old-count 0
                       :new-start 1 :new-count 2}]
                     (:lines entry))
                  ":lines computed across the range endpoints")
              (is (not (contains? entry :diff))
                  "no :diff on a non-Clojure entry"))))))))

(deftest diff-revision-range-binary-non-clojure-entry-gives-error-under-lines
  ;; A binary change produces "Binary files ... differ" with no hunk
  ;; headers, so line ranges cannot be parsed; the entry gets an error
  ;; under :lines instead of silently reporting no changes.
  (testing "binary non-Clojure change yields {:error msg} under :lines"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-binary-fixture! temp-dir)
            result                    (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        (let [entry (first (:files result))]
          (is (= :modified (:status entry)))
          (fx/assert-error-matching (:lines entry) #"no hunk headers")
          (is (not (contains? entry :diff))
              "no :diff on a non-Clojure entry"))))))

(deftest diff-revision-range-modified-clojure-entry-matches-compare-top-level-forms-succeeds
  ;; AC1 (R1, R2, R4): the whole status-matrix fixture; the modified
  ;; .clj entry's :diff must equal compare-top-level-forms of the two
  ;; file contents exactly.
  (testing "AC1: modified .clj :diff equals compare-top-level-forms of both contents"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-status-matrix-fixture! temp-dir)
            result                    (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        (let [entry   (first (filter #(= "edit.clj" (:path %))
                                     (:files result)))
              before  "(def x 1)\n"
              after   "(def x 2)\n(def added 'form)\n"]
          (is entry "expected an entry for edit.clj")
          (is (= {:status :modified :path "edit.clj"
                  :diff   (structdelta.core/compare-top-level-forms before after)}
                 entry)
              ":diff must equal the direct compare-top-level-forms result"))))))

(deftest diff-revision-range-clojure-status-matrix-entries-report-expected-diffs-succeeds
  ;; AC2 (R4): added/deleted .clj report all forms added/removed; the
  ;; content-preserving rename carries :from/:to and an empty diff
  ;; (task decision D8: read each side via its own path).
  (testing "AC2: added, deleted, and renamed .clj entries carry one-sided or empty diffs"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-status-matrix-fixture! temp-dir)
            result                    (structdelta.core/diff-revision-range repo sha1 sha2)
            files-by-path             (zipmap (map #(or (:path %) (:to %)) (:files result))
                                              (:files result))]

        (fx/assert-success result)
        (is (= {:status :added :path "new.clj"
                :diff   {:added ['(def fresh 7)] :removed []}}
               (files-by-path "new.clj"))
            "added .clj: every form reports :added")
        (is (= {:status :deleted :path "gone.clj"
                :diff   {:added [] :removed ['(def gone 42)]}}
               (files-by-path "gone.clj"))
            "deleted .clj: every form reports :removed")
        (is (= {:status     :renamed
                :from       "moved.clj"
                :to         "dest/moved.clj"
                :similarity 100
                :diff       {:added [] :removed []}}
               (files-by-path "dest/moved.clj"))
            "content-preserving rename: endpoints kept, no form changes")))))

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
        (let [entry (first (:files result))]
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
          (is (= {:added   ['(def extra 'form)] :removed []}
                 (:diff entry))
              "only the added form appears; no spurious removal"))))))

(deftest diff-revision-range-non-clojure-entry-has-lines-and-no-text-succeeds
  ;; AC3 (R5): non-Clojure entries carry :lines hunk records and never
  ;; file text or parsed forms.
  (testing "AC3: modified .md entry has exactly one hunk record"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-status-matrix-fixture! temp-dir)
            result                    (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result)
        ;; Full-map equality: no :diff key, no text keys can slip in.
        (is (= {:status :modified :path "notes.md"
                :lines  [{:old-start 2 :old-count 1
                          :new-start 2 :new-count 1}]}
               (first (filter #(= "notes.md" (:path %))
                              (:files result))))
            ":lines only; no text, no forms")))))

(deftest diff-revision-range-unparseable-clojure-entry-isolated-with-healthy-entries-succeeds
  ;; AC4 (R6): one unparseable .clj records {:error ...} under :diff
  ;; without aborting the range; every other matrix entry is present
  ;; and correct in the same result.
  (testing "AC4: parse error stays inside the offending entry"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-status-matrix-fixture! temp-dir)
            result                    (structdelta.core/diff-revision-range repo sha1 sha2)]

        ;; The overall call succeeds: one bad file does not abort it.
        (fx/assert-success result)
        (is (= 6 (count (:files result)))
            "all six matrix files present in one result")
        (let [entry (first (filter #(= "bad.clj" (:path %))
                                   (:files result)))]
          ;; Match the stable side marker and that it is an error at
          ;; all, not rewrite-clj's wording (bad.clj is the "after"
          ;; side; its parse failure names the after source).
          (fx/assert-error-matching (:diff entry) #"after: ")
          (is (= :modified (:status entry)))
          (is (= "bad.clj" (:path entry))))))))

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
    ;; fs/create-temp-dir goes to the JVM default temp dir, which the
    ;; JVM caches at startup and ignores java.io.tmpdir writes for - so
    ;; re-pointing the property does not redirect it (verified). The
    ;; var is rebound instead: created dirs land in an isolated empty
    ;; area whose leftover entries are unambiguously leaks.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [:repo :sha1 :sha2]} (fx/create-simple-fixture! temp-dir)
            ;; The isolated temp area sits outside temp-dir, so the
            ;; outer with-temp-dir teardown cannot mask a leak.
            tmp-parent (str temp-dir "/../structdelta-ac5-tmp-"
                            (java.util.UUID/randomUUID))
            _          (fs/create-dirs tmp-parent)
            dir-count  (volatile! 0)
            entries    #(set (seq (.list (java.io.File. tmp-parent))))]
        (with-redefs [babashka.fs/create-temp-dir
                      (fn []
                        (let [dir (str tmp-parent "/checkout-"
                                       (vswap! dir-count inc))]
                          (fs/create-dirs dir)
                          dir))]
          ;; Successful call: cleanup on the success path.
          (let [ok-result (structdelta.core/diff-revision-range repo sha1 sha2)]
            (fx/assert-success ok-result)
            (is (= #{} (entries))
                "no stray checkout directories after a successful call"))

          ;; Failed call: the counting wrapper lets the first checkout
          ;; run for real, then deletes the repo directory just before
          ;; the second checkout starts. The second checkout fails on
          ;; its own; dir-a is a checked-out temp dir outside the repo,
          ;; so it survives to exercise the finally-block cleanup -
          ;; exactly the R3 path under test.
          (let [orig-checkout structdelta.git/checkout-revision
                checked       (volatile! 0)
                failed        (with-redefs [structdelta.git/checkout-revision
                                            (fn [& args]
                                              (when (= 2 (vreset! checked (inc @checked)))
                                                (fs/delete-tree repo {:must-exist? false}))
                                              (apply orig-checkout args))]
                                (structdelta.core/diff-revision-range repo sha1 sha2))]

            ;; The forced failure really happened after a real checkout.
            (fx/assert-error-matching failed #"not a git repository")
            (is (= #{} (entries))
                "no stray checkout directories after a failed call")))
        (fs/delete-tree tmp-parent {:must-exist? false})))))

(deftest diff-revision-range-bad-endpoint-revisions-give-listing-errors-fails
  ;; AC6 (R2): abbreviated SHA or unknown revision as either endpoint
  ;; returns the same {:error ...} as changed-files-between.
  (testing "AC6: invalid revisions fail before any checkout, like the listing"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-status-matrix-fixture! temp-dir)
            abbrev                    (subs sha2 0 7)]

        (fx/assert-error-matching
         (structdelta.core/diff-revision-range repo abbrev sha2)
         #"abbreviated")
        (is (= (structdelta.core/changed-files-between repo abbrev sha2)
               (structdelta.core/diff-revision-range repo abbrev sha2))
            "abbreviated SHA as first endpoint matches the listing error")
        (fx/assert-error-matching
         (structdelta.core/diff-revision-range repo sha1 "no-such-ref")
         #"revision not found")))))

(deftest diff-revision-range-tag-and-branch-endpoints-resolve-succeeds
  ;; AC6 (R2): fixture tag and branch names resolve as endpoints.
  (testing "AC6: tag on commit 1 and branch at commit 2 give the same result as SHAs"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2 tag branch]}
            (fx/create-status-matrix-fixture! temp-dir)
            by-sha   (structdelta.core/diff-revision-range repo sha1 sha2)
            by-refs  (structdelta.core/diff-revision-range repo tag branch)]

        (fx/assert-success by-sha)
        (is (= (:files by-sha) (:files by-refs))
            "named refs resolve to the same diff as full SHAs")))))

(deftest diff-revision-range-repeat-calls-deterministic-edn-round-trip-succeeds
  ;; AC7 (R7, R8): identical calls give equal results and the value
  ;; survives pr-str/edn-read-string unchanged.
  (testing "AC7: determinism across calls and EDN round-trip"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-status-matrix-fixture! temp-dir)
            result-a (structdelta.core/diff-revision-range repo sha1 sha2)
            result-b (structdelta.core/diff-revision-range repo sha1 sha2)]

        (fx/assert-success result-a)
        (is (= result-a result-b) "two identical calls produce equal results")
        (is (= result-a (-> result-a pr-str edn/read-string))
            "result round-trips through pr-str/edn-read-string unchanged")))))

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
        ;; Full-map equality: each entry carries only its own single
        ;; changed-line record. A glob-interpreting pathspec would pull
        ;; other files' hunks in here or drop them entirely; a ":..."
        ;; pathspec is mis-parsed as magic syntax and matches nothing.
        (is (= [{:status :modified :path ":colon.txt"
                 :lines  [{:old-start 2 :old-count 1
                           :new-start 2 :new-count 1}]}
                {:status :modified :path "star*.txt"
                 :lines  [{:old-start 2 :old-count 1
                           :new-start 2 :new-count 1}]}]
               (:files result))
            "literal pathspec: exact hunks per file, no cross-talk")))))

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
        ;; Full-map equality: one entry, no extra or missing files.
        (is (= [{:status :modified :path "notes.md" :lines []}]
               (:files result))
            "mode-only change: modified entry with no line ranges")))))

(deftest diff-revision-range-second-temp-dir-creation-failure-does-not-leak-succeeds
  ;; Review follow-up (D17): both create-temp-dir calls live inside the
  ;; try. If the second creation throws, the first directory must still
  ;; be cleaned up. The IO error is unexpected and outside R6's
  ;; expected-failure scope, so propagation is acceptable; the
  ;; guarantee under test is that no checkout directory leaks.
  (testing "failed second temp-dir creation leaves the first cleaned up"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [:repo :sha1 :sha2]} (fx/create-simple-fixture! temp-dir)
            tmp-parent (str temp-dir "/../structdelta-d17-tmp-"
                            (java.util.UUID/randomUUID))
            _          (fs/create-dirs tmp-parent)
            dir-count  (volatile! 0)
            entries    #(set (seq (.list (java.io.File. tmp-parent))))]
        (with-redefs [babashka.fs/create-temp-dir
                      (fn []
                        (when (= 2 (vswap! dir-count inc))
                          (throw (ex-info "forced temp-dir failure" {})))
                        (let [dir (str tmp-parent "/checkout-" @dir-count)]
                          (fs/create-dirs dir)
                          dir))]
          ;; Same isolation rationale as AC5 (D13): the temp area sits
          ;; outside temp-dir, so leftovers here are unambiguous leaks.
          ;; Match the forced ex-info specifically: an unrelated bug
          ;; throwing would not satisfy thrown-with-msg?.
          (is (thrown-with-msg? clojure.lang.ExceptionInfo
                                #"forced temp-dir failure"
                                (structdelta.core/diff-revision-range
                                 repo sha1 sha2))
              "unexpected IO failure propagates")
          (is (= #{} (entries))
              "no stray checkout directories when the second creation fails"))
        (fs/delete-tree tmp-parent {:must-exist? false})))))

(deftest diff-revision-range-git-diff-failure-gives-error-under-lines-succeeds
  ;; Review follow-up (coverage gap G2): a non-zero exit from the per
  ;; file `git diff` must surface as {:error msg} under :lines while
  ;; the overall call still succeeds. No natural git state fails only
  ;; that invocation, so babashka.process/shell is rebound: every other
  ;; shell call (listing, checkouts) passes through to the real var;
  ;; only the `git diff` command reports a forced failure.
  (testing "forced git-diff failure stays inside the entry"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-mode-change-fixture! temp-dir)
            real-shell                babashka.process/shell]
        (with-redefs [babashka.process/shell
                      (fn [& args]
                        ;; The command sequence is the last var-arg;
                        ;; fail only the per-file diff invocation.
                        ;; shell receives (opts "git" "diff" ...): the
                        ;; subcommand is the third argument. Only the
                        ;; per-file diff invocation is forced to fail;
                        ;; listing and checkouts pass through.
                        (if (= "diff" (nth args 2))
                          {:exit 128 :out "" :err "forced git diff failure\n"}
                          (apply real-shell args)))]
          (let [result (structdelta.core/diff-revision-range repo sha1 sha2)]

            ;; The overall call succeeds: the failure is isolated.
            (fx/assert-success result)
            ;; Full-map equality: one entry whose :lines carries an
            ;; error naming the path and quoting the forced stderr.
            (is (= [{:status :modified :path "notes.md"
                     :lines  {:error "git diff failed for notes.md: forced git diff failure"}}]
                   (:files result))
                "{:error ...} under :lines; overall call succeeds")))))))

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
      (let [repo (fx/init-repo! (str temp-dir "/repo"))]
        (fx/write-file! repo "edit.clj" "(def x 1)\n")
        (fx/run-git! repo "add" ".")
        (fx/run-git! repo "commit" "-q" "-m" "first commit")
        (let [sha1 (fx/run-git! repo "rev-parse" "HEAD")]
          (fx/write-file! repo "edit.clj" "(def x 2)\n(def y 3)\n")
          (fx/run-git! repo "add" ".")
          (fx/run-git! repo "commit" "-q" "-m" "second commit")
          (let [sha2 (fx/run-git! repo "rev-parse" "HEAD")]
            ;; Every checkout read throws: both sides of the only entry.
            ;; All other code runs for real; only the source read is
            ;; forced, exercising analyse-clojure-entry's catch branch.
            (with-redefs [structdelta.core/read-checkout-source
                          (fn [_root _path]
                            (throw (ex-info "forced read failure" {})))]
              (let [result (structdelta.core/diff-revision-range repo sha1 sha2)]
                ;; The overall call succeeds: one bad file does not abort.
                (fx/assert-success result)
                ;; Full-map equality: entry present, status/path intact,
                ;; and the guarded error under :diff naming the throw.
                (is (= [{:status :modified
                         :path   "edit.clj"
                         :diff   {:error "forced read failure"}}]
                       (:files result))
                    "guarded error under :diff; status/path intact")
                (let [entry (first (:files result))]
                  (fx/assert-error-matching (:diff entry) #"forced read failure")
                  (is (= :modified (:status entry))
                      "status/path untouched by the guarded error"))))))))))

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
      (doseq [[op name expected-status]
              [[:add    "new-empty.txt" :added]
               [:delete "gone-empty.txt" :deleted]]]
        (testing (str "empty " (if (= op :add) "add" "delete") " file")
          (let [{:keys [repo sha1 sha2]}
                (fx/create-empty-file-fixture! temp-dir op name)
                result (structdelta.core/diff-revision-range repo sha1 sha2)]

            (fx/assert-success result)
            ;; Full-map equality on each empty-file entry, looked up by
            ;; path so ordering is irrelevant.
            (let [by-path (zipmap (map #(or (:path %) (:to %)) (:files result))
                                  (:files result))]
              (is (= {:status expected-status :path name :lines []}
                     (by-path name))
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
        ;; Full-map equality over both entries: exactly the listing keys
        ;; plus a structural :diff matching compare-top-level-forms; no
        ;; :lines anywhere. The enclosing `testing` block names the
        ;; property; `is` has no message slot beyond its two forms.
        (is (= [{:status :modified :path "app.cljs"
                 :diff   (structdelta.core/compare-top-level-forms
                          "(defn widget [] :old)\n"
                          "(defn widget [] :old)\n(def extra 'added)\n")}
                {:status :modified :path "shared.cljc"
                 :diff   (structdelta.core/compare-top-level-forms
                          "(def shared 'before)\n"
                          "(def shared 'after)\n")}]
               (:files result)))))))
