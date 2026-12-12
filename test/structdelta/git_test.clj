(ns structdelta.git-test
  (:require
   [babashka.process :as process]
   [clojure.string :as str]
   [clojure.test :refer [deftest is]]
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

(defn- git-exit-code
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
    (is (re-find pattern e)
        (str "expected error matching " pattern " but got: " e))))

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

(deftest checkout-older-commit-matches-content
  ;; AC1: two-commit fixture; older commit checked out; file content matches that commit
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout")
          result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

      (assert-success result)

      ;; Verify file content matches first commit
      (let [content (slurp (str checkout-dir "/file.txt"))]
        (is (= "version 1\n" content))))))

(deftest checkout-is-shallow
  ;; AC2: rev-list --count HEAD = 1 in the checkout
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout")
          result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

      (assert-success result)

      ;; Verify shallow: only one commit in history
      (let [count-str (run-git! checkout-dir "rev-list" "--count" "HEAD")
            count     (Integer/parseInt count-str)]
        (is (= 1 count))))))

(deftest return-map-path-equals-input-directory
  ;; AC3: :path in return map equals the input directory
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout")
          result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

      (assert-success result)
      (is (= checkout-dir (:path result))))))

(deftest return-map-path-is-valid-git-repo
  ;; AC3: :path in return map is a valid git repository
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout")
          result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

      (assert-success result)
      (let [git-dir (run-git! checkout-dir "rev-parse" "--git-dir")]
        (is (not (str/blank? git-dir)))))))

(deftest tag-resolves-to-same-sha
  ;; AC3: tag input resolves to the same full SHA as the commit itself
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout-tag")]

      ;; Create tag pointing to first commit
      (run-git! repo "tag" "-a" "v1.0" sha1 "-m" "tag v1.0")

      ;; Checkout by tag
      (let [result (structdelta.git/checkout-revision repo "v1.0" checkout-dir)]
        (assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest branch-resolves-to-same-sha
  ;; AC3: branch input resolves to the same full SHA as the commit itself
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout-branch")]

      ;; Create branch pointing to first commit
      (run-git! repo "branch" "release-v1" sha1)

      ;; Checkout by branch
      (let [result (structdelta.git/checkout-revision repo "release-v1" checkout-dir)]
        (assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest source-repo-working-tree-clean-after-checkout
  ;; AC4: source repo working tree is clean after call
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout")]

      (structdelta.git/checkout-revision repo sha1 checkout-dir)

      (let [status (run-git! repo "status" "--porcelain")]
        (is (= "" status))))))

(deftest source-repo-refs-unchanged-after-checkout
  ;; AC4: source repo refs unchanged after call
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout")
          refs-before         (run-git! repo "show-ref")]

      (structdelta.git/checkout-revision repo sha1 checkout-dir)

      (let [refs-after (run-git! repo "show-ref")]
        (is (= refs-before refs-after))))))

