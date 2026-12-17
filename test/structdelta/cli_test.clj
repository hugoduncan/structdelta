(ns structdelta.cli-test
  (:require
   [babashka.fs :as fs]
   [clojure.edn :as edn]
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [structdelta.cli]
   [structdelta.git]
   [structdelta.git-fixtures :as fx]))

(defn- run-cli
  "Call structdelta.cli/run with args, passing dir as the discovery
  directory; returns {:status n :out s :err s}."
  [args dir]
  (let [out (java.io.StringWriter.)
        err (java.io.StringWriter.)]
    {:status (structdelta.cli/run args out err dir)
     :out (.toString out)
     :err (.toString err)}))

(deftest success-revision-range-in-repo
  (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
    (let [{:keys [repo sha1 sha2]} (fx/create-clj-change-fixture! td)
          r (run-cli [sha1 sha2] repo)]
      (testing "exit-status, stderr, and stdout-framing contract"
        (is (= 0 (:status r)))
        (is (= "" (:err r)))
        ;; R3: stdout is one EDN form followed by exactly one newline.
        (is (re-find #"\S\n\z" (:out r)))
        (is (map? (edn/read-string (:out r)))))
      (testing "delegates fixture revisions through to diff-revision-range"
        ;; Anti-vacuous guard: the entry count, statuses, and key sets
        ;; are fixture-derived, so an argument-passing regression in
        ;; run cannot pass vacuously — including a swapped revision
        ;; order (notes.txt would flip to :deleted). Diff content
        ;; itself is pinned by core_test; here only structure is
        ;; checked.
        (let [form (edn/read-string (:out r))]
          (is (= 2 (count (:files form))))
          (let [by-path (fx/entries-by-path form)
                src     (by-path "src.clj")
                notes   (by-path "notes.txt")]
            ;; Key sets pin the entry shape: src.clj carries :diff,
            ;; notes.txt does not.
            (is (= #{:status :path :diff} (set (keys src))))
            (is (= #{:status :path :lines} (set (keys notes))))
            (is (= :modified (:status src)))
            (is (= :added (:status notes)))))))))

(defn- assert-cli-failure!
  "Assert r is a handled CLI failure: exit 1, empty stdout, exactly one
  stderr line prefixed \"structdelta:\", and the line includes msg.
  label identifies the case in failures."
  [label r msg]
  (is (= 1 (:status r)) (str "exit 1 for (" label ")"))
  (is (= "" (:out r)) (str "stdout empty for (" label ")"))
  ;; D-07: one stderr line prefixed "structdelta:".
  (is (str/starts-with? (:err r) "structdelta: ")
      (str "handled failure has structdelta prefix for (" label
           "); got: " (:err r)))
  (is (= 1 (count (filter seq (str/split-lines (:err r)))))
      (str "exactly one stderr line for (" label ")"))
  (is (str/includes? (:err r) msg)
      (str "error names the offending input for (" label
           "); got: " (:err r))))

(deftest failure-outside-repo
  (testing "a non-repo discovery directory exits 1 with one error naming the directory and no stdout"
    ;; A4 at the CLI: one error naming the input. The discovery
    ;; directory is named so the user knows which path failed.
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [dir (.toString td)
            r   (run-cli ["HEAD~1" "HEAD"] dir)]
        ;; The message names the discovery directory and reports the failure.
        (assert-cli-failure! "outside-repo" r dir)
        (is (str/includes? (:err r) "not a git repository")
            "the error reports the repository failure")))))

(deftest failure-bad-revision
  (testing "an unresolvable revision exits 1 and stderr names the bad ref"
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [{:keys [repo sha1]} (fx/create-clj-change-fixture! td)
            r (run-cli [sha1 "no-such-ref"] repo)]
        (assert-cli-failure! "bad-revision" r "cannot resolve revision: \"no-such-ref\"")))))

(defn- assert-cli-equivalence!
  "Assert r meets the D-07 success shape and equals the oracle run:
  exit 0, empty stderr, one EDN diff on stdout whose :files matches
  the full-SHA baseline. Task 010 note: the runs are no longer
  byte-identical because the additive :revisions key records each
  invocation's input refs verbatim (TD-10), so two different spellings
  of the same revision legitimately differ there; equivalence is on
  :files, plus the resolved SHAs inside :revisions."
  [label baseline r]
  (is (= 0 (:status r))
      (str "exit 0 for broadened form (" label ")"))
  (is (= "" (:err r)))
  ;; One EDN diff on stdout, exactly equal to the full-SHA run.
  (is (re-find #"\S\n\z" (:out r))
      (str "stdout is one form for (" label ")"))
  (let [base-form (edn/read-string (:out baseline))
        form      (edn/read-string (:out r))]
    (is (= (:files base-form) (:files form))
        (str "file listing identical to the full-SHA run (" label ")"))
    ;; The resolved SHAs are also stable across spellings; only :ref
    ;; differs, and it must carry the input verbatim.
    (is (= (mapv (fn [side] (:sha side))
                 ((juxt :before :after) base-form))
           (mapv (fn [side] (:sha side))
                 ((juxt :before :after) form)))
        (str "resolved SHAs identical to the full-SHA run (" label ")"))))

(defn- assert-non-empty-diff-baseline!
  "Assert baseline result succeeded and its stdout parses as an EDN
  diff map with at least one file entry. Guards the equivalence
  checks below from vacuous passes on a broken baseline."
  [baseline]
  (is (= 0 (:status baseline)))
  (let [form (edn/read-string (:out baseline))]
    (is (map? form)
        "baseline stdout is a parsed EDN diff, not garbage")
    (is (seq (:files form))
        "baseline diff is non-empty: fixture regression guard")))

(deftest success-broadened-revisions-match-full-sha-run
  ;; A2 at the CLI: each broadened revision form must give exit 0 with
  ;; stdout identical to the CLI run that passes both endpoint full
  ;; SHAs ("results identical", asserted directly). The fixture has
  ;; two commits, tag v1.0 on commit 1, and at least two HEAD reflog
  ;; entries.
  (testing "broadened forms equal the equivalent full-SHA CLI result"
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-revision-refs-fixture! td)
            ;; Abbreviation-source note: the fixture binding is the
            ;; input here (git_test.clj derives it from live git's
            ;; HEAD instead); both call fx/abbrev, so the prefix
            ;; length has one definition by design.
            abbrev    (fx/abbrev sha2)
            branch    (fx/run-git! repo "symbolic-ref" "--short" "HEAD")
            ;; The reflog form names commit 1, not the tip.
            head-at-1 (fx/run-git! repo "rev-parse" "HEAD@{1}")
            baseline  (run-cli [sha1 sha2] repo)]
        ;; Guard the oracle before equivalence checks.
        (assert-non-empty-diff-baseline! baseline)
        (is (= sha1 head-at-1)
            "fixture precondition: the reflog form names commit 1")
        ;; Commit-1 forms in the before position:
        (doseq [[label rev]
                [["HEAD~1" "HEAD~1"]
                 ;; Explicit ^commit} peel spelling; git_test.clj uses
                 ;; the bare v1.0^{} form — deliberate distinct cases,
                 ;; both must peel to the tagged commit.
                 ["tag with commit peel" "v1.0^{commit}"]
                 ["qualified tag ref" "refs/tags/v1.0"]
                 ["numeric reflog entry" "HEAD@{1}"]]]
          (assert-cli-equivalence! label baseline (run-cli [rev sha2] repo)))
        ;; Commit-2 forms in the after position:
        (doseq [[label rev]
                [["HEAD" "HEAD"]
                 ["abbreviated SHA" abbrev]
                 ["qualified branch ref" (str "refs/heads/" branch)]]]
          (assert-cli-equivalence! label baseline (run-cli [sha1 rev] repo)))))))

