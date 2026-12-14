(ns structdelta.git-test
  (:require
   [babashka.fs :as fs]
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [structdelta.git]
   [structdelta.git-fixtures :as fx]))

(defmacro with-checkout-fixture
  "Execute body with a fresh fixture repo, its first-commit SHA, and a default
  checkout dir bound; calls checkout-revision on them and binds result. Cleans
  up the temp directory after. Compresses the common setup shared by tests that
  only need the standard two-commit fixture checked out at sha1."
  [& body]
  `(fs/with-temp-dir [td# {:prefix "structdelta-git-test"}]
     (let [fixture#       (fx/create-simple-fixture! td#)
           repo#         (:repo fixture#)
           sha1#         (:sha1 fixture#)
           checkout-dir# (str td# "/checkout")
           result#       (structdelta.git/checkout-revision
                          repo# sha1# checkout-dir#)]
       (let [~'repo         repo#
             ~'sha1         sha1#
             ~'checkout-dir checkout-dir#
             ~'result       result#]
         ~@body))))

(deftest checkout-first-commit-matches-content-succeeds
  (testing "file content matches the checked-out commit"
    (with-checkout-fixture
      (fx/assert-success result)
      (is (= "version 1\n"
             (slurp (str checkout-dir "/file.txt")))))))

(deftest checkout-is-shallow-succeeds
  (testing "checkout has exactly one commit in history"
    (with-checkout-fixture
      (fx/assert-success result)
      (is (= 1 (Integer/parseInt
                (fx/run-git! checkout-dir "rev-list" "--count" "HEAD")))))))

(deftest return-map-path-equals-input-directory-succeeds
  (testing ":path in return map equals the input directory"
    (with-checkout-fixture
      (fx/assert-success result)
      (is (= checkout-dir (:path result))))))

(deftest return-map-path-is-valid-git-repo-succeeds
  (testing ":path in return map is a valid git repository"
    (with-checkout-fixture
      (fx/assert-success result)
      (let [git-dir
            (fx/run-git! checkout-dir "rev-parse" "--git-dir")]
        (is (not (str/blank? git-dir)))))))

(deftest tag-resolves-to-same-sha-succeeds
  (testing "tag input resolves to the same full SHA"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout-tag")
            _                   (fx/run-git! repo "tag" "-a" "v1.0"
                                             sha1 "-m" "tag v1.0")
            result              (structdelta.git/checkout-revision
                                 repo "v1.0" checkout-dir)]

        (fx/assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest branch-resolves-to-same-sha-succeeds
  (testing "branch input resolves to the same full SHA"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout-branch")
            _                   (fx/run-git! repo "branch" "release-v1" sha1)
            result              (structdelta.git/checkout-revision
                                 repo "release-v1" checkout-dir)]

        (fx/assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest source-repo-working-tree-clean-after-checkout-succeeds
  (testing "source repo working tree is clean after call"
    (with-checkout-fixture
      (fx/assert-success result)
      (is (= "" (fx/run-git! repo "status" "--porcelain"))))))

(deftest source-repo-refs-unchanged-after-checkout-succeeds
  (testing "source repo refs unchanged after call"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            refs-before         (fx/run-git! repo "show-ref")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-success result)
        (is (= refs-before (fx/run-git! repo "show-ref")))))))

(deftest utf-8-native-encoding-precondition-succeeds
  (testing "the native argument encoding can represent the wörld.txt fixture name"
    ;; Precondition check for create-changed-files-fixture!, which
    ;; passes the non-ASCII "wörld.txt" as a git command-line
    ;; argument: its bytes are encoded with the platform native
    ;; charset (JVM: sun.jnu.encoding), not the explicit UTF-8 writer
    ;; charset in write-file!. Failing here names the environment
    ;; cause distinctly from a fixture behaviour failure.
    ;; Note: Charset.canEncode is not callable from babashka (sci
    ;; cannot resolve the single-arg overload); String.getBytes with
    ;; an explicit charset round-trips on both runtimes and yields
    ;; '?' for unencodable characters, which the equality catches.
    (let [charset (java.nio.charset.Charset/defaultCharset)
          encoded (.getBytes "ö" charset)]
      (is (= "ö" (String. encoded charset))
          (str "precondition: default charset must encode the non-ASCII"
               " fixture name 'wörld.txt'; Charset.defaultCharset()="
               charset)))))

(deftest non-repo-path-gives-error
  (testing "non-repo path gives clear error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [non-repo     (str temp-dir "/not-a-repo")
            checkout-dir (str temp-dir "/checkout")
            _            (fs/create-dirs non-repo)
            result       (structdelta.git/checkout-revision
                          non-repo "abc123" checkout-dir)]

        (fx/assert-error-matching result #"not a git repository")))))

(deftest unknown-revision-gives-error
  (testing "unknown revision gives clear error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]} (fx/create-simple-fixture! temp-dir)
            checkout-dir   (str temp-dir "/checkout")
            sha-zero       "0000000000000000000000000000000000000000"
            result         (structdelta.git/checkout-revision
                            repo sha-zero checkout-dir)]

        (fx/assert-error-matching result #"revision not found")
        ;; Pins guard ordering: resolution must fail before
        ;; prepare-checkout-dir runs, so no directory is created.
        (is (not (fs/exists? checkout-dir))
            "no side effect: revision-resolution error ran before directory creation")))))

(deftest non-empty-checkout-dir-gives-error
  (testing "non-empty checkout directory gives clear error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            _                   (fs/create-dirs checkout-dir)
            _                   (spit (str checkout-dir "/existing.txt")
                                      "content")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-error-matching result
                                  #"already exists and is not empty")))))

(deftest checkout-dir-inside-repo-gives-error
  (testing "checkout directory inside source repo gives error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            inside-dir           (str repo "/checkout-inside")
            result               (structdelta.git/checkout-revision
                                  repo sha1 inside-dir)]

        (fx/assert-error-matching result
                                  #"must not be inside the source repository")))))

(deftest checkout-dir-equal-to-repo-gives-error
  (testing "checkout directory equal to source repo gives error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            result               (structdelta.git/checkout-revision
                                  repo sha1 repo)]

        (fx/assert-error-matching result
                                  #"must not be inside the source repository")))))

(deftest abbreviated-sha-gives-error
  (testing "abbreviated SHA gives dedicated rejection message"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            abbreviated         (subs sha1 0 7)
            result              (structdelta.git/checkout-revision
                                 repo abbreviated checkout-dir)]

        (fx/assert-error-matching result
                                  #"abbreviated commit SHAs are not accepted")))))

(deftest directory-creation-with-missing-parents-succeeds
  (testing "missing parents are created"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/deep/nested/path/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-success result)))))

(deftest non-existent-repo-path-gives-error
  (testing "non-existent repo path gives clear error, not exception"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [non-existent (str temp-dir "/does-not-exist")
            checkout-dir (str temp-dir "/checkout")
            result       (structdelta.git/checkout-revision
                          non-existent "abc123" checkout-dir)]

        (fx/assert-error-matching result #"not a git repository")))))

(deftest head-specifier-gives-error
  (testing "HEAD specifier is rejected"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]}       (fx/create-simple-fixture! temp-dir)
            checkout-dir         (str temp-dir "/checkout")
            result               (structdelta.git/checkout-revision
                                  repo "HEAD" checkout-dir)]

        (fx/assert-error-matching result #"revision not found")))))

(deftest unresolvable-specifier-gives-error
  (testing "unresolvable specifier like main~1 gives revision not found"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]}       (fx/create-simple-fixture! temp-dir)
            checkout-dir         (str temp-dir "/checkout")
            result               (structdelta.git/checkout-revision
                                  repo "main~1" checkout-dir)]

        (fx/assert-error-matching result #"revision not found")))))

(deftest tag-and-branch-same-name-resolves-to-tag-succeeds
  (testing "fully qualified ref resolves to tag, not branch"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-simple-fixture! temp-dir)
            checkout-dir              (str temp-dir "/checkout")
            _                         (fx/run-git! repo "tag" "-a" "shared-name"
                                                   sha1 "-m" "tag at first commit")
            _                         (fx/run-git! repo "branch"
                                                   "shared-name" sha2)
            result                    (structdelta.git/checkout-revision
                                       repo "shared-name" checkout-dir)]

        (fx/assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest empty-existing-checkout-dir-succeeds
  (testing "empty existing checkout directory succeeds"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            _                   (fs/create-dirs checkout-dir)
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-success result)))))

(deftest checkout-second-commit-matches-content-succeeds
  (testing "checkout works for arbitrary commits, not just the first"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha2]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha2 checkout-dir)]

        (fx/assert-success result)
        (is (= "version 2\n"
               (slurp (str checkout-dir "/file.txt"))))))))

(deftest hex-named-ref-resolves-correctly-succeeds
  (testing "hex-named refs resolve correctly, not rejected as abbreviated SHA"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            _                   (fx/run-git! repo "branch" "abcdef1" sha1)
            result              (structdelta.git/checkout-revision
                                 repo "abcdef1" checkout-dir)]

        (fx/assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest checkout-dir-exists-as-file-gives-error
  (testing "checkout-dir path that exists as a file gives clear error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout-file")
            _                   (spit checkout-dir
                                      "this is a file, not a directory")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-error-matching result
                                  #"could not create checkout directory")))))

(deftest detached-head-on-success-succeeds
  (testing "checkout has detached HEAD on success"
    (with-checkout-fixture
      (fx/assert-success result)
      ;; symbolic-ref succeeds only when HEAD is attached; a failing
      ;; run with the "not a symbolic ref" error proves detachment.
      ;; Asserting on the error text (not just a non-zero exit) means
      ;; an invalid git invocation cannot satisfy the test.
      (fx/assert-error-matching
       {:error (:err (fx/run-git-result checkout-dir "symbolic-ref"
                                        "HEAD"))}
       #"not a symbolic ref"))))

(deftest checkout-dir-inside-repo-gives-error-no-side-effects
  (testing "validation error produces no filesystem side effects"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str repo "/checkout-inside")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-error-matching result
                                  #"must not be inside the source repository")
        (is (not (fs/exists? checkout-dir))
            "no side effect: inside-repo check ran before directory creation")))))

(deftest checkout-dir-with-trailing-separator-succeeds
  (testing "canonical-path normalization handles trailing separator"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout/")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-success result)))))

(deftest head-equals-returned-sha-succeeds
  (testing "checkout HEAD equals the returned :sha"
    (with-checkout-fixture
      (fx/assert-success result)
      (is (= (:sha result)
             (fx/run-git! checkout-dir "rev-parse" "HEAD"))))))

(deftest checkout-has-no-remotes-succeeds
  (testing "init+fetch approach leaves no remote configuration"
    (with-checkout-fixture
      (fx/assert-success result)
      (is (str/blank? (fx/run-git! checkout-dir "remote"))))))

(deftest sibling-directory-with-shared-prefix-succeeds
  (testing "naive starts-with? check would mistake shared-prefix sibling"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/repo-other")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-success result)))))

(defn- name-status-records
  "Run git diff-tree -r --name-status -M -z in dir and return a set of
  normalised records, for cross-checking changed-files output. Uses
  the same plumbing call as production, so non-ASCII paths are raw."
  [dir sha-a sha-b]
  (let [out    (fx/run-git! dir "diff-tree" "-r" "--name-status" "-M" "-z"
                            sha-a sha-b)
        tokens (fx/nul-tokens out)]
    (loop [ts   (vec tokens)
           acc  #{}]
      (if (empty? ts)
        acc
        (let [[status path-a path-b] ts]
          (if (= "R" (subs status 0 1))
            (recur (drop 3 ts)
                   (conj acc (str "R" (subs status 1) "\t"
                                  path-a "\t" path-b)))
            (recur (drop 2 ts)
                   (conj acc (str (subs status 0 1) "\t" path-a)))))))))

(deftest changed-files-returns-expected-entries-succeeds
  (testing "AC1: exact added/modified/deleted entries and renames"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            result                    (structdelta.git/changed-files
                                       repo sha1 sha2)]

        (fx/assert-success result)
        (is (= 6 (count (:files result)))
            "exact entry count: no duplicate records")
        (is (= #{[:added "notes.md"]
                 [:deleted "added.txt"]
                 [:deleted "gone.txt"]
                 [:modified "change.txt"]}
               (set (map (fn [e] [(:status e) (:path e)])
                         (filter #(not= :renamed (:status %))
                                 (:files result))))))
        (is (= [{:status     :renamed
                 :from       "keep.txt"
                 :to         "kept/file.txt"
                 :similarity 100}
                {:status     :renamed
                 :from       "my file.txt"
                 :to         "wörld.txt"
                 :similarity 100}]
               (->> (:files result)
                    (filter #(= :renamed (:status %)))
                    (sort-by :from))))))))

(deftest changed-files-excludes-unchanged-and-includes-non-clojure-succeeds
  (testing "AC1: unchanged files absent, non-Clojure files present"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            result                    (structdelta.git/changed-files
                                       repo sha1 sha2)]

        (fx/assert-success result)
        ;; Key by the shared lookup key (:path, or :to for renames) so
        ;; absence assertions cannot be vacuous. kept/file.txt and
        ;; wörld.txt are rename destinations of unchanged content, so
        ;; they legitimately appear as :renamed entries; only the
        ;; unchanged source keep.txt is asserted absent.
        (let [entry-keys (set (keys (fx/entries-by-path result)))]
          (testing "non-Clojure files are present"
            (is (entry-keys "notes.md")
                "added non-Clojure file is listed"))
          (testing "unchanged file does not appear"
            (is (not (entry-keys "keep.txt"))
                "keep.txt absent as its own entry (it is a rename source)")))))))

(deftest changed-files-matches-git-diff-name-status-succeeds
  (testing "AC1 cross-check: normalised sets match git diff --name-status -M"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            result                    (structdelta.git/changed-files
                                       repo sha1 sha2)]

        (fx/assert-success result)
        (is (= (name-status-records repo sha1 sha2)
               (set (map (fn [e]
                           (case (:status e)
                             :renamed (str "R" (:similarity e) "\t"
                                           (:from e) "\t" (:to e))
                             (let [code {:added "A" :modified "M"
                                         :deleted "D"}]
                               (str (code (:status e)) "\t" (:path e)))))
                         (:files result)))))))))

(deftest changed-files-identical-revisions-yields-empty-files-succeeds
  (testing "identical revisions return {:files []}"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-changed-files-fixture! temp-dir)
            result               (structdelta.git/changed-files
                                  repo sha1 sha1)]

        (fx/assert-success result)
        (is (= {:files []} result))
        (is (vector? (:files result))
            "empty :files is still a vector")))))

(deftest changed-files-non-string-repo-path-gives-error
  (testing "changed-files: a non-string repo-path returns {:error ...}, never throws"
    ;; Second non-string case pins the pr-str branch for non-nil input.
    (fx/assert-error-matching
     (structdelta.git/changed-files nil "abc" "def")
     #"repo-path must be a string, got: nil")
    (fx/assert-error-matching
     (structdelta.git/changed-files :foo "abc" "def")
     #"repo-path must be a string, got: :foo")))

(deftest resolve-revision-non-string-repo-path-gives-error
  (testing "resolve-revision: a non-string repo-path returns {:error ...}, never throws"
    ;; Second non-string case pins the pr-str branch for non-nil input.
    (fx/assert-error-matching
     (structdelta.git/resolve-revision nil "abc")
     #"repo-path must be a string, got: nil")
    (fx/assert-error-matching
     (structdelta.git/resolve-revision :foo "abc")
     #"repo-path must be a string, got: :foo")))

(deftest checkout-revision-non-string-repo-path-gives-error
  (testing "checkout-revision: a non-string repo-path returns {:error ...}, never throws, and creates no directory"
    ;; Pins guard ordering: the repo-path check runs before
    ;; prepare-checkout-dir, so the checkout dir is never created.
    ;; The fixture is deliberate: it supplies a real sha1 so the test
    ;; proves rejection even when every other argument is valid.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir   (str temp-dir "/checkout")
            result         (structdelta.git/checkout-revision
                            :foo sha1 checkout-dir)]

        (fx/assert-error-matching
         result #"repo-path must be a string, got: :foo")
        (is (not (fs/exists? checkout-dir))
            "no side effect: repo-path type guard ran before directory creation")))))

(deftest checkout-revision-non-string-checkout-dir-gives-error
  (testing "a non-string checkout-dir returns {:error ...}, never throws, and creates no directory"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")]
        (fx/assert-error-matching
         (structdelta.git/checkout-revision repo sha1 :foo)
         #"checkout-dir must be a string, got: :foo")

        (is (not (fs/exists? checkout-dir))
            "no side effect: checkout-dir type guard ran before directory creation")))))

(deftest parse-name-status-unknown-status-gives-error
  (testing "fabricated unknown status token returns {:error ...}, never throws"
    (let [nul (str (char 0))]
      (fx/assert-error-matching
       (#'structdelta.git/parse-name-status (str "U" nul "some/path.txt" nul))
       #"unknown diff-tree status"))))

(deftest parse-name-status-two-letter-unknown-status-gives-error
  (testing "a two-letter status with an unknown first letter still errors"
    (let [nul (str (char 0))]
      (fx/assert-error-matching
       (#'structdelta.git/parse-name-status (str "X99" nul "some/path.txt" nul))
       #"unknown diff-tree status"))))

(deftest parse-name-status-malformed-rename-gives-error
  (testing "fabricated malformed rename record returns {:error ...}, never throws"
    (let [nul (str (char 0))]
      (fx/assert-error-matching
       (#'structdelta.git/parse-name-status (str "R100" nul "only-one-path" nul))
       #"malformed rename record"))))

(deftest parse-name-status-rename-score-boundary-returns-correct-result-succeeds
  (testing "digit string beyond git's domain errors, never overflows; R100 at the bound is accepted, R1000 is not"
    (let [nul     (str (char 0))
          huge    (#'structdelta.git/parse-name-status
                   (str "R99999999999999999999" nul "a.txt" nul "b.txt" nul))
          boundary (#'structdelta.git/parse-name-status
                    (str "R100" nul "a.txt" nul "b.txt" nul))
          over    (#'structdelta.git/parse-name-status
                   (str "R1000" nul "a.txt" nul "b.txt" nul))]
      (fx/assert-error-matching huge #"malformed rename record")
      (is (= 100 (-> boundary :files first :similarity)))
      (fx/assert-error-matching over #"malformed rename record"))))

(deftest changed-files-resolves-tag-and-branch-succeeds
  (testing "AC2: tag and branch inputs resolve like full SHAs"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            by-sha                    (structdelta.git/changed-files
                                       repo sha1 sha2)
            by-tag                    (structdelta.git/changed-files
                                       repo "v1.0" sha2)]

        (fx/assert-success by-sha)
        (fx/assert-success by-tag)
        (is (= (:files by-sha) (:files by-tag))
            "tag input resolves to the same result as the SHA")))))

(deftest changed-files-branch-input-resolves-succeeds
  (testing "AC2: branch input resolves to the same result as the SHAs"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            _                         (fx/run-git! repo "branch"
                                                   "later-branch" sha2)
            by-sha                    (structdelta.git/changed-files
                                       repo sha1 sha2)
            by-branch                 (structdelta.git/changed-files
                                       repo "v1.0" "later-branch")]

        (fx/assert-success by-sha)
        (fx/assert-success by-branch)
        (is (= (:files by-sha) (:files by-branch))
            "branch inputs resolve to the same result as the SHAs")))))

(deftest changed-files-abbreviated-sha-gives-error
  (testing "AC2: abbreviated SHA gives the inherited rejection error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            result                    (structdelta.git/changed-files
                                       repo (subs sha1 0 7) sha2)]

        (fx/assert-error-matching result
                                  #"abbreviated commit SHAs are not accepted")))))

(deftest changed-files-non-repo-path-gives-error
  (testing "AC3: non-repo directory path returns {:error ...}, not a throw"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [non-repo (str temp-dir "/not-a-repo")
            _        (fs/create-dirs non-repo)
            result   (structdelta.git/changed-files non-repo "abc" "def")]

        (fx/assert-error-matching result #"not a git repository")))))

(deftest changed-files-unknown-revision-gives-error
  (testing "AC3: unknown revision strings return {:error ...}, not a throw"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-changed-files-fixture! temp-dir)]

        (fx/assert-error-matching
         (structdelta.git/changed-files repo sha1 "no-such-ref")
         #"revision not found")

        (fx/assert-error-matching
         (structdelta.git/changed-files repo "no-such-ref" sha1)
         #"revision not found")))))

(deftest parse-name-status-preserves-whitespace-padded-filename-succeeds
  (testing "a filename with only whitespace characters is kept"
    (let [nul    (str (char 0))
          result (#'structdelta.git/parse-name-status
                  (str "A" nul "   " nul))]
      (is (= [{:status :added :path "   "}] (:files result))))))

(deftest changed-files-returns-sorted-entries-succeeds
  (testing "Q-01: :files is sorted by path for deterministic output"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            result                    (structdelta.git/changed-files
                                       repo sha1 sha2)]

        (fx/assert-success result)
        (is (vector? (:files result)))
        ;; Entry key comes from fx/entry-sort-key: :from for renames,
        ;; :path otherwise.
        (is (= (sort-by fx/entry-sort-key (:files result))
               (:files result)))))))

(deftest changed-files-divergent-branches-tree-to-tree-succeeds
  (testing "R2: comparison across a fork is tree-to-tree, not merge-base or HEAD comparison")
  (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
    (let [{:keys [repo sha-main sha-side]}
          (fx/create-divergent-fixture! temp-dir)
          result (structdelta.git/changed-files repo sha-main sha-side)]

      (fx/assert-success result)
      ;; Tree-to-tree: main.txt exists only on the main tree, so it
      ;; counts as deleted relative to side, and side.txt as added.
      ;; A merge-base comparison would report both as unchanged.
      (is (= 2 (count (:files result)))
          "expected exactly one added and one deleted entry")
      (is (= #{[:added "side.txt"] [:deleted "main.txt"]}
             (set (map (fn [e] [(:status e) (:path e)])
                       (:files result))))))))

(deftest parse-name-status-empty-status-token-gives-error
  (testing "two consecutive NULs give an error, never a throw"
    (let [nul (str (char 0))]
      (fx/assert-error-matching
       (#'structdelta.git/parse-name-status (str nul "some/path.txt" nul))
       #"empty status token"))))

(deftest changed-files-tree-named-tag-gives-error
  (testing "a valid revision that names a tree object is rejected, not resolved"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-changed-files-fixture! temp-dir)
            _                   (fx/tag-tree! repo "tree-tag" sha1)
            result              (structdelta.git/changed-files
                                 repo "tree-tag" sha1)]

        ;; The ^commit} peel in resolve-revision rejects a tag on a
        ;; non-commit object; without it, dropping the peel would pass.
        (fx/assert-error-matching result #"revision not found")))))

(deftest resolve-revision-non-string-revision-gives-error
  (testing "a non-string revision returns {:error ...}, never throws"
    ;; No temp dir or fixture: the revision guard fires before any
    ;; filesystem or git IO, so repo-path is never touched. A plain
    ;; placeholder string stands in for it. This also pins
    ;; "guard precedes all IO".
    (let [repo-path "/no/such/path"]
      ;; Second case pins the printed value for non-nil input.
      (fx/assert-error-matching
       (structdelta.git/resolve-revision repo-path nil)
       #"revision must be a string, got: nil")
      (fx/assert-error-matching
       (structdelta.git/resolve-revision repo-path :foo)
       #"revision must be a string, got: :foo"))))

(deftest changed-files-binary-file-modified-succeeds
  (testing "a modified binary file appears as :modified, no throw"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-binary-fixture! temp-dir)
            result                    (structdelta.git/changed-files
                                       repo sha1 sha2)]

        (fx/assert-success result)
        (is (= 1 (count (:files result)))
            "only the binary file changed")
        (is (= [{:status :modified :path "bin.dat"}]
               (:files result)))))))

(deftest parse-name-status-non-rename-junk-suffix-gives-error
  (testing "junk after a non-rename status letter errors, never throws"
    (let [nul (str (char 0))]
      (fx/assert-error-matching
       (#'structdelta.git/parse-name-status (str "A9x" nul "some/path.txt" nul))
       #"malformed status record"))))

(deftest changed-files-modified-rename-similarity-matches-oracle-succeeds
  (testing "a rename with content change transports git's score, not a hardcoded 100"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [repo   (fx/init-repo! (str temp-dir "/repo"))
            _      (fx/write-file! repo "orig.txt"
                                   "one\ntwo\nthree\nfour\nfive\n")
            _      (fx/run-git! repo "add" ".")
            _      (fx/run-git! repo "commit" "-q" "-m" "first commit")
            sha1   (fx/run-git! repo "rev-parse" "HEAD")
            _      (fx/run-git! repo "mv" "orig.txt" "moved.txt")
            _      (fx/write-file! repo "moved.txt" "one\ntwo-CHANGED\nthree\nfour\nfive\n")
            _      (fx/run-git! repo "add" ".")
            _      (fx/run-git! repo "commit" "-q" "-m" "second commit")
            sha2   (fx/run-git! repo "rev-parse" "HEAD")
            result (structdelta.git/changed-files repo sha1 sha2)
            ;; Derive the expected score from the -z diff-tree oracle;
            ;; no magic number. The helper asserts the single-rename
            ;; record shape.
            expected-score (fx/single-rename-score-from-oracle repo sha1 sha2)]

        (fx/assert-success result)
        ;; If the oracle helper's shape assertions failed it returned
        ;; nil; guard on an integer score so only its explanatory
        ;; assertion surfaces, not a noisy comparison against nil.
        (when (integer? expected-score)
          ;; A 100 score would make the equality below vacuous as a
          ;; guard against hardcoded scores.
          (is (not= expected-score 100)
              "fixture must produce a non-100 similarity score")
          (is (= [{:status     :renamed
                   :from       "orig.txt"
                   :to         "moved.txt"
                   :similarity expected-score}]
                 (:files result))
              (str "expected similarity from oracle, got: " result)))))))