(deftest non-repo-path-gives-error
  ;; AC5: non-repo path gives clear error
  (with-temp-dir
    (let [non-repo     (str temp-dir "/not-a-repo")
          checkout-dir (str temp-dir "/checkout")]

      ;; Create the directory so it exists but is not a git repo
      (.mkdirs (File. non-repo))

      (let [result (structdelta.git/checkout-revision non-repo "abc123" checkout-dir)]
        (assert-error-matching result #"not a git repository")))))

(deftest unknown-revision-gives-error
  ;; AC5: unknown revision gives clear error
  (with-temp-dir
    (let [{:keys [repo]} (create-fixture-repo! temp-dir)
          checkout-dir   (str temp-dir "/checkout")
          sha-zero       "0000000000000000000000000000000000000000"
          result         (structdelta.git/checkout-revision repo sha-zero checkout-dir)]

      (assert-error-matching result #"revision not found"))))

(deftest non-empty-checkout-dir-gives-error
  ;; AC5: non-empty checkout directory gives clear error
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout")]

      ;; Create non-empty directory
      (.mkdirs (File. checkout-dir))
      (spit (str checkout-dir "/existing.txt") "content")

      (let [result (structdelta.git/checkout-revision repo sha1 checkout-dir)]
        (assert-error-matching result #"already exists and is not empty")))))

(deftest checkout-dir-inside-repo-gives-error
  ;; AC5: checkout directory inside source repo gives error
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          inside-dir           (str repo "/checkout-inside")
          result               (structdelta.git/checkout-revision
                                repo sha1 inside-dir)]

      (assert-error-matching result #"must not be inside the source repository"))))

(deftest checkout-dir-equal-to-repo-gives-error
  ;; AC5: checkout directory equal to source repo gives error
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          result               (structdelta.git/checkout-revision repo sha1 repo)]

      (assert-error-matching result #"must not be inside the source repository"))))

(deftest abbreviated-sha-gives-error
  ;; Abbreviated SHA (7-39 hex) gives dedicated rejection message
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout")
          abbreviated         (subs sha1 0 7)
          result              (structdelta.git/checkout-revision
                               repo abbreviated checkout-dir)]

      (assert-error-matching result #"abbreviated commit SHAs are not accepted"))))

(deftest directory-creation-with-missing-parents
  ;; Directory creation: missing parents are created (R2/Q5)
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/deep/nested/path/checkout")
          ;; Fresh temp dir — /deep does not exist. Success proves parents were created.
          result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

      (assert-success result))))

(deftest non-existent-repo-path-gives-error
  ;; R7: non-existent repo path gives clear error, not exception
  (with-temp-dir
    (let [non-existent (str temp-dir "/does-not-exist")
          checkout-dir (str temp-dir "/checkout")
          ;; Directory does not exist — function should handle gracefully
          result       (structdelta.git/checkout-revision
                        non-existent "abc123" checkout-dir)]

      (assert-error-matching result #"not a git repository"))))

(deftest head-specifier-gives-error
  ;; D3: HEAD specifier is rejected
  (with-temp-dir
    (let [{:keys [repo]}       (create-fixture-repo! temp-dir)
          checkout-dir         (str temp-dir "/checkout")
          result               (structdelta.git/checkout-revision
                                repo "HEAD" checkout-dir)]

      (assert-error-matching result #"revision not found"))))

(deftest relative-specifier-gives-error
  ;; D3: relative specifier like main~1 is rejected
  (with-temp-dir
    (let [{:keys [repo]}       (create-fixture-repo! temp-dir)
          checkout-dir         (str temp-dir "/checkout")
          result               (structdelta.git/checkout-revision
                                repo "main~1" checkout-dir)]

      (assert-error-matching result #"revision not found"))))

(deftest tag-and-branch-same-name-resolves-to-tag
  ;; Tag and branch with same name: fully qualified ref resolves to tag (not ambiguous)
  (with-temp-dir
    (let [{:keys [repo sha1 sha2]} (create-fixture-repo! temp-dir)
          checkout-dir              (str temp-dir "/checkout")]

      ;; Create tag and branch with same name pointing to different commits
      (run-git! repo "tag" "-a" "shared-name" sha1 "-m" "tag at first commit")
      (run-git! repo "branch" "shared-name" sha2)

      ;; Checkout by name — should resolve to tag (refs/tags/ checked first)
      (let [result (structdelta.git/checkout-revision repo "shared-name" checkout-dir)]
        (assert-success result)
        ;; Should get the tag's SHA, not the branch's SHA
        (is (= sha1 (:sha result)))))))

(deftest empty-existing-checkout-dir-succeeds
  ;; R2: empty existing checkout directory succeeds
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout")]

      ;; Create an empty directory (exists but is empty)
      (.mkdirs (File. checkout-dir))

      ;; Checkout should succeed into the empty directory
      (let [result (structdelta.git/checkout-revision repo sha1 checkout-dir)]
        (assert-success result)))))

(deftest checkout-second-commit-matches-content
  ;; Checkout works for arbitrary commits, not just the first
  (with-temp-dir
    (let [{:keys [repo sha2]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout")
          result              (structdelta.git/checkout-revision repo sha2 checkout-dir)]

      (assert-success result)

      ;; Verify file content matches second commit
      (let [content (slurp (str checkout-dir "/file.txt"))]
        (is (= "version 2\n" content))))))

(deftest hex-named-ref-resolves-correctly
  ;; R1: hex-named refs (e.g. 'abcdef1') resolve correctly,
  ;; not rejected as abbreviated SHA
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout")]

      ;; Create a branch named with 7 hex characters
      (run-git! repo "branch" "abcdef1" sha1)

      ;; Checkout by the hex-named branch — should succeed,
      ;; not be rejected as abbreviated SHA
      (let [result (structdelta.git/checkout-revision repo "abcdef1" checkout-dir)]
        (assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest checkout-dir-exists-as-file-gives-error
  ;; R7: checkout-dir path that exists as a file gives clear error
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout-file")]

      ;; Create a file at the checkout-dir path
      (spit checkout-dir "this is a file, not a directory")

      ;; Checkout should fail with clear error about directory creation
      (let [result (structdelta.git/checkout-revision repo sha1 checkout-dir)]
        (assert-error-matching result #"could not create checkout directory")))))

(deftest detached-head-on-success
  ;; Design invariant: checkout has detached HEAD on success
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout")
          result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

      (assert-success result)

      ;; Verify HEAD is detached: symbolic-ref should fail (exit non-zero)
      ;; In a detached HEAD state, there's no symbolic reference for HEAD
      (let [exit-code (git-exit-code checkout-dir "symbolic-ref" "HEAD")]
        (is (not= 0 exit-code))))))

(deftest validation-errors-produce-no-side-effects
  ;; Design invariant: validation errors produce no side effects
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str repo "/checkout-inside")
          result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

      (assert-error-matching result #"must not be inside the source repository")

      ;; Verify the checkout directory was not created
      (is (not (.exists (File. checkout-dir)))))))

(deftest checkout-dir-with-trailing-separator-succeeds
  ;; Canonical-path normalization handles trailing separator boundary
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout/")
          result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

      (assert-success result))))

(deftest head-equals-returned-sha
  ;; AC3: checkout HEAD equals the returned :sha
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout")
          result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

      (assert-success result)

      (let [head-sha (run-git! checkout-dir "rev-parse" "HEAD")]
        (is (= head-sha (:sha result)))))))

(deftest checkout-has-no-remotes
  ;; D6: init+fetch approach leaves no remote configuration in checkout
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/checkout")
          result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

      (assert-success result)

      (let [remotes (run-git! checkout-dir "remote")]
        (is (str/blank? remotes))))))

(deftest sibling-directory-with-shared-prefix-succeeds
  ;; D5: canonical-path check prevents false matches on
  ;; sibling directories with shared prefixes (e.g. /tmp/repo vs /tmp/repo-other)
  (with-temp-dir
    (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
          checkout-dir        (str temp-dir "/repo-other")
          result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

      (assert-success result))))