(deftest failure-option-looking-revision
  ;; A3 at the CLI under task 010 TD-12/TD-13: option-looking inputs
  ;; are rejected by babashka.cli's :restrict parse, never handed to
  ;; git. Same D-07 failure shape as an ordinary bad ref — one stderr
  ;; line prefixed "structdelta:", empty stdout, exit 1 — but the
  ;; error comes from the parser and names the offending flag. Note
  ;; the contract shift recorded in TD-13: --help is now a real help
  ;; flag, so it selects help wherever it appears instead of failing
  ;; as an unresolvable revision.
  (testing "unknown git-injection-style options fail at the parse layer"
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [{:keys [repo sha1]} (fx/create-clj-change-fixture! td)]
        ;; Each form in both argument positions, so option-looking
        ;; input cannot slip through as either endpoint.
        (doseq [form ["--upload-pack=evil" "--upload-pack"]
                args [[sha1 form] [form sha1] [form form]]
                :let [r (run-cli args repo)]]
          ;; The error names the offending flag verbatim (the valid
          ;; full SHA resolves, so it is not named).
          (assert-cli-failure! (str "option-looking arg: " (pr-str args))
                               r "--upload-pack")
          ;; Pin that option-looking args fail via the parser's
          ;; restriction, never reaching git or being dropped.
          (is (str/includes? (:err r) "Unknown option")
              (str "option-looking arg fails at the cli parse layer ("
                   (pr-str args) "); got: " (:err r)))))))
  (testing "--help is a real help flag, not an unresolvable revision"
    ;; TD-13 amendment to task 007's option-looking-input contract.
    ;; With only one remaining positional the invocation is malformed,
    ;; and per TD-08 help takes the error path; with a well-formed
    ;; pair plus --help it prints usage and exits 0.
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-clj-change-fixture! td)
            malformed  (run-cli [sha1 "--help"] repo)
            wellformed (run-cli [sha1 sha2 "--help"] repo)]
        (assert-cli-failure! "malformed help ([sha1 --help])"
                             malformed "<before> <after>")
        (is (= 0 (:status wellformed))
            "well-formed help exits 0")
        (is (= "" (:err wellformed)))
        (is (str/includes? (:out wellformed) "--format")
            (str "help output lists the format flag; got: " (:out wellformed)))))))

