(ns structdelta.git-fixtures
  "Shared git fixture helpers for tests in this project."
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [clojure.string :as str]
            [clojure.test :refer [is]]))

(defn- assert-result-map
  "Assert result is a map; return the truthiness of the check so
  callers can guard with
  `(when (assert-result-map result) ...)`. `clojure.test/is` happens
  to return the asserted form's value on both supported runtimes
  (babashka and JVM clj); the result is still bound and returned
  explicitly so this contract does not depend on that implementation
  detail. The guard matters because keyword invocation on a non-map
  silently yields nil (e.g. (:error nil)): a regression returning nil
  instead of {:path s :sha s} / {:files [...]} would otherwise pass
  vacuously. Guarding also makes a non-map regression report the guard
  failure alone, instead of also throwing from (:error result). Used by
  every assertion helper in this file so the convention has one
  definition."
  [result]
  (let [map?result (map? result)]
    (is map?result
        (str "expected a result map but got: " result))
    map?result))

(defn assert-success
  "Assert result is a map with no :error. Includes the offending value
  on failure."
  [result]
  (when (assert-result-map result)
    (let [e (:error result)]
      (is (nil? e) (str "expected success but got error: " e)))))

(defn assert-error-present
  "Assert result contains a truthy :error; return its truthiness so
  callers can guard further checks on it. Wraps the non-map
  assert-result-map guard and reports with a label. `label`, when
  given, identifies the case in the failure message. Public because
  tests in other namespaces (e.g. structdelta.core-test) call it
  directly."
  ([result] (assert-error-present result nil))
  ([result label]
   (when (assert-result-map result)
     (let [e (:error result)
           msg (str "expected an error"
                    (when label (str " (" label ")"))
                    " but got success: " result)]
       (is e msg)
       e))))

(defn assert-error-matching
  "Assert result contains :error and its message matches pattern."
  [result pattern]
  (let [e (assert-error-present result)]
    (when e
      (is (re-find pattern e)
          (str "expected error matching " pattern
               " but got: " e)))))

(defn assert-error-mentions-path
  "Assert result contains :error and its message names repo-path
  verbatim (A4: the one error identifies the offending repo path)."
  [result repo-path]
  (let [e (assert-error-present result)]
    (when e
      (is (str/includes? e repo-path)
          (str "expected error to name repo-path " (pr-str repo-path)
               "; got error: " (pr-str e))))))

(defn assert-error-equals-git
  "Pass-through guard for structdelta.core/changed-files-between: the
  facade must report an error equal to a direct structdelta.git-level
  call on the same inputs. Equivalence (rather than message matching)
  keeps this facade test independent of structdelta.git's error wording;
  assert-error-present already applies the map and :error guards, so a
  non-map regression reports the guard failure alone."
  [result via-git label]
  (let [e (assert-error-present result label)]
    (when e
      (is (= via-git result)
          (str "facade error equals the git-level error for the same input ("
               label "); facade: " result ", git: " via-git)))))

(def ^:dynamic *git-diff-shim-fired* (volatile! 0))

(def ^:dynamic *git-diff-shim-calls* (volatile! []))

