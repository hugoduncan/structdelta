(ns structdelta.git-test
  (:require
   [babashka.process :as process]
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [structdelta.git])
  (:import (java.io File)
           (java.nio.file Files)))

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

(defn- temp-dir!
  "Create a temporary directory. Returns its path."
  []
  (let [f (Files/createTempDirectory
           "structdelta-git-test"
           (into-array java.nio.file.attribute.FileAttribute []))]
    (.toString f)))

(defn- delete-recursively!
  "Delete file or directory recursively."
  [^File f]
  (when (.exists f)
    (doseq [child (.listFiles f)]
      (delete-recursively! child))
    (.delete f)))

(defmacro with-temp-dir
  "Execute body with a fresh temp directory bound to temp-dir. Cleans up after."
  {:clj-kondo/macroexpand-hook true}
  [& body]
  `(let [td# (temp-dir!)]
     (try
       (let [~'temp-dir td#]
         ~@body)
       (finally
         (delete-recursively! (File. td#))))))

(defn- create-fixture-repo!
  "Create a git repo in dir with two commits. Returns {:repo path :sha1 s :sha2 s}.
  Commit 1 has file.txt with 'version 1'.
  Commit 2 has file.txt with 'version 2'."
  [dir]
  (let [repo-dir (str dir "/repo")]
    (.mkdirs (File. repo-dir))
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

(deftest checkout-first-commit-matches-content-succeeds
  (testing "file content matches the checked-out commit"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)
        (is (= "version 1\n"
               (slurp (str checkout-dir "/file.txt"))))))))

(deftest checkout-is-shallow-succeeds
  (testing "checkout has exactly one commit in history"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)
        (let [count-str
              (run-git! checkout-dir "rev-list" "--count" "HEAD")
              count (Integer/parseInt count-str)]
          (is (= 1 count)))))))

(deftest return-map-path-equals-input-directory-succeeds
  (testing ":path in return map equals the input directory"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)
        (is (= checkout-dir (:path result)))))))

(deftest return-map-path-is-valid-git-repo-succeeds
  (testing ":path in return map is a valid git repository"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)
        (let [git-dir
              (run-git! checkout-dir "rev-parse" "--git-dir")]
          (is (not (str/blank? git-dir))))))))

(deftest tag-resolves-to-same-sha-succeeds
  (testing "tag input resolves to the same full SHA"
    (with-temp-dir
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
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout-branch")
            _                   (run-git! repo "branch" "release-v1" sha1)
            result              (structdelta.git/checkout-revision
                                 repo "release-v1" checkout-dir)]

        (assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest source-repo-working-tree-clean-after-checkout-succeeds
  (testing "source repo working tree is clean after call"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)
        (is (= "" (run-git! repo "status" "--porcelain")))))))

(deftest source-repo-refs-unchanged-after-checkout-succeeds
  (testing "source repo refs unchanged after call"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            refs-before         (run-git! repo "show-ref")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)
        (is (= refs-before (run-git! repo "show-ref")))))))

(deftest non-repo-path-gives-error
  (testing "non-repo path gives clear error"
    (with-temp-dir
      (let [non-repo     (str temp-dir "/not-a-repo")
            checkout-dir (str temp-dir "/checkout")
            _            (.mkdirs (File. non-repo))
            result       (structdelta.git/checkout-revision
                          non-repo "abc123" checkout-dir)]

        (assert-error-matching result #"not a git repository")))))

(deftest unknown-revision-gives-error
  (testing "unknown revision gives clear error"
    (with-temp-dir
      (let [{:keys [repo]} (create-fixture-repo! temp-dir)
            checkout-dir   (str temp-dir "/checkout")
            sha-zero       "0000000000000000000000000000000000000000"
            result         (structdelta.git/checkout-revision
                            repo sha-zero checkout-dir)]

        (assert-error-matching result #"revision not found")))))

(deftest non-empty-checkout-dir-gives-error
  (testing "non-empty checkout directory gives clear error"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            _                   (.mkdirs (File. checkout-dir))
            _                   (spit (str checkout-dir "/existing.txt")
                                      "content")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-error-matching result
                               #"already exists and is not empty")))))

(deftest checkout-dir-inside-repo-gives-error
  (testing "checkout directory inside source repo gives error"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            inside-dir           (str repo "/checkout-inside")
            result               (structdelta.git/checkout-revision
                                  repo sha1 inside-dir)]

        (assert-error-matching result
                               #"must not be inside the source repository")))))

(deftest checkout-dir-equal-to-repo-gives-error
  (testing "checkout directory equal to source repo gives error"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            result               (structdelta.git/checkout-revision
                                  repo sha1 repo)]

        (assert-error-matching result
                               #"must not be inside the source repository")))))

(deftest abbreviated-sha-gives-error
  (testing "abbreviated SHA gives dedicated rejection message"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            abbreviated         (subs sha1 0 7)
            result              (structdelta.git/checkout-revision
                                 repo abbreviated checkout-dir)]

        (assert-error-matching result
                               #"abbreviated commit SHAs are not accepted")))))

(deftest directory-creation-with-missing-parents-succeeds
  (testing "missing parents are created"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/deep/nested/path/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)))))

(deftest non-existent-repo-path-gives-error
  (testing "non-existent repo path gives clear error, not exception"
    (with-temp-dir
      (let [non-existent (str temp-dir "/does-not-exist")
            checkout-dir (str temp-dir "/checkout")
            result       (structdelta.git/checkout-revision
                          non-existent "abc123" checkout-dir)]

        (assert-error-matching result #"not a git repository")))))

(deftest head-specifier-gives-error
  (testing "HEAD specifier is rejected"
    (with-temp-dir
      (let [{:keys [repo]}       (create-fixture-repo! temp-dir)
            checkout-dir         (str temp-dir "/checkout")
            result               (structdelta.git/checkout-revision
                                  repo "HEAD" checkout-dir)]

        (assert-error-matching result #"revision not found")))))

(deftest unresolvable-specifier-gives-error
  (testing "unresolvable specifier like main~1 gives revision not found"
    (with-temp-dir
      (let [{:keys [repo]}       (create-fixture-repo! temp-dir)
            checkout-dir         (str temp-dir "/checkout")
            result               (structdelta.git/checkout-revision
                                  repo "main~1" checkout-dir)]

        (assert-error-matching result #"revision not found")))))

(deftest tag-and-branch-same-name-resolves-to-tag-succeeds
  (testing "fully qualified ref resolves to tag, not branch"
    (with-temp-dir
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
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            _                   (.mkdirs (File. checkout-dir))
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)))))

(deftest checkout-second-commit-matches-content-succeeds
  (testing "checkout works for arbitrary commits, not just the first"
    (with-temp-dir
      (let [{:keys [repo sha2]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha2 checkout-dir)]

        (assert-success result)
        (is (= "version 2\n"
               (slurp (str checkout-dir "/file.txt"))))))))

(deftest hex-named-ref-resolves-correctly-succeeds
  (testing "hex-named refs resolve correctly, not rejected as abbreviated SHA"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            _                   (run-git! repo "branch" "abcdef1" sha1)
            result              (structdelta.git/checkout-revision
                                 repo "abcdef1" checkout-dir)]

        (assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest checkout-dir-exists-as-file-gives-error
  (testing "checkout-dir path that exists as a file gives clear error"
    (with-temp-dir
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
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)
        ;; symbolic-ref fails when HEAD is detached
        (is (not= 0
                  (git-exit-code! checkout-dir "symbolic-ref" "HEAD")))))))

(deftest checkout-dir-inside-repo-gives-error-no-side-effects
  (testing "validation error produces no filesystem side effects"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str repo "/checkout-inside")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-error-matching result
                               #"must not be inside the source repository")
        (is (not (.exists (File. checkout-dir))))))))

(deftest checkout-dir-with-trailing-separator-succeeds
  (testing "canonical-path normalization handles trailing separator"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout/")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)))))

(deftest head-equals-returned-sha-succeeds
  (testing "checkout HEAD equals the returned :sha"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)
        (is (= (:sha result)
               (run-git! checkout-dir "rev-parse" "HEAD")))))))

(deftest checkout-has-no-remotes-succeeds
  (testing "init+fetch approach leaves no remote configuration"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)
        (is (str/blank? (run-git! checkout-dir "remote")))))))

(deftest sibling-directory-with-shared-prefix-succeeds
  (testing "naive starts-with? check would mistake shared-prefix sibling"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/repo-other")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (assert-success result)))))
