(ns structdelta.core
  "The library entry point for structdelta."
  (:require [babashka.fs :as fs]
            [clojure.string :as str]
            [structdelta.git :as git]
            [structdelta.parse :as parse]))

(defn- one-line
  "Trim s and collapse any runs of newlines to single spaces, so a
  surfaced error message stays on one line. Mirrors git.clj's inline
  idiom (D4 accepts this small duplication)."
  [s]
  (str/replace (str/trim s) #"\n+" " "))

(defn- excess
  "Return items in entries exceeding the supplied counts, preserving
  source order. Entries are [value description] pairs; counts key on
  converted values."
  [entries counts]
  (second
   (reduce
    (fn [[remaining result] [value desc]]
      (if (pos? (get remaining value 0))
        [(update remaining value dec) result]
        [remaining (conj result [value desc])]))
    [counts []]
    entries)))

(defn- label-occurrences
  "Attach :occurrence to each [value description] pair: a 1-based
  index, in source order, among identical unnamed forms within one
  output list. Identical means equal name and type plus an equal
  converted value; the label is unique within its list and makes no
  cross-version promise (TD-05). Named entries carry nil."
  [entries]
  (loop [[pair & rest-p] entries counts {} result []]
    (let [[value desc] pair]
      (cond
        (nil? pair) (mapv second result)
        (nil? (:name desc))
        (let [k [(:type desc) value]
              n (inc (get counts k 0))]
          (recur rest-p (assoc counts k n)
                 (conj result [value (assoc desc :occurrence n)])))
        :else
        (recur rest-p counts
               (conj result [value (assoc desc :occurrence nil)]))))))

(defn- identity-key
  "The [name type] pairing key of a description map, or nil when the
  shape is unexpected or the name is absent — both cases mean never
  pair (fail closed per D5; unnamed excluded per R4/T-Q2)."
  [desc]
  (when (and (map? desc) (string? (:name desc)))
    [(:name desc) (:type desc)]))

(defn- paired-key-counts
  "Count removed-candidates and added-candidates per identity key, so
  the pairing decision can demand exactly one on each side."
  [removed-pairs added-pairs]
  (letfn [(count-by [pairs]
            (reduce (fn [m desc]
                      (if-let [k (identity-key desc)]
                        (update m k (fnil inc 0))
                        m))
                    {}
                    pairs))]
    [(count-by removed-pairs) (count-by added-pairs)]))

(defn- unified-entry
  "One D3 unified entry map from a paired description pair; see PD-08."
  [rdesc adesc]
  {:name   (:name rdesc)
   :type   (:type rdesc)
   :before {:doc      (:doc rdesc)
            :location (:location rdesc)}
   :after  {:doc      (:doc adesc)
            :location (:location adesc)}})

(defn- pair-updated
  "Correlate changed forms within one before/after comparison.
  (task 013 D1/D5; PD-07). Takes the two excess description lists —
  one per side, in source order — and returns

  [updated kept-removed kept-added]

  `updated` is a vector of unified entry maps, sorted by
  [before start-row before start-col name type] per D4; the kept lists
  carry the surviving description maps in source order. Any unexpected
  shape degrades that entry to unpaired (fail closed, PD-10)."
  [removed-pairs added-pairs]
  (let [[rc ac]   (paired-key-counts removed-pairs added-pairs)
        pairable? (fn [k]
                    (when (and k (= 1 (get rc k 0)) (= 1 (get ac k 0)))
                      k))
        ;; Uniquely keyed added descriptions, by identity key: a
        ;; duplicate key stays out (ac guard), so no entry collapses.
        added-by-name (->> added-pairs
                           (keep (fn [desc]
                                   (when-let [k (identity-key desc)]
                                     (when (= 1 (get ac k 0))
                                       (vec [k desc])))))
                           (into {}))
        pairs     (keep (fn [rdesc]
                          (when-let [k (pairable? (identity-key rdesc))]
                            (when-let [adesc (get added-by-name k)]
                              (unified-entry rdesc adesc))))
                        removed-pairs)
        sorted    (sort-by (fn [u]
                             [(-> u :before :location :start-row)
                              (-> u :before :location :start-col)
                              (:name u)
                              (:type u)])
                           pairs)
        keep-fn   (fn [desc]
                    ;; Keep when unpairable: no identity key, or the
                    ;; key has no unique 1-to-1 counterpart.
                    (nil? (pairable? (identity-key desc))))]
    [(vec sorted)
     (vec (filter keep-fn removed-pairs))
     (vec (filter keep-fn added-pairs))]))

(defn compare-top-level-forms
  "Compare two Clojure source strings and report top-level form changes.

  Returns {:before {...} :after {...} :added [...] :removed [...]
  :updated [...]}:

  - :before/:after hold each side's namespace context, a map
    {:namespace ns-or-nil :ns-analysis plain|absent|incomplete}.
  - :added/:removed carry description entries in source order. Each
    entry is a map with always-present keys: :name (string or nil when
    unnamed), :type (keyword), :doc (string or nil), :location (nested
    map of :start-row :start-col :end-row :end-col, 1-based,
    display-only), and :occurrence (a per-list index among identical
    unnamed forms, or nil for named entries). Full form text is never
    included in an entry.
  - :updated is always present — an empty vector when nothing pairs.
    A changed form whose [name type] identity matches exactly one
    removed and one added candidate here reports as one unified entry
    {:name :type :before {:doc :location} :after {...}} instead, with
    always-present keys and no form text; the paired entries move out
    of :added/:removed, so each changed form appears exactly once.
    Unnamed forms never pair; ambiguous keys leave their entries in
    :added/:removed.

  Change detection keys on whole-form converted values only; the
  descriptions ride along on the entries that survive into :added /
  :removed or into a unified entry's sides. Reformatting that changes
  no form value reports no changes. Invalid source keeps the
  {:error msg} convention, naming the failing input; no pairing is
  attempted."
  [before after]
  (let [br (parse/parse-or-error "before" before)]
    (if (:error br)
      br
      (let [ar (parse/parse-or-error "after" after)]
        (cond
          (:error ar) ar
          :else
          (let [bf (parse/top-level-forms br)
                af (parse/top-level-forms ar)
                bf-counts (frequencies (mapv first bf))
                af-counts (frequencies (mapv first af))
                removed-pairs (label-occurrences (excess bf af-counts))
                added-pairs   (label-occurrences (excess af bf-counts))
                ;; Task 013: pair uniquely matched forms into unified
                ;; entries; paired forms move out of :added/:removed.
                [updated kept-removed kept-added]
                (pair-updated removed-pairs added-pairs)]
            {:added   kept-added
             :removed kept-removed
             :updated updated
             :before  (parse/ns-context br)
             :after   (parse/ns-context ar)}))))))

(defn changed-files-between
  "List files changed between two revisions of a local git repository.

  Delegates to structdelta.git/changed-files: tree-to-tree comparison
  with rename detection. Each revision may be any git revision that
  names one commit (for example a SHA, tag, branch, HEAD, or main~1).
  Returns {:files [...]} on success (entries carry
  :status and :path, or :from/:to/:similarity for renames; unknown
  status letters carry through as {:status :unknown :raw-status
  token}), or {:error msg} on expected failure. Never throws."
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

(defn- analyse-non-clojure-entry
  "Report changed line ranges for the non-Clojure file behind entry.
  The diff runs against the original repository's two resolved SHAs
  and the :to path for renames; no file text or parsed forms ever
  appear in the result."
  [entry repo-path sha-a sha-b]
  (let [{:keys [error lines]} (git/changed-lines-by-sha
                               repo-path sha-a sha-b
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
  compare-top-level-forms: description entries with name, type, doc,
  location and occurrence fields — never full form text. Form
  descriptions carry no file identity; the enclosing entry's :path is
  what tells two same-named forms in different files apart.
  Non-Clojure entries get a :lines key holding changed-range records
  from git diff -U0 against the two resolved SHAs.

  Returns {:files [...] :revisions {...}} in the sorted order of
  changed-files-between (empty range yields {:files []}), or
  {:error msg} on expected failure, reusing that function's error
  convention. Never throws.

  :revisions carries the revision identity per endpoint (task 010 D2 /
  PD-01): {:before {:sha <full SHA> :ref <input string verbatim>}
  :after {...}}. Every successful resolution records both sides; an
  error result carries no :revisions key.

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
                {:revisions {:before {:side :commit
                                      :sha (:sha-a resolved)
                                      :ref  (:ref-a resolved)}
                             :after  {:side :commit
                                      :sha (:sha-b resolved)
                                      :ref  (:ref-b resolved)}}
                 :files (mapv
                         (fn [entry]
                           (if (clojure-file? entry)
                             (analyse-clojure-entry entry path-a path-b)
                             (analyse-non-clojure-entry entry repo-path
                                                        sha-a sha-b)))
                         (:files listed))}))))))))

