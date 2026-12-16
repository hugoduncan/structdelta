(ns structdelta.core
  "The library entry point for structdelta."
  (:require [babashka.fs :as fs]
            [babashka.process :as process]
            [clojure.string :as str]
            [rewrite-clj.node :as node]
            [rewrite-clj.parser :as p]
            [structdelta.git :as git]))

(defn- one-line
  "Trim s and collapse any runs of newlines to single spaces, so a
  surfaced error message stays on one line. Mirrors git.clj's inline
  idiom (D4 accepts this small duplication)."
  [s]
  (str/replace (str/trim s) #"\n+" " "))

(defn- parse-root
  "Parse a Clojure source string.
  Returns the parsed root, or an error value {:error msg}.
  Never evaluates the source."
  [source]
  (try
    (p/parse-string-all source)
    (catch Exception e
      {:error (one-line (ex-message e))})))

(def ^:private tagged-literal-discriminator #{::tagged-literal})

(defn- filtered-children
  "Get non-whitespace, non-comment, non-reader-discarded children."
  [n]
  (->> (node/children n)
       (remove (some-fn node/whitespace? node/comment?))
       (remove #(= :uneval (node/tag %)))
       vec))

(defn- form-value
  "Recursively convert a rewrite-clj node to EDN-compatible data.

  Anonymous function nodes (:fn) are converted to
  [:structdelta.core/fn converted-children] to avoid non-deterministic
  gensym names that node/sexpr produces (e.g. p1__2937# vs p1__2939#).
  This ensures deterministic results for identical source containing
  anonymous functions, whether top-level or nested.

  Tagged literals become [#{::tagged-literal} tag form], using a set
  discriminator that is practically impossible for user code to produce
  as a top-level form.

  Syntax-quote nodes (:syntax-quote) use
  [:structdelta.core/syntax-quote form] to avoid collision with
  :quote, which node/sexpr would convert to the same (quote ...) shape.

  Eval nodes (:eval) use [:structdelta.core/eval form] to avoid
  collision with user-written (eval (quote ...)). #=(+ 1 2) is
  read-time evaluation, structurally different from the runtime form.

  Metadata on forms (for example, metadata maps before a definition)
  becomes
  [:structdelta.core/meta <metadata-form> <annotated-form>], so it is
  part of the form value and participates in change detection.

  Known limitation: a user-written vector of the exact shape
  [#{:structdelta.core/tagged-literal} tag form] would collide with
  the tagged-literal representation. Similarly, [:structdelta.core/fn
  ...], [:structdelta.core/syntax-quote ...], [:structdelta.core/eval
  ...], and [:structdelta.core/meta ...] could collide with
  user-written vectors of the same shape. All are accepted as extreme
  edge cases unlikely in real Clojure code."
  [n]
  (case (node/tag n)
    :fn
    [:structdelta.core/fn (mapv form-value (filtered-children n))]

    :reader-macro
    (let [[tag-node & rest-nodes] (filtered-children n)
          tag (node/sexpr tag-node)
          forms (mapv form-value rest-nodes)]
      (into [tagged-literal-discriminator tag] forms))

    :meta
    ;; Metadata participates in change detection: keep both parts.
    (let [children (filtered-children n)
          vals (mapv form-value children)]
      (into [:structdelta.core/meta] vals))

    :list
    (apply list (mapv form-value (filtered-children n)))

    :vector
    (vec (mapv form-value (filtered-children n)))

    :map
    (let [vals (mapv form-value (filtered-children n))]
      ;; Pad odd-length child lists with nil so hash-map never throws.
      (apply hash-map (if (odd? (count vals))
                        (conj vals nil)
                        vals)))

    :set
    (into #{} (mapv form-value (filtered-children n)))

    ;; Prefix operator nodes with single child operand
    :deref
    (list 'clojure.core/deref (form-value (first (filtered-children n))))

    :unquote
    (list 'clojure.core/unquote (form-value (first (filtered-children n))))

    :unquote-splicing
    (list 'clojure.core/unquote-splicing (form-value (first (filtered-children n))))

    :eval
    ;; Use a sentinel to avoid collision with user-written
    ;; (eval (quote ...)). #=(+ 1 2) is read-time evaluation, not the
    ;; runtime form (eval (quote (+ 1 2))).
    [:structdelta.core/eval (form-value (first (filtered-children n)))]

    :quote
    (list 'quote (form-value (first (filtered-children n))))

    :var
    (list 'var (form-value (first (filtered-children n))))

    :syntax-quote
    ;; Always use a sentinel to avoid collision with :quote.
    ;; node/sexpr converts `(a b) to (quote (a b)), which is identical
    ;; to the representation of '(a b), violating R4.
    [:structdelta.core/syntax-quote (form-value (first (filtered-children n)))]

    ;; Default: tokens and other simple nodes
    (node/sexpr n)))

(defn- top-level-forms
  "Extract top-level forms as Clojure values.
  Discard whitespace, comments and reader-discarded forms."
  [root]
  (mapv form-value (filtered-children root)))

(defn- parse-or-error
  "Parse source; on failure return {:error msg} tagged with input-name."
  [input-name source]
  (let [result (parse-root source)]
    (if (find result :error)
      {:error (str input-name ": " (:error result))}
      result)))

(defn- excess
  "Return occurrences in forms exceeding the supplied counts,
  preserving source order."
  [forms counts]
  (second
   (reduce
    (fn [[remaining result] form]
      (if (pos? (get remaining form 0))
        [(update remaining form dec) result]
        [remaining (conj result form)]))
    [counts []]
    forms)))

(defn compare-top-level-forms
  "Compare two Clojure source strings and report top-level form changes.
  Returns {:added [...] :removed [...]} in source order,
  or {:error msg} naming the failing input."
  [before after]
  (let [br (parse-or-error "before" before)]
    (if (:error br)
      br
      (let [ar (parse-or-error "after" after)]
        (cond
          (:error ar) ar
          :else
          (let [bf (top-level-forms br)
                af (top-level-forms ar)]
            {:added   (excess af (frequencies bf))
             :removed (excess bf (frequencies af))}))))))

(defn changed-files-between
  "List files changed between two revisions of a local git repository.

  Delegates to structdelta.git/changed-files: tree-to-tree comparison
  with rename detection. Each revision may be any git revision that
  names one commit (for example a SHA, tag, branch, HEAD, or main~1).
  Returns {:files [...]} on success (entries carry
  :status and :path, or :from/:to/:similarity for renames), or
  {:error msg} on expected failure. Never throws."
  [repo-path revision-a revision-b]
  (git/changed-files repo-path revision-a revision-b))

(def ^:private clojure-extensions
  "File extensions (without the leading dot, matching fs/extension)
  that identify a Clojure source file."
  #{"clj" "cljc" "cljs"})

(defn- entry-new-path
  "Path of the entry's file in the newer tree; renames use :to."
  [entry]
  (or (:path entry) (:to entry)))

(defn- entry-old-path
  "Path of the entry's file in the older tree; renames use :from.
  A pure rename therefore compares content across both names, so
  identical content reports no changes (D6's missing-side-as-empty
  applies only to genuinely added/deleted files)."
  [entry]
  (or (:path entry) (:from entry)))

(defn- clojure-file?
  "True when the entry's newer-tree path has a Clojure source extension."
  [entry]
  (contains? clojure-extensions (fs/extension (entry-new-path entry))))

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

(defn- changed-lines-result
  "Run git diff -U0 in repo-path for one path and parse the hunk
  headers. Returns {:lines [...]} with
  {:old-start :old-count :new-start :new-count} records (omitted
  counts default to 1), or {:error msg} when git fails or a header
  cannot be parsed. A pure mode change (chmod) and an empty-file
  add/delete each report {:lines []}: they change no lines. A diff
  containing git's binary marker line (`Binary files ... differ`) is
  always an error, even when it also carries a `new file`/`deleted
  file` mode header, as adding a binary file does. Never throws."
  [repo-path sha-a sha-b path]
  (try
    ;; The `:(literal)` magic prefix stops git from interpreting the
    ;; path as a glob or magic pathspec: names containing `*`, `?` or
    ;; starting with `:` would otherwise silently match other files or
    ;; be mis-parsed (D15). Environment hygiene largely mirrors
    ;; structdelta.git's private run-git: trimmed output, GIT_CONFIG_*
    ;; cleared, continue on non-zero exit (D4 accepts this duplication;
    ;; :env merge semantics are verified there for both runtimes). Plus a
    ;; forced C locale (D24): the classification below keys on English git
    ;; wording ("new file mode", "Binary files ... differ"), which a
    ;; translated locale can reword and silently break.
    (let [{:keys [exit out err]}
          (process/shell
           {:dir repo-path :out :string :err :string :continue true
            :env {"GIT_CONFIG_GLOBAL" "" "GIT_CONFIG_SYSTEM" ""
                  "LC_ALL" "C" "LC_MESSAGES" "C"}}
           "git" "diff" "-U0" sha-a sha-b "--" (str ":(literal)" path))]
      (if-not (zero? exit)
        {:error (str "git diff failed for " (pr-str path)
                     ": " (one-line err))}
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
            ;; Benign hunk-less diffs change no content, so report no
            ;; ranges rather than an error: a pure mode change prints
            ;; "old mode" lines (D16), and an empty-file add/delete
            ;; prints "new file mode"/"deleted file mode" against an
            ;; empty blob (`index 0000000..<empty>` or the reverse).
            ;; Both cases carry a mode line and no hunks. A mode change
            ;; plus content changes still falls through to hunk parsing.
            ;; The binary marker blocks this branch: adding a non-empty
            ;; binary file also prints "new file mode" (D22), so any
            ;; output containing "Binary files" must fall to the error
            ;; branch below rather than report empty ranges.
            (and (not-any? header? lines)
                 (not (str/includes? (str out) "Binary files"))
                 (re-find benign-mode-re (str out)))
            {:lines []}

            ;; A non-empty diff with no parsable hunk header (e.g. a
            ;; binary change — modification or add, which prints
            ;; "Binary files ... differ" with no @@ lines) cannot yield
            ;; line ranges; surface it as an error instead of silently
            ;; reporting none (R6).
            (and (seq out) (not-any? header? lines))
            {:error (str "no hunk headers in diff output for "
                         (pr-str path))}

            :else
            {:lines (vec records)}))))
    (catch Exception e
      {:error (one-line (ex-message e))})))

(defn- analyse-non-clojure-entry
  "Report changed line ranges for the non-Clojure file behind entry.
  The diff runs against the original repository's two resolved SHAs
  and the :to path for renames; no file text or parsed forms ever
  appear in the result."
  [entry repo-path sha-a sha-b]
  (let [{:keys [error lines]} (changed-lines-result repo-path sha-a sha-b
                                                    (entry-new-path entry))]
    (if error
      (assoc entry :lines {:error error})
      (assoc entry :lines lines))))

(defn- delete-temp-tree!
  "Best-effort removal of a temporary directory; never throws."
  [dir]
  (try
    (fs/delete-tree dir {:must-exist? false})
    (catch Exception _e nil)))

(defn- read-checkout-source
  "Read path from a checkout directory. A missing side reads as empty
  string, so added files report all forms as :added and deleted files
  all as :removed."
  [checkout-root path]
  (let [f (fs/file checkout-root path)]
    (if (fs/exists? f)
      (slurp f)
      "")))

(defn- analyse-clojure-entry
  "Compare the Clojure file behind entry across the two checkouts.
  Unexpected per-file exceptions become {:error msg} under :diff,
  never aborting the range."
  [entry checkout-a checkout-b]
  (try
    (assoc entry :diff
           (compare-top-level-forms
            (read-checkout-source checkout-a (entry-old-path entry))
            (read-checkout-source checkout-b (entry-new-path entry))))
    (catch Exception e
      (assoc entry :diff {:error (one-line (ex-message e))}))))

(defn- with-two-checkouts
  "Create two temp dirs, check out sha-a and sha-b into them, and call
  f with {:path-a s :sha-a s :path-b s :sha-b s}. Cleans up both temp
  dirs on every return path. Returns f's result on success, or
  {:error msg} if a checkout fails."
  [repo-path sha-a sha-b f]
  (let [dir-a (volatile! nil)
        dir-b (volatile! nil)]
    (try
      (vreset! dir-a (str (fs/create-temp-dir)))
      (vreset! dir-b (str (fs/create-temp-dir)))
      (let [ca (git/checkout-revision repo-path sha-a @dir-a)
            cb (when-not (:error ca)
                 (git/checkout-revision repo-path sha-b @dir-b))]
        (if-let [err (or (:error ca) (:error cb))]
          {:error err}
          (f {:path-a (:path ca) :sha-a sha-a
              :path-b (:path cb) :sha-b sha-b})))
      (finally
        (when-let [d @dir-a] (delete-temp-tree! d))
        (when-let [d @dir-b] (delete-temp-tree! d))))))

(defn diff-revision-range
  "Analyse changes between two revisions of a local git repository,
  returning structured results per changed file.

  The file listing is delegated to changed-files-between; each
  endpoint is checked out into a fresh
  temporary directory (cleaned up on every return path). Clojure
  files (.clj, .cljc, .cljs) get a :diff key holding the result of
  compare-top-level-forms. Non-Clojure entries get a :lines key
  holding changed-range records from git diff -U0 against the two
  resolved SHAs.

  Returns {:files [...]} in the sorted order of changed-files-between
  (empty range yields {:files []}), or {:error msg} on expected
  failure, reusing that function's error convention. Never throws.

  Both revisions are resolved once up front; the resulting SHAs are
  used for the file listing and for both checkouts, so concurrent
  writers cannot make the listed file set disagree with the checked-out
  commits."
  [repo-path revision-a revision-b]
  (if-not (git/repo-root repo-path)
    {:error (git/not-a-repo-error repo-path)}
    (let [resolved (git/resolve-pair repo-path revision-a revision-b)]
      (if-let [err (:error resolved)]
        {:error err}
        (let [sha-a (:sha-a resolved)
              sha-b (:sha-b resolved)
              ;; Use changed-files-by-sha to skip re-resolution.
              listed (git/changed-files-by-sha repo-path sha-a sha-b)]
          (if-let [err (:error listed)]
            {:error err}
            ;; Extract temp-dir/checkout lifecycle into helper.
            (with-two-checkouts repo-path sha-a sha-b
              (fn [{:keys [path-a path-b]}]
                {:files (mapv
                         (fn [entry]
                           (if (clojure-file? entry)
                             (analyse-clojure-entry entry path-a path-b)
                             (analyse-non-clojure-entry entry repo-path
                                                        sha-a sha-b)))
                         (:files listed))}))))))))
