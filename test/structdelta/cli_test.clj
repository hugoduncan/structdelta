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

(deftest failure-outside-repo
  (testing "a non-repo discovery directory exits 1 with the fixed not-a-repo message and no stdout"
    ;; repo-root resolves to nil for a temp dir that is not a
    ;; repository.
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [r (run-cli ["HEAD~1" "HEAD"] (.toString td))]
        (is (= 1 (:status r)))
        (is (= "" (:out r)))
        (is (= "structdelta: not inside a git repository\n" (:err r)))))))

(deftest failure-bad-revision
  (testing "an unresolvable revision exits 1 and stderr names the bad ref"
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [{:keys [repo sha1]} (fx/create-clj-change-fixture! td)
            r (run-cli [sha1 "no-such-ref"] repo)]
        (is (= 1 (:status r)))
        (is (= "" (:out r)))
        ;; R4-mandated fixed prefix on every handled failure.
        (is (str/starts-with? (:err r) "structdelta: "))
        (is (re-find #"cannot resolve revision: no-such-ref" (:err r)))
        ;; Exactly one error line.
        (is (= 1 (count (filter seq (str/split-lines (:err r))))))))))

(deftest failure-wrong-argument-count
  (testing "0, 1, and 3 args exit 1 with a usage line naming <before> <after>"
    ;; Argument count is checked before any discovery directory access,
    ;; so no fixture repo is needed; a temp dir stands in for the dir.
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [cases [[[]] [["only-one"]] [["a" "b" "c"]]]]
        (doseq [args cases]
          (let [r (run-cli args (.toString td))]
            (is (= 1 (:status r)) (str "args: " (pr-str args)))
            (is (= "" (:out r)))
            (is (re-find #"<before> <after>" (:err r))
                (str "usage line names the signature; got: " (:err r)))
            (is (str/starts-with? (:err r) "structdelta: ")
                (str "handled failure has structdelta prefix; got: " (:err r)))
            (is (= 1 (count (filter seq (str/split-lines (:err r))))))))))))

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
              (is (= #{:files} (set (keys form))))))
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
