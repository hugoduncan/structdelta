(ns structdelta.git
  "Read-only queries against a local git repository: shallow checkout of a
  single revision, revision resolution (any git revision naming one commit),
  listing files changed between two revisions, and reporting changed line
  ranges for one path between two resolved revisions."
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [clojure.string :as str]))

;; Rename scores are 0-100 (git emits at most three digits). Bounding
;; the pattern keeps `parse-long` from ever throwing on overflow.
(def ^:private score-re #"[0-9]{1,3}$")

(defn- nul-byte-in?
  "Return true when s is a string containing a NUL byte."
  [s]
  (and (string? s) (.contains ^String s "\u0000")))

(defn- run-git
  "Run git with args in dir. Returns {:exit n :out s :err s}.
  Never throws for non-zero git exits or missing directories."
  [dir & args]
  (cond
    (or (nul-byte-in? dir)
        (some nul-byte-in? args))
    {:exit 128 :out "" :err "argument contains NUL byte"}

    (not (fs/directory? dir))
    {:exit 128 :out "" :err (str "not a directory: " dir)}

    :else
    (let [{:keys [exit out err]}
          (apply process/shell
                 ;; babashka.process turns a nil :env value into an empty
                 ;; string, and git rejects GIT_DIR="" ("not a git
                 ;; repository: ''"), so inherited GIT_DIR cannot be
                 ;; neutralized this way. Verified on both runtimes
                 ;; (JVM clj and bb, babashka.process 0.6.26): a
                 ;; :env map is merged over the full host environment
                 ;; before spawn, so an inherited GIT_DIR reaches git;
                 ;; empirically git's discovery still honours --dir in
                 ;; practice on every case tried (rev-parse,
                 ;; diff-tree). A hostile inherited value is out of
                 ;; scope; queries run in the target repo's own
                 ;; environment.
                 {:dir dir :out :string :err :string :continue true
                  :env {"GIT_CONFIG_GLOBAL" "" "GIT_CONFIG_SYSTEM" ""
                        "LC_ALL" "C" "LC_MESSAGES" "C"}}
                 "git" args)]
      {:exit exit :out (str/trim out) :err (str/trim err)})))

(defn- git-ok?
  "Return true when the git result map indicates success."
  [r]
  (zero? (:exit r)))

(defn- one-line
  "Trim s and collapse any runs of newlines to single spaces, so a
  surfaced error message stays on one line. Mirrors core.clj's copy
  (task 011 TD-05 accepts this small duplication; the no-duplication
  rule targets spawn options and environment hygiene, not string
  utilities)."
  [s]
  (str/replace (str/trim s) #"\n+" " "))

(defn- repo-path-error
  "Return the standard {:error msg} for a non-string repo-path, or
  nil when repo-path is a string. Single source for this boundary
  guard so wording cannot diverge between callers."
  [repo-path]
  (when-not (string? repo-path)
    {:error (str "repo-path must be a string, got: " (pr-str repo-path))}))

(defn resolve-revision
  "Resolve revision to a commit SHA in repo-path. Returns {:sha s} on
  success or {:error msg} on failure; never throws.

  Any git revision that names one commit is accepted: a full or
  abbreviated SHA, a branch, tag, or qualified ref name, and any
  revision expression that resolves to a commit (for example HEAD or
  main~1). The ^{commit} suffix requires the resolved object to be a
  commit, so revisions naming other objects (a tree, for example) are
  rejected. repo-path must be a string and name a git repository."
  [repo-path revision]
  ;; The guards keep non-string inputs away from `run-git`, which
  ;; would throw on some of them.
  (if-let [path-error (repo-path-error repo-path)]
    path-error
    (if-not (string? revision)
      {:error (str "revision must be a string, got: " (pr-str revision))}
      ;; git decides what resolves. Option-looking inputs cannot reach
      ;; git in a bare option position because production always
      ;; appends `^{commit}`. The trailing `--` is belt-and-suspenders.
      ;; On success git prints only the SHA on stdout; stderr is
      ;; ignored, which accepts partial ambiguity silently. Git's own
      ;; diagnostics are not passed through: they can be multi-line and
      ;; locale-dependent, but this contract needs one stable line that
      ;; names the input verbatim.
      (let [r (run-git repo-path "rev-parse" "--verify"
                       (str revision "^{commit}") "--")]
        (if-not (git-ok? r)
          {:error (str "cannot resolve revision: " (pr-str revision))}
          (let [sha (:out r)]
            ;; Validate the output is a hex SHA; some inputs (e.g.
            ;; those beginning with ^) can make git echo back a
            ;; malformed value.
            (if (re-matches #"[0-9a-f]+" sha)
              {:sha sha}
              {:error (str "cannot resolve revision: " (pr-str revision))})))))))

(defn repo-root
  "Return the git repository root for dir as a string, or nil when dir
  is not inside a git repository. A non-string dir also returns nil,
  matching the 'not a repository' answer. Uses run-git, so spawn
  options and environment neutralisation stay in one place. Never
  throws on a non-zero git exit."
  [dir]
  (when (string? dir)
    (let [r (run-git dir "rev-parse" "--show-toplevel")]
      ;; run-git trims :out, so a successful rev-parse yields the root
      ;; path directly.
      (when (git-ok? r)
        (:out r)))))

(defn not-a-repo-error
  "Return the standard error message for a path that is not inside a git repository."
  [repo-path]
  (str (pr-str repo-path) ": not a git repository"))

(defn- repo-or-error
  "Return nil when repo-path is a git repository, else an
  {:error msg} map."
  [repo-path]
  ;; repo-path-error guards non-string input so the public entry
  ;; points never throw.
  (or (repo-path-error repo-path)
      (when-not (git-ok? (run-git repo-path "rev-parse" "--git-dir"))
        {:error (not-a-repo-error repo-path)})))

(defn- canonicalize-one
  "Canonicalise one path with a descriptive label for error messages.
  Returns {:canonical s} on success, or {:error msg} when the
  underlying call throws (e.g. an embedded NUL byte causes
  InvalidPathException). No string-type guard here; callers are
  expected to have already checked."
  [path label]
  (try
    {:canonical (str (fs/canonicalize path))}
    (catch Exception _e
      {:error (str "could not canonicalize " label ": " (pr-str path))})))

(defn- canonicalize-pair
  "Canonicalise repo-path and checkout-dir, each in its own try so the
  error message names the input that actually failed to canonicalise.
  Returns [repo-canonical checkout-canonical], or {:error msg}."
  [repo-path checkout-dir]
  (let [repo     (canonicalize-one repo-path "repo-path")
        checkout (canonicalize-one checkout-dir "checkout-dir")]
    (cond
      (:error repo) repo
      (:error checkout) checkout
      :else [(:canonical repo) (:canonical checkout)])))

(defn- create-checkout-dir!
  "Create checkout-dir with parents when it does not exist. Returns
  {:created? b} on success, or {:error msg}. :created? means the
  directory did not exist at check time. The check and the creation
  are separate steps, so under a concurrent creator this call could
  create (and later clean up) a directory that another process made
  between the two; single-threaded use makes this safe."
  [checkout-dir]
  (try
    (let [existed? (fs/exists? checkout-dir)]
      (fs/create-dirs checkout-dir)
      {:created? (not existed?)})
    (catch Exception e
      {:error (str "could not create checkout directory: "
                   (pr-str checkout-dir)
                   ": " (str/replace (ex-message e) #"\n+" " "))})))

(defn- directory-not-empty?
  "Tri-state emptiness check for checkout-dir: true when the directory
  exists and holds entries, false when it is missing or empty, or an
  {:error msg} map when listing throws (e.g. a permission error). The
  tri-state matters because a failed inspection cannot prove emptiness;
  silently returning false would let checkout proceed into a possibly
  non-empty directory."
  [checkout-dir]
  (try
    (if (and (fs/directory? checkout-dir)
             (seq (fs/list-dir checkout-dir)))
      true
      false)
    (catch Exception e
      {:error (str "could not inspect checkout directory: "
                   (pr-str checkout-dir)
                   ": " (str/replace (ex-message e) #"\n+" " "))})))

(defn- prepare-checkout-dir
  "Validate and create checkout-dir. Returns {:created? b :repo-canonical s}
  on success (see create-checkout-dir! for the meaning of :created?) or
  {:error msg}. Guards non-string checkout-dir so the public entry
  points never throw."
  [repo-path checkout-dir]
  (cond
    (not (string? checkout-dir))
    {:error (str "checkout-dir must be a string, got: "
                 (pr-str checkout-dir))}

    :else
    (let [pair (canonicalize-pair repo-path checkout-dir)]
      ;; Every failure branch returns the same {:error msg} map shape,
      ;; so callers can check one key regardless of which step failed.
      (if-let [err (:error pair)]
        err
        (let [[repo-canonical checkout-canonical] pair]
          ;; Containment check first: a permission error on an inside-repo
          ;; path should not preempt the more actionable "must not be inside"
          ;; error.
          (cond
            (or (= checkout-canonical repo-canonical)
                (str/starts-with? checkout-canonical
                                  (str repo-canonical fs/file-separator)))
            {:error "checkout directory must not be inside the source repository"}

            :else
            (let [empty-check (directory-not-empty? checkout-dir)]
              ;; Refuse when emptiness cannot be verified; a failed
              ;; inspection is not proof the directory is empty.
              (if (:error empty-check)
                empty-check
                (cond
                  empty-check
                  {:error "checkout directory already exists and is not empty"}

                  :else
                  ;; Track whether the directory pre-existed: when a failed
                  ;; checkout would otherwise leave partial state, only a
                  ;; directory that did not exist at check time is cleaned
                  ;; up; a pre-existing empty directory is caller-visible
                  ;; state and stays.
                  (let [created (create-checkout-dir! checkout-dir)]
                    (if (:error created)
                      created
                      (assoc created :repo-canonical repo-canonical))))))))))))

(defn- perform-checkout
  "Initialize repo, fetch revision, and checkout FETCH_HEAD in
  checkout-dir. Returns {:path s :sha s} on success, or {:error msg}
  on failure.

  repo-canonical is the already-canonicalised source repository path;
  it is passed in as data so this function has no throw-prone path
  derivation of its own."
  [repo-canonical sha checkout-dir]
  (let [init (run-git checkout-dir "init" "-q")]
    (if (git-ok? init)
      ;; Git accepts a plain local path as a fetch source; a `file://`
      ;; URL would need percent-encoding for paths containing spaces,
      ;; `#`, `%`, or non-ASCII characters.
      (let [fetch (run-git checkout-dir "fetch" "--depth" "1"
                           repo-canonical sha)]
        (if (git-ok? fetch)
          (let [result (run-git checkout-dir "checkout" "-q"
                                "FETCH_HEAD")]
            (if (git-ok? result)
              {:path checkout-dir :sha sha}
              {:error (str "git checkout failed: "
                           (str/replace (:err result) #"\n+" " "))}))
          {:error (str "git fetch failed: "
                       (str/replace (:err fetch) #"\n+" " "))}))
      {:error (str "git init failed: "
                   (str/replace (:err init) #"\n+" " "))})))

(defn- delete-tree-best-effort!
  "Best-effort removal of a directory tree; never throws."
  [dir]
  (try
    (fs/delete-tree dir {:must-exist? false})
    (catch Exception _e nil)))

(defn checkout-revision
  "Check out one revision of a local git repository into checkout-dir.
  The checkout is shallow (depth 1) with a detached HEAD.

  Returns {:path s :sha s} on success, or {:error msg} on failure.
  Never throws for expected errors.

  repo-path    - path to a local git repository directory
  revision     - any git revision naming one commit; see
                 resolve-revision for the accepted forms
  checkout-dir - destination directory; created if absent (with
                 parents); must not be inside repo-path; must not
                 already exist and be non-empty

  A directory created by this call is deleted when the checkout
  fails."
  [repo-path revision checkout-dir]
  (if-let [repo-error (repo-or-error repo-path)]
    repo-error
    (let [resolved (resolve-revision repo-path revision)]
      (if-let [err (:error resolved)]
        {:error err}
        ;; prepare-checkout-dir owns all validation (non-string and
        ;; canonicalization errors) and returns :repo-canonical on
        ;; success, so no second canonicalise-pair call is needed.
        (let [prepared  (prepare-checkout-dir repo-path checkout-dir)]
          (if-let [dir-error (:error prepared)]
            {:error dir-error}
            (let [{:keys [repo-canonical]} prepared
                  sha                      (:sha resolved)
                  ;; Clean up by construction: when this call
                  ;; created the checkout directory and the checkout
                  ;; failed, remove it so no partial state is left
                  ;; behind. A directory that already existed (empty)
                  ;; is caller-visible state and stays untouched.
                  result (try
                           (perform-checkout repo-canonical sha checkout-dir)
                           (catch Exception e
                             {:error (str "unexpected error during checkout: "
                                          (str/replace (ex-message e)
                                                       #"\n+" " "))}))]
              (when (and (:error result) (:created? prepared))
                (delete-tree-best-effort! checkout-dir))
              result)))))))

(defn- entry-key
  "Sort key for a parsed file entry."
  [entry]
  (or (:from entry) (:path entry)))

(def ^:private status-kinds
  "Closed vocabulary mapping diff-tree status letters to entry kinds.
  Letters outside this map carry through as :unknown entries (D5); the
  map itself stays the closed set of *known* kinds."
  {"A" :added    "M" :modified
   "D" :deleted  "R" :renamed})

(defn- parse-name-status
  "Parse git diff-tree -r --name-status -M -z NUL-delimited output
  into a sorted vector of file entries. Returns {:files [...]} on
  success, or {:error msg} for malformed records; never throws.

  Status letters outside `status-kinds` carry through (task 010 D5 /
  PD-02) as {:status :unknown :raw-status <full-token> :path ...},
  with :from/:to instead of :path when two path tokens follow the
  status (copy statuses like C100). Malformed rename records, junk
  suffixes on known single-path letters, and empty status tokens
  remain errors exactly as before."
  [out]
  (let [nul         (str (char 0))
        tokens      (str/split out (re-pattern nul))
        ;; -z output ends with a NUL, so the last token is empty;
        ;; strip only that one so whitespace-padded filenames survive.
        tokens      (if (= "" (peek tokens))
                      (pop tokens)
                      tokens)
        token-count (count tokens)]
    (loop [i   0
           acc []]
      (cond
        (== i token-count) {:files (vec (sort-by entry-key acc))}

        :else
        (let [status (nth tokens i)]
          ;; Defensive: real git never emits an empty status token
          ;; (two consecutive NULs); the guard keeps "never throws".
          (cond
            (str/blank? status)
            {:error "unparsable diff-tree output: empty status token"}

            :else
            (let [kind (status-kinds (subs status 0 1))]
              ;; Scores are 0-100, so at most three digits; anything
              ;; else in the suffix is an unparsable record. The
              ;; pattern is anchored with `$` so `parse-long` cannot
              ;; overflow on huge digit strings.
              (cond
                (nil? kind)
                ;; Unknown letter: carry through verbatim (D5). When
                ;; two path tokens follow (copy statuses), record both
                ;; as :from/:to; otherwise one :path. Any remaining
                ;; token shape still parses: the raw status token is
                ;; all the renderer is allowed to claim.
                (let [first-path (inc i)
                      second-path (+ i 2)]
                  (cond
                    (<= second-path (dec token-count))
                    (recur (+ i 3)
                           (conj acc {:status     :unknown
                                      :raw-status status
                                      :from       (nth tokens first-path)
                                      :to         (nth tokens second-path)}))

                    (< first-path token-count)
                    (recur (+ i 2)
                           (conj acc {:status     :unknown
                                      :raw-status status
                                      :path       (nth tokens first-path)}))

                    ;; Status token with no path at all: unparsable.
                    :else
                    {:error (str "unparsable diff-tree output: status record"
                                 " without a path " status)}))

                (= kind :renamed)
                (let [score      (subs status 1)
                      valid?     (re-matches score-re score)
                      two-after? (<= (+ i 2) (dec token-count))]
                  (if (and two-after? valid?)
                    (recur (+ i 3)
                           (conj acc {:status     :renamed
                                      :from       (nth tokens (inc i))
                                      :to         (nth tokens (+ i 2))
                                      :similarity (parse-long score)}))
                    {:error (str "unparsable diff-tree output: malformed"
                                 " rename record " status)}))

                :else
                ;; Non-rename statuses carry no suffix; junk after
                ;; the status letter (e.g. "A9x") is an unparsable
                ;; record. Note: `run-git` trims its output, so a path
                ;; that sorts last and ends in whitespace loses
                ;; trailing spaces. Accepted limitation.
                (if (and (= "" (subs status 1))
                         (< (inc i) token-count))
                  (recur (+ i 2)
                         (conj acc {:status kind
                                    :path   (nth tokens (inc i))}))
                  {:error (str "unparsable diff-tree output: malformed"
                               " status record " status)})))))))))

(defn resolve-pair
  "Resolve two revisions in repo-path. Returns {:sha-a s :ref-a s
  :sha-b s :ref-b s} on success, or {:error msg} on failure. Each
  :ref carries the user-supplied input string verbatim (task 010 D2a /
  PD-01): a raw SHA is recorded exactly as typed, with no
  SHA-vs-ref classification. Single definition of the 'resolve a;
  conditionally resolve b; merge errors' idiom."
  [repo-path revision-a revision-b]
  (let [ra       (resolve-revision repo-path revision-a)
        rb       (when-not (:error ra)
                   (resolve-revision repo-path revision-b))
        res-error (or (:error ra) (:error rb))]
    (if res-error
      {:error res-error}
      {:sha-a (:sha ra) :ref-a revision-a
       :sha-b (:sha rb) :ref-b revision-b})))

(defn- diff-tree-by-sha
  "Run diff-tree between two already-resolved SHA strings in repo-path.
  Returns {:files [...]} or {:error msg}."
  [repo-path sha-a sha-b]
  (let [r (run-git repo-path "diff-tree" "-r" "--name-status"
                   "-M" "-z" sha-a sha-b)]
    (if-not (git-ok? r)
      {:error (str "git diff-tree failed: "
                   (str/replace (:err r) #"\n+" " "))}
      (parse-name-status (:out r)))))

(defn changed-files-by-sha
  "List files whose trees differ between two already-resolved commit
  SHAs in repo-path. Skips re-resolution; intended for callers that
  have already resolved revisions via resolve-revision. Returns the
  same {:files [...]} / {:error msg} shape as changed-files.

  repo-path - path to a local git repository directory
  sha-a     - first resolved commit SHA (full-length hex)
  sha-b     - second resolved commit SHA (full-length hex)"
  [repo-path sha-a sha-b]
  (if-let [repo-error (repo-or-error repo-path)]
    repo-error
    (diff-tree-by-sha repo-path sha-a sha-b)))

(def ^:private benign-mode-re
  "Matches the mode header git prints for a file-level metadata change:
  a pure mode change (`old mode`) or an add/delete against an empty
  blob (`new file`/`deleted file`, zero-line endpoint). One anchored
  alternation; the alternatives must each match git's full label, so a
  bare `new` alternative cannot work (git prints `new file mode`).
  Matching this pattern alone does NOT make a diff benign: adding a
  non-empty binary file also prints `new file mode`, plus a
  `Binary files ... differ` line. Callers must therefore exclude any
  output containing the binary marker before treating a mode header as
  benign."
  #"(?m)^(?:old|new file|deleted file) mode \d+$")

(defn- parse-hunk-records
  "Extract line-range records from a git diff output string. Shared by
  changed-lines-by-sha and changed-lines-by-diff (TD-02). Returns
  {:lines [...]} on success, or {:error msg} when the diff carries a
  binary marker or has no parsable hunk headers."
  [out path]
  (let [hunk-re #"^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@"
        lines   (str/split-lines (str out))
        header? #(str/starts-with? % "@@")
        records (keep
                 (fn [line]
                   (when-let [[_ os oc ns' nc]
                              (re-find hunk-re line)]
                     {:old-start (parse-long os)
                      :old-count (parse-long (or oc "1"))
                      :new-start (parse-long ns')
                      :new-count (parse-long (or nc "1"))}))
                 lines)]
    (cond
      ;; Benign hunk-less diffs change no content.
      (and (not-any? header? lines)
           (not (str/includes? (str out) "Binary files"))
           (re-find benign-mode-re (str out)))
      {:lines []}

      ;; A non-empty diff with no parsable hunk header.
      (and (seq out) (not-any? header? lines))
      {:error (str "no hunk headers in diff output for "
                   (pr-str path))}

      :else
      {:lines (vec records)})))

(defn changed-lines-by-diff
  "Report changed line ranges for one path using git diff with
  caller-supplied arguments. The `git diff -U0` invocation is scoped to
  a single path via the :(literal) prefix so callers cannot forget it.

  Returns {:lines [...]} or {:error msg}; same record shape and
  failure semantics as changed-lines-by-sha. Never throws.

  repo-path - path to a local git repository directory
  git-args  - vector of git arguments for the tree-ish comparison
              (e.g. [\"--cached\"] or [\"<sha>\" \"<sha>\"] or [])
  path      - repo-controlled path string"
  [repo-path git-args path]
  (try
    (let [r (apply run-git repo-path
                   "diff" "-U0"
                   (conj (vec git-args) "--"
                         (str ":(literal)" path)))]
      (if-not (git-ok? r)
        {:error (str "git diff failed for " (pr-str path)
                     ": " (one-line (:err r)))}
        (parse-hunk-records (:out r) path)))
    (catch Exception e
      {:error (one-line (ex-message e))})))

(defn changed-files-diff
  "List files changed according to git diff with caller-supplied
  arguments. Runs `git diff --name-status -M -z` with the given args
  and parses output via parse-name-status. Returns {:files [...]} or
  {:error msg}. Never throws.

  repo-path - path to a local git repository directory
  git-args  - vector of additional git arguments for the comparison
              (e.g. [\"--cached\"] or [\"<sha>\"] or [])"
  [repo-path git-args]
  (if-let [repo-error (repo-or-error repo-path)]
    repo-error
    (let [r (apply run-git repo-path
                   "diff" "--name-status" "-M" "-z"
                   git-args)]
      (if-not (git-ok? r)
        {:error (str "git diff failed: "
                     (str/replace (:err r) #"\n+" " "))}
        (parse-name-status (:out r))))))

(defn show-index-path
  "Return the content of a file as staged in the index. Runs `git
  show :<path>`; returns {:content s} or {:error msg}. A path not in
  the index returns {:content \"\"}. Never throws.

  Uses process/shell directly (not run-git) to avoid trimming, which
  would alter file content."
  [repo-path path]
  (if-let [repo-error (repo-or-error repo-path)]
    repo-error
    (try
      (let [{:keys [exit out]}
            (process/shell {:dir repo-path :out :string :err :string
                            :continue true
                            :env {"GIT_CONFIG_GLOBAL" "" "GIT_CONFIG_SYSTEM" ""
                                  "LC_ALL" "C" "LC_MESSAGES" "C"}}
                           "git" "show" (str ":" path))]
        (if-not (zero? exit)
          ;; git show :<path> fails for paths not in the index; treat
          ;; as empty content per failure semantics table.
          {:content ""}
          {:content (str out)}))
      (catch Exception e
        {:error (one-line (ex-message e))}))))

(defn read-worktree-path
  "Read a file from the working tree at repo-root/path. Returns
  {:content s} or {:content \"\"} when the file is missing on disk.
  Never throws.

  repo-root - path to the repository root directory
  path      - repo-relative path string"
  [repo-root path]
  (try
    (let [f (fs/file repo-root path)]
      (if (fs/exists? f)
        {:content (slurp f)}
        {:content ""}))
    (catch Exception e
      {:error (one-line (ex-message e))})))

(defn merge-base
  "Resolve the merge base of two revisions. Returns {:sha s} on
  success, or {:error msg} (\"no merge base\" on non-zero exit).
  Never throws.

  repo-path - path to a local git repository directory
  rev-a     - first revision string
  rev-b     - second revision string"
  [repo-path rev-a rev-b]
  (if-let [repo-error (repo-or-error repo-path)]
    repo-error
    (try
      (let [r (run-git repo-path "merge-base" rev-a rev-b)]
        (if-not (git-ok? r)
          {:error (str "no merge base between " (pr-str rev-a)
                       " and " (pr-str rev-b))}
          {:sha (:out r)}))
      (catch Exception e
        {:error (one-line (ex-message e))}))))

(defn changed-lines-by-sha
  "Report changed line ranges for one path between two already-resolved
  commit SHAs in repo-path. Skips re-resolution, mirroring
  changed-files-by-sha's contract: intended for callers that have
  already resolved revisions via resolve-revision.

  Returns {:lines [...]} with {:old-start n :old-count n :new-start n
  :new-count n} records (omitted counts default to 1), or {:error msg}
  when git fails, the diff carries a binary marker, or a hunk header
  cannot be parsed. A pure mode change (chmod) and an empty-file
  add/delete each report {:lines []}: they change no lines. A diff
  containing git's binary marker line (`Binary files ... differ`) is
  always an error, even when it also carries a `new file`/`deleted
  file` mode header, as adding a binary file does. Never throws.

  repo-path - path to a local git repository directory
  sha-a     - first resolved commit SHA (full-length hex)
  sha-b     - second resolved commit SHA (full-length hex)
  path      - repo-controlled path string; the :(literal) prefixing
              stays inside this function so callers cannot forget it"
  [repo-path sha-a sha-b path]
  (try
    ;; The `:(literal)` magic prefix stops git from interpreting the
    ;; path as a glob or magic pathspec: names containing `*`, `?` or
    ;; starting with `:` would otherwise silently match other files or
    ;; be mis-parsed (D15). Spawn options and environment hygiene come
    ;; from run-git, which owns them for the whole namespace: trimmed
    ;; output, GIT_CONFIG_* cleared, continue on non-zero exit, plus a
    ;; forced C locale (D24): the classification below keys on English
    ;; git wording ("new file mode", "Binary files ... differ"), which
    ;; a translated locale can reword and silently break.
    (let [r (run-git repo-path "diff" "-U0" sha-a sha-b "--"
                     (str ":(literal)" path))]
      (if-not (git-ok? r)
        {:error (str "git diff failed for " (pr-str path)
                     ": " (one-line (:err r)))}
        (parse-hunk-records (:out r) path)))
    (catch Exception e
      {:error (one-line (ex-message e))})))

(defn changed-files
  "List files whose trees differ between revision-a and revision-b in
  the local git repository at repo-path. Tree-to-tree comparison with
  rename detection; no filtering by path or status.

  Returns {:files [...]} on success, sorted for deterministic output.
  Each entry is one of:
    {:status :added    :path s}
    {:status :modified :path s}
    {:status :deleted  :path s}
    {:status :renamed  :from s :to s :similarity n}

  Returns {:error msg} for expected failures (not a git repository,
  unresolvable revision, unexpected git failure). Never throws.

  repo-path   - path to a local git repository directory
  revision-a  - base revision: any git revision naming one commit; see
                resolve-revision for the accepted forms
  revision-b  - target revision, same syntax as revision-a

  Status letters outside the closed vocabulary (e.g. `T`, type change;
  `C100`, copies) carry through (task 010 D5 / PD-02) as
  {:status :unknown :raw-status <full-token> ...} entries, with
  :path for one-path records and :from/:to for two-path records."
  [repo-path revision-a revision-b]
  (if-let [repo-error (repo-or-error repo-path)]
    repo-error
    (let [resolved (resolve-pair repo-path revision-a revision-b)]
      (if-let [err (:error resolved)]
        {:error err}
        (diff-tree-by-sha repo-path (:sha-a resolved) (:sha-b resolved))))))
