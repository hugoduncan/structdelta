(ns structdelta.core-test
  (:require
   [babashka.fs :as fs]
   [babashka.process :as process]
   [clojure.edn :as edn]
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [structdelta.core]))

(defn- run-git!
  "Run git command in dir. Throws on non-zero exit."
  [dir & args]
  (let [{:keys [exit out err]}
        (apply process/shell
               {:dir dir :out :string :err :string
                :env {"GIT_CONFIG_GLOBAL" "" "GIT_CONFIG_SYSTEM" ""}}
               "git" args)]
    (when-not (zero? exit)
      (throw (ex-info (str "git failed: " (str/join " " args))
                      {:exit exit :out out :err err})))
    (str/trim out)))

(defn- assert-success
  "Assert result has no :error. Includes the error value on failure."
  [result]
  (let [e (:error result)]
    (is (nil? e) (str "expected success but got error: " e))))

(defn- create-changed-files-fixture!
  "Create a git repo in dir with two commits for changed-files tests.
  Returns {:repo path :sha1 s :sha2 s}. Mirrors the fixture in
  structdelta.git-test (minimal duplication to avoid a helper namespace).

  Commit 1 contains: keep.txt, change.txt ('version 1'), gone.txt,
  added.txt, my file.txt.
  Commit 2 changes change.txt ('version 2'), deletes added.txt and
  gone.txt, adds notes.md (non-Clojure), renames keep.txt ->
  kept/file.txt and 'my file.txt' -> 'wörld.txt' (content-preserving,
  via git mv). A tag v1.0 is placed on commit 1."
  [dir]
  (let [repo-dir (str dir "/repo")]
    (fs/create-dirs repo-dir)
    (run-git! repo-dir "init" "-q")
    (run-git! repo-dir "config" "user.email" "test@example.com")
    (run-git! repo-dir "config" "user.name" "Test User")
    (run-git! repo-dir "config" "commit.gpgsign" "false")
    ;; First commit
    (spit (str repo-dir "/keep.txt") "keep me\n")
    (spit (str repo-dir "/change.txt") "version 1\n")
    (spit (str repo-dir "/gone.txt") "to be deleted\n")
    (spit (str repo-dir "/my file.txt") "space in name\n")
    (spit (str repo-dir "/added.txt") "temporary addition\n")
    (run-git! repo-dir "add" ".")
    (run-git! repo-dir "commit" "-q" "-m" "first commit")
    (let [sha1 (run-git! repo-dir "rev-parse" "HEAD")]
      ;; Second commit: content-preserving renames
      (fs/create-dirs (str repo-dir "/kept"))
      (run-git! repo-dir "mv" "keep.txt" "kept/file.txt")
      (run-git! repo-dir "mv" "my file.txt" "wörld.txt")
      (run-git! repo-dir "rm" "-q" "added.txt" "gone.txt")
      (spit (str repo-dir "/change.txt") "version 2\n")
      ;; notes.md is a non-Clojure file added in this commit.
      (spit (str repo-dir "/notes.md") "# notes\n")
      (run-git! repo-dir "add" ".")
      (run-git! repo-dir "commit" "-q" "-m" "second commit")
      (let [sha2 (run-git! repo-dir "rev-parse" "HEAD")]
        (run-git! repo-dir "tag" "v1.0" sha1)
        {:repo repo-dir :sha1 sha1 :sha2 sha2}))))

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

(deftest changed-files-between-success-shape
  (testing "AC1: facade returns added/modified/deleted entries and renames"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (create-changed-files-fixture! temp-dir)
            result                    (structdelta.core/changed-files-between
                                       repo sha1 sha2)]

        (assert-success result)
        (is (= #{[:added "notes.md"]
                 [:deleted "added.txt"]
                 [:deleted "gone.txt"]
                 [:modified "change.txt"]}
               (set (map (fn [e] [(:status e) (:path e)])
                         (filter #(not= :renamed (:status %))
                                 (:files result))))))
        (is (= #{[:renamed "keep.txt" "kept/file.txt" 100]
                 [:renamed "my file.txt" "wörld.txt" 100]}
               (set (map (fn [e] [(:status e) (:from e) (:to e)
                                  (:similarity e)])
                         (filter #(= :renamed (:status %))
                                 (:files result)))))))))

  (deftest changed-files-between-round-trips-edn
    (testing "AC4: success value survives pr-str/read-string unchanged"
      (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
        (let [{:keys [repo sha1 sha2]} (create-changed-files-fixture! temp-dir)
              result                    (structdelta.core/changed-files-between
                                         repo sha1 sha2)]

          (assert-success result)
          (is (= result (edn/read-string (pr-str result)))))))))

(deftest changed-files-between-tag-resolves
  (testing "AC2: tag input resolves like the full SHA"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (create-changed-files-fixture! temp-dir)
            by-sha                    (structdelta.core/changed-files-between
                                       repo sha1 sha2)
            by-tag                    (structdelta.core/changed-files-between
                                       repo "v1.0" sha2)]

        (assert-success by-sha)
        (assert-success by-tag)
        (is (= (:files by-sha) (:files by-tag)))))))

(deftest changed-files-between-abbreviated-sha-gives-error
  (testing "AC2: abbreviated SHA error passes through unchanged"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1 sha2]} (create-changed-files-fixture! temp-dir)
            result                    (structdelta.core/changed-files-between
                                       repo (subs sha1 0 7) sha2)]

        (is (find result :error))
        (is (re-find #"abbreviated commit SHAs are not accepted"
                     (:error result)))))))

(deftest changed-files-between-non-repo-dir-gives-error
  (testing "AC3: non-repository directory returns {:error ...}, no throw"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [non-repo (str temp-dir "/not-a-repo")
            _        (fs/create-dirs non-repo)
            result   (structdelta.core/changed-files-between
                      non-repo "abc" "def")]

        (is (find result :error))
        (is (re-find #"not a git repository" (:error result)))))))

(deftest changed-files-between-unknown-revision-gives-error
  (testing "AC3: unknown revision in either argument returns {:error ...}"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-core-test"}]
      (let [{:keys [repo sha1]} (create-changed-files-fixture! temp-dir)]

        (is (find (structdelta.core/changed-files-between
                   repo sha1 "no-such-ref") :error))
        (is (find (structdelta.core/changed-files-between
                   repo "no-such-ref" sha1) :error))))))