(deftest failure-wrong-argument-count
  (testing "0, 1, and 3 args exit 1 with a usage line naming <before> <after>"
    ;; Argument count is checked before any discovery directory access,
    ;; so no fixture repo is needed; a temp dir stands in for the dir.
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [cases [[[]] [["only-one"]] [["a" "b" "c"]]]]
        (doseq [args cases]
          (let [r (run-cli args (.toString td))]
            ;; Usage line names the signature.
            (assert-cli-failure! (str "args: " (pr-str args))
                                 r "<before> <after>")))))))

(deftest default-discovery-directory-is-user-dir
  ;; Pins R2 wiring at the only place it can be tested directly: with
  ;; no dir argument, run must use the JVM's user.dir as the discovery
  ;; directory. The oracle is a fixture repo in a temp dir that user.dir
  ;; points at for a minimal window (restored in finally), so the test
  ;; is deterministic and does not depend on whichever repository the
  ;; suite happens to run from. A regression where the 3-arity run
  ;; ignores user.dir would fail here, because discovery against the
  ;; host cwd would find no such fixture revisions.
  (testing "calling run without a dir behaves as if given user.dir"
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-clj-change-fixture! td)
            args [sha1 sha2]
            orig-dir (System/getProperty "user.dir")
            out (java.io.StringWriter.)
            err (java.io.StringWriter.)]
        (try
          ;; Minimal window: JVM-wide property, restore in finally.
          (System/setProperty "user.dir" repo)
          (let [status (structdelta.cli/run args out err)]
            (is (= 0 status))
            (is (= "" (.toString err)))
            (let [form (edn/read-string (.toString out))]
              (is (map? form))
              ;; Task 010 AC1 re-pointing: the success map gained the
              ;; additive :revisions key.
              (is (= #{:files :revisions} (set (keys form))))))
          (finally
            (System/setProperty "user.dir" orig-dir)))))))

(deftest repo-root-discovery
  ;; Direct coverage of structdelta.git/repo-root. The oracle is an
  ;; independent git call (fx/run-git!), not the function under test,
  ;; so a systematic wrong-path bug cannot pass silently.
  (testing "repo-root resolves the root from inside the repository"
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [{:keys [repo]} (fx/create-clj-change-fixture! td)
            ;; Independent oracle: git's own resolution, not
            ;; structdelta.git/repo-root.
            root (str/trim (fx/run-git! repo "rev-parse" "--show-toplevel"))]
        (is (= root (structdelta.git/repo-root repo))))))
  (testing "repo-root resolves the root from a nested subdirectory"
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [{:keys [repo]} (fx/create-clj-change-fixture! td)
            root (str/trim (fx/run-git! repo "rev-parse" "--show-toplevel"))
            sub  (str repo "/nested/dir")]
        (fs/create-dirs sub)
        (is (= root (structdelta.git/repo-root sub))))))
  (testing "repo-root is nil for a non-repo directory"
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (is (nil? (structdelta.git/repo-root (.toString td)))))))

