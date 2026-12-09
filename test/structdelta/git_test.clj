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
               {:dir dir :out :string :err :string}
               "git" args)]
    (when-not (zero? exit)
      (throw (ex-info (str "git failed: " (str/join " " args))
                      {:exit exit :out out :err err})))
    (str/trim out)))

(defn- temp-dir!
  "Create a temporary directory. Returns its path."
  []
  (let [f (Files/createTempDirectory "structdelta-git-test"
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

    ;; Initialize repo
    (run-git! repo-dir "init" "-q")
    (run-git! repo-dir "config" "user.email" "test@example.com")
    (run-git! repo-dir "config" "user.name" "Test User")

    ;; First commit
    (spit (str repo-dir "/file.txt") "version 1\n")
    (run-git! repo-dir "add" ".")
    (run-git! repo-dir "commit" "-q" "-m" "first commit")
    (let [sha1 (run-git! repo-dir "rev-parse" "HEAD")]

      ;; Second commit
      (spit (str repo-dir "/file.txt") "version 2\n")
      (run-git! repo-dir "add" ".")
      (run-git! repo-dir "commit" "-q" "-m" "second commit")
      (let [sha2 (run-git! repo-dir "rev-parse" "HEAD")]
        {:repo repo-dir :sha1 sha1 :sha2 sha2}))))

(deftest ac1-checkout-older-commit-matches-content
  ;; Tests that checking out an older commit produces file content matching that commit
  (testing "AC1: two-commit fixture; older commit checked out; file content matches that commit"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

        (is (nil? (:error result)))
        (is (= checkout-dir (:path result)))
        (is (= sha1 (:sha result)))

        ;; Verify file content matches first commit
        (let [content (slurp (str checkout-dir "/file.txt"))]
          (is (= "version 1\n" content)))))))

(deftest ac2-checkout-is-shallow
  ;; Tests that the checkout is shallow with only one commit in history
  (testing "AC2: rev-list --count HEAD = 1 in the checkout"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

        (is (nil? (:error result)))

        ;; Verify shallow: only one commit in history
        (let [count-str (run-git! checkout-dir "rev-list" "--count" "HEAD")
              count     (Integer/parseInt count-str)]
          (is (= 1 count)))))))

(deftest ac3-return-map-and-revision-forms
  ;; Tests that the return map has correct structure and path is a valid git repo
  (testing "AC3: return map has :path and :sha; path is a repo; HEAD equals SHA"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

        ;; Check return map structure
        (is (nil? (:error result)))
        (is (contains? result :path))
        (is (contains? result :sha))
        (is (= checkout-dir (:path result)))
        (is (= sha1 (:sha result)))

        ;; Verify path is a git repo
        (let [git-dir (run-git! checkout-dir "rev-parse" "--git-dir")]
          (is (not (str/blank? git-dir))))

        ;; Verify HEAD equals SHA
        (let [head-sha (run-git! checkout-dir "rev-parse" "HEAD")]
          (is (= sha1 head-sha)))))))

(deftest ac3-tag-resolves-to-same-sha
  ;; Tests that tag input resolves to the same full SHA as the commit itself
  (testing "AC3: tag input resolves to the same full SHA as the commit itself"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout-tag")]

        ;; Create tag pointing to first commit
        (run-git! repo "tag" "-a" "v1.0" sha1 "-m" "tag v1.0")

        ;; Checkout by tag
        (let [result (structdelta.git/checkout-revision repo "v1.0" checkout-dir)]
          (is (nil? (:error result)))
          (is (= sha1 (:sha result))))))))

(deftest ac3-branch-resolves-to-same-sha
  ;; Tests that branch input resolves to the same full SHA as the commit itself
  (testing "AC3: branch input resolves to the same full SHA as the commit itself"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout-branch")]

        ;; Create branch pointing to first commit
        (run-git! repo "branch" "release-v1" sha1)

        ;; Checkout by branch
        (let [result (structdelta.git/checkout-revision repo "release-v1" checkout-dir)]
          (is (nil? (:error result)))
          (is (= sha1 (:sha result))))))))

(deftest ac4-source-repo-unchanged
  ;; Tests that the source repository is not modified after a successful checkout
  (testing "AC4: source repo clean and refs unchanged after call"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            refs-before         (run-git! repo "show-ref")
            result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

        (is (nil? (:error result)))

        ;; Verify working tree is clean
        (let [status (run-git! repo "status" "--porcelain")]
          (is (= "" status)))

        ;; Verify refs unchanged
        (let [refs-after (run-git! repo "show-ref")]
          (is (= refs-before refs-after)))))))

