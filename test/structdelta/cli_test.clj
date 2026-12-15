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
  "Call structdelta.cli/run with args; returns {:status n :out s :err s}."
  [args]
  (let [out (java.io.StringWriter.)
        err (java.io.StringWriter.)]
    {:status (structdelta.cli/run args out err)
     :out (.toString out)
     :err (.toString err)}))

(defn- fixture-repo-root
  "Resolve dir to its real git repository root, once, before any test
  body runs; nil when dir is not inside a repository (the repo-root
  miss case). with-cwd injects this value at the structdelta.git/repo-root
  seam, so the intended cwd cannot be lost to a host-side reset of the
  JVM-wide user.dir property between run's read and repo-root's spawn."
  [dir]
  (let [{:keys [exit out]} (fx/run-git-result dir "rev-parse" "--show-toplevel")]
    (when (zero? exit)
      (str/trim out))))

(defmacro with-cwd
  "Inject a fixed repository root at the structdelta.git/repo-root
  seam for the duration of body, restoring the real var afterwards.
  user.dir is global JVM state: on hosts where a concurrent agent
  session holds an nREPL whose working directory is this project,
  that session can reset the JVM-wide user.dir property between
  adjacent reads, so structdelta.cli/run may observe a stale cwd and
  fail spuriously; setting user.dir is therefore unreliable here. The
  design's sanctioned fallback (task 007 plan: 'stub the helper with
  with-redefs in tests instead of varying user.dir') is used: run's
  only cwd-dependent call is repo-root, so injecting its result keeps
  every other path under test. Real repo-root behaviour (repo root,
  subdirectory, non-repo) is covered separately by the direct
  #'structdelta.git/repo-root tests below."
  [dir & body]
  `(with-redefs [structdelta.git/repo-root
                 ;; Inject at the seam run actually reads. The intended
                 ;; cwd is captured now (as dir), so a host that resets
                 ;; the JVM-wide user.dir property cannot interleave;
                 ;; nil means "treated as not inside a repository".
                 (let [root# (fixture-repo-root ~dir)]
                   (fn [_dir#] root#))]
     ~@body))

(deftest success-revision-range-in-repo
  (testing "two revisions in a fixture repo exit 0 with one EDN form containing :files"
    ;; Discovery is stubbed by with-cwd; the real repo-root helper has
    ;; its own direct tests below. This case covers run's delegation to
    ;; diff-revision-range and the success output contract.
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-clj-change-fixture! td)
            r (with-cwd
                repo
                (run-cli [sha1 sha2]))]
        (is (= 0 (:status r)))
        (is (= "" (:err r)))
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

(deftest success-uses-only-the-injected-repo-root
  (testing "run's output depends only on the injected root, not the caller dir"
    ;; Renamed from success-from-subdirectory: through the with-cwd
    ;; seam both calls inject the identical root, so this is near
    ;; tautological as a cwd test. It earns its place by pinning the
    ;; contract that run's output is a function of the injected repo
    ;; root alone; real subdirectory discovery semantics are covered
    ;; by the direct repo-root tests below. Both calls go through
    ;; with-cwd (repo root) so a host-side reset of user.dir cannot
    ;; affect either call.
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-clj-change-fixture! td)
            sub     (str repo "/nested/dir")
            _       (fs/create-dirs sub)
            at-root  (with-cwd repo (run-cli [sha1 sha2]))
            from-sub (with-cwd sub    (run-cli [sha1 sha2]))]
        (is (= 0 (:status at-root)))
        ;; Same status, byte-identical stdout and stderr regardless of cwd.
        (is (= 0 (:status from-sub)))
        (is (= (:out at-root) (:out from-sub)))
        (is (= "" (:err from-sub)))))))

(deftest failure-outside-repo
  (testing "a non-repo cwd exits 1 with the fixed not-a-repo message and no stdout"
    ;; Non-repo discovery via the same fallback: repo-root resolves to
    ;; nil for a temp dir that is not a repository.
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [r (with-cwd (.toString td)
                (run-cli ["HEAD~1" "HEAD"]))]
        (is (= 1 (:status r)))
        (is (= "" (:out r)))
        (is (= "structdelta: not inside a git repository\n" (:err r)))))))

(deftest failure-bad-revision
  (testing "an unresolvable revision exits 1 and stderr names the bad ref"
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [{:keys [repo sha1]} (fx/create-clj-change-fixture! td)
            r (with-cwd repo
                (run-cli [sha1 "no-such-ref"]))]
        (is (= 1 (:status r)))
        (is (= "" (:out r)))
        (is (re-find #"revision not found: no-such-ref" (:err r)))
        ;; Exactly one error line.
        (is (= 1 (count (filter seq (str/split-lines (:err r))))))))))

(deftest failure-wrong-argument-count
  (testing "0, 1, and 3 args exit 1 with a usage line naming <before> <after>"
    ;; Argument count is checked before any cwd or repo access, so no
    ;; fixture repo or cwd control is needed.
    (let [cases [[[]] [["only-one"]] [["a" "b" "c"]]]]
      (doseq [args cases]
        (let [r (run-cli args)]
          (is (= 1 (:status r)) (str "args: " (pr-str args)))
          (is (= "" (:out r)))
          (is (re-find #"<before> <after>" (:err r))
              (str "usage line names the signature; got: " (:err r)))
          (is (= 1 (count (filter seq (str/split-lines (:err r)))))))))))

(deftest repo-root-discovery
  ;; Direct coverage of structdelta.git/repo-root: repo root,
  ;; subdirectory below the root, and a non-repo directory.
  (testing "repo-root resolves the root from inside the repository"
    (fs/with-temp-dir [td {:prefix "structdelta-cli-test"}]
      (let [{:keys [repo]} (fx/create-clj-change-fixture! td)
            ;; Compare against git's own resolution of the root, so a
            ;; host path-symlink difference (macOS /var -> /private/var)
            ;; does not affect the assertion.
            root (fixture-repo-root repo)
            sub  (str repo "/nested/dir")]
        (fs/create-dirs sub)
        (is (= root (structdelta.git/repo-root repo)))
        (is (= root (structdelta.git/repo-root sub)))
        (is (nil? (structdelta.git/repo-root (.toString td))))))))