(defn git-diff-command?
  "True when a babashka.process/shell invocation's args contain both the
  git executable and a \"diff\" subcommand — matched by content, not by
  argument position, so a changed call shape cannot silently mis-match.
  \"diff\" cannot collide with listing (diff-tree) or checkouts."
  [args]
  (and (some #{"git"} args) (some #{"diff"} args)))

(defmacro with-git-diff-shim
  "Rebind babashka.process/shell around matched calls. A handler that is
  a fn of one argument (the call's opts map) replaces the call: its
  return value becomes the result. Handler nil means record-only:
  matched calls still pass through to the real var. Every unmatched call
  always passes through. Bindings reset per expansion:
  *git-diff-shim-fired* counts matched calls (so an under-matching shim
  self-diagnoses via a positive-count assertion) and
  *git-diff-shim-calls* collects each matched call as {:opts opts-map
  :argv argv-rest} for inspection, so tests can force failures or count
  matches per pathspec (task 011 TD-07)."
  [handler & body]
  `(let [real-shell# babashka.process/shell
         fired#      (volatile! 0)
         calls#      (volatile! [])]
     (binding [*git-diff-shim-fired* fired#
               *git-diff-shim-calls* calls#]
       (with-redefs [babashka.process/shell
                     (fn [& args#]
                       (let [opts# (first args#)
                             argv# (vec (next args#))]
                         (if (and (map? opts#)
                                  (git-diff-command? argv#))
                           (do
                             (vswap! fired# inc)
                             ;; Record opts and argv, so callers
                             ;; inspecting *git-diff-shim-calls* read
                             ;; env settings or pathspecs directly.
                             (vswap! calls# conj {:opts opts# :argv argv#})
                             ;; A nil handler records only and lets the
                             ;; call run for real; a fn replaces the
                             ;; call's result with its return value.
                             ;; The handler is bound to a local first:
                             ;; splicing a literal `(nil opts#)` fails to
                             ;; compile on the JVM even when never taken,
                             ;; and an `if ~handler` inside the template
                             ;; would resolve the macro parameter at
                             ;; expansion time only.
                             (let [h# ~handler]
                               (if h#
                                 (h# opts#)
                                 (apply real-shell# args#))))
                           (apply real-shell# args#))))]
         ~@body))))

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
               ;; Hermiticity caveat: the same merge means other
               ;; inherited git environment variables also reach the
               ;; fixtures and the code under test — GIT_WORK_TREE,
               ;; GIT_INDEX_FILE, and GIT_CONFIG_COUNT /
               ;; GIT_CONFIG_KEY_* / GIT_CONFIG_PARAMETERS are not
               ;; cleared here. A suite-level guard that fails fast
               ;; when any of them is set could be added if this ever
               ;; bites; deliberately not done yet (no precedent for a
               ;; suite-wide assertion hook in this project).
               {:dir dir :out :string :err :string :continue true
                :env {"GIT_CONFIG_GLOBAL" "" "GIT_CONFIG_SYSTEM" ""
                      ;; Forced C locale (D24 analogue for fixtures):
                      ;; test bodies may match git's English stderr
                      ;; wording; a translated host locale would fail
                      ;; them on wording, not contract.
                      "LC_ALL" "C" "LC_MESSAGES" "C"}}
               "git" args)]
    {:exit exit :out out :err err}))

(defn run-git!
  "Run git command in dir. Throws on non-zero exit. Delegates to
  run-git-result for env/hermiticity handling; see that function for
  the suite precondition."
  [dir & args]
  (let [{:keys [exit out err]} (apply run-git-result dir args)]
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

(defn configure-repo!
  "Apply deterministic git config to an existing repo.
  Includes user identity, signing, line endings, and rename detection
  so the fixture matches init-repo!'s hermiticity contract."
  [dir]
  (run-git! dir "config" "user.email" "test@example.com")
  (run-git! dir "config" "user.name" "Test User")
  (run-git! dir "config" "commit.gpgsign" "false")
  (run-git! dir "config" "core.autocrlf" "input")
  (run-git! dir "config" "diff.renames" "true"))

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
  (configure-repo! dir)
  dir)

(defn create-two-commit-fixture!
  "Create a hermetic git repo in dir (via init-repo!) with two commits.
  Each commit is described by a thunk `(fn [repo-dir] ...)` that arranges
  the working tree for that commit: writing files, staging renames or
  deletions with git mv/rm, anything else short of `git add` and
  `git commit`. The helper runs `git add .` (unless the thunk's entry
  is `[thunk false]`, for thunks that stage everything themselves, such
  as update-index --chmod) and `git commit -q -m` around each thunk and
  captures both SHAs.

  Returns {:repo path :sha1 s :sha2 sha2}. If `post` (a function of this
  map) is given, it runs after both commits — use it for tags and
  branches — and its return map is merged into the result."
  [dir commit-1 commit-2 & [post]]
  (let [[thunk-1 add-1?] (if (vector? commit-1) commit-1 [commit-1 true])
        [thunk-2 add-2?] (if (vector? commit-2) commit-2 [commit-2 true])
        repo-dir         (init-repo! (str dir "/repo"))]
    (thunk-1 repo-dir)
    (when add-1? (run-git! repo-dir "add" "."))
    (run-git! repo-dir "commit" "-q" "-m" "first commit")
    (let [sha1 (run-git! repo-dir "rev-parse" "HEAD")]
      (thunk-2 repo-dir)
      (when add-2? (run-git! repo-dir "add" "."))
      (run-git! repo-dir "commit" "-q" "-m" "second commit")
      (let [sha2  (run-git! repo-dir "rev-parse" "HEAD")
            fixture {:repo repo-dir :sha1 sha1 :sha2 sha2}]
        (if post (merge fixture (post fixture)) fixture)))))

(defn create-simple-fixture!
  "Create a git repo in dir with two commits touching one file.
  Returns {:repo path :sha1 s :sha2 sha2}. Commit 1 has file.txt with
  'version 1'; commit 2 has file.txt with 'version 2'."
  [dir]
  (create-two-commit-fixture!
   dir
   #(write-file! % "file.txt" "version 1\n")
   #(write-file! % "file.txt" "version 2\n")))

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
  (create-two-commit-fixture!
   dir
   ;; First commit
   #(do (write-file! % "keep.txt" "keep me\n")
        (write-file! % "change.txt" "version 1\n")
        (write-file! % "gone.txt" "to be deleted\n")
        (write-file! % "my file.txt" "space in name\n")
        (write-file! % "added.txt" "temporary addition\n"))
   ;; Second commit: content-preserving renames
   (fn [repo-dir]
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
     (write-file! repo-dir "notes.md" "# notes\n"))
   (fn [fixture]
     (run-git! (:repo fixture) "tag" "v1.0" (:sha1 fixture))
     {})))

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
  (create-two-commit-fixture!
   dir
   #(write-binary-file! % "bin.dat" [0x00 0xFF 0xFE])
   #(write-binary-file! % "bin.dat" [0x01 0xFF])))

(defn create-binary-add-fixture!
  "Create a git repo in dir whose second commit adds ONLY a binary
  file named bin.dat (bytes [0x00 0xFF 0xFE]). Returns {:repo path
  :sha1 s :sha2 s}.

  Commit 1 records the plain text file a.txt; it is unchanged by
  commit 2, so it never appears in the range result — commit 1 only
  needs some history for the second commit to sit on. Git prints
  `new file mode` for the binary add (as for any add), plus a
  `Binary files ... differ` line, and no hunk headers."
  [dir]
  (create-two-commit-fixture!
   dir
   #(write-file! % "a.txt" "hello\n")
   #(write-binary-file! % "bin.dat" [0x00 0xFF 0xFE])))

(defn nul-tokens
  "Split -z output into NUL-delimited tokens, stripping only the
  single trailing empty token so whitespace-padded or whitespace-only
  filenames survive. Shared by oracle-record consumers."
  [out]
  (let [tokens (str/split out (re-pattern (str (char 0))))]
    (if (= "" (peek tokens)) (pop tokens) tokens)))

(defn abbrev
  "Abbreviated SHA prefix for a full SHA. Single definition of the
  abbreviated-SHA prefix length used across the test suite; tests call
  this instead of hardcoding the count."
  [sha]
  (subs sha 0 7))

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
                 "0-100 score; got status token: " head))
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
  glob metacharacters) and :colon.txt (starts with ':'). The second
  commit changes lines 2 and 5 of star*.txt, line 2 of :colon.txt, and
  line 1 of start.txt. start.txt exists so an unescaped `star*.txt`
  pathspec also matches it: its extra hunk would then merge into or
  distort the star*.txt entry (wrong counts / merged hunks). Returns
  {:repo path :sha1 s :sha2 sha2}."
  [dir]
  (create-two-commit-fixture!
   dir
   #(do (write-file! % "star*.txt" "l1\nl2\nl3\nl4\nl5\n")
        (write-file! % ":colon.txt" "l1\nl2\n")
        (write-file! % "start.txt" "o1\no2\n"))
   #(do (write-file! % "star*.txt" "l1\nL2x\nl3\nl4\nL5x\n")
        (write-file! % ":colon.txt" "l1\nL2x\n")
        (write-file! % "start.txt" "O1x\no2\n"))))

(defn create-mode-change-fixture!
  "Create a git repo in dir with two commits that change only the file
  mode of notes.md (0644 -> 0755, no content change). The mode is
  staged via update-index --chmod=+x so the fixture does not depend on
  working-tree permission support. Returns {:repo path :sha1 s
  :sha2 sha2}."
  [dir]
  (create-two-commit-fixture!
   dir
   #(write-file! % "notes.md" "l1\n")
   ;; Mode-only change: no content edit, only the executable bit. The
   ;; change is staged inside the thunk, so the helper skips git add.
   [(fn [repo-dir]
      (run-git! repo-dir "update-index" "--chmod=+x" "notes.md")) false]))

(defn create-renamed-clj-fixture!
  "Create a git repo in dir whose second commit renames moved.clj to
  dest/moved.clj (via git mv) AND edits its content, so the rename is
  detected with similarity < 100. The status-matrix fixture's rename
  preserves content and cannot exercise reading both sides under their
  own names (D8). Returns {:repo path :sha1 s :sha2 sha2}."
  [dir]
  (create-two-commit-fixture!
   dir
   #(write-file! % "moved.clj" "(def keep-me 'content)\n")
   (fn [repo-dir]
     (fs/create-dirs (str repo-dir "/dest"))
     (run-git! repo-dir "mv" "moved.clj" "dest/moved.clj")
     (write-file! repo-dir "dest/moved.clj"
                  "(def keep-me 'content)\n(def extra 'form)\n"))))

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
  (create-two-commit-fixture!
   dir
   ;; Commit 1: a non-empty file plus, for the delete case, an empty one.
   (fn [repo-dir]
     (write-file! repo-dir "keep.txt" "l1\n")
     (when (= :delete op)
       (write-file! repo-dir name "")))
   ;; Commit 2: the single empty-blob change, plus a content edit so
   ;; the commit is not empty.
   (fn [repo-dir]
     (when (= :add op)
       (write-file! repo-dir name ""))
     (write-file! repo-dir "keep.txt" "l1\nl2\n")
     (when (= :delete op)
       (run-git! repo-dir "rm" "-q" name)))))

(defn create-cljs-cljc-fixture!
  "Create a git repo in dir whose second commit adds one form to a
  changed.cljs and changes one form in a .cljc file, so both
  non-`.clj` Clojure extensions dispatch to the structural :diff
  branch (R4). Returns {:repo path :sha1 s :sha2 sha2}."
  [dir]
  (create-two-commit-fixture!
   dir
   ;; Commit 1: one cljs and one cljc file.
   #(do (write-file! % "app.cljs" "(defn widget [] :old)\n")
        (write-file! % "shared.cljc" "(def shared 'before)\n"))
   ;; Commit 2: edit both Clojure-family files.
   #(do (write-file! % "app.cljs" "(defn widget [] :old)\n(def extra 'added)\n")
        (write-file! % "shared.cljc" "(def shared 'after)\n"))))

