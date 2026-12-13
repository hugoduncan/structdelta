(ns structdelta.git-test
  (:require
   [babashka.fs :as fs]
   [babashka.process :as process]
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [structdelta.git]))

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

(defn- git-exit-code!
  "Run git command in dir. Returns exit code without throwing."
  [dir & args]
  (:exit (apply process/shell
                {:dir dir :out :string :err :string :continue true
                 :env {"GIT_CONFIG_GLOBAL" "" "GIT_CONFIG_SYSTEM" ""}}
                "git" args)))

(defn- assert-success
  "Assert result has no :error. Includes the error value on failure."
  [result]
  (let [e (:error result)]
    (is (nil? e) (str "expected success but got error: " e))))

(defn- assert-error-matching
  "Assert result contains :error and error message matches pattern."
  [result pattern]
  (let [e (:error result)]
    (is e (str "expected error but got success: " result))
    (when e
      (is (re-find pattern e)
          (str "expected error matching " pattern
               " but got: " e)))))

(defn- create-fixture-repo!
  "Create a git repo in dir with two commits. Returns {:repo path :sha1 s :sha2 s}.
  Commit 1 has file.txt with 'version 1'.
  Commit 2 has file.txt with 'version 2'."
  [dir]
  (let [repo-dir (str dir "/repo")]
    (fs/create-dirs repo-dir)
    (run-git! repo-dir "init" "-q")
    (run-git! repo-dir "config" "user.email" "test@example.com")
    (run-git! repo-dir "config" "user.name" "Test User")
    (run-git! repo-dir "config" "commit.gpgsign" "false")
    (run-git! repo-dir "config" "core.autocrlf" "input")
    ;; First commit
    (spit (str repo-dir "/file.txt") "version 1\n")
    (run-git! repo-dir "add" ".")
    (run-git! repo-dir "commit" "-q" "-m" "first commit")
    (let [sha1 (run-git! repo-dir "rev-parse" "HEAD")
          ;; Second commit
          _ (spit (str repo-dir "/file.txt") "version 2\n")
          _ (run-git! repo-dir "add" ".")
          _ (run-git! repo-dir "commit" "-q" "-m" "second commit")
          sha2 (run-git! repo-dir "rev-parse" "HEAD")]
      {:repo repo-dir :sha1 sha1 :sha2 sha2})))

