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
               ;; Suite precondition: :env is merged over the full
               ;; host environment before spawn, so an inherited
               ;; GIT_DIR reaches git (verified on both runtimes,
               ;; babashka.process 0.6.26); nil values are not a way
               ;; to remove it (git rejects GIT_DIR=""). Empirically
               ;; git's discovery still honours --dir on every case
               ;; tried; a hostile inherited value is out of scope.
               {:dir dir :out :string :err :string :continue true
                :env {"GIT_CONFIG_GLOBAL" "" "GIT_CONFIG_SYSTEM" ""}}
               "git" args)]
    {:exit exit :out out :err err}))

(defn run-git!
  "Run git command in dir. Throws on non-zero exit. Shares the
  suite precondition documented in run-git-result: an inherited
  GIT_DIR reaches git and cannot be removed via a nil :env value."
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

(defn init-repo!
  "Create and initialise a hermetic git repo in dir: empty env, no
  global config, deterministic commit signing/line endings/rename
  detection. Hermiticity-critical settings live here so future fixes
  apply to every fixture."
  [dir]
  (fs/create-dirs dir)
  ;; --template= overrides a host GIT_TEMPLATE_DIR so template files
  ;; cannot leak into the fixture .git directory.
  (run-git! dir "init" "-q" "--template=")
  (run-git! dir "config" "user.email" "test@example.com")
  (run-git! dir "config" "user.name" "Test User")
  (run-git! dir "config" "commit.gpgsign" "false")
  (run-git! dir "config" "core.autocrlf" "input")
  ;; Keep rename detection independent of host git config.
  (run-git! dir "config" "diff.renames" "true")
  dir)

(defn create-simple-fixture!
  "Create a git repo in dir with two commits touching one file.
  Returns {:repo path :sha1 s :sha2 sha2}. Commit 1 has file.txt with
  'version 1'; commit 2 has file.txt with 'version 2'."
  [dir]
  (let [repo-dir (init-repo! (str dir "/repo"))]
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
  (let [repo-dir (init-repo! (str dir "/repo"))]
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
      ;; The non-ASCII name is passed as a git argument, so its
      ;; encoding follows the platform native charset (JVM:
      ;; sun.jnu.encoding), not the UTF-8 writer charset above. This
      ;; suite assumes a UTF-8 native encoding (precondition).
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

(defn create-divergent-fixture!
  "Create a git repo whose history forks: the base commit is the common
  ancestor, then branch `side` and the original branch each add one
  file. Returns {:repo path :base s :sha-main s :sha-side s}. Comparing
  across the fork (tree-to-tree) reports files present in only one
  tree; a merge-base or HEAD-comparison regression would give
  different results."
  [dir]
  (let [repo-dir (init-repo! (str dir "/repo"))]
    (write-file! repo-dir "base.txt" "common\n")
    (run-git! repo-dir "add" ".")
    (run-git! repo-dir "commit" "-q" "-m" "base commit")
    (let [base (run-git! repo-dir "rev-parse" "HEAD")]
      (run-git! repo-dir "checkout" "-q" "-b" "side" base)
      (write-file! repo-dir "side.txt" "side\n")
      (run-git! repo-dir "add" ".")
      (run-git! repo-dir "commit" "-q" "-m" "side commit")
      (let [sha-side (run-git! repo-dir "rev-parse" "HEAD")]
        ;; Return to the original branch; `git switch -` uses the
        ;; previous HEAD, so it does not depend on the default-branch
        ;; name.
        (run-git! repo-dir "switch" "-")
        (write-file! repo-dir "main.txt" "main\n")
        (run-git! repo-dir "add" ".")
        (run-git! repo-dir "commit" "-q" "-m" "main commit")
        (let [sha-main (run-git! repo-dir "rev-parse" "HEAD")]
          {:repo      repo-dir
           :base      base
           :sha-main  sha-main
           :sha-side  sha-side})))))

(defn write-binary-file!
  "Write raw bytes under dir/name. Parent directories are created if
  absent."
  [dir name bytes-vec]
  (let [f (java.io.File. dir name)]
    (fs/create-dirs (.getParentFile f))
    (with-open [out (java.io.FileOutputStream. f)]
      (.write out (byte-array
                   (map (fn [b] (if (> b 127) (- b 256) b))
                        bytes-vec))))))

(defn create-binary-fixture!
  "Create a git repo in dir with two commits that change one binary
  file named bin.dat (plain ASCII name; the interesting bytes are in
  the content: NUL and invalid UTF-8), so trimming/encoding 'helps'
  are caught. Returns {:repo path :sha1 s :sha2 s}.

  Commit 1 has bin.dat containing bytes [0x00 0xFF 0xFE]; commit 2
  modifies it to [0x01 0xFF]."
  [dir]
  (let [repo-dir (init-repo! (str dir "/repo"))]
    (write-binary-file! repo-dir "bin.dat" [0x00 0xFF 0xFE])
    (run-git! repo-dir "add" ".")
    (run-git! repo-dir "commit" "-q" "-m" "first commit")
    (let [sha1 (run-git! repo-dir "rev-parse" "HEAD")]
      (write-binary-file! repo-dir "bin.dat" [0x01 0xFF])
      (run-git! repo-dir "add" ".")
      (run-git! repo-dir "commit" "-q" "-m" "second commit")
      (let [sha2 (run-git! repo-dir "rev-parse" "HEAD")]
        {:repo repo-dir :sha1 sha1 :sha2 sha2}))))

(defn nul-tokens
  "Split -z output into NUL-delimited tokens, stripping only the
  single trailing empty token so whitespace-padded or whitespace-only
  filenames survive. Shared by oracle-record consumers."
  [out]
  (let [tokens (str/split out (re-pattern (str (char 0))))]
    (if (= "" (peek tokens)) (pop tokens) tokens)))

(defn single-rename-score-from-oracle
  "Run the -z diff-tree oracle in repo between sha1 and sha2. Assert
  it contains exactly one rename record, and return its similarity
  score. Keeps string surgery out of test bodies.

  Returns nil only after recording an assertion failure (record shape
  or status token); callers guard with `(integer? score)` so the
  explanatory assertion surfaces alone."
  [repo sha1 sha2]
  (let [out    (run-git! repo "diff-tree" "-r" "--name-status" "-M" "-z"
                         sha1 sha2)
        tokens (nul-tokens out)]
    ;; A rename record is three NUL-delimited tokens: status-score,
    ;; old path, new path.
    (is (= 3 (count tokens))
        "oracle should contain exactly one rename record")
    ;; Bail out when the shape check failed so an oracle format change
    ;; surfaces as that assertion, not a downstream parse exception.
    ;; The status token is matched against a digit pattern before
    ;; parsing, so a non-digit suffix fails as an assertion.
    (when (= 3 (count tokens))
      (let [head    (first tokens)
            rename? (re-matches #"R[0-9]{1,3}" head)]
        (is rename?
            (str "oracle record should be a rename status with a "
                 "0-100 score; got status token: " (pr-str head)))
        (when rename?
          (parse-long (subs head 1)))))))

(defn tag-tree!
  "Create a lightweight tag named on the tree object of commit-sha in
  dir. Returns the tag name."
  [dir tag-name commit-sha]
  (let [tree-sha (run-git! dir "rev-parse" (str commit-sha "^{tree}"))]
    (run-git! dir "update-ref" (str "refs/tags/" tag-name) tree-sha)
    tag-name))

(defn create-tricky-names-fixture!
  "Create a git repo in dir with two commits that modify non-Clojure
  files whose names exercise git pathspec magic: star*.txt (contains
  glob metacharacters) and :colon.txt (starts with ':'). Both change
  on line 2. Returns {:repo path :sha1 s :sha2 sha2}."
  [dir]
  (let [repo-dir (init-repo! (str dir "/repo"))]
    (write-file! repo-dir "star*.txt" "l1\nl2\n")
    (write-file! repo-dir ":colon.txt" "l1\nl2\n")
    (run-git! repo-dir "add" ".")
    (run-git! repo-dir "commit" "-q" "-m" "first commit")
    (let [sha1 (run-git! repo-dir "rev-parse" "HEAD")]
      (write-file! repo-dir "star*.txt" "l1\nL2-changed\n")
      (write-file! repo-dir ":colon.txt" "l1\nL2-changed\n")
      (run-git! repo-dir "add" ".")
      (run-git! repo-dir "commit" "-q" "-m" "second commit")
      (let [sha2 (run-git! repo-dir "rev-parse" "HEAD")]
        {:repo repo-dir :sha1 sha1 :sha2 sha2}))))

(defn create-mode-change-fixture!
  "Create a git repo in dir with two commits that change only the file
  mode of notes.md (0644 -> 0755, no content change). The mode is
  staged via update-index --chmod=+x so the fixture does not depend on
  working-tree permission support. Returns {:repo path :sha1 s
  :sha2 sha2}."
  [dir]
  (let [repo-dir (init-repo! (str dir "/repo"))]
    (write-file! repo-dir "notes.md" "l1\n")
    (run-git! repo-dir "add" ".")
    (run-git! repo-dir "commit" "-q" "-m" "first commit")
    (let [sha1 (run-git! repo-dir "rev-parse" "HEAD")]
      ;; Mode-only change: no content edit, only the executable bit.
      (run-git! repo-dir "update-index" "--chmod=+x" "notes.md")
      (run-git! repo-dir "commit" "-q" "-m" "second commit")
      (let [sha2 (run-git! repo-dir "rev-parse" "HEAD")]
        {:repo repo-dir :sha1 sha1 :sha2 sha2}))))

(defn create-renamed-clj-fixture!
  "Create a git repo in dir whose second commit renames moved.clj to
  dest/moved.clj (via git mv) AND edits its content, so the rename is
  detected with similarity < 100. The status-matrix fixture's rename
  preserves content and cannot exercise reading both sides under their
  own names (D8). Returns {:repo path :sha1 s :sha2 sha2}."
  [dir]
  (let [repo-dir (init-repo! (str dir "/repo"))]
    (write-file! repo-dir "moved.clj" "(def keep-me 'content)\n")
    (run-git! repo-dir "add" ".")
    (run-git! repo-dir "commit" "-q" "-m" "first commit")
    (let [sha1 (run-git! repo-dir "rev-parse" "HEAD")]
      (fs/create-dirs (str repo-dir "/dest"))
      (run-git! repo-dir "mv" "moved.clj" "dest/moved.clj")
      (write-file! repo-dir "dest/moved.clj"
                   "(def keep-me 'content)\n(def extra 'form)\n")
      (run-git! repo-dir "add" ".")
      (run-git! repo-dir "commit" "-q" "-m" "second commit")
      (let [sha2 (run-git! repo-dir "rev-parse" "HEAD")]
        {:repo repo-dir :sha1 sha1 :sha2 sha2}))))

(defn create-empty-file-fixture!
  "Create a git repo in dir whose second commit makes one empty-blob
  change only: `op` :add creates name with empty content, :delete
  removes an existing empty file. One entry per commit keeps git's
  rename detection from pairing the two identical empty blobs into a
  similarity-100 rename (it does so even when other files change in the
  same commit — verified empirically). Both diffs print `new file mode` /
  `deleted file mode` with an empty-blob endpoint and no hunk headers.
  Returns {:repo path :sha1 s :sha2 sha2}."
  [dir op name]
  (let [repo-dir (init-repo! (str dir "/repo"))]
    ;; Commit 1: a non-empty file plus, for the delete case, an empty one.
    (write-file! repo-dir "keep.txt" "l1\n")
    (when (= :delete op)
      (write-file! repo-dir name ""))
    (run-git! repo-dir "add" ".")
    (run-git! repo-dir "commit" "-q" "-m" "first commit")
    (let [sha1 (run-git! repo-dir "rev-parse" "HEAD")]
      ;; Commit 2: the single empty-blob change, plus a content edit so
      ;; the commit is not empty.
      (when (= :add op)
        (write-file! repo-dir name ""))
      (write-file! repo-dir "keep.txt" "l1\nl2\n")
      (when (= :delete op)
        (run-git! repo-dir "rm" "-q" name))
      (run-git! repo-dir "add" ".")
      (run-git! repo-dir "commit" "-q" "-m" "second commit")
      (let [sha2 (run-git! repo-dir "rev-parse" "HEAD")]
        {:repo repo-dir :sha1 sha1 :sha2 sha2}))))

(defn create-cljs-cljc-fixture!
  "Create a git repo in dir whose second commit adds one form to a
  changed.cljs and changes one form in a .cljc file, so both
  non-`.clj` Clojure extensions dispatch to the structural :diff
  branch (R4). Returns {:repo path :sha1 s :sha2 sha2}."
  [dir]
  (let [repo-dir (init-repo! (str dir "/repo"))]
    ;; Commit 1: one cljs and one cljc file.
    (write-file! repo-dir "app.cljs" "(defn widget [] :old)\n")
    (write-file! repo-dir "shared.cljc" "(def shared 'before)\n")
    (run-git! repo-dir "add" ".")
    (run-git! repo-dir "commit" "-q" "-m" "first commit")
    (let [sha1 (run-git! repo-dir "rev-parse" "HEAD")]
      ;; Commit 2: edit both Clojure-family files.
      (write-file! repo-dir "app.cljs" "(defn widget [] :old)\n(def extra 'added)\n")
      (write-file! repo-dir "shared.cljc" "(def shared 'after)\n")
      (run-git! repo-dir "add" ".")
      (run-git! repo-dir "commit" "-q" "-m" "second commit")
      (let [sha2 (run-git! repo-dir "rev-parse" "HEAD")]
        {:repo repo-dir :sha1 sha1 :sha2 sha2}))))

(defn create-status-matrix-fixture!
  "Create a git repo in dir whose second commit contains one entry of
  every status matrix case used by the acceptance tests: an edited
  .clj (edit.clj), an added .clj (new.clj), a deleted .clj (gone.clj),
  a content-preserving renamed .clj (moved.clj -> dest/moved.clj, via
  git mv), an unparseable .clj (bad.clj), and a modified non-Clojure
  file (notes.md). A tag v1.0 points at commit 1 and branch
  second-tip at commit 2. Returns {:repo :sha1 :sha2 :tag :branch}.
  Hermiticity comes from init-repo!."
  [dir]
  (let [repo-dir (init-repo! (str dir "/repo"))]
    ;; Commit 1: one file per matrix case, plus a non-Clojure file.
    (write-file! repo-dir "edit.clj" "(def x 1)\n")
    (write-file! repo-dir "gone.clj" "(def gone 42)\n")
    (write-file! repo-dir "moved.clj" "(def keep-me 'content)\n")
    (write-file! repo-dir "bad.clj" "(def ok 1)\n")
    (write-file! repo-dir "notes.md" "l1\nl2\n")
    (run-git! repo-dir "add" ".")
    (run-git! repo-dir "commit" "-q" "-m" "first commit")
    (let [sha1 (run-git! repo-dir "rev-parse" "HEAD")]
      ;; Commit 2: the full status matrix.
      (write-file! repo-dir "edit.clj" "(def x 2)\n(def added 'form)\n")
      (write-file! repo-dir "new.clj" "(def fresh 7)\n")
      (run-git! repo-dir "rm" "-q" "gone.clj")
      ;; git mv refuses a missing destination directory.
      (fs/create-dirs (str repo-dir "/dest"))
      (run-git! repo-dir "mv" "moved.clj" "dest/moved.clj")
      (write-file! repo-dir "bad.clj" "(def broken (\n")
      (write-file! repo-dir "notes.md" "l1\nL2-changed\n")
      (run-git! repo-dir "add" ".")
      (run-git! repo-dir "commit" "-q" "-m" "second commit")
      (let [sha2 (run-git! repo-dir "rev-parse" "HEAD")]
        (run-git! repo-dir "tag" "v1.0" sha1)
        (run-git! repo-dir "branch" "second-tip" sha2)
        {:repo   repo-dir
         :sha1   sha1
         :sha2   sha2
         :tag    "v1.0"
         :branch "second-tip"}))))