(defn create-revision-refs-fixture!
  "Create a git repo in dir with two commits on the default branch, so
  parent specifiers (branch~1 / HEAD~1) exist and HEAD has at least
  two reflog entries (HEAD@{0} and HEAD@{1} differ; callers assert
  this precondition). A lightweight tag v1.0 is placed on commit 1.
  Returns {:repo :sha1 :sha2 :tag}.

  Hermiticity comes from init-repo!."
  [dir]
  (create-two-commit-fixture!
   dir
   #(write-file! % "a.txt" "one\n")
   #(write-file! % "b.txt" "two\n")
   (fn [fixture]
     (let [{:keys [repo sha1]} fixture]
       (run-git! repo "tag" "v1.0" sha1)
       {:tag "v1.0"}))))

(defn create-remote-fixture!
  "Create a git repo in dir with two commits, then clone it to
  <dir>/clone and advance the original with a third commit that is
  fetched in the clone, creating refs/remotes/origin/<default-branch>.
  The default branch name is discovered from git init's HEAD, so the
  fixture does not depend on host init defaults. Returns {:repo :sha1
  :sha2 :sha3 :clone :remote-branch}."
  [dir]
  (let [fixture (create-two-commit-fixture!
                 dir
                 #(write-file! % "a.txt" "one\n")
                 #(write-file! % "b.txt" "two\n"))
        {:keys [repo sha1 sha2]} fixture
        clone   (str dir "/clone")
        branch  (-> (run-git! repo "symbolic-ref" "--short" "HEAD")
                    str/trim)]
    (run-git! dir "clone" "-q" repo clone)
    ;; Third commit in the source repo, then fetch it into the clone so
    ;; origin/<branch> exists as a remote-tracking ref.
    (write-file! repo "c.txt" "three\n")
    (run-git! repo "add" ".")
    (run-git! repo "commit" "-q" "-m" "third commit")
    (let [sha3 (run-git! repo "rev-parse" "HEAD")]
      (run-git! clone "fetch" "-q" "origin")
      ;; Fixture self-check with a clear message, in the file's test-
      ;; helper idiom (is, not bare assert).
      (is (= sha3 (run-git! clone "rev-parse" (str "origin/" branch)))
          "fixture precondition: origin/<branch> must equal sha3")
      {:repo repo :sha1 sha1 :sha2 sha2 :sha3 sha3
       :clone clone :remote-branch branch})))

(defn git-supports-sha256?
  "True when this runtime's git accepts --object-format=sha256. Used to
  skip sha256 acceptance tests cleanly where support is absent. Probes
  inside a fresh temp directory: probing the project repo would fail
  with 'different hash' on sha1 repositories, and probing cwd in
  general could litter the worktree."
  []
  (fs/with-temp-dir [temp-dir {:prefix "structdelta-sha256-probe"}]
    (zero? (:exit (run-git-result temp-dir "init" "-q"
                                  "--object-format=sha256"
                                  "--template=")))))

(defn init-repo-sha256!
  "Create and initialise a hermetic sha256 git repo in dir, using the
  same deterministic settings as init-repo! (commit signing, line
  endings, rename detection). Use when the test needs a repo whose
  hash algorithm is sha256 rather than the default sha1."
  [dir]
  (fs/create-dirs dir)
  (run-git! dir "init" "-q" "--template=" "--object-format=sha256")
  (configure-repo! dir)
  dir)

(defn create-single-commit-sha256-fixture!
  "Create a hermetic sha256 git repo in <dir>/sha256-repo with one
  commit adding a.txt. Returns {repo path :sha s} where
  :sha is the commit's 64-hex SHA. Precondition: this runtime's git
  supports --object-format=sha256; callers guard with
  git-supports-sha256?. Hermiticity comes from init-repo-sha256!."
  [dir]
  (let [repo (str dir "/sha256-repo")]
    (init-repo-sha256! repo)
    (write-file! repo "a.txt" "one\n")
    (run-git! repo "add" ".")
    (run-git! repo "commit" "-q" "-m" "first commit")
    (let [sha (run-git! repo "rev-parse" "HEAD")]
      {:repo repo :sha sha})))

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
  (create-two-commit-fixture!
   dir
   ;; Commit 1: one file per matrix case, plus a non-Clojure file.
   #(do (write-file! % "edit.clj" "(def x 1)\n")
        (write-file! % "gone.clj" "(def gone 42)\n")
        (write-file! % "moved.clj" "(def keep-me 'content)\n")
        (write-file! % "bad.clj" "(def ok 1)\n")
        (write-file! % "notes.md" "l1\nl2\n"))
   ;; Commit 2: the full status matrix.
   (fn [repo-dir]
     (write-file! repo-dir "edit.clj" "(def x 2)\n(def added 'form)\n")
     (write-file! repo-dir "new.clj" "(def fresh 7)\n")
     (run-git! repo-dir "rm" "-q" "gone.clj")
     ;; git mv refuses a missing destination directory.
     (fs/create-dirs (str repo-dir "/dest"))
     (run-git! repo-dir "mv" "moved.clj" "dest/moved.clj")
     (write-file! repo-dir "bad.clj" "(def broken (\n")
     (write-file! repo-dir "notes.md" "l1\nL2-changed\n"))
   (fn [fixture]
     (let [{:keys [repo sha1 sha2]} fixture]
       (run-git! repo "tag" "v1.0" sha1)
       (run-git! repo "branch" "second-tip" sha2)
       {:tag "v1.0" :branch "second-tip"}))))

