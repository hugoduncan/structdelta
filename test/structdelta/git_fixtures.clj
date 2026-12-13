(ns structdelta.git-fixtures
  "Shared git fixture helpers for tests in this project."
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [clojure.string :as str]
            [clojure.test :refer [is]]))

(defn assert-success
  "Assert result has no :error. Includes the error value on failure."
  [result]
  (let [e (:error result)]
    (is (nil? e) (str "expected success but got error: " e))))

(defn assert-error-matching
  "Assert result contains :error and its message matches pattern."
  [result pattern]
  (let [e (:error result)]
    (is e (str "expected error but got success: " result))
    (when e
      (is (re-find pattern e)
          (str "expected error matching " pattern
               " but got: " e)))))

(defn run-git-result
  "Run git command in dir with hardened environment, continuing on
  non-zero exit. Returns the result map {:exit n :out s :err s};
  never throws."
  [dir & args]
  (let [{:keys [exit out err]}
        (apply process/shell
               {:dir dir :out :string :err :string :continue true
                :env {"GIT_CONFIG_GLOBAL" "" "GIT_CONFIG_SYSTEM" ""}}
               "git" args)]
    {:exit exit :out out :err err}))

(defn run-git!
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

(defn run-git-exit
  "Run git command in dir. Returns the exit code; never throws."
  [dir & args]
  (:exit (run-git-result dir args)))

(defn write-file!
  "Write name under dir with explicit UTF-8 encoding, so non-ASCII
  file content and names do not depend on the host default charset.
  Parent directories are created if absent."
  [dir name content]
  (let [f (java.io.File. dir name)]
    (fs/create-dirs (.getParentFile f))
    (with-open [w (java.io.OutputStreamWriter.
                   (java.io.FileOutputStream. f) "UTF-8")]
      (.write w content))))

(defn create-simple-fixture!
  "Create a git repo in dir with two commits touching one file.
  Returns {:repo path :sha1 s :sha2 sha2}. Commit 1 has file.txt with
  'version 1'; commit 2 has file.txt with 'version 2'."
  [dir]
  (let [repo-dir (str dir "/repo")]
    (fs/create-dirs repo-dir)
    (run-git! repo-dir "init" "-q")
    (run-git! repo-dir "config" "user.email" "test@example.com")
    (run-git! repo-dir "config" "user.name" "Test User")
    (run-git! repo-dir "config" "commit.gpgsign" "false")
    (run-git! repo-dir "config" "core.autocrlf" "input")
    ;; Keep rename detection independent of host git config.
    (run-git! repo-dir "config" "diff.renames" "true")
    (write-file! repo-dir "file.txt" "version 1\n")
    (run-git! repo-dir "add" ".")
    (run-git! repo-dir "commit" "-q" "-m" "first commit")
    (let [sha1 (run-git! repo-dir "rev-parse" "HEAD")]
      (write-file! repo-dir "file.txt" "version 2\n")
      (run-git! repo-dir "add" ".")
      (run-git! repo-dir "commit" "-q" "-m" "second commit")
      (let [sha2 (run-git! repo-dir "rev-parse" "HEAD")]
        {:repo repo-dir :sha1 sha1 :sha2 sha2}))))

(defn create-changed-files-fixture!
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
    (run-git! repo-dir "config" "core.autocrlf" "input")
    ;; Keep rename detection independent of host git config.
    (run-git! repo-dir "config" "diff.renames" "true")
    ;; First commit
    (write-file! repo-dir "keep.txt" "keep me\n")
    (write-file! repo-dir "change.txt" "version 1\n")
    (write-file! repo-dir "gone.txt" "to be deleted\n")
    (write-file! repo-dir "my file.txt" "space in name\n")
    (write-file! repo-dir "added.txt" "temporary addition\n")
    (run-git! repo-dir "add" ".")
    (run-git! repo-dir "commit" "-q" "-m" "first commit")
    (let [sha1 (run-git! repo-dir "rev-parse" "HEAD")]
      ;; Second commit: content-preserving renames
      (fs/create-dirs (str repo-dir "/kept"))
      (run-git! repo-dir "mv" "keep.txt" "kept/file.txt")
      (run-git! repo-dir "mv" "my file.txt" "wörld.txt")
      (run-git! repo-dir "rm" "-q" "added.txt" "gone.txt")
      (write-file! repo-dir "change.txt" "version 2\n")
      ;; notes.md is a non-Clojure file added in this commit.
      (write-file! repo-dir "notes.md" "# notes\n")
      (run-git! repo-dir "add" ".")
      (run-git! repo-dir "commit" "-q" "-m" "second commit")
      (let [sha2 (run-git! repo-dir "rev-parse" "HEAD")]
        (run-git! repo-dir "tag" "v1.0" sha1)
        {:repo repo-dir :sha1 sha1 :sha2 sha2}))))
