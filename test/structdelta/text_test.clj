(ns structdelta.text-test
  (:require [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]
            [structdelta.text :as text]))

;;; Fixture helpers — hand-built result maps only: the renderer is a
;;; pure leaf (task 010 AC7), so no git or filesystem is involved.

(defn- full-revisions
  "A complete :revisions map for header tests."
  []
  {:before {:sha "0123456789abcdef0000" :ref "abc1234"}
   :after  {:sha "fedcba98765432100000" :ref "main~1"}})

(defn- clojure-entry
  "A modified Clojure file entry with one added and one removed form."
  [& overrides]
  (merge {:status :modified
          :path   "src/a.clj"
          :diff   {:before {:namespace nil :ns-analysis :absent}
                   :after  {:namespace "my.ns" :ns-analysis :plain}
                   :added   [{:name "foo" :type :defn :doc nil
                              :location {:start-row 12 :start-col 1
                                         :end-row 15 :end-col 4}
                              :occurrence nil}]
                   :removed [{:name "bar" :type :defn- :doc nil
                              :location {:start-row 30 :start-col 1
                                         :end-row 44 :end-col 2}
                              :occurrence nil}]}}
         (apply hash-map overrides)))

(deftest render-result-empty-map-shows-missing-identity-header-succeeds
  ;; AC7/TD-11: no :revisions key at all -> placeholder header, and
  ;; nothing else throws or appears.
  (testing "missing :revisions renders the placeholder"
    (is (= "structdelta: (no revision identity)"
           (text/render-result {})))))

(deftest render-result-partial-revisions-render-per-slot-succeeds
  ;; TD-11: one side present -> that slot normal, other placeholder.
  (testing "only :before present"
    (is (= "structdelta: abc1234 (01234567) .. (no revision identity)"
           (text/render-result {:revisions {:before {:sha "0123456789abcdef"
                                                     :ref  "abc1234"}}}))))
  (testing "only :after present"
    (is (= "structdelta: (no revision identity) .. main~1 (fedcba98)"
           (text/render-result {:revisions {:after {:sha "fedcba9876543210"
                                                    :ref  "main~1"}}})))))

(deftest render-result-header-uses-eight-character-short-sha-succeeds
  ;; TD-07: short SHA is the fixed first 8 characters of :sha.
  (is (str/starts-with? (text/render-result {:revisions (full-revisions)})
                        "structdelta: abc1234 (01234567) .. main~1 (fedcba98)")))

(deftest render-result-error-result-renders-one-error-line-succeeds
  ;; R4: range-level errors surface as an explicit greppable line.
  (is (= "structdelta: ! error: boom"
         (text/render-result {:error "boom"}))))

(deftest render-result-is-total-on-foreign-input-succeeds
  ;; AC7: the renderer never throws on its argument map or beyond it.
  (testing "non-map arguments render an error line, not an exception"
    (is (= "structdelta: ! error: result data unavailable"
           (text/render-result nil)))
    (is (= "structdelta: ! error: result data unavailable"
           (text/render-result [1 2]))))
  (testing "pathless and statusless entries render markers, no throw"
    (is (some? (text/render-entry {})))
    (is (some? (text/render-result {:files [{:status :modified}]})))))

(deftest render-result-non-map-file-entry-renders-marker-not-silence
  ;; CS-A2/D8 no-silent rule: a foreign (non-map) element of :files is
  ;; never dropped in silence — it renders as one explicit marker line,
  ;; one per dropped element.
  (let [out    (text/render-result {:files ["nope" 42]})
        lines  (str/split-lines out)]
    (is (= ["structdelta: (no revision identity)"
            ""
            "? [entry data unavailable]"
            "? [entry data unavailable]"]
           lines))
    ;; Double render is byte-identical even with dropped elements.
    (let [result {:files ["nope" 42]}]
      (is (= (text/render-result result)
             (text/render-result result))))))

(deftest render-result-double-render-is-byte-identical-succeeds
  ;; AC6/D9: pure function of its argument; no hidden state.
  (let [result {:revisions (full-revisions)
                :files [(clojure-entry)
                        {:status :modified :path "b.md"
                         :lines [{:old-start 1 :old-count 1
                                  :new-start 1 :new-count 1}]}]}]
    (is (= (text/render-result result)
           (text/render-result result)))))

(deftest render-entry-named-and-unnamed-forms-succeeds
  ;; R2/D7: named forms carry name + type; unnamed degrade to type +
  ;; range only, with no occurrence claim (Q6).
  (let [e {:status :modified
           :path "a.clj"
           :diff {:after {:namespace "my.ns" :ns-analysis :plain}
                  :added   [{:name nil :type :vector :doc nil
                             :location {:start-row 40 :start-col 1
                                        :end-row 45 :end-col 9}
                             :occurrence 2}]
                  :removed []}}]
    (is (= ["my.ns a.clj"
            "  + (:vector) 40–45"]
           (text/render-entry e)))))