(defn- read-side-content
  "Read file content for one side of a comparison. Dispatches on
  :side kind: :commit uses checkout, :index uses git show, :worktree
  reads from disk."
  [side-info repo-path path]
  (case (:side side-info)
    :commit
    (let [{:keys [sha]} side-info
          tmp (str (fs/create-temp-dir))]
      (try
        (let [co (git/checkout-revision repo-path sha tmp)]
          (if-let [err (:error co)]
            {:error err}
            {:content (read-checkout-source (:path co) path)}))
        (finally
          (delete-temp-tree! tmp))))

    :index
    (git/show-index-path repo-path path)

    :worktree
    (git/read-worktree-path repo-path path)))

(defn- analyse-entry-diff-based
  "Analyse one entry for non-commit comparison kinds. Reads content
  per side and produces :diff or :lines as appropriate."
  [entry before-info after-info repo-path diff-git-args]
  (let [old-path (entry-old-path entry)
        new-path (entry-new-path entry)]
    (if (clojure-file? entry)
      ;; Clojure file: compare structural forms.
      (try
        (let [before-result (read-side-content before-info repo-path old-path)
              after-result  (read-side-content after-info repo-path new-path)]
          (cond
            (:error before-result)
            (assoc entry :diff {:error (:error before-result)})

            (:error after-result)
            (assoc entry :diff {:error (:error after-result)})

            :else
            (assoc entry :diff
                   (compare-top-level-forms
                    (:content before-result)
                    (:content after-result)))))
        (catch Exception e
          (assoc entry :diff {:error (one-line (ex-message e))})))
      ;; Non-Clojure: line ranges via git diff.
      (let [{:keys [error lines]}
            (git/changed-lines-by-diff repo-path diff-git-args new-path)]
        (if error
          (assoc entry :lines {:error error})
          (assoc entry :lines lines))))))

