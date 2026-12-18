(ns structdelta.text
  "Human-readable text rendering of a diff-revision-range result.

  A pure leaf namespace: it consumes only the in-memory result map —
  no git calls, no file reads, no evaluation (task 010 R5/R6). Every
  public function is total: it never throws on its argument; an
  unrecognised shape renders as an explicit marker instead of failing
  (D8's no-silent-degradation rule)."
  (:require [babashka.fs :as fs]
            [clojure.string :as str]))

(def ^:private markers
  "The single home of every uncertainty marker (task 010 D8). Wording
  lives in one place so it cannot drift per call site."
  {:unknown-ns    "(unknown ns)"
   :incomplete-ns "[ns analysis incomplete]"
   :no-revision   "(no revision identity)"
   :index-label   "(index)"
   :worktree-label "(working tree)"
   :error         "! error:"
   :mode-only     "no changed lines (content identical)"
   :no-changes    "(no changes)"
   :skipped-entry "? [entry data unavailable]"
   :status        "?"})

(def ^:private clojure-extensions
  "Same closed set as structdelta.core's; section membership is decided
  by the entry's newer-tree path, so a renamed file lands in exactly
  one section (D4)."
  #{"clj" "cljc" "cljs"})

;;; Shared helpers

(defn- en-dash
  "The span character. As a code point, not a literal, so the source
  file encoding cannot change rendered output."
  []
  \u2013)

(defn- short-sha
  "First 8 characters of a resolved SHA; nil when there is no string to
  abbreviate. Fixed length keeps output byte-stable (D4/TD-07)."
  [sha]
  (when (string? sha)
    (subs sha 0 (min 8 (count sha)))))

(defn- range-text
  "`lines n` for a single-line change; `lines n–m` for a span from a
  start/end row pair. A missing endpoint degrades to the one that is
  present; when neither exists there is no range text — ranges are
  never invented (R3)."
  [start end]
  (when (or start end)
    (if (and start end (not= start end))
      (str "lines " start (en-dash) end)
      (str "lines " (or end start)))))

(defn- record-range
  "The newer-side (added/modified) or old-side (deleted) span of one
  :lines record, using the same single-vs-span rule as range-text."
  [record deleted?]
  (if deleted?
    (let [s (:old-start record)
          e (when s (+ s (- (or (:old-count record) 1) 1)))]
      [s e])
    (let [s (:new-start record)
          e (when s (+ s (- (or (:new-count record) 1) 1)))]
      [s e])))

(defn- entry-new-path
  "Path of the entry's file in the newer tree; renames use :to."
  [entry]
  (or (:path entry) (:to entry)))

(defn- clojure-entry?
  "True when the entry's newer-tree path has a Clojure source extension —
  the same rule structdelta.core uses to pick its analysis, so the two
  sections partition the entries exactly (D4). A pathless entry is not
  a Clojure file; `fs/extension` throws on nil."
  [entry]
  (when-let [p (entry-new-path entry)]
    (contains? clojure-extensions (fs/extension p))))

;;; Revision header (D4/TD-11)

(defn- render-side
  "One header slot: `<ref> (<short-sha>)`. Branches on :side for
  non-commit representations. A side carrying no strings at all
  degrades to the absence marker; a partial side renders only
  what it actually holds."
  [side]
  (let [s (:side side)
        ref (:ref side)
        sha (short-sha (:sha side))]
    (cond
      (= :index s)    (markers :index-label)
      (= :worktree s) (markers :worktree-label)
      (and ref sha)   (str ref " (" sha ")")
      ref             (str ref)
      sha             (str "(" sha ")")
      :else           (markers :no-revision))))

(defn- render-header
  "The revision-identity header line. An absent or non-map :revisions
  yields a single placeholder line; a partial map degrades per slot —
  never guess, never infer identity."
  [result]
  (let [revs (:revisions result)]
    (if-not (map? revs)
      (str "structdelta: " (markers :no-revision))
      (str "structdelta: " (render-side (:before revs)) " .. "
           (render-side (:after revs))))))

;;; Code section (D7)

(defn- code-group-header
  "`ns-name file-path`, with explicit markers when the newer side's
  namespace context is unknown or incomplete (R2/R4); a renamed Clojure
  file shows both paths (Q13). `d` is the entry's :diff value: an
  error makes every entry in the file unknown, so the group header
  must not claim an ns name either."
  [entry d]
  (let [path   (entry-new-path entry)
        ;; The group header names the NEWER side's namespace (R2). A
        ;; per-file :diff error means nothing was analysed, so the ns
        ;; stays unknown and the error line below carries the detail.
        after  (when (map? d) (:after d))
        plain? (= :plain (:ns-analysis after))
        base   (cond
                 (:from entry) (str (:from entry) " → " path)
                 plain?        (str (:namespace after) " " path)
                 :else         (str (markers :unknown-ns) " " path))
        suffix (when (= :incomplete (:ns-analysis after))
                 (str " " (markers :incomplete-ns)))]
    (str base suffix)))

(defn- form-line
  "One `+`/`-` line per added/removed entry. Named forms render
  `marker name :type side lines n–m`; unnamed forms degrade to type
  plus range only — no occurrence claim (Q6). The label is `after` for
  additions and `old` for removals (Q1)."
  [marker side-label e]
  (when (map? e)
    (let [loc (:location e)
          r   (range-text (:start-row loc) (:end-row loc))
          t   (:type e)]
      ;; `str` rather than `name`: renders keywords identically but
      ;; stays total on a foreign :type value (TD-11).
      (if-let [n (:name e)]
        ;; Range text is absent only on a malformed entry; drop the
        ;; dangling label rather than render it bare.
        (str marker " " n " " t " " side-label (when r (str " " r)))
        (str marker " (" (or t "?") ") " side-label " " r)))))

(defn- updated-line
  "One `~` line per unified entry (task 013 D6):

      ~ foo :defn old lines 10–14 → after lines 10–15

  The renderer reads only the entry's own fields — identity is never
  re-derived (task 010 contract). A missing side or location drops its
  range rather than inventing one; a foreign shape degrades to nil,
  leaving the total-on-anything rule to handle the result."
  [u]
  (when (map? u)
    (let [name (:name u)
          type (:type u)
          before (:before u)
          after  (:after u)
          side-range (fn [side label]
                       (let [loc (:location side)]
                         (when-let [r (range-text (:start-row loc)
                                                  (:end-row loc))]
                           (str label " " r))))
          rb (side-range before "old")
          ra (side-range after "after")]
      (when name
        (str "~ " name " " type
             (when rb (str " " rb))
             (when (and rb ra) " → ")
             (when ra (str ra)))))))

(defn- render-code-entry
  "Lines for one code file: group header, then added-updated-removed
  entries, a diff error line, or an explicit no-changes marker — never
  silence and never an empty group (D7/R4; task 013 D6 puts the `~`
  updated section between additions and removals)."
  [entry d]
  (let [body (cond
               (map? d)
               (if-let [e (:error d)]
                 [(str "  " (markers :error) " " e)]
                 (let [lines (concat
                              ;; D6: added, then updated (between the
                              ;; other two), then removed. A missing or
                              ;; foreign :updated degrades to no updated
                              ;; lines; only a vector is iterated.
                              (keep #(form-line "+" "after" %) (:added d))
                              (when (vector? (:updated d))
                                (keep #(updated-line %) (:updated d)))
                              (keep #(form-line "-" "old" %) (:removed d)))]
                   (if (seq lines)
                     (mapv #(str "  " %) lines)
                     [(str "  " (markers :no-changes))])))
               ;; Missing or foreign :diff shape: visible, never guess.
               :else
               [(str "  " (markers :error)
                     " diff data unavailable")])]
    (into [(code-group-header entry d)] body)))

(defn- sorted-groups
  "[[label ...entries]] groups over an entry vector, keyed by label.
  Groups ordered by plain codepoint compare on the label with a file
  path tiebreak (D9/Q9/Q10); entries keep the result's own order."
  [key-fn entries]
  (->> entries
       (map (fn [e] [(key-fn e) (str (entry-new-path e)) e]))
       (sort-by (juxt first second))
       (group-by first)))

(defn- entry-of
  "The file entry from a sorted-group triple [label path entry]."
  [triple]
  (nth triple 2))

(defn- code-section-lines
  [entries]
  ;; Group order comes from sorted-groups; each file's own header line
  ;; is rendered by render-code-entry, so no separate label line here.
  (mapcat (fn [[_label group]]
            (mapcat (fn [triple]
                      (let [e (entry-of triple)]
                        (render-code-entry e (:diff e))))
                    group))
          (sorted-groups #(code-group-header % (:diff %)) entries)))

;;; Other-changes section (D6)

(defn- extension-group-label
  "Extension groups use fs/extension semantics; dotless files form the
  `(no extension)` group, which sorts first under plain compare."
  [entry]
  (let [e (when-let [p (entry-new-path entry)]
            (fs/extension p))]
    (if (and (string? e) (not (str/blank? e)))
      e
      "(no extension)")))

(defn- range-summary
  "Comma-joined distinct spans over :lines records, e.g. `lines 3,
  10–12`: the shared `lines ` prefix appears once (design D6 example)."
  [status records]
  (let [deleted? (= :deleted status)
        spans    (->> records
                      (map #(apply range-text (record-range % deleted?)))
                      (remove nil?)
                      distinct)]
    (when (seq spans)
      (str "lines " (str/join ", " (map #(str/replace-first % "lines " "")
                                        spans))))))

(defn- lines-tail
  "The trailing `— ...` text for a non-code line: old/new-labelled
  ranges, or the explicit mode-only marker for an empty :lines vector.
  A non-vector, non-error :lines shape claims no ranges."
  [status lines]
  (cond
    (vector? lines)
    (if (empty? lines)
      (str "— " (markers :mode-only))
      (when-let [t (range-summary status lines)]
        (str "— " (if (= :deleted status) "old " "new ") t)))

    ;; {:error msg} and foreign shapes: the error line below carries
    ;; them; nothing here.
    :else nil))

(defn- other-status-line
  "One `M|A|D <path> — ranges` line; the status letter maps from the
  entry's keyword status."
  [letter entry]
  (let [t (lines-tail (:status entry) (:lines entry))]
    (str "  " letter " " (entry-new-path entry)
         (when t (str " " t)))))

(defn- render-other-entry-line
  "One M/A/D/R/? line for a non-code entry (D6, R3)."
  [entry]
  (let [status (:status entry)]
    (cond
      (= :renamed status)
      ;; Rename: both paths, never range text (Q14).
      (str "  R " (:from entry) " → " (:to entry))

      ;; Equality tests throughout: a bare keyword as a cond test is
      ;; truthy for every value, which would mask all later branches.
      (= :added status)    (other-status-line "A" entry)
      (= :modified status) (other-status-line "M" entry)
      (= :deleted status)  (other-status-line "D" entry)

      (= :unknown status)
      ;; Unknown/copy statuses: bare greppable marker naming the raw
      ;; token; two-path records name both paths, with no similarity
      ;; or range claim (D5/D8).
      (if (:from entry)
        (str "  " (markers :status) " [status " (:raw-status entry) "] "
             (:from entry) " → " (:to entry))
        (str "  " (markers :status) " [status " (or (:raw-status entry) "?")
             "] " (entry-new-path entry)))

      ;; Any other shape: visible, never dropped or guessed.
      :else
      (str "  " (markers :status) " [unrecognised status] "
           (entry-new-path entry)))))

(defn- render-other-entry
  "A non-code entry's lines: the marker line, plus a `! error:` line
  when its :lines value carries {:error msg} (R4)."
  [entry]
  (let [base [(render-other-entry-line entry)]]
    (if (map? (:lines entry))
      (conj base (str "     " (markers :error) " "
                      (:error (:lines entry))))
      base)))

(defn- other-section-lines
  [entries]
  (mapcat (fn [[label group]]
            (cons (str label ":")
                  (mapcat render-other-entry (map entry-of group))))
          (sorted-groups extension-group-label entries)))

;;; Public API

(defn render-entry
  "Render one file entry of a diff result as a vector of text lines.
  Section membership follows the entry's newer-tree extension; all
  needed context rides on the entry itself, so this pins fixtures
  without a surrounding result map. Pure and total: never throws."
  [entry]
  (if (clojure-entry? entry)
    (render-code-entry entry (:diff entry))
    (render-other-entry entry)))

(defn render-result
  "Render a whole diff-revision-range result map as one newline-joined
  string with no trailing newline (the CLI's println supplies it).

  Shape: the revision header, then an optional `code changes:` section
  and `other changes:` section (code first), each omitted when empty.
  A range-level {:error msg} result renders as one explicit error line
  (R4) instead of pretending to have analysed anything. Pure: consumes
  only this map — double render is byte-identical (D9/AC6)."
  [result]
  (let [error-line (fn [msg]
                     (str "structdelta: " (markers :error) " " msg))
        header     (cond
                     (not (map? result))
                     (error-line "result data unavailable")

                     (:error result)
                     (error-line (:error result))

                     :else
                     (render-header result))]
    (if (or (not (map? result)) (:error result))
      header
      (let [all-files  (vec (:files result))
            entries    (filter map? all-files)
            dropped    (- (count all-files) (count entries))
            code       (vec (filter clojure-entry? entries))
            other   (vec (remove clojure-entry? entries))
            ;; Code section first, then other changes (D4). Each
            ;; non-empty section contributes its title, a blank line
            ;; and one pre-joined body; the two bodies are separated by
            ;; a single blank line. Built as one explicit list, in
            ;; order: nil parts mean "section absent" and are dropped,
            ;; while the "" entries are the visible blank separators.
            lines   (remove nil?
                            [(render-header result)
                             (when (or (seq code) (seq other)) "")
                             (when (seq code) "code changes:")
                             (when (seq code) "")
                             (when (seq code)
                               (str/join "\n" (code-section-lines code)))
                             (when (and (seq code) (seq other)) "")
                             (when (seq other) "other changes:")
                             (when (seq other) "")
                             (when (seq other)
                               (str/join "\n" (other-section-lines other)))
                             ;; Foreign (non-map) :files elements render as
                             ;; explicit marker lines after both sections —
                             ;; never a silent drop (D8/R4). Input order;
                             ;; double-render byte-identical (AC6).
                             (when (pos? dropped) "")
                             (when (pos? dropped)
                               (str/join "\n" (repeat dropped
                                                      (markers :skipped-entry))))])]
        ;; Sections are pre-joined strings; this join is the only place
        ;; lines become text.
        (str/join "\n" lines)))))