(deftest render-entry-single-line-range-shows-one-number-succeeds
  ;; D7: a start == end row renders the bare number, not `n–n`.
  (let [e (clojure-entry :diff {:after {:namespace "my.ns" :ns-analysis :plain}
                                :added   [{:name "foo" :type :defn :doc nil
                                           :location {:start-row 7
                                                      :end-row 7}
                                           :occurrence nil}]
                                :removed []})]
    (is (= ["my.ns src/a.clj"
            "  + foo :defn 7"]
           (text/render-entry e)))))

(deftest render-entry-removed-lines-show-bare-range-succeeds
  ;; Q1: removals carry the old-side range as bare text.
  (let [e (clojure-entry :diff {:after {:namespace "my.ns" :ns-analysis :plain}
                                :added []
                                :removed [{:name "bar" :type :defn- :doc nil
                                           :location {:start-row 30
                                                      :end-row 44}
                                           :occurrence nil}]})]
    (is (= ["my.ns src/a.clj"
            "  - bar :defn- 30–44"]
           (text/render-entry e)))))

(deftest render-entry-renamed-clojure-file-header-shows-both-paths-succeeds
  ;; Q13: renamed Clojure files render `<from> → <to>` as the header.
  (let [e {:status :renamed :from "old.clj" :to "new.clj" :similarity 100
           :diff {:after {:namespace "my.ns" :ns-analysis :plain}
                  :added   [{:name "foo" :type :defn :doc nil
                             :location {:start-row 1 :end-row 2}
                             :occurrence nil}]
                  :removed []}}]
    (is (= ["old.clj → new.clj"
            "  + foo :defn 1–2"]
           (text/render-entry e)))))

(deftest render-entry-unknown-and-incomplete-ns-markers-succeeds
  ;; R2/R4: unknown ns context renders the explicit marker, never
  ;; dropped; incomplete adds the suffix.
  (testing "absent ns"
    (let [e (clojure-entry :diff {:after {:namespace nil
                                          :ns-analysis :absent}
                                  :added [] :removed []})]
      (is (= ["(unknown ns) src/a.clj" "  (no changes)"]
             (text/render-entry e)))))
  (testing "incomplete ns"
    (let [e (clojure-entry :diff {:after {:namespace nil
                                          :ns-analysis :incomplete}
                                  :added [] :removed []})]
      (is (= ["(unknown ns) src/a.clj [ns analysis incomplete]"
              "  (no changes)"]
             (text/render-entry e))))))

(deftest render-entry-diff-error-renders-marker-succeeds
  ;; R4: a per-file :diff {:error msg} renders as an error line, never
  ;; as "no changes".
  (let [e (clojure-entry :diff {:error "parse failed"})]
    (is (= ["(unknown ns) src/a.clj"
            "  ! error: parse failed"]
           (text/render-entry e)))))

(deftest render-entry-missing-diff-renders-error-marker-succeeds
  ;; A foreign :diff shape is visible, never silently empty.
  (let [e {:status :modified :path "a.clj"}]
    (is (= ["(unknown ns) a.clj"
            "  ! error: diff data unavailable"]
           (text/render-entry e)))))