(defn diff
  "Analyse changes between two sides of a comparison, dispatching on
  the comparison request kind. Returns the same result shape as
  diff-revision-range: {:files [...] :revisions {...}} or
  {:error msg}. Never throws.

  repo-path is the path to a local git repository directory.
  request is a comparison request map with at least a :kind key
  (see structdelta.cli for the grammar that produces these)."
  [repo-path request]
  (if-not (git/repo-root repo-path)
    {:error (git/not-a-repo-error repo-path)}
    (case (:kind request)
      :commit-vs-commit
      (diff-revision-range repo-path (:a request) (:b request))

      ;; All other kinds use git diff-based listing and content reading.
      (let [;; Determine git args for file listing and line ranges,
            ;; side descriptors, and revisions map.
            {:keys [git-args before after]}
            (case (:kind request)
              :index-vs-worktree
              {:git-args []
               :before   {:side :index}
               :after    {:side :worktree}}

              :commit-vs-worktree
              (let [r (or (when-let [rs (:resolved-sha request)]
                            {:sha rs})
                          (git/resolve-revision repo-path (:base request)))]
                (if-let [e (:error r)]
                  {:error e}
                  {:git-args [(str (:base request))]
                   :before   {:side :commit
                              :sha  (:sha r)
                              :ref  (:base request)}
                   :after    {:side :worktree}}))

              :index-vs-head
              (let [head-r (git/resolve-revision repo-path "HEAD")]
                (if-let [e (:error head-r)]
                  {:error e}
                  {:git-args ["--cached"]
                   :before   {:side :commit
                              :sha  (:sha head-r)
                              :ref  "HEAD"}
                   :after    {:side :index}}))

              :index-vs-commit
              (let [r (or (when-let [rs (:resolved-sha request)]
                            {:sha rs})
                          (git/resolve-revision repo-path (:base request)))]
                (if-let [e (:error r)]
                  {:error e}
                  {:git-args (concat ["--cached"] [(:base request)])
                   :before   {:side :commit
                              :sha  (:sha r)
                              :ref  (:base request)}
                   :after    {:side :index}}))

              ;; Unknown kind.
              {:error (str "unknown comparison kind: " (pr-str (:kind request)))})]

        (if-let [e (or (:error before) (:error after))]
          {:error e}
          (let [listed (git/changed-files-diff repo-path
                                               (vec git-args))]
            (if-let [err (:error listed)]
              {:error err}
              ;; For line ranges we need the same git args that were
              ;; used for listing, scoped per path.
              {:revisions {:before before :after after}
               :files (mapv
                       #(analyse-entry-diff-based % before after
                                                  repo-path
                                                  (vec git-args))
                       (:files listed))})))))))
