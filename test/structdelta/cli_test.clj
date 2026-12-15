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
  (testing "two revisions in a fixture repo exit 0 with one EDN form containing :files"
    ;; The repository root is passed directly as the discovery
    ;; directory; structdelta.git/repo-root has its own direct tests
    ;; below. This case covers run's delegation to diff-revision-range
    ;; and the success output contract.
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-clj-change-fixture! td)
            r (run-cli [sha1 sha2] repo)]
        (is (= 0 (:status r)))
        (is (= "" (:err r)))
        ;; R3: stdout is one EDN form followed by exactly one newline.
        (is (re-find #"\S\n\z" (:out r)))
        (let [form (edn/read-string (:out r))]
          (is (map? form))
          ;; Content is derived from the fixture, not just shape: an
          ;; argument-passing regression in run cannot pass vacuously.
          (is (= 2 (count (:files form))))
          (let [by-path (fx/entries-by-path form)]
            ;; The literal map pins the entry's keys exactly: no
            ;; stray :diff on notes.txt, and src.clj carries its own
            ;; diff content.
            (is (= {:status :modified :path "src.clj"
                    :diff    {:added   ['(def x 2) '(def y 3)]
                              :removed ['(def x 1)]}}
                   (by-path "src.clj")))
            (is (= #{:status :path :lines}
                   (set (keys (by-path "notes.txt")))))))))))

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
        (is (re-find #"revision not found: no-such-ref" (:err r)))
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
            (is (= 1 (count (filter seq (str/split-lines (:err r))))))))))))

(deftest default-discovery-directory-is-user-dir
  ;; Pins R2 wiring at the only place it can be tested directly: with
  ;; no dir argument, run must behave exactly as if given the JVM's
  ;; user.dir. The oracle is an explicit call with user.dir injected,
  ;; so the test is deterministic on any host, inside or outside a
  ;; repo, and never depends on where the suite happens to run from.
  (testing "calling run without a dir behaves as if given user.dir"
    (let [user-dir (System/getProperty "user.dir")
          args ["HEAD~1" "HEAD"]
          capture-default-arity
          (fn []
            (let [out (java.io.StringWriter.)
                  err (java.io.StringWriter.)]
              {:status (structdelta.cli/run args out err)
               :out (.toString out)
               :err (.toString err)}))
          r1 (capture-default-arity)
          r2 (run-cli args user-dir)]
      (is (= (:status r1) (:status r2)))
      (is (= (:out r1) (:out r2)))
      ;; The not-a-repo error can only appear when discovery genuinely
      ;; misses; an explicit same-directory call rules that out.
      (is (= (:err r1) (:err r2))))))

(deftest repo-root-discovery
  ;; Direct coverage of structdelta.git/repo-root: repo root,
  ;; subdirectory below the root, and a non-repo directory. The oracle
  ;; is an independent git call (fx/run-git!), not the function under
  ;; test, so a systematic wrong-path bug cannot pass silently.
  (testing "repo-root resolves the root from inside the repository"
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [{:keys [repo]} (fx/create-clj-change-fixture! td)
            ;; Independent oracle: git's own resolution, not
            ;; structdelta.git/repo-root.
            root (str/trim (fx/run-git! repo "rev-parse" "--show-toplevel"))
            sub  (str repo "/nested/dir")]
        (fs/create-dirs sub)
        (is (= root (structdelta.git/repo-root repo)))
        (is (= root (structdelta.git/repo-root sub)))
        (is (nil? (structdelta.git/repo-root (.toString td))))))))