(deftest render-entry-unified-updated-form-renders-one-line-succeeds
  ;; Task 013 D6: a unified entry renders as one `~` line with both
  ;; sides' ranges; no removal/addition lines appear for it, and the
  ;; renderer reads only the entry's own fields.
  (testing "unified entry renders one updated line"
    (let [e {:status :modified
             :path "a.clj"
             :diff {:before {:namespace nil :ns-analysis :absent}
                    :after  {:namespace "my.ns" :ns-analysis :plain}
                    :added   []
                    :removed []
                    :updated [{:name "foo" :type :defn
                               :before {:doc nil
                                        :location {:start-row 10
                                                   :end-row 14}}
                               :after  {:doc nil
                                        :location {:start-row 10
                                                   :end-row 15}}}]}}]
      (is (= ["my.ns a.clj"
              "  ~ foo :defn 10–14 → 10–15"]
             (text/render-entry e)))))
  (testing "missing or foreign :updated renders nothing extra"
    ;; Degrades to today's output: the fixture entry with no :updated
    ;; key at all.
    (let [e (clojure-entry)]
      (is (= ["my.ns src/a.clj"
              "  + foo :defn 12–15"
              "  - bar :defn- 30–44"]
             (text/render-entry e))))
    ;; A present-but-foreign value also degrades, never throws.
    (let [e (clojure-entry :diff {:after {:namespace "my.ns"
                                          :ns-analysis :plain}
                                  :added [] :removed [] :updated :bogus})]
      (is (= ["my.ns src/a.clj" "  (no changes)"]
             (text/render-entry e)))))
  (testing "a one-sided location degrades to the endpoint that is present"
    ;; R4/D20: a missing endpoint never invents a range; the form
    ;; still renders with the single row that is present.
    (let [e (clojure-entry :diff {:after {:namespace "my.ns" :ns-analysis :plain}
                                  :added   [{:name "foo" :type :defn :doc nil
                                             :location {:start-row 7}
                                             :occurrence nil}]
                                  :removed []})]
      (is (= ["my.ns src/a.clj"
              "  + foo :defn 7"]
             (text/render-entry e))))
    (let [e (clojure-entry :diff {:after {:namespace "my.ns" :ns-analysis :plain}
                                  :added   [{:name "foo" :type :defn :doc nil
                                             :location {:end-row 7}
                                             :occurrence nil}]
                                  :removed []})]
      (is (= ["my.ns src/a.clj"
              "  + foo :defn 7"]
             (text/render-entry e)))))
  (testing "a malformed updated entry drops its missing range, not the line"
    (let [e {:status :modified :path "a.clj"
             :diff {:after {:namespace nil :ns-analysis :absent}
                    :added [] :removed []
                    :updated [{:name "foo" :type :defn
                               :before {} :after {}}]}}]
      (is (= ["(unknown ns) a.clj"
              "  ~ foo :defn"]
             (text/render-entry e))))))

(deftest render-entry-all-three-sections-populated-render-added-updated-removed-in-order-succeeds
  ;; Task 013 D6 pins the section order: added, then updated, then
  ;; removed. This fixture has all three lists populated at once.
  (let [e {:status :modified
           :path "a.clj"
           :diff {:after  {:namespace "my.ns" :ns-analysis :plain}
                  :added   [{:name "new" :type :defn :doc nil
                             :location {:start-row 50 :end-row 52}
                             :occurrence nil}]
                  :updated [{:name "foo" :type :defn
                             :before {:doc nil
                                      :location {:start-row 10
                                                 :end-row 14}}
                             :after  {:doc nil
                                      :location {:start-row 10
                                                 :end-row 15}}}]
                  :removed [{:name "bar" :type :defn- :doc nil
                             :location {:start-row 30 :end-row 44}
                             :occurrence nil}]}}]
    (is (= ["my.ns a.clj"
            "  + new :defn 50–52"
            "  ~ foo :defn 10–14 → 10–15"
            "  - bar :defn- 30–44"]
           (text/render-entry e)))))

(deftest render-result-code-entries-render-added-before-removed-succeeds
  ;; D7: added lines come first, category visible via the markers.
  (let [out (text/render-result {:revisions (full-revisions)
                                 :files [(clojure-entry)]})]
    (is (= ["structdelta: abc1234 (01234567) .. main~1 (fedcba98)"
            ""
            "code changes:"
            ""
            "my.ns src/a.clj"
            "  + foo :defn 12–15"
            "  - bar :defn- 30–44"]
           (str/split-lines out)))))

(deftest render-other-entry-modified-line-shows-new-ranges-succeeds
  ;; R3/Q1: added/modified files show newer-version ranges.
  (is (= ["  M README.md 3, 10–12"]
         (text/render-entry {:status :modified :path "README.md"
                             :lines [{:old-start 3 :old-count 1
                                      :new-start 3 :new-count 1}
                                     {:old-start 10 :old-count 3
                                      :new-start 10 :new-count 3}]}))))

(deftest render-other-entry-deleted-line-shows-old-ranges-succeeds
  ;; Q11: deleted files show old-side ranges.
  (is (= ["  D old.txt 1–8"]
         (text/render-entry {:status :deleted :path "old.txt"
                             :lines [{:old-start 1 :old-count 8
                                      :new-start 0 :new-count 0}]}))))

(deftest render-other-entry-rename-shows-paths-only-succeeds
  ;; Q14: renames never render range text, even when :lines carries
  ;; whole-new-file records.
  (is (= ["  R notes.md → readme.md"]
         (text/render-entry {:status :renamed :from "notes.md"
                             :to "readme.md" :similarity 100
                             :lines [{:old-start 0 :old-count 0
                                      :new-start 1 :new-count 50}]}))))

(deftest render-other-entry-mode-only-change-shows-explicit-marker-succeeds
  ;; R3: an empty :lines vector is a visible change, not missing data.
  (is (= ["  M LICENSE no changed lines (content identical)"]
         (text/render-entry {:status :modified :path "LICENSE"
                             :lines []}))))