(defn create-clj-change-fixture!
  "Create a git repo in dir with two commits for diff-revision-range
  tests. Returns {:repo path :sha1 s :sha2 sha2}.

  Commit 1 contains src.clj ('(def x 1)') and README.md. README.md is
  unchanged by commit 2, so it never appears in the range result; it
  exists only to give commit 1 a second file (a realistic repo shape).
  Commit 2 edits src.clj ('(def x 1)' -> '(def x 2)' plus a new
  '(def y 3)') and adds notes.txt (non-Clojure)."
  [dir]
  (create-two-commit-fixture!
   dir
   #(do (write-file! % "src.clj" "(def x 1)\n")
        (write-file! % "README.md" "# readme\n"))
   #(do (write-file! % "src.clj" "(def x 2)\n(def y 3)\n")
        (write-file! % "notes.txt" "note\n"))))

(defn create-non-clojure-modification-fixture!
  ;; A repo with one non-Clojure modification and one Clojure edit, so
  ;; line-range expectations cannot be confused by another file's hunks.
  "Create a git repo in dir with two commits for diff-revision-range
  tests. Returns {:repo path :sha1 s :sha2 sha2}.

  Commit 1 contains notes.md (l1..l5) and src.clj ('(def x 1)').
  Commit 2 edits notes.md line 2 only (l2 -> L2, plus a pure
  single-line insertion after l3 whose omitted count is the default
  1), and src.clj ('(def x 1)' -> '(def x 2)') so the range also has
  a Clojure entry."
  [dir]
  (create-two-commit-fixture!
   dir
   #(do (write-file! % "notes.md" "l1\nl2\nl3\nl4\nl5\n")
        (write-file! % "src.clj" "(def x 1)\n"))
   #(do (write-file! % "notes.md" "l1\nL2\nl3\nnew\nl4\nl5\n")
        (write-file! % "src.clj" "(def x 2)\n"))))