(deftest ac5-non-repo-path-gives-error
  ;; Tests that a non-repository path produces a clear error message
  (testing "AC5: non-repo path gives clear error"
    (with-temp-dir
      (let [non-repo     (str temp-dir "/not-a-repo")
            checkout-dir (str temp-dir "/checkout")]

        ;; Create the directory so it exists but is not a git repo
        (.mkdirs (File. non-repo))

        (let [result (structdelta.git/checkout-revision non-repo "abc123" checkout-dir)]
          (is (find result :error))
          (is (re-find #"not a git repository" (:error result))))))))

(deftest ac5-unknown-revision-gives-error
  ;; Tests that an unknown revision produces a clear error message
  (testing "AC5: unknown revision gives clear error"
    (with-temp-dir
      (let [{:keys [repo]} (create-fixture-repo! temp-dir)
            checkout-dir   (str temp-dir "/checkout")
            result         (structdelta.git/checkout-revision repo "0000000000000000000000000000000000000000" checkout-dir)]

        (is (find result :error))
        (is (re-find #"revision not found" (:error result)))))))

(deftest ac5-non-empty-checkout-dir-gives-error
  ;; Tests that a non-empty checkout directory produces a clear error message
  (testing "AC5: non-empty checkout directory gives clear error"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")]

        ;; Create non-empty directory
        (.mkdirs (File. checkout-dir))
        (spit (str checkout-dir "/existing.txt") "content")

        (let [result (structdelta.git/checkout-revision repo sha1 checkout-dir)]
          (is (find result :error))
          (is (re-find #"already exists and is not empty" (:error result))))))))

(deftest ac5-checkout-inside-repo-gives-error
  ;; Tests that a checkout directory inside the source repository produces a clear error
  (testing "AC5: checkout directory inside source repository gives clear error"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str repo "/checkout-inside")
            result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

        (is (find result :error))
        (is (re-find #"must not be inside the source repository" (:error result)))))))

(deftest ac5-checkout-equal-to-repo-gives-error
  ;; Tests that a checkout directory equal to the source repository produces a clear error
  (testing "AC5: checkout directory equal to source repository gives clear error"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            result              (structdelta.git/checkout-revision repo sha1 repo)]

        (is (find result :error))
        (is (re-find #"must not be inside the source repository" (:error result)))))))

(deftest abbreviated-sha-rejected
  ;; Tests that abbreviated commit SHAs are rejected with a dedicated error message
  (testing "Abbreviated SHA (7-39 hex) gives dedicated rejection message"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            abbreviated         (subs sha1 0 7)
            result              (structdelta.git/checkout-revision repo abbreviated checkout-dir)]

        (is (find result :error))
        (is (re-find #"abbreviated commit SHAs are not accepted" (:error result)))))))

(deftest directory-creation-with-missing-parents
  ;; Tests that missing parent directories are created automatically
  (testing "Directory creation: missing parents are created (R2/Q5)"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/deep/nested/path/checkout")
            ;; Fresh temp dir — /deep does not exist. Success proves parents were created.
            result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

        (is (nil? (:error result)))))))

(deftest non-existent-repo-path-gives-error
  ;; Tests that a non-existent repository path produces a clear error, not an exception
  (testing "R7: non-existent repo path gives clear error, not exception"
    (with-temp-dir
      (let [non-existent (str temp-dir "/does-not-exist")
            checkout-dir (str temp-dir "/checkout")
            ;; Directory does not exist — function should handle gracefully
            result       (structdelta.git/checkout-revision non-existent "abc123" checkout-dir)]

        (is (find result :error))
        (is (re-find #"not a git repository" (:error result)))))))

(deftest head-rejected
  ;; Tests that HEAD is rejected as a revision specifier
  (testing "D3: HEAD is rejected as revision specifier"
    (with-temp-dir
      (let [{:keys [repo]} (create-fixture-repo! temp-dir)
            checkout-dir   (str temp-dir "/checkout")
            result         (structdelta.git/checkout-revision repo "HEAD" checkout-dir)]

        (is (find result :error))
        (is (re-find #"revision not found" (:error result)))))))

(deftest relative-specifier-rejected
  ;; Tests that relative specifiers like main~1 are rejected
  (testing "D3: relative specifier like main~1 is rejected"
    (with-temp-dir
      (let [{:keys [repo]} (create-fixture-repo! temp-dir)
            checkout-dir   (str temp-dir "/checkout")
            result         (structdelta.git/checkout-revision repo "main~1" checkout-dir)]

        (is (find result :error))
        (is (re-find #"revision not found" (:error result)))))))

(deftest tag-and-branch-same-name-resolves-to-tag
  ;; Tests that when a tag and branch share the same name, the tag is resolved (not ambiguous)
  (testing "Tag and branch with same name: fully qualified ref resolves to tag (not ambiguous)"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")]

        ;; Create a second commit so we can have different SHAs for tag vs branch
        (spit (str repo "/file.txt") "version 3\n")
        (run-git! repo "add" ".")
        (run-git! repo "commit" "-q" "-m" "third commit")
        (let [sha2 (run-git! repo "rev-parse" "HEAD")]

          ;; Create tag and branch with same name pointing to different commits
          (run-git! repo "tag" "-a" "shared-name" sha1 "-m" "tag at first commit")
          (run-git! repo "branch" "shared-name" sha2)

          ;; Checkout by name — should resolve to tag (refs/tags/ checked first)
          (let [result (structdelta.git/checkout-revision repo "shared-name" checkout-dir)]
            (is (nil? (:error result)))
            ;; Should get the tag's SHA, not the branch's SHA
            (is (= sha1 (:sha result)))))))))

(deftest empty-existing-checkout-dir-succeeds
  ;; Tests that an existing but empty checkout directory succeeds (boundary between non-existent and non-empty)
  (testing "R2: empty existing checkout directory succeeds"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")]

        ;; Create an empty directory (exists but is empty)
        (.mkdirs (File. checkout-dir))

        ;; Checkout should succeed into the empty directory
        (let [result (structdelta.git/checkout-revision repo sha1 checkout-dir)]
          (is (nil? (:error result)))
          (is (= checkout-dir (:path result)))
          (is (= sha1 (:sha result))))))))

(deftest checkout-second-commit-matches-content
  ;; Tests that checking out the second commit produces file content matching that commit
  (testing "Checkout works for arbitrary commits, not just the first"
    (with-temp-dir
      (let [{:keys [repo sha2]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision repo sha2 checkout-dir)]

        (is (nil? (:error result)))
        (is (= checkout-dir (:path result)))
        (is (= sha2 (:sha result)))

        ;; Verify file content matches second commit
        (let [content (slurp (str checkout-dir "/file.txt"))]
          (is (= "version 2\n" content)))))))

(deftest hex-named-ref-resolves-correctly
  ;; Tests that a branch or tag named with 7 hex characters resolves as a ref, not rejected as abbreviated SHA
  (testing "R1: hex-named refs (e.g. 'abcdef1') resolve correctly, not rejected as abbreviated SHA"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")]

        ;; Create a branch named with 7 hex characters
        (run-git! repo "branch" "abcdef1" sha1)

        ;; Checkout by the hex-named branch — should succeed, not be rejected as abbreviated SHA
        (let [result (structdelta.git/checkout-revision repo "abcdef1" checkout-dir)]
          (is (nil? (:error result)))
          (is (= sha1 (:sha result))))))))

(deftest checkout-dir-exists-as-file-gives-error
  ;; Tests that when checkout-dir is an existing file, the function gives a clear error
  (testing "R7: checkout-dir path that exists as a file gives clear error"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout-file")]

        ;; Create a file at the checkout-dir path
        (spit checkout-dir "this is a file, not a directory")

        ;; Checkout should fail with clear error about directory creation
        (let [result (structdelta.git/checkout-revision repo sha1 checkout-dir)]
          (is (find result :error))
          (is (re-find #"could not create checkout directory" (:error result))))))))

(deftest detached-head-on-success
  ;; Tests that successful checkout produces a detached HEAD state
  (testing "Design invariant: checkout has detached HEAD on success"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

        (is (nil? (:error result)))

        ;; Verify HEAD is detached: symbolic-ref should fail (exit non-zero)
        ;; In a detached HEAD state, there's no symbolic reference for HEAD
        (let [{:keys [exit]} (process/shell
                              {:dir checkout-dir :out :string :err :string :continue true}
                              "git" "symbolic-ref" "HEAD")]
          (is (not= 0 exit)))))))

(deftest validation-errors-produce-no-side-effects
  ;; Tests that validation errors do not create or modify the filesystem
  (testing "Design invariant: validation errors produce no side effects"
    (with-temp-dir
      (let [{:keys [repo sha1]} (create-fixture-repo! temp-dir)
            checkout-dir        (str repo "/checkout-inside")
            result              (structdelta.git/checkout-revision repo sha1 checkout-dir)]

        (is (find result :error))

        ;; Verify the checkout directory was not created
        (is (not (.exists (File. checkout-dir))))))))