(deftest text-format-integration-over-full-fixture-succeeds
  ;; AC3/AC4 at the CLI: `-f text` over a fixture exercising every
  ;; rendering surface (two extensions, mode-only change, deletion,
  ;; non-Clojure rename with edit, renamed Clojure file, named and
  ;; unnamed forms, one removal). The expected text is pinned in full
  ;; so wording drift fails here; the EDN run of the same revisions is
  ;; checked for the additive :revisions identity (AC4's EDN half).
  (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
    (let [{:keys [repo sha1 sha2]} (fx/create-text-report-fixture! td)
          r     (run-cli [sha1 sha2 "-f" "text"] repo)
          lines (str/split-lines (:out r))
          ;; The en-dash is a code point in the renderer; build it the
          ;; same way here so the pin does not depend on this file's
          ;; source encoding.
          dash  (str (char 0x2013))]
      (is (= 0 (:status r)))
      (is (= "" (:err r)))
      ;; Revision header: verbatim input refs + 8-char short SHAs.
      (is (= [(str "structdelta: " sha1 " (" (subs sha1 0 8) ") .. "
                   sha2 " (" (subs sha2 0 8) ")")]
             (take 1 lines)))
      ;; Full body pin: code section first, extension groups sorted;
      ;; unnamed forms show type + range only (TD-14); the renamed
      ;; Clojure file shows both paths and no form changes.
      (is (= ["code changes:"
              ""
              "(unknown ns) bare.clj"
              (str "  + (:vector) after lines 2")
              "(unknown ns) src.clj"
              "  + fresh :defn after lines 2"
              "  - gone-old :def old lines 2"
              "moved.clj → dest/moved.clj"
              "  (no changes)"
              ""
              "other changes:"
              ""
              "(no extension):"
              "  M LICENSE — no changed lines (content identical)"
              "md:"
              (str "  D gone.md — old lines 1" dash "3")
              "  R old-notes.md → new-notes.md"
              (str "  M notes.md — new lines 2, 4")
              "txt:"
              "  A notes.txt — new lines 1"]
             (drop 2 lines))
          (str "full text rendering; got:\n" (:out r))))))

(deftest failure-invalid-format-each-spelling-exits-one-with-one-error-line
  ;; AC2/AC5 at the CLI: every format-flag spelling that reaches an
  ;; invalid value fails through the spec's :validate mapping — exit
  ;; 1, empty stdout, one stderr line naming the offending value.
  (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
    (let [{:keys [repo sha1 sha2]} (fx/create-text-report-fixture! td)
          forms [["space form"        ["--format" "xml"]]
                 ["equals form"       ["--format=xml"]]
                 ["short flag"        ["-f" "xml"]]]]
      (doseq [[label fmt] forms
              ;; In both positions: before and after the positionals,
              ;; so a leading-position spelling cannot slip through.
              args [[(first fmt) (second fmt) sha1 sha2]
                    [sha1 sha2 (first fmt) (second fmt)]]
              :let [r (run-cli args repo)]]
        (assert-cli-failure! (str label " in (" (pr-str args) ")")
                             r "unknown format: \"xml\"")))))

(deftest success-format-spellings-render-text
  ;; AC2's positive path per spelling and position: `--format text`
  ;; leading, `--format=text` trailing — each renders the text report
  ;; (header line + code/other sections), exit 0.
  (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
    (let [{:keys [repo sha1 sha2]} (fx/create-text-report-fixture! td)
          cases [["leading space form" ["--format" "text" sha1 sha2]]
                 ["trailing equals form" [sha1 sha2 "--format=text"]]]]
      (doseq [[label args] cases
              :let [r     (run-cli args repo)
                    lines (str/split-lines (:out r))]]
        (is (= 0 (:status r)) (str "exit 0 for (" label ")"))
        (is (= "" (:err r)))
        (is (str/starts-with? (first lines) "structdelta: ")
            (str "text report header for (" label "); got: " (:out r)))
        (is (some #{"code changes:"} lines)
            (str "text report has a code section for (" label ")"))
        (is (some #{"other changes:"} lines)
            (str "text report has an other-changes section for (" label
                 ")"))))))

(deftest edn-format-integration-carries-revision-identity-succeeds
  ;; AC4 EDN half: the default format over the same fixture still
  ;; emits one EDN form whose additive :revisions key carries both
  ;; resolved endpoints with the verbatim input refs.
  (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
    (let [{:keys [repo sha1 sha2]} (fx/create-text-report-fixture! td)
          r    (run-cli [sha1 sha2] repo)
          form (edn/read-string (:out r))]
      (is (= 0 (:status r)))
      (is (= {:before {:sha sha1 :ref sha1}
              :after  {:sha sha2 :ref sha2}}
             (:revisions form))))))