(defn create-deleted-non-clojure-fixture!
  "Create a git repo in dir whose second commit deletes the only file.
  Returns {:repo path :sha1 s :sha2 sha2}."
  [dir]
  (create-two-commit-fixture!
   dir
   #(write-file! % "gone.md" "x\ny\nz\n")
   #(run-git! % "rm" "-q" "gone.md")))

(defn create-renamed-non-clojure-fixture!
  "Create a git repo in dir whose second commit renames notes.md to
  renamed.md with a content edit (via git mv). Returns {:repo path
  :sha1 s :sha2 sha2}."
  [dir]
  (create-two-commit-fixture!
   dir
   #(write-file! % "notes.md" "l1\n")
   (fn [repo-dir]
     (run-git! repo-dir "mv" "notes.md" "renamed.md")
     (write-file! repo-dir "renamed.md" "l1\nL2\n"))))

(defn create-edited-clj-fixture!
  "Create a git repo in dir with two commits that each edit one .clj
  file named edit.clj. Returns {:repo path :sha1 s :sha2 sha2}."
  [dir]
  (create-two-commit-fixture!
   dir
   #(write-file! % "edit.clj" "(def x 1)\n")
   #(write-file! % "edit.clj" "(def x 2)\n(def y 3)\n")))

(defn create-text-report-fixture!
  "Create a git repo in dir whose second commit exercises the full
  task-010 text-rendering surface: two extensions (notes.md modified,
  notes.txt added), a mode-only change (LICENSE), a deletion (gone.md),
  a non-Clojure rename with an edit (old-notes.md -> new-notes.md), one
  renamed Clojure file whose old and new contents both parse (moved.clj
  -> dest/moved.clj, content preserved so the diff shows no form
  changes), a named-form addition plus a removal in src.clj, and an
  unnamed form with no ns declaration (bare.clj). Returns
  {:repo path :sha1 s :sha2 sha2}. Hermiticity comes from
  init-repo!."
  [dir]
  (create-two-commit-fixture!
   dir
   #(do (write-file! % "src.clj" "(defn keep-me [] 1)\n(def gone-old [] 2)\n")
        (write-file! % "bare.clj" "'[0]\n")
        (write-file! % "moved.clj" "(def keep-me 'content)\n")
        (write-file! % "notes.md" "l1\nl2\nl3\nl4\nl5\n")
        (write-file! % "gone.md" "x\ny\nz\n")
        (write-file! % "old-notes.md" "a\nb\nc\n")
        (write-file! % "LICENSE" "copyright\n"))
   ;; Staged by the thunk itself (update-index --chmod), so the helper
   ;; must not run a blanket `git add`.
   [(fn [repo-dir]
      (write-file! repo-dir "src.clj"
                   "(defn keep-me [] 1)\n(defn fresh [] 9)\n")
      ;; Unnamed form added under a file with no ns declaration.
      (write-file! repo-dir "bare.clj" "'[0]\n'[42]\n")
      (run-git! repo-dir "rm" "-q" "gone.md")
      (fs/create-dirs (str repo-dir "/dest"))
      ;; Rename with content preserved: git detects similarity 100 and
      ;; the structural diff has nothing to report.
      (run-git! repo-dir "mv" "moved.clj" "dest/moved.clj")
      (write-file! repo-dir "notes.md" "l1\nL2\nl3\nnew\nl4\nl5\n")
      (write-file! repo-dir "notes.txt" "note\n")
      (run-git! repo-dir "mv" "old-notes.md" "new-notes.md")
      (write-file! repo-dir "new-notes.md" "a\nb\nC\n")
      ;; Refresh the index for the content changes, then stage only the
      ;; mode bit of LICENSE.
      (run-git! repo-dir "add" ".")
      (run-git! repo-dir "update-index" "--chmod=+x" "LICENSE")) false]))

(defn entries-by-path
  "Path-keyed map of diff-revision-range / changed-files-between
  entries: each entry is keyed by its listing path, or by :to when the
  entry is a rename with no :path. This is the single definition of
  'key' for entry lookup in tests; pair with a count assertion on
  (:files result) so the zipmap cannot silently collapse duplicates.

  Stated exception: direct parser-level tests (parse-name-status and
  similar) may use positional access or full-vector equality on a
  small literal vector, since no repo fixture exists there to key by
  path."
  [result]
  (zipmap (map #(or (:path %) (:to %)) (:files result))
          (:files result)))

(defn entry-sort-key
  "Sort key for diff-revision-range / changed-files-between entries,
  mirroring structdelta.git's internal entry-key: :from before :path.
  Note the deliberate precedence difference from entries-by-path: sort
  prefers :from (rename source) while lookup prefers :path/:to. This
  is the single definition of 'order' for tests asserting the sorted
  listing contract."
  [entry]
  (or (:from entry) (:path entry)))

(def ^:dynamic *isolated-temp-area-path* nil)

(def ^:dynamic *isolated-temp-dir-count* (volatile! 0))

(defn isolated-temp-area-entries
  "Set of entry names in the current isolated temp area (D13/D17).
  Call this inside a with-isolated-temp-area body to detect leftover
  entries: leftovers in the area are unambiguously leaks. Undefined
  (NPE) outside such a body."
  []
  (set (seq (.list (java.io.File. *isolated-temp-area-path*)))))

(defn make-isolated-create-temp-dir!
  "Build the fs/create-temp-dir redef value for one isolated area: a
  var-args fn (future options args from production code cannot cause an
  ArityException) that creates numbered dirs under tmp-parent, counts
  calls in dir-count, and runs before-create per call. Returned as a
  def'd-shape fn literal produced outside the with-redefs form, which
  avoids the clj -M checker's unstable rejection of `fn [& ...]`
  literals inline in a macro expansion."
  [tmp-parent dir-count before-create]
  (fn [& _ignored]
    (let [i    (vswap! dir-count inc)
          hook before-create]
      (when hook (hook i))
      (let [dir (str tmp-parent "/checkout-" i)]
        (fs/create-dirs dir)
        dir))))

(defmacro with-isolated-temp-area
  "Test helper for the isolated temp area mechanism (D13/D17). Creates a
  UUID-named area under base-dir's parent — deliberately outside
  base-dir itself, so the caller's own cleanup cannot mask leaks — and
  rebinds babashka.fs/create-temp-dir to create numbered dirs there via
  a counting wrapper. During body, *isolated-temp-area-path* is bound;
  call isolated-temp-area-entries to detect leftover entries. Bodies
  that need proof the redef fired read *isolated-temp-dir-count* (a
  volatile holding the 1-based dir-creation count), mirroring the
  dynamic-var idiom of with-git-diff-shim; callers that do not need it
  simply ignore it. When before-create (a fn of the 1-based call index)
  throws, no dir is created for that call — used to force temp-dir
  creation failures (D17). The area is deleted even if body throws or
  asserts fail.

  JVM precondition: fs/create-temp-dir goes to the JVM default temp dir,
  which is cached at startup and ignores java.io.tmpdir writes, so the
  var must be rebound rather than re-pointed."
  [base-dir before-create & body]
  `(let [tmp-parent# (str ~base-dir "/../structdelta-fx-tmp-"
                          (java.util.UUID/randomUUID))]
     (try
       (do
         (fs/create-dirs tmp-parent#)
         (binding [*isolated-temp-area-path* tmp-parent#
                   *isolated-temp-dir-count* (volatile! 0)]
           (with-redefs [babashka.fs/create-temp-dir
                         ;; Var-args redef value built outside this form,
                         ;; so future options args cannot cause an
                         ;; ArityException; call counting is unchanged.
                         (make-isolated-create-temp-dir!
                          tmp-parent# *isolated-temp-dir-count* ~before-create)]
             ~@body)))
       (finally
         (fs/delete-tree tmp-parent# {:must-exist? false})))))

(defmacro with-failed-checkout-sabotage
  "Test helper for the forced-checkout-failure scenario. The name
  follows this file's with-* convention: it takes a body and runs it
  under the redef, so callers see exactly what runs. Rebinds
  structdelta.git/checkout-revision with a counting shim: call
  fail-on-call first deletes the repo directory (with must-exist?
  false), so that checkout fails on its own; all other calls pass
  through to the real var. Must be called inside a
  with-isolated-temp-area body (an up-front guard reports this clearly,
  because the leak check reads the bound area). fail-on-call and repo
  are spliced exactly once in a let, so effectful expressions there are
  not double-evaluated; the production call (with its own revisions)
  lives in the caller's body. When the guard fails, only its primary
  diagnosis is reported."
  [fail-on-call repo & body]
  `(let [fail-on-call# ~fail-on-call
         repo#          ~repo
         orig-checkout# structdelta.git/checkout-revision
         checked#       (volatile! 0)
         area-bound#    (not= nil *isolated-temp-area-path*)]
     (is area-bound#
         "with-failed-checkout-sabotage must run inside with-isolated-temp-area: its leak check reads the bound temp area")
     ;; Guarded as one block so a failed precondition reports only the
     ;; primary diagnosis, not a follow-on fired-count failure.
     (when area-bound#
       (with-redefs [structdelta.git/checkout-revision
                     (fn [& args#]
                       ;; vswap! is this file's preferred counter idiom.
                       (when (= fail-on-call# (vswap! checked# inc))
                         (fs/delete-tree repo# {:must-exist? false}))
                       (apply orig-checkout# args#))]
         ~@body)
       (is (= fail-on-call# @checked#)
           "the checkout shim fired exactly for the expected call count")
       (is (= #{} (isolated-temp-area-entries))
           "no stray checkout directories after a failed call"))))