(deftest render-other-entry-lines-error-shows-error-marker-succeeds
  ;; R4: a {:error msg} :lines shape renders an error line, not
  ;; "no changed lines".
  (is (= ["  A bin.png"
          "     ! error: no hunk headers"]
         (text/render-entry {:status :added :path "bin.png"
                             :lines {:error "no hunk headers"}}))))

(deftest render-other-entry-unknown-status-shows-raw-token-succeeds
  ;; D5/D8: unknown statuses render the greppable marker with the raw
  ;; token, never a guessed label.
  (is (= ["  ? [status T] link"]
         (text/render-entry {:status :unknown :raw-status "T"
                             :path "link"}))))

(deftest render-other-entry-copy-status-shows-both-paths-no-ranges-succeeds
  ;; D5 two-path unknown: bare marker + both paths; no similarity or
  ;; range claim (Q14 holds for copies too).
  (is (= ["  ? [status C100] a.txt → b.txt"]
         (text/render-entry {:status :unknown :raw-status "C100"
                             :from "a.txt" :to "b.txt"}))))

(deftest render-result-sections-ordered-code-first-succeeds
  ;; D4/D9: code section first; extension groups plain-alphabetical
  ;; with `(no extension)` first under codepoint compare.
  (let [out (text/render-result {:revisions (full-revisions)
                                 :files [(clojure-entry)
                                         {:status :added :path "LICENSE"
                                          :lines []}
                                         {:status :modified :path "a.md"
                                          :lines []}
                                         {:status :modified :path "z.txt"
                                          :lines []}]})
        lines (str/split-lines out)]
    (is (= ["structdelta: abc1234 (01234567) .. main~1 (fedcba98)"
            ""
            "code changes:"
            ""
            "my.ns src/a.clj"
            "  + foo :defn 12–15"
            "  - bar :defn- 30–44"
            ""
            "other changes:"
            ""
            "(no extension):"
            "  A LICENSE no changed lines (content identical)"
            "md:"
            "  M a.md no changed lines (content identical)"
            "txt:"
            "  M z.txt no changed lines (content identical)"]
           lines))))

(deftest render-result-error-entry-renders-as-error-line-succeeds
  ;; R4: a non-code entry whose :lines is an error still appears, with
  ;; the explicit marker naming the message.
  (let [out (text/render-result {:files [{:status :added
                                          :path "x.png"
                                          :lines {:error "binary"}}]})]
    (is (str/includes? out "! error: binary")
        "expected the error marker in the rendering")))

(deftest render-result-code-group-order-is-plain-alphabetical-succeeds
  ;; Q10/D9: group headers sort by plain codepoint compare, not source
  ;; order.
  (let [e (fn [ns path]
            {:status :modified :path path
             :diff {:after {:namespace ns :ns-analysis :plain}
                    :added [] :removed []}})
        out (text/render-result {:files [(e "zeta.ns" "z.clj")
                                         (e "alpha.ns" "a.clj")]})]
    (is (< (.indexOf out "alpha.ns a.clj")
           (.indexOf out "zeta.ns z.clj")))))

(deftest render-entry-extension-grouping-uses-newer-path-succeeds
  ;; D4: section membership follows the newer-tree path — a renamed
  ;; .clj is code even though its old name was not. Pins both halves of
  ;; the rule: the renamed header (Q13), and that render-result places
  ;; the entry under `code changes:` (not `other changes:`) because the
  ;; newer path decides — section membership, not just the line itself.
  (testing "renamed Clojure file renders both paths in its header"
    (let [e {:status :renamed :from "a.txt" :to "b.clj" :similarity 90}]
      (is (= ["a.txt → b.clj"]
             ;; Q13: without a :diff there are no form lines to render;
             ;; membership is code because the newer path decides.
             (take 1 (text/render-entry e))))))
  (testing "txt-to-clj rename lands in the code section"
    (let [out    (text/render-result {:files [{:status :renamed
                                               :from "notes.txt"
                                               :to "notes.clj"
                                               :similarity 90}]})
          lines  (str/split-lines out)]
      (is (= ["structdelta: (no revision identity)"
              ""
              "code changes:"
              ""
              ;; No :diff on the entry, so the body carries the explicit
              ;; unavailable marker (D7/R4).
              "notes.txt → notes.clj"
              "  ! error: diff data unavailable"]
             lines)))))

(deftest render-result-index-worktree-sides
  ;; M-02: :side :index renders "(index)" and :side :worktree renders
  ;; "(working tree)" in the header.
  (let [result {:revisions {:before {:side :index}
                            :after  {:side :worktree}}
                :files []}
        out    (text/render-result result)]
    (is (str/includes? out "(index)")
        "header includes (index) for :side :index")
    (is (str/includes? out "(working tree)")
        "header includes (working tree) for :side :worktree")))