(defmacro with-checkout-fixture
  "Execute body with a fresh fixture repo, its first-commit SHA, and a default
  checkout dir bound; calls checkout-revision on them and binds result. Cleans
  up the temp directory after. Compresses the common setup shared by tests that
  only need the standard two-commit fixture checked out at sha1."
  [& body]
  `(fs/with-temp-dir [td# {:prefix "structdelta-git-test"}]
     (let [fx#           (create-fixture-repo! td#)
           repo#         (:repo fx#)
           sha1#         (:sha1 fx#)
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
      (assert-success result)
      (is (= "version 1\n"
             (slurp (str checkout-dir "/file.txt")))))))

(deftest checkout-is-shallow-succeeds
  (testing "checkout has exactly one commit in history"
    (with-checkout-fixture
      (assert-success result)
      (is (= 1 (Integer/parseInt
                (run-git! checkout-dir "rev-list" "--count" "HEAD")))))))

(deftest return-map-path-equals-input-directory-succeeds
  (testing ":path in return map equals the input directory"
    (with-checkout-fixture
      (assert-success result)
      (is (= checkout-dir (:path result))))))

(deftest return-map-path-is-valid-git-repo-succeeds
  (testing ":path in return map is a valid git repository"
    (with-checkout-fixture
      (assert-success result)
      (let [git-dir
            (run-git! checkout-dir "rev-parse" "--git-dir")]
        (is (not (str/blank? git-dir)))))))

(deftest tag-resolves-to-same-sha-succeeds
  (testing "tag input resolves to the same full SHA"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout-tag")
            _                   (run-git! repo "tag" "-a" "v1.0"
                                          sha1 "-m" "tag v1.0")
            result              (structdelta.git/checkout-revision
                                 repo "v1.0" checkout-dir)]

        (assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest branch-resolves-to-same-sha-succeeds
  (testing "branch input resolves to the same full SHA"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout-branch")
            _                   (run-git! repo "branch" "release-v1" sha1)
            result              (structdelta.git/checkout-revision
                                 repo "release-v1" checkout-dir)]

        (assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest source-repo-working-tree-clean-after-checkout-succeeds
  (testing "source repo working tree is clean after call"
    (with-checkout-fixture
      (assert-success result)
      (is (= "" (run-git! repo "status" "--porcelain"))))))

(deftest source-repo-refs-unchanged-after-checkout-succeeds
  (testing "source repo refs unchanged after call"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            refs-before         (run-git! repo "show-ref")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)
        (is (= refs-before (run-git! repo "show-ref")))))))

(deftest non-repo-path-gives-error
  (testing "non-repo path gives clear error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [non-repo     (str temp-dir "/not-a-repo")
            checkout-dir (str temp-dir "/checkout")
            _            (fs/create-dirs non-repo)
            result       (structdelta.git/checkout-revision
                          non-repo "abc123" checkout-dir)]

        (assert-error-matching result #"not a git repository")))))

(deftest unknown-revision-gives-error
  (testing "unknown revision gives clear error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]} (create-fixture-repo! temp-dir)
            checkout-dir   (str temp-dir "/checkout")
            sha-zero       "0000000000000000000000000000000000000000"
            result         (structdelta.git/checkout-revision
                            repo sha-zero checkout-dir)]

        (assert-error-matching result #"revision not found")))))

(deftest non-empty-checkout-dir-gives-error
  (testing "non-empty checkout directory gives clear error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            _                   (fs/create-dirs checkout-dir)
            _                   (spit (str checkout-dir "/existing.txt")
                                      "content")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-error-matching result
                               #"already exists and is not empty")))))

(deftest checkout-dir-inside-repo-gives-error
  (testing "checkout directory inside source repo gives error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            inside-dir           (str repo "/checkout-inside")
            result               (structdelta.git/checkout-revision
                                  repo sha1 inside-dir)]

        (assert-error-matching result
                               #"must not be inside the source repository")))))

(deftest checkout-dir-equal-to-repo-gives-error
  (testing "checkout directory equal to source repo gives error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            result               (structdelta.git/checkout-revision
                                  repo sha1 repo)]

        (assert-error-matching result
                               #"must not be inside the source repository")))))

(deftest abbreviated-sha-gives-error
  (testing "abbreviated SHA gives dedicated rejection message"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            abbreviated         (subs sha1 0 7)
            result              (structdelta.git/checkout-revision
                                 repo abbreviated checkout-dir)]

        (assert-error-matching result
                               #"abbreviated commit SHAs are not accepted")))))

(deftest directory-creation-with-missing-parents-succeeds
  (testing "missing parents are created"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/deep/nested/path/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)))))

(deftest non-existent-repo-path-gives-error
  (testing "non-existent repo path gives clear error, not exception"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [non-existent (str temp-dir "/does-not-exist")
            checkout-dir (str temp-dir "/checkout")
            result       (structdelta.git/checkout-revision
                          non-existent "abc123" checkout-dir)]

        (assert-error-matching result #"not a git repository")))))

(deftest head-specifier-gives-error
  (testing "HEAD specifier is rejected"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]}       (create-fixture-repo! temp-dir)
            checkout-dir         (str temp-dir "/checkout")
            result               (structdelta.git/checkout-revision
                                  repo "HEAD" checkout-dir)]

        (assert-error-matching result #"revision not found")))))

(deftest unresolvable-specifier-gives-error
  (testing "unresolvable specifier like main~1 gives revision not found"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]}       (create-fixture-repo! temp-dir)
            checkout-dir         (str temp-dir "/checkout")
            result               (structdelta.git/checkout-revision
                                  repo "main~1" checkout-dir)]

        (assert-error-matching result #"revision not found")))))

(deftest tag-and-branch-same-name-resolves-to-tag-succeeds
  (testing "fully qualified ref resolves to tag, not branch"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (create-fixture-repo! temp-dir)
            checkout-dir              (str temp-dir "/checkout")
            _                         (run-git! repo "tag" "-a" "shared-name"
                                                sha1 "-m" "tag at first commit")
            _                         (run-git! repo "branch"
                                                "shared-name" sha2)
            result                    (structdelta.git/checkout-revision
                                       repo "shared-name" checkout-dir)]

        (assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest empty-existing-checkout-dir-succeeds
  (testing "empty existing checkout directory succeeds"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            _                   (fs/create-dirs checkout-dir)
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)))))

(deftest checkout-second-commit-matches-content-succeeds
  (testing "checkout works for arbitrary commits, not just the first"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha2]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha2 checkout-dir)]

        (assert-success result)
        (is (= "version 2\n"
               (slurp (str checkout-dir "/file.txt"))))))))

(deftest hex-named-ref-resolves-correctly-succeeds
  (testing "hex-named refs resolve correctly, not rejected as abbreviated SHA"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            _                   (run-git! repo "branch" "abcdef1" sha1)
            result              (structdelta.git/checkout-revision
                                 repo "abcdef1" checkout-dir)]

        (assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest checkout-dir-exists-as-file-gives-error
  (testing "checkout-dir path that exists as a file gives clear error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout-file")
            _                   (spit checkout-dir
                                      "this is a file, not a directory")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-error-matching result
                               #"could not create checkout directory")))))

(deftest detached-head-on-success-succeeds
  (testing "checkout has detached HEAD on success"
    (with-checkout-fixture
      (assert-success result)
      ;; symbolic-ref fails when HEAD is detached
      (is (not= 0
                (git-exit-code! checkout-dir "symbolic-ref" "HEAD"))))))

(deftest checkout-dir-inside-repo-gives-error-no-side-effects
  (testing "validation error produces no filesystem side effects"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str repo "/checkout-inside")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-error-matching result
                               #"must not be inside the source repository")
        (is (not (fs/exists? checkout-dir)))))))

(deftest checkout-dir-with-trailing-separator-succeeds
  (testing "canonical-path normalization handles trailing separator"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout/")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)))))

(deftest head-equals-returned-sha-succeeds
  (testing "checkout HEAD equals the returned :sha"
    (with-checkout-fixture
      (assert-success result)
      (is (= (:sha result)
             (run-git! checkout-dir "rev-parse" "HEAD"))))))

(deftest checkout-has-no-remotes-succeeds
  (testing "init+fetch approach leaves no remote configuration"
    (with-checkout-fixture
      (assert-success result)
      (is (str/blank? (run-git! checkout-dir "remote"))))))

(deftest sibling-directory-with-shared-prefix-succeeds
  (testing "naive starts-with? check would mistake shared-prefix sibling"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/repo-other")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)))))

(defn- create-changed-files-fixture!
  "Create a git repo in dir with two commits for changed-files tests.
  Returns {:repo path :sha1 s :sha2 s}.

  Commit 1 contains: keep.txt, change.txt ('version 1'), gone.txt,
  added.txt, my file.txt.
  Commit 2 changes change.txt ('version 2'), deletes added.txt and
  gone.txt, adds notes.md (non-Clojure), renames keep.txt ->
  kept/file.txt and 'my file.txt' -> 'wörld.txt' (content-preserving,
  via git mv).

  A tag v1.0 is placed on commit 1."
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

(defn- name-status-records
  "Run git diff-tree -r --name-status -M -z in dir and return a set of
  normalised records, for cross-checking changed-files output. Uses
  the same plumbing call as production, so non-ASCII paths are raw."
  [dir sha-a sha-b]
  (let [out (run-git! dir "diff-tree" "-r" "--name-status" "-M" "-z"
                      sha-a sha-b)
        nul (str (char 0))
        tokens (remove str/blank? (loop [sq   out
                                         acc  []]
                                    (let [idx (.indexOf sq nul)]
                                      (if (neg? idx)
                                        (conj acc sq)
                                        (recur (subs sq (inc idx)) (conj acc (subs sq 0 idx)))))))]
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
      (let [{:keys [repo sha1 sha2]} (create-changed-files-fixture! temp-dir)
            result                    (structdelta.git/changed-files
                                       repo sha1 sha2)]

        (assert-success result)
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
      (let [{:keys [repo sha1 sha2]} (create-changed-files-fixture! temp-dir)
            result                    (structdelta.git/changed-files
                                       repo sha1 sha2)]

        (assert-success result)
        (let [path-entries (set (map :path (:files result)))]
          (testing "non-Clojure files are present"
            (is (path-entries "notes.md")
                "added non-Clojure file is listed"))
          (testing "unchanged files do not appear"
            (doseq [unchanged ["keep.txt" "kept/file.txt" "wörld.txt"]]
              (is (not (path-entries unchanged))
                  (str "unchanged path absent: " unchanged)))))))))

(deftest changed-files-matches-git-diff-name-status-succeeds
  (testing "AC1 cross-check: normalised sets match git diff --name-status -M"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (create-changed-files-fixture! temp-dir)
            result                    (structdelta.git/changed-files
                                       repo sha1 sha2)]

        (assert-success result)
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
      (let [{:keys [repo sha1]} (create-changed-files-fixture! temp-dir)
            result               (structdelta.git/changed-files
                                  repo sha1 sha1)]

        (assert-success result)
        (is (= {:files []} result))))))

(deftest parse-name-status-unknown-status-returns-error-succeeds
  (testing "fabricated unknown status token returns {:error ...}, never throws"
    (let [nul (str (char 0))
          result (#'structdelta.git/parse-name-status
                  (str "U" nul "some/path.txt" nul))]
      (is (find result :error))
      (is (re-find #"unknown diff-tree status" (:error result))))))

(deftest parse-name-status-malformed-rename-returns-error-succeeds
  (testing "fabricated malformed rename record returns {:error ...}, never throws"
    (let [nul    (str (char 0))
          result (#'structdelta.git/parse-name-status
                  (str "R100" nul "only-one-path" nul))]
      (is (find result :error))
      (is (re-find #"malformed rename record" (:error result))))))

(deftest changed-files-resolves-tag-and-branch-succeeds
  (testing "AC2: tag and branch inputs resolve like full SHAs"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (create-changed-files-fixture! temp-dir)
            by-sha                    (structdelta.git/changed-files
                                       repo sha1 sha2)
            by-tag                    (structdelta.git/changed-files
                                       repo "v1.0" sha2)]

        (assert-success by-sha)
        (assert-success by-tag)
        (is (= (:files by-sha) (:files by-tag))
            "tag input resolves to the same result as the SHA")))))

(deftest changed-files-branch-input-resolves-succeeds
  (testing "AC2: branch input resolves to the same result as the SHAs"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (create-changed-files-fixture! temp-dir)
            _                         (run-git! repo "branch"
                                                "later-branch" sha2)
            by-sha                    (structdelta.git/changed-files
                                       repo sha1 sha2)
            by-branch                 (structdelta.git/changed-files
                                       repo "v1.0" "later-branch")]

        (assert-success by-sha)
        (assert-success by-branch)
        (is (= (:files by-sha) (:files by-branch))
            "branch inputs resolve to the same result as the SHAs")))))

(deftest changed-files-abbreviated-sha-gives-error-succeeds
  (testing "AC2: abbreviated SHA gives the inherited rejection error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (create-changed-files-fixture! temp-dir)
            result                    (structdelta.git/changed-files
                                       repo (subs sha1 0 7) sha2)]

        (assert-error-matching result
                               #"abbreviated commit SHAs are not accepted")))))

(deftest changed-files-non-repo-path-gives-error-succeeds
  (testing "AC3: non-repo directory path returns {:error ...}, not a throw"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [non-repo (str temp-dir "/not-a-repo")
            _        (fs/create-dirs non-repo)
            result   (structdelta.git/changed-files non-repo "abc" "def")]

        (assert-error-matching result #"not a git repository")))))

(deftest changed-files-unknown-revision-gives-error-succeeds
  (testing "AC3: unknown revision strings return {:error ...}, not a throw"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (create-changed-files-fixture! temp-dir)]

        (assert-error-matching
         (structdelta.git/changed-files repo sha1 "no-such-ref")
         #"revision not found")

        (assert-error-matching
         (structdelta.git/changed-files repo "no-such-ref" sha1)
         #"revision not found")))))
