(ns structdelta.git-test
  (:require
   [babashka.fs :as fs]
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [structdelta.git]
   [structdelta.git-fixtures :as fx]))

(defmacro with-checkout-fixture
  "Execute body with a fresh fixture repo, its first-commit SHA, and a default
  checkout dir bound; calls checkout-revision on them and binds result. Cleans
  up the temp directory after. Compresses the common setup shared by tests that
  only need the standard two-commit fixture checked out at sha1."
  [& body]
  `(fs/with-temp-dir [td# {:prefix "structdelta-git-test"}]
     (let [fixture#       (fx/create-simple-fixture! td#)
           repo#         (:repo fixture#)
           sha1#         (:sha1 fixture#)
           checkout-dir# (str td# "/checkout")
           result#       (structdelta.git/checkout-revision
                          repo# sha1# checkout-dir#)]
       (let [~'repo         repo#
             ~'sha1         sha1#
             ~'checkout-dir checkout-dir#
             ~'result       result#]
         ~@body))))

(deftest checkout-first-commit-matches-content-succeeds
  (testing "file content matches the checked-out commit"
    (with-checkout-fixture
      (fx/assert-success result)
      (is (= "version 1\n"
             (slurp (str checkout-dir "/file.txt")))))))

(deftest checkout-is-shallow-succeeds
  (testing "checkout has exactly one commit in history"
    (with-checkout-fixture
      (fx/assert-success result)
      (is (= 1 (Integer/parseInt
                (fx/run-git! checkout-dir "rev-list" "--count" "HEAD")))))))

(deftest return-map-path-equals-input-directory-succeeds
  (testing ":path in return map equals the input directory"
    (with-checkout-fixture
      (fx/assert-success result)
      (is (= checkout-dir (:path result))))))

(deftest return-map-path-is-valid-git-repo-succeeds
  (testing ":path in return map is a valid git repository"
    (with-checkout-fixture
      (fx/assert-success result)
      (let [git-dir
            (fx/run-git! checkout-dir "rev-parse" "--git-dir")]
        (is (not (str/blank? git-dir)))))))

(deftest tag-resolves-to-same-sha-succeeds
  (testing "tag input resolves to the same full SHA"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout-tag")
            _                   (fx/run-git! repo "tag" "-a" "v1.0"
                                             sha1 "-m" "tag v1.0")
            result              (structdelta.git/checkout-revision
                                 repo "v1.0" checkout-dir)]

        (fx/assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest branch-resolves-to-same-sha-succeeds
  (testing "branch input resolves to the same full SHA"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout-branch")
            _                   (fx/run-git! repo "branch" "release-v1" sha1)
            result              (structdelta.git/checkout-revision
                                 repo "release-v1" checkout-dir)]

        (fx/assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest source-repo-working-tree-clean-after-checkout-succeeds
  (testing "source repo working tree is clean after call"
    (with-checkout-fixture
      (fx/assert-success result)
      (is (= "" (fx/run-git! repo "status" "--porcelain"))))))

(deftest source-repo-refs-unchanged-after-checkout-succeeds
  (testing "source repo refs unchanged after call"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            refs-before         (fx/run-git! repo "show-ref")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-success result)
        (is (= refs-before (fx/run-git! repo "show-ref")))))))

(deftest utf-8-native-encoding-precondition-succeeds
  (testing "the native argument encoding can represent the wörld.txt fixture name"
    ;; Precondition check for create-changed-files-fixture!, which
    ;; passes the non-ASCII "wörld.txt" as a git command-line
    ;; argument: its bytes are encoded with the platform native
    ;; charset (JVM: sun.jnu.encoding), not the explicit UTF-8 writer
    ;; charset in write-file!. Failing here names the environment
    ;; cause distinctly from a fixture behaviour failure.
    ;; Probe sun.jnu.encoding, not Charset/defaultCharset: on modern
    ;; JVMs (Java 18+ C-locale) the default may be UTF-8 while the
    ;; native argument encoding is ASCII, so checking the default can
    ;; report green while git receives a mangled name.
    ;; Note: Charset.canEncode is not callable from babashka (sci
    ;; cannot resolve the single-arg overload); String.getBytes with
    ;; an explicit charset round-trips on both runtimes and yields
    ;; '?' for unencodable characters, which the equality catches.
    (let [native-encoding (System/getProperty "sun.jnu.encoding")
          charset         (java.nio.charset.Charset/forName native-encoding)
          encoded         (.getBytes "ö" charset)]
      (is (= "ö" (String. encoded charset))
          (str "precondition: native argument encoding must encode the"
               " non-ASCII fixture name 'wörld.txt'; sun.jnu.encoding="
               native-encoding)))))

(deftest git-environment-is-unset-precondition-succeeds
  (testing "no hostile inherited git environment variables leak into fixtures"
    ;; Suite precondition for run-git!/run-git-result: GIT_DIR,
    ;; GIT_WORK_TREE, GIT_INDEX_FILE, and GIT_CONFIG_COUNT must be
    ;; unset. If any is set, fixture repos behave unpredictably.
    (doseq [var ["GIT_DIR" "GIT_WORK_TREE" "GIT_INDEX_FILE" "GIT_CONFIG_COUNT"]]
      (is (nil? (System/getenv var))
          (str "precondition: " var " must be unset; got: " (System/getenv var))))))

(deftest non-repo-path-gives-error
  (testing "non-repo path gives clear error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [non-repo     (str temp-dir "/not-a-repo")
            checkout-dir (str temp-dir "/checkout")
            _            (fs/create-dirs non-repo)
            result       (structdelta.git/checkout-revision
                          non-repo "abc123" checkout-dir)]

        (fx/assert-error-matching result #"not a git repository")
        ;; A4: the one error names the offending repo path.
        (fx/assert-error-mentions-path result non-repo)))))

(deftest unknown-revision-gives-error
  (testing "unknown revision gives clear error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]} (fx/create-simple-fixture! temp-dir)
            checkout-dir   (str temp-dir "/checkout")
            sha-zero       "0000000000000000000000000000000000000000"
            result         (structdelta.git/checkout-revision
                            repo sha-zero checkout-dir)]

        (fx/assert-error-matching result #"cannot resolve revision")
        ;; Pins guard ordering: resolution must fail before
        ;; prepare-checkout-dir runs, so no directory is created.
        (is (not (fs/exists? checkout-dir))
            "no side effect: revision-resolution error ran before directory creation")))))

(deftest non-empty-checkout-dir-gives-error
  (testing "non-empty checkout directory gives clear error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            _                   (fs/create-dirs checkout-dir)
            _                   (spit (str checkout-dir "/existing.txt")
                                      "content")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-error-matching result
                                  #"already exists and is not empty")))))

(deftest checkout-dir-equal-to-repo-gives-error
  (testing "checkout directory equal to source repo gives error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            result               (structdelta.git/checkout-revision
                                  repo sha1 repo)]

        (fx/assert-error-matching result
                                  #"must not be inside the source repository")))))

(deftest abbreviated-sha-resolves-succeeds
  (testing "an abbreviated SHA now resolves like the full SHA"
    ;; The old dedicated rejection is gone: git rev-parse decides.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            abbreviated         (fx/abbrev sha1)
            result              (structdelta.git/checkout-revision
                                 repo abbreviated checkout-dir)]

        (fx/assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest directory-creation-with-missing-parents-succeeds
  (testing "missing parents are created"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/deep/nested/path/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-success result)))))

(deftest non-existent-repo-path-gives-error
  (testing "non-existent repo path gives clear error, not exception"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [non-existent (str temp-dir "/does-not-exist")
            checkout-dir (str temp-dir "/checkout")
            result       (structdelta.git/checkout-revision
                          non-existent "abc123" checkout-dir)]

        (fx/assert-error-matching result #"not a git repository")))))

(deftest head-specifier-resolves-succeeds
  (testing "HEAD is an accepted revision specifier"
    ;; HEAD names the tip commit, so it resolves to the second SHA.
    ;; Broad-form equivalence against live git lives in the A1 test.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha2]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision
                                 repo "HEAD" checkout-dir)]

        (fx/assert-success result)
        (is (= sha2 (:sha result)))))))

(deftest parent-of-head-resolves-succeeds
  (testing "HEAD~1 is an accepted revision specifier on >=2-commit history"
    ;; The simple fixture has exactly two commits, so HEAD~1 names the
    ;; first commit. (main~1 only exists when the branch has >=2
    ;; commits; that case is covered in the A1 equivalence test.)
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision
                                 repo "HEAD~1" checkout-dir)]

        (fx/assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest qualified-tag-ref-resolves-in-name-collision-succeeds
  (testing "the qualified ref refs/tags/shared-name resolves to the tag, not the branch"
    ;; Policy: structdelta owns no tie-break rule for a bare ambiguous
    ;; name; qualifying the input lets git's own precedence resolve it.
    ;; The collision is still constructed here so the test proves the
    ;; qualified form picks the tag even when a same-named branch exists.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-simple-fixture! temp-dir)
            checkout-dir              (str temp-dir "/checkout")
            _                         (fx/run-git! repo "tag" "-a" "shared-name"
                                                   sha1 "-m" "tag at first commit")
            _                         (fx/run-git! repo "branch"
                                                   "shared-name" sha2)
            result                    (structdelta.git/checkout-revision
                                       repo "refs/tags/shared-name" checkout-dir)]

        (fx/assert-success result)
        (is (= sha1 (:sha result)))))))

(deftest empty-existing-checkout-dir-succeeds
  (testing "empty existing checkout directory succeeds"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            _                   (fs/create-dirs checkout-dir)
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-success result)))))

(deftest checkout-second-commit-matches-content-succeeds
  (testing "checkout works for arbitrary commits, not just the first"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha2]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha2 checkout-dir)]

        (fx/assert-success result)
        (is (= "version 2\n"
               (slurp (str checkout-dir "/file.txt"))))))))

(deftest hex-named-ref-resolves-correctly-succeeds
  ;; Discriminating fixture: the branch points at sha2, not sha1, so
  ;; ref-name resolution and abbreviated-SHA object-prefix resolution of
  ;; "abcdef1" give different results; a regression that ignores refs
  ;; (resolving as an abbreviated SHA prefix) fails.
  (testing "hex-named refs resolve correctly, not rejected as abbreviated SHA"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha2]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            _                   (fx/run-git! repo "branch" "abcdef1" sha2)
            result              (structdelta.git/checkout-revision
                                 repo "abcdef1" checkout-dir)]

        (fx/assert-success result)
        (is (= sha2 (:sha result)))))))

(deftest checkout-dir-exists-as-file-gives-error
  (testing "checkout-dir path that exists as a file gives clear error"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout-file")
            _                   (spit checkout-dir
                                      "this is a file, not a directory")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-error-matching result
                                  #"could not create checkout directory")))))

(deftest detached-head-on-success-succeeds
  (testing "checkout has detached HEAD on success"
    (with-checkout-fixture
      (fx/assert-success result)
      ;; symbolic-ref succeeds only when HEAD is attached; a failing
      ;; run with the "not a symbolic ref" error proves detachment.
      ;; Asserting on the error text (not just a non-zero exit) means
      ;; an invalid git invocation cannot satisfy the test.
      (fx/assert-error-matching
       {:error (:err (fx/run-git-result checkout-dir "symbolic-ref"
                                        "HEAD"))}
       #"not a symbolic ref"))))

(deftest checkout-dir-inside-repo-gives-error-no-side-effects
  (testing "validation error produces no filesystem side effects"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str repo "/checkout-inside")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-error-matching result
                                  #"must not be inside the source repository")
        (is (not (fs/exists? checkout-dir))
            "no side effect: inside-repo check ran before directory creation")))))

(deftest checkout-dir-with-trailing-separator-succeeds
  (testing "canonical-path normalization handles trailing separator"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout/")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-success result)))))

(deftest head-equals-returned-sha-succeeds
  (testing "checkout HEAD equals the returned :sha"
    (with-checkout-fixture
      (fx/assert-success result)
      (is (= (:sha result)
             (fx/run-git! checkout-dir "rev-parse" "HEAD"))))))

(deftest checkout-repo-path-with-space-succeeds
  (testing "fetch accepts a plain local path, including one with a space"
    ;; A `file://` URL would be invalid for such a path; git fetch
    ;; takes the canonicalised path directly.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture!
                                 (str temp-dir "/a dir"))
            checkout-dir        (str temp-dir "/out dir/checkout")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-success result)
        (is (= "version 1\n"
               (slurp (str checkout-dir "/file.txt"))))))))

(deftest checkout-has-no-remotes-succeeds
  (testing "init+fetch approach leaves no remote configuration"
    (with-checkout-fixture
      (fx/assert-success result)
      (is (str/blank? (fx/run-git! checkout-dir "remote"))))))

(deftest sibling-directory-with-shared-prefix-succeeds
  (testing "naive starts-with? check would mistake shared-prefix sibling"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/repo-other")
            result              (structdelta.git/checkout-revision
                                 repo sha1 checkout-dir)]

        (fx/assert-success result)))))

(defn- name-status-records
  "Run git diff-tree -r --name-status -M -z in dir and return a set of
  normalised records, for cross-checking changed-files output. Uses
  the same plumbing call as production, so non-ASCII paths are raw."
  [dir sha-a sha-b]
  (let [out    (fx/run-git! dir "diff-tree" "-r" "--name-status" "-M" "-z"
                            sha-a sha-b)
        tokens (fx/nul-tokens out)]
    (loop [ts   (vec tokens)
           acc  #{}]
      (if (empty? ts)
        acc
        (let [[status path-a path-b] ts]
          (if (= "R" (subs status 0 1))
            (recur (drop 3 ts)
                   (conj acc (str "R" (subs status 1) "\t"
                                  path-a "\t" path-b)))
            (recur (drop 2 ts)
                   (conj acc (str (subs status 0 1) "\t" path-a)))))))))

(deftest changed-files-returns-expected-entries-succeeds
  (testing "AC1: exact added/modified/deleted entries and renames"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            result                    (structdelta.git/changed-files
                                       repo sha1 sha2)]

        (fx/assert-success result)
        (is (= 6 (count (:files result)))
            "exact entry count: no duplicate records")
        (is (= #{[:added "notes.md"]
                 [:deleted "added.txt"]
                 [:deleted "gone.txt"]
                 [:modified "change.txt"]}
               (set (map (fn [e] [(:status e) (:path e)])
                         (filter #(not= :renamed (:status %))
                                 (:files result))))))
        (is (= [{:status     :renamed
                 :from       "keep.txt"
                 :to         "kept/file.txt"
                 :similarity 100}
                {:status     :renamed
                 :from       "my file.txt"
                 :to         "wörld.txt"
                 :similarity 100}]
               (->> (:files result)
                    (filter #(= :renamed (:status %)))
                    (sort-by :from))))))))

(deftest changed-files-excludes-unchanged-and-includes-non-clojure-succeeds
  (testing "AC1: unchanged files absent, non-Clojure files present"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            result                    (structdelta.git/changed-files
                                       repo sha1 sha2)]

        (fx/assert-success result)
        ;; Key by the shared lookup key (:path, or :to for renames) so
        ;; absence assertions cannot be vacuous. kept/file.txt and
        ;; wörld.txt are rename destinations of unchanged content, so
        ;; they legitimately appear as :renamed entries; only the
        ;; unchanged source keep.txt is asserted absent.
        (let [entry-keys (set (keys (fx/entries-by-path result)))]
          (testing "non-Clojure files are present"
            (is (entry-keys "notes.md")
                "added non-Clojure file is listed"))
          (testing "unchanged file does not appear"
            (is (not (entry-keys "keep.txt"))
                "keep.txt absent as its own entry (it is a rename source)")))))))

(deftest changed-files-matches-git-diff-name-status-succeeds
  (testing "AC1 cross-check: normalised sets match git diff --name-status -M"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            result                    (structdelta.git/changed-files
                                       repo sha1 sha2)]

        (fx/assert-success result)
        (is (= (name-status-records repo sha1 sha2)
               (set (map (fn [e]
                           (case (:status e)
                             :renamed (str "R" (:similarity e) "\t"
                                           (:from e) "\t" (:to e))
                             (let [code {:added "A" :modified "M"
                                         :deleted "D"}]
                               (str (code (:status e)) "\t" (:path e)))))
                         (:files result)))))))))

(deftest changed-files-identical-revisions-yields-empty-files-succeeds
  (testing "identical revisions return {:files []}"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-changed-files-fixture! temp-dir)
            result               (structdelta.git/changed-files
                                  repo sha1 sha1)]

        (fx/assert-success result)
        (is (= {:files []} result))
        (is (vector? (:files result))
            "empty :files is still a vector")))))

(deftest changed-files-non-string-repo-path-gives-error
  (testing "changed-files: a non-string repo-path returns {:error ...}, never throws"
    ;; Second non-string case pins the pr-str branch for non-nil input.
    (fx/assert-error-matching
     (structdelta.git/changed-files nil "abc" "def")
     #"repo-path must be a string, got: nil")
    (fx/assert-error-matching
     (structdelta.git/changed-files :foo "abc" "def")
     #"repo-path must be a string, got: :foo")))

(deftest resolve-revision-non-string-repo-path-gives-error
  (testing "resolve-revision: a non-string repo-path returns {:error ...}, never throws"
    ;; Second non-string case pins the pr-str branch for non-nil input.
    (fx/assert-error-matching
     (structdelta.git/resolve-revision nil "abc")
     #"repo-path must be a string, got: nil")
    (fx/assert-error-matching
     (structdelta.git/resolve-revision :foo "abc")
     #"repo-path must be a string, got: :foo")))

(deftest checkout-revision-non-string-repo-path-gives-error
  (testing "checkout-revision: a non-string repo-path returns {:error ...}, never throws, and creates no directory"
    ;; Pins guard ordering: the repo-path check runs before
    ;; prepare-checkout-dir, so the checkout dir is never created.
    ;; The fixture is deliberate: it supplies a real sha1 so the test
    ;; proves rejection even when every other argument is valid.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir   (str temp-dir "/checkout")
            result         (structdelta.git/checkout-revision
                            :foo sha1 checkout-dir)]

        (fx/assert-error-matching
         result #"repo-path must be a string, got: :foo")
        (is (not (fs/exists? checkout-dir))
            "no side effect: repo-path type guard ran before directory creation")))))

(deftest checkout-revision-non-string-checkout-dir-gives-error
  (testing "a non-string checkout-dir returns {:error ...}, never throws, and creates no directory"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")]
        (fx/assert-error-matching
         (structdelta.git/checkout-revision repo sha1 :foo)
         #"checkout-dir must be a string, got: :foo")

        (is (not (fs/exists? checkout-dir))
            "no side effect: checkout-dir type guard ran before directory creation")))))

(deftest parse-name-status-unknown-status-carries-through-succeeds
  ;; Task 010 D5 / PD-02 (re-pointed from the former gives-error pins):
  ;; an unknown status letter parses without error and carries through
  ;; with the full raw token verbatim.
  (testing "fabricated unknown status token carries through as :unknown"
    (let [nul    (str (char 0))
          result (#'structdelta.git/parse-name-status
                  (str "U" nul "some/path.txt" nul))]
      (fx/assert-success result)
      (is (= [{:status :unknown :raw-status "U" :path "some/path.txt"}]
             (:files result))
          "the full raw status token and path are carried verbatim"))))

(deftest parse-name-status-two-letter-unknown-status-carries-through-succeeds
  ;; AC9 re-pointing: a two-letter unknown token (copy-style) with two
  ;; following paths carries both as :from/:to; no similarity, no
  ;; guessed label.
  (testing "C100-style copy record carries both paths"
    (let [nul    (str (char 0))
          result (#'structdelta.git/parse-name-status
                  (str "C100" nul "orig.txt" nul "copy.txt" nul))]
      (fx/assert-success result)
      (is (= [{:status :unknown :raw-status "C100"
               :from "orig.txt" :to "copy.txt"}]
             (:files result))
          "both paths carried, raw token verbatim")))

  (testing "a two-letter status with an unknown first letter carries through"
    (let [nul    (str (char 0))
          result (#'structdelta.git/parse-name-status
                  (str "X99" nul "some/path.txt" nul))]
      (fx/assert-success result)
      (is (= [{:status :unknown :raw-status "X99" :path "some/path.txt"}]
             (:files result))
          "the full raw token survives verbatim"))))

(deftest parse-name-status-unknown-status-without-path-gives-error
  ;; Boundary of the carry-through branch: a status token with no path
  ;; at all is still unparsable.
  (testing "a lone unknown status token errors"
    (let [nul    (str (char 0))
          result (#'structdelta.git/parse-name-status
                  (str "U" nul))]
      (fx/assert-error-matching result #"status record without a path"))))

(deftest parse-name-status-malformed-rename-gives-error
  (testing "fabricated malformed rename record returns {:error ...}, never throws"
    (let [nul (str (char 0))]
      (fx/assert-error-matching
       (#'structdelta.git/parse-name-status (str "R100" nul "only-one-path" nul))
       #"malformed rename record"))))

(deftest parse-name-status-rename-score-boundary-returns-correct-result-succeeds
  (testing "digit string beyond git's domain errors, never overflows; R100 at the bound is accepted, R1000 is not"
    (let [nul     (str (char 0))
          huge    (#'structdelta.git/parse-name-status
                   (str "R99999999999999999999" nul "a.txt" nul "b.txt" nul))
          boundary (#'structdelta.git/parse-name-status
                    (str "R100" nul "a.txt" nul "b.txt" nul))
          over    (#'structdelta.git/parse-name-status
                   (str "R1000" nul "a.txt" nul "b.txt" nul))]
      (fx/assert-error-matching huge #"malformed rename record")
      (is (= 100 (-> boundary :files first :similarity)))
      (fx/assert-error-matching over #"malformed rename record"))))

(deftest changed-files-resolves-tag-and-branch-succeeds
  (testing "AC2: tag and branch inputs resolve like full SHAs"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            by-sha                    (structdelta.git/changed-files
                                       repo sha1 sha2)
            by-tag                    (structdelta.git/changed-files
                                       repo "v1.0" sha2)]

        (fx/assert-success by-sha)
        (fx/assert-success by-tag)
        (is (= (:files by-sha) (:files by-tag))
            "tag input resolves to the same result as the SHA")))))

(deftest changed-files-branch-input-resolves-succeeds
  (testing "AC2: branch input resolves to the same result as the SHAs"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            _                         (fx/run-git! repo "branch"
                                                   "later-branch" sha2)
            by-sha                    (structdelta.git/changed-files
                                       repo sha1 sha2)
            by-branch                 (structdelta.git/changed-files
                                       repo "v1.0" "later-branch")]

        (fx/assert-success by-sha)
        (fx/assert-success by-branch)
        (is (= (:files by-sha) (:files by-branch))
            "branch inputs resolve to the same result as the SHAs")))))

(deftest changed-files-abbreviated-sha-resolves-succeeds
  (testing "AC2: abbreviated SHA resolves like the full SHA"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            by-sha                    (structdelta.git/changed-files
                                       repo sha1 sha2)
            by-abbrev                 (structdelta.git/changed-files
                                       repo (fx/abbrev sha1) sha2)]

        (fx/assert-success by-sha)
        (fx/assert-success by-abbrev)
        (is (= (:files by-sha) (:files by-abbrev))
            "abbreviated SHA input gives the same result as the full SHA")))))

(deftest changed-files-non-repo-path-gives-error
  (testing "AC3: non-repo directory path returns {:error ...}, not a throw"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [non-repo (str temp-dir "/not-a-repo")
            _        (fs/create-dirs non-repo)
            result   (structdelta.git/changed-files non-repo "abc" "def")]

        (fx/assert-error-matching result #"not a git repository")
        ;; A4: the one error names the offending repo path.
        (fx/assert-error-mentions-path result non-repo)))))

(deftest changed-files-unknown-revision-gives-error
  (testing "AC3: unknown revision strings return {:error ...}, not a throw"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-changed-files-fixture! temp-dir)]

        (fx/assert-error-matching
         (structdelta.git/changed-files repo sha1 "no-such-ref")
         #"cannot resolve revision")

        (fx/assert-error-matching
         (structdelta.git/changed-files repo "no-such-ref" sha1)
         #"cannot resolve revision")))))

(deftest parse-name-status-preserves-whitespace-padded-filename-succeeds
  (testing "a filename with only whitespace characters is kept"
    (let [nul    (str (char 0))
          result (#'structdelta.git/parse-name-status
                  (str "A" nul "   " nul))]
      (is (= [{:status :added :path "   "}] (:files result))))))

(deftest changed-files-returns-sorted-entries-succeeds
  (testing "Q-01: :files is sorted by path for deterministic output"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-changed-files-fixture! temp-dir)
            result                    (structdelta.git/changed-files
                                       repo sha1 sha2)]

        (fx/assert-success result)
        (is (vector? (:files result)))
        ;; Entry key comes from fx/entry-sort-key: :from for renames,
        ;; :path otherwise.
        (is (= (sort-by fx/entry-sort-key (:files result))
               (:files result)))))))

(deftest changed-files-divergent-branches-tree-to-tree-succeeds
  (testing "R2: comparison across a fork is tree-to-tree, not merge-base or HEAD comparison")
  (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
    (let [{:keys [repo sha-main sha-side]}
          (fx/create-divergent-fixture! temp-dir)
          result (structdelta.git/changed-files repo sha-main sha-side)]

      (fx/assert-success result)
      ;; Tree-to-tree: main.txt exists only on the main tree, so it
      ;; counts as deleted relative to side, and side.txt as added.
      ;; A merge-base comparison would report both as unchanged.
      (is (= 2 (count (:files result)))
          "expected exactly one added and one deleted entry")
      (is (= #{[:added "side.txt"] [:deleted "main.txt"]}
             (set (map (fn [e] [(:status e) (:path e)])
                       (:files result))))))))

(deftest parse-name-status-empty-status-token-gives-error
  (testing "two consecutive NULs give an error, never a throw"
    (let [nul (str (char 0))]
      (fx/assert-error-matching
       (#'structdelta.git/parse-name-status (str nul "some/path.txt" nul))
       #"empty status token"))))

(deftest changed-files-tree-named-tag-gives-error
  (testing "a valid revision that names a tree object is rejected, not resolved"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-changed-files-fixture! temp-dir)
            _                   (fx/tag-tree! repo "tree-tag" sha1)
            result              (structdelta.git/changed-files
                                 repo "tree-tag" sha1)]

        ;; The ^commit} peel in resolve-revision rejects a tag on a
        ;; non-commit object; without it, dropping the peel would pass.
        (fx/assert-error-matching result #"cannot resolve revision")))))

(deftest resolve-revision-non-string-revision-gives-error
  (testing "a non-string revision returns {:error ...}, never throws"
    ;; No temp dir or fixture: the revision guard fires before any
    ;; filesystem or git IO, so repo-path is never touched. A plain
    ;; placeholder string stands in for it. This also pins
    ;; "guard precedes all IO".
    (let [repo-path "/no/such/path"]
      ;; Second case pins the printed value for non-nil input.
      (fx/assert-error-matching
       (structdelta.git/resolve-revision repo-path nil)
       #"revision must be a string, got: nil")
      (fx/assert-error-matching
       (structdelta.git/resolve-revision repo-path :foo)
       #"revision must be a string, got: :foo"))))

(deftest changed-files-binary-file-modified-succeeds
  (testing "a modified binary file appears as :modified, no throw"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-binary-fixture! temp-dir)
            result                    (structdelta.git/changed-files
                                       repo sha1 sha2)]

        (fx/assert-success result)
        (is (= 1 (count (:files result)))
            "only the binary file changed")
        (is (= [{:status :modified :path "bin.dat"}]
               (:files result)))))))

(deftest parse-name-status-non-rename-junk-suffix-gives-error
  (testing "junk after a non-rename status letter errors, never throws"
    (let [nul (str (char 0))]
      (fx/assert-error-matching
       (#'structdelta.git/parse-name-status (str "A9x" nul "some/path.txt" nul))
       #"malformed status record"))))

(deftest changed-files-modified-rename-similarity-matches-oracle-succeeds
  (testing "a rename with content change transports git's score, not a hardcoded 100"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [repo   (fx/init-repo! (str temp-dir "/repo"))
            _      (fx/write-file! repo "orig.txt"
                                   "one\ntwo\nthree\nfour\nfive\n")
            _      (fx/run-git! repo "add" ".")
            _      (fx/run-git! repo "commit" "-q" "-m" "first commit")
            sha1   (fx/run-git! repo "rev-parse" "HEAD")
            _      (fx/run-git! repo "mv" "orig.txt" "moved.txt")
            _      (fx/write-file! repo "moved.txt" "one\ntwo-CHANGED\nthree\nfour\nfive\n")
            _      (fx/run-git! repo "add" ".")
            _      (fx/run-git! repo "commit" "-q" "-m" "second commit")
            sha2   (fx/run-git! repo "rev-parse" "HEAD")
            result (structdelta.git/changed-files repo sha1 sha2)
            ;; Derive the expected score from the -z diff-tree oracle;
            ;; no magic number. The helper asserts the single-rename
            ;; record shape.
            expected-score (fx/single-rename-score-from-oracle repo sha1 sha2)]

        (fx/assert-success result)
        ;; If the oracle helper's shape assertions failed it returned
        ;; nil; guard on an integer score so only its explanatory
        ;; assertion surfaces, not a noisy comparison against nil.
        (when (integer? expected-score)
          ;; A 100 score would make the equality below vacuous as a
          ;; guard against hardcoded scores.
          (is (not= expected-score 100)
              "fixture must produce a non-100 similarity score")
          (is (= [{:status     :renamed
                   :from       "orig.txt"
                   :to         "moved.txt"
                   :similarity expected-score}]
                 (:files result))
              (str "expected similarity from oracle, got: " result)))))))

;; ---------------------------------------------------------------------
;; Task 008 acceptance tests: resolve-revision delegates validity to
;; `git rev-parse --verify <rev>^{commit} --`. Expected values come from
;; live git in the same fixture/run, so the tests pin delegation, not a
;; hand-written grammar.
;; ---------------------------------------------------------------------

(defn- live-commit-sha
  "Return git's own resolved full commit SHA for revision in repo.
  Limit: this mirrors the production command shape through independent
  fixture plumbing, so a break that removes a flag from both sides at
  once would stay green here. The trailing `--` is not pinned by A3:
  removing it from both sides would leave all tests passing, because
  production always appends `^{commit}` to the input, so no option-looking
  string ever reaches git in a bare position. The `^{commit}` peel is
  discriminated by changed-files-tree-named-tag-gives-error."
  [repo revision]
  (let [r (fx/run-git-result repo "rev-parse" "--verify"
                             (str revision "^{commit}") "--")]
    ;; Fail loudly on an oracle precondition failure, so a broken git
    ;; invocation reports here rather than as a misleading equality
    ;; failure against production. Return nil after the failure
    ;; assertion (oracle-helper convention): callers' equality checks
    ;; then fail against nil instead of adding a second, misleading
    ;; comparison failure.
    (if (zero? (:exit r))
      (str/trim (:out r))
      (do (is false
              (str "oracle precondition: git rev-parse failed for '"
                   revision "': " (:err r)))
          nil))))

(deftest resolve-revision-equivalence-accepted-specifiers-succeeds
  (testing "A1: every representative accepted specifier equals live git rev-parse output"
    ;; Fixture notes: two commits make branch~1 and HEAD~1 valid — both
    ;; name commit 1; v1.0 is a lightweight tag on commit 1, so HEAD@{1} (a second reflog entry)
    ;; differs from HEAD@{0}, asserted below before the comparison.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]} (fx/create-revision-refs-fixture! temp-dir)
            ;; The abbreviated SHA is derived from live git's own HEAD,
            ;; via fx/abbrev: the suite's single definition of the
            ;; prefix length, so no site hardcodes it individually.
            ;; Abbreviation-source note: the CLI equivalence suite
            ;; (cli_test.clj) derives its abbreviated SHA from the
            ;; fixture binding instead; both call fx/abbrev, so the
            ;; prefix length has one definition — only the input
            ;; SHA's provenance differs by design.
            head        (live-commit-sha repo "HEAD")
            abbrev      (fx/abbrev head)
            branch      (fx/run-git! repo "symbolic-ref" "--short" "HEAD")
            head-at-0   (live-commit-sha repo "HEAD@{0}")
            head-at-1   (live-commit-sha repo "HEAD@{1}")]
        (is (not= head-at-0 head-at-1)
            "fixture precondition: HEAD reflog must have >=2 distinct entries")
        (doseq [rev [abbrev
                     "HEAD"
                     "HEAD~1"
                     (str branch "~1")
                     ;; Bare ^{} peels to the commit; the CLI suite
                     ;; uses the explicit v1.0^{commit} spelling as a
                     ;; deliberate second peel form (both must agree).
                     "v1.0^{}"
                     (str "refs/heads/" branch)
                     "refs/tags/v1.0"
                     "HEAD@{0}"
                     "HEAD@{1}"]]
          (testing (str "specifier: " rev)
            (let [result   (structdelta.git/resolve-revision repo rev)
                  expected (live-commit-sha repo rev)]
              (fx/assert-success result)
              (is (= {:sha expected} result)
                  "structdelta result equals live git rev-parse output"))))))))

(deftest resolve-revision-ambiguous-name-matches-live-git-succeeds
  (testing "A1a: an explicit tag/branch name collision takes its outcome from live git"
    ;; Policy: structdelta owns no tie-break rule. The expected result
    ;; is whatever live git rev-parse does with the same input, taken
    ;; in this same test run (human ruling). On the success path the
    ;; result carries only {:sha s}; stderr warnings are not surfaced.
    ;; Note: no deterministic git-failing ambiguity is constructible —
    ;; git rev-parse always resolves tag/branch collisions (tag wins)
    ;; with a warning, never an error. See implementation.md.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-simple-fixture! temp-dir)
            ;; Discriminating fixture: the tag and the branch point at
            ;; different commits (sha1 / sha2), so every resolution
            ;; outcome differs from every alternative pick; a
            ;; wrong-precedence regression cannot pass green. The
            ;; expected value stays live-git-derived (live below).
            _                   (fx/run-git! repo "tag" "shared-name" sha1)
            _                   (fx/run-git! repo "branch" "shared-name" sha2)
            result              (structdelta.git/resolve-revision
                                 repo "shared-name")
            ;; live-commit-sha already guards the git exit status with a
            ;; clear precondition failure message, so no separate raw
            ;; rev-parse check is needed here.
            live                (live-commit-sha repo "shared-name")]
        ;; The primary contract: structdelta matches live git output.
        (fx/assert-success result)
        (is (= {:sha live} result)
            "bare ambiguous name resolves exactly as live git resolves it")))))

(deftest resolve-revision-success-result-carries-only-sha-key
  ;; Label hygiene: this tests the result-map shape of a successful
  ;; resolution, not an A1a ambiguity case; it gets its own label.
  ;; Assertion-style note: resolve-revision success assertions use
  ;; full-map equality throughout (e.g. (= {:sha s} result)); the key
  ;; set check below is the one deliberate projection, pinning "only
  ;; :sha". Though full-map equality elsewhere also fails on extra
  ;; keys; this test's residual value is named documentation of the
  ;; invariant (economy: deliberate redundancy for readability).
  (testing "Result shape: success carries only :sha, no warnings or diagnostics"
    ;; Reuse an unambiguous case (HEAD) to verify the result shape
    ;; invariant without depending on collision behaviour.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]} (fx/create-simple-fixture! temp-dir)
            result         (structdelta.git/resolve-revision repo "HEAD")]
        (fx/assert-success result)
        (is (= #{:sha} (set (keys result)))
            "success carries only :sha, no warnings or diagnostics surfaced")))))

(deftest resolve-revision-uppercase-full-sha-equals-lowercase-succeeds
  (testing "A1b: an uppercase full SHA equals the lowercase result"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha2]} (fx/create-simple-fixture! temp-dir)
            upper               (.toUpperCase sha2)]
        ;; Pin the premise of the test before it proves anything.
        (is (not= upper sha2) "precondition: the uppercase form differs")
        (let [result (structdelta.git/resolve-revision repo upper)]
          (fx/assert-success result)
          (is (= {:sha sha2} result)))))))

(deftest resolve-revision-remote-tracking-ref-equals-target-succeeds
  (testing "A1b: a remote-tracking ref resolves to its target commit"
    ;; git rev-parse --verify rejects bare "<shortname>@N}" in favour
    ;; of the braced form (HEAD@{N}); the equivalence
    ;; test above uses that braced spelling.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [clone sha3 remote-branch]}
            (fx/create-remote-fixture! temp-dir)
            ref-name (str "origin/" remote-branch)
            result   (structdelta.git/resolve-revision clone ref-name)]

        (fx/assert-success result)
        (is (= {:sha sha3} result)
            (str "remote-tracking ref resolves like live git for "
                 ref-name))))))

(deftest resolve-revision-sha256-repository-resolves-succeeds
  (testing "A1b: a sha256 repository resolves and reports a 64-hex SHA"
    ;; Skip cleanly when this runtime's git lacks --object-format=sha256.
    ;; No skip mechanism precedent exists in this project, so the skip
    ;; is a println warning only: no assertion fires, so the test counts
    ;; as passing with zero assertions and the skip appears in CI output
    ;; (a placeholder `(is true ...)` would have counted as a real pass).
    (if-not (fx/git-supports-sha256?)
      (println "WARNING: structdelta.git-test skipping sha256 acceptance:"
               "runtime git does not support --object-format=sha256")
      (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
        (let [{:keys [repo sha]}     (fx/create-single-commit-sha256-fixture! temp-dir)
              ;; Pin the premise: a sha256 repo yields 64-hex SHAs.
              _                      (is (= 64 (count sha))
                                         "precondition: sha256 repository yields 64-hex SHAs")
              result                 (structdelta.git/resolve-revision
                                      repo (fx/abbrev sha))]
          (fx/assert-success result)
          (is (= {:sha sha} result)
              "abbreviated SHA resolves in a sha256 repository too"))))))

(deftest resolve-revision-unresolvable-inputs-give-one-line-errors
  ;; Naming note: this name deliberately departs from the file's
  ;; -gives-error suffix family: it asserts plural one-line errors and
  ;; also blank inputs. (The older fused "-...-succeeds" suffix read as a
  ;; success claim.) Verbatim inclusion is vacuously true for "", so the
  ;; blank cases assert non-blankness plus one line instead.
  (testing "A3: unresolvable and option-looking inputs each give one error naming the input"
    ;; Option-looking inputs cannot reach git in a bare option position
    ;; because production appends `^{commit}` to every revision. The
    ;; error message is one line (pr-str sanitises special characters)
    ;; and names the input.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]} (fx/create-simple-fixture! temp-dir)]
        (doseq [input ["no-such-ref" "--help" "--upload-pack=evil"
                       "" "   " "foo\nbar"]]
          (testing (str "input: '" input "'")
            (let [result (structdelta.git/resolve-revision repo input)
                  e      (fx/assert-error-present result input)]
              (when e
                ;; Inline branching: blank inputs and inputs containing
                ;; characters that `pr-str` escapes cannot be checked for
                ;; verbatim inclusion. For all other inputs the error
                ;; message must name the input verbatim; for the others
                ;; we only assert non-blankness.
                (if (and (seq input) (not (re-find #"[\r\n]" input)))
                  (is (str/includes? e input)
                      "the error message names the input verbatim")
                  (is (not (str/blank? e))
                      "the error message is non-blank"))
                (is (not (str/includes? e "\n"))
                    "the error message is one line")))))))))

(deftest repo-root-non-string-gives-nil
  (testing "repo-root: a non-string dir returns nil, never throws"
    (is (nil? (structdelta.git/repo-root :foo)))
    (is (nil? (structdelta.git/repo-root nil)))))

(deftest checkout-revision-nul-byte-checkout-dir-gives-error
  (testing "checkout-revision: a NUL byte in checkout-dir returns {:error ...}, never throws"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            nul                 (str (char 0))
            ;; The error names checkout-dir, the input that failed.
            ;; On some platforms canonicalize may not throw for NUL;
            ;; the run-git NUL guard catches it as a fallback.
            result (structdelta.git/checkout-revision
                    repo sha1 (str temp-dir "/a" nul "b"))]
        (is (:error result)
            (str "expected error for NUL checkout-dir, got: " result))))))

(deftest checkout-revision-uninspectable-checkout-dir-gives-error
  (testing "checkout-revision: a failed emptiness check refuses the checkout"
    ;; A failed inspection cannot prove the directory is empty, so
    ;; prepare-checkout-dir must refuse rather than proceed. Shim the
    ;; tri-state check to return its error shape; fs/list-dir itself
    ;; is not shim-able because babashka.fs calls it internally in
    ;; ways that bypass the redefinition. Assert the error names the
    ;; directory and that no directory was created or entered.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")]
        (with-redefs [structdelta.git/directory-not-empty?
                      (fn [_dir]
                        {:error (str "could not inspect checkout directory: "
                                     (pr-str checkout-dir) ": boom")})]
          (let [result (structdelta.git/checkout-revision
                        repo sha1 checkout-dir)]
            (fx/assert-error-matching result #"could not inspect checkout directory")
            (is (str/includes? (:error result) checkout-dir)
                "the error message names the checkout directory")
            (is (not (fs/exists? checkout-dir))
                "the checkout directory was not created")))))))

(deftest resolve-revision-nul-byte-in-argument-gives-error
  (testing "resolve-revision: a NUL byte inside the revision returns {:error ...}, never throws"
    ;; Pins the `(some nul-byte-in? args)` half of run-git's guard:
    ;; the repo-path disjunct is covered by other tests; this one has
    ;; no NUL in repo-path. Removing the args check lets the string
    ;; reach process/shell, where it may throw or misbehave.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]} (fx/create-simple-fixture! temp-dir)
            nul            (str (char 0))]
        (fx/assert-error-matching
         (structdelta.git/resolve-revision repo (str "a" nul "b"))
         #"cannot resolve revision")))))

(deftest checkout-revision-failed-checkout-deletes-created-dir-succeeds
  (testing "a failed perform-checkout leaves no directory when this call created it"
    ;; prepare-checkout-dir creates the dir, then git fetch fails
    ;; against a missing source repo: the created directory must be
    ;; removed best-effort so no partial state is left behind.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            ;; Captured before with-redefs so the shim calls the
            ;; original function, not itself.
            real-perform        (var-get #'structdelta.git/perform-checkout)]
        (with-redefs [structdelta.git/perform-checkout
                      (fn [repo-canonical sha checkout-dir]
                        ;; The shim receives the canonicalised source
                        ;; path; deleting it forces fetch to fail.
                        (fs/delete-tree repo-canonical {:must-exist? false})
                        ;; Call the real private fn captured before
                        ;; with-redefs bound the var, else recursion.
                        (real-perform repo-canonical sha checkout-dir))]
          (let [result (structdelta.git/checkout-revision
                        repo sha1 checkout-dir)]
            (fx/assert-error-matching result #"git fetch failed")
            (is (not (fs/exists? checkout-dir))
                "the created checkout directory was cleaned up")))))))

(deftest checkout-revision-failed-checkout-keeps-preexisting-empty-dir-succeeds
  (testing "a failed perform-checkout leaves a pre-existing empty dir in place"
    ;; The directory already existed but was empty: it is
    ;; caller-visible state, so cleanup must not touch it.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")
            ;; Captured before with-redefs so the shim calls the
            ;; original function, not itself.
            real-perform        (var-get #'structdelta.git/perform-checkout)]
        (fs/create-dirs checkout-dir)
        (with-redefs [structdelta.git/perform-checkout
                      (fn [repo-canonical sha checkout-dir]
                        ;; The shim receives the canonicalised source
                        ;; path; deleting it forces fetch to fail.
                        (fs/delete-tree repo-canonical {:must-exist? false})
                        ;; Call the real private fn captured before
                        ;; with-redefs bound the var, else recursion.
                        (real-perform repo-canonical sha checkout-dir))]
          (let [result (structdelta.git/checkout-revision
                        repo sha1 checkout-dir)]
            (fx/assert-error-matching result #"git fetch failed")
            (is (fs/directory? checkout-dir)
                "the pre-existing empty directory was left in place")))))))

(deftest checkout-revision-thrown-checkout-deletes-created-dir-succeeds
  (testing "a throwing perform-checkout yields an error map and leaves no directory"
    ;; Production no longer throws from perform-checkout (the canonical
    ;; path is threaded in as data), so this guards the safety-net catch
    ;; and the cleanup invariant if a throw ever returns: checkout-
    ;; revision must convert it to an error, never propagate, and still
    ;; clean up the directory it created.
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! temp-dir)
            checkout-dir        (str temp-dir "/checkout")]
        (with-redefs [structdelta.git/perform-checkout
                      (fn [_repo-canonical _sha _checkout-dir]
                        (throw (ex-info "boom" {})))]
          (let [result (structdelta.git/checkout-revision
                        repo sha1 checkout-dir)]
            (fx/assert-error-matching result #"unexpected error during checkout")
            (is (not (fs/exists? checkout-dir))
                "the created checkout directory was cleaned up")))))))

(deftest resolve-revision-nul-byte-repo-path-gives-error
  (testing "resolve-revision: a NUL byte in repo-path returns {:error ...}, never throws"
    (let [nul (str (char 0))]
      ;; run-git's NUL guard fires; the error message is generic.
      (fx/assert-error-matching
       (structdelta.git/resolve-revision (str "/tmp" nul "/repo") "HEAD")
       #"cannot resolve revision"))))

(deftest repo-root-nul-byte-dir-gives-nil
  (testing "repo-root: a NUL byte in dir returns nil, never throws"
    (let [nul (str (char 0))]
      ;; run-git's NUL guard fires; exit != 0 so git-ok? is false
      ;; and repo-root returns nil.
      (is (nil? (structdelta.git/repo-root (str "/tmp" nul "/repo")))))))

(deftest checkout-revision-nul-byte-repo-path-gives-error
  (testing "checkout-revision: a NUL byte in repo-path returns {:error ...}, never throws"
    (let [nul (str (char 0))]
      ;; The repo-or-error guard calls run-git, which catches the NUL.
      (fx/assert-error-matching
       (structdelta.git/checkout-revision (str "/tmp" nul "/repo") "HEAD" "/tmp/out")
       #"not a git repository"))))

(deftest resolve-revision-caret-input-gives-error
  (testing "resolve-revision: non-hex git output is rejected, not returned as :sha"
    ;; Git normally rejects ^HEAD at rev-parse level (exit != 0), so
    ;; the hex-output validation branch is never reached with real git.
    ;; Shim run-git to return exit 0 with a caret-containing SHA to
    ;; exercise the validation directly.
    (with-redefs [structdelta.git/run-git
                  (fn [_ & _args] {:exit 0 :out "^malformed" :err ""})]
      (let [result (structdelta.git/resolve-revision "/tmp/repo" "test-rev")]
        (is (:error result)
            (str "expected error for non-hex output, got: " result))
        (is (not (:sha result))
            "no :sha in the result")))))

(deftest changed-files-nul-byte-repo-path-gives-error
  (testing "changed-files: a NUL byte in repo-path returns {:error ...}, never throws"
    (let [nul (str (char 0))]
      ;; The repo-or-error guard calls run-git, which catches the NUL.
      (fx/assert-error-matching
       (structdelta.git/changed-files (str "/tmp" nul "/repo") "a" "b")
       #"not a git repository"))))

(deftest changed-lines-by-sha-nul-byte-repo-path-gives-error
  ;; TTR-01: unit-level pin of the guard-widening error paths (D2, TD-
  ;; 04). run-git catches NUL bytes and missing directories, so
  ;; changed-lines-by-sha surfaces an error instead of throwing.
  (testing "changed-lines-by-sha: a NUL byte in repo-path returns {:error ...}, never throws"
    (let [nul (str (char 0))]
      (fx/assert-error-matching
       (structdelta.git/changed-lines-by-sha
        (str "/tmp" nul "/repo") "a" "b" "file.txt")
       #"argument contains NUL byte"))))

(deftest changed-lines-by-sha-nonexistent-dir-gives-error
  ;; TTR-01: run-git rejects non-existent directories before spawning.
  (testing "changed-lines-by-sha: a non-existent directory returns {:error ...}, never throws"
    (fx/assert-error-matching
     (structdelta.git/changed-lines-by-sha
      "/tmp/structdelta-no-such-dir-011" "a" "b" "file.txt")
     #"not a directory")))

(deftest resolve-pair-carries-refs-verbatim-succeeds
  ;; Task 010 D2a / PD-01 / TD-10: each side records the user input
  ;; string verbatim alongside its resolved SHA. A raw SHA input is
  ;; recorded exactly as typed — no SHA-vs-ref classification.
  (testing "ref-style and raw-SHA inputs are both carried verbatim"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-revision-refs-fixture! temp-dir)
            branch    (fx/run-git! repo "symbolic-ref" "--short" "HEAD")
            result    (structdelta.git/resolve-pair repo "HEAD~1" sha2)]

        (fx/assert-success result)
        (is (= "HEAD~1" (:ref-a result))
            "ref-style input recorded verbatim on side a")
        ;; Deliberately pass the raw branch name, not its SHA: the
        ;; token must survive verbatim.
        (let [named (structdelta.git/resolve-pair repo "HEAD~1" branch)]
          (fx/assert-success named)
          (is (= branch (:ref-b named))
              "branch ref recorded verbatim on side b"))
        ;; A raw-SHA endpoint is also verbatim, not normalised away.
        (let [raw (structdelta.git/resolve-pair repo sha1 sha2)]
          (fx/assert-success raw)
          (is (= sha1 (:ref-a raw))
              "raw SHA input recorded verbatim on side a")
          (is (= sha2 (:ref-b raw))
              "raw SHA input recorded verbatim on side b"))))))

(deftest changed-lines-by-sha-reports-hunk-records-succeeds
  ;; Task 011 slice 1 happy-path pin: a real fixture, one modified
  ;; file; the parsed records carry omitted counts defaulted to 1. The
  ;; notes.md edit rewrites line 2 and inserts one new line after it,
  ;; giving two hunks; the insertion's old-count is emitted by git as
  ;; an omitted zero.
  (testing "a modified file yields correct :lines records"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]}
            (fx/create-non-clojure-modification-fixture! temp-dir)
            result (structdelta.git/changed-lines-by-sha
                    repo sha1 sha2 "notes.md")]

        (fx/assert-success result)
        ;; Two hunks: line 2 rewritten, plus a one-line insertion
        ;; after it whose old-count git emits as omitted zero.
        (is (= [{:old-start 2 :old-count 1
                 :new-start 2 :new-count 1}
                {:old-start 3 :old-count 0
                 :new-start 4 :new-count 1}]
               (:lines result))
            "one record per hunk; omitted counts default to 1")))))

(deftest changed-lines-by-sha-newline-in-path-error-is-one-line-succeeds
  ;; Migrated from core_test (task 011 D5 item 1): a forced git-diff
  ;; failure for a path containing a newline must surface on one line
  ;; with the path quoted, and git's multi-line stderr collapsed. The
  ;; shim matches by content (git + "diff"); the handler returns the
  ;; forced failure result. Under this fixture exactly one git diff
  ;; call happens, so the fired-exactly-once assertion rules out a
  ;; vacuous pass (R5).
  (testing "a forced diff failure with a newline path stays one line"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-mode-change-fixture! temp-dir)
            tricky-path               "notes\n.md"]
        (fx/with-git-diff-shim
          ;; Handler receives the call's opts map; return value is the
          ;; forced failure result.
          (fn [_opts] {:exit 128 :out "" :err "boom\nsecond line"})
          (let [e (:error (structdelta.git/changed-lines-by-sha
                           repo sha1 sha2 tricky-path))]
            ;; The shim must have fired exactly once, or the
            ;; assertions below would pass vacuously.
            (is (= 1 @fx/*git-diff-shim-fired*)
                "the forced diff failure matched exactly once")
            (is (some? e) "the forced diff failure surfaces an error")
            (when e
              (is (not (str/includes? e "\n"))
                  "the error message is one line")
              (is (str/includes? e (pr-str tricky-path))
                  "the path appears pr-str wrapped in the message")
              (is (str/includes? e "boom second line")
                  "git's multi-line stderr is collapsed"))))))))

(deftest changed-lines-by-sha-mode-change-with-content-edits-reports-ranges-succeeds
  ;; Task 011 R5a: a mode change combined with content changes must
  ;; report the real line ranges — not {:lines []}, not an error. The
  ;; benign-mode branch must not swallow mixed diffs (D16).
  (testing "mode + content change reports real line ranges"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      ;; One commit changes both the mode bit and one line of content.
      ;; The second thunk stages via update-index --chmod, so it self-
      ;; stages and the helper skips git add ([thunk false]).
      (let [{:keys [repo sha1 sha2]}
            (fx/create-two-commit-fixture!
             temp-dir
             #(fx/write-file! % "notes.md" "l1\nl2\n")
             [(fn [repo-dir]
                (fx/write-file! repo-dir "notes.md" "l1\nL2\n")
                (fx/run-git! repo-dir "update-index" "--chmod=+x" "notes.md"))
              false])
            result (structdelta.git/changed-lines-by-sha
                    repo sha1 sha2 "notes.md")]

        (fx/assert-success result)
        (is (= [{:old-start 2 :old-count 1
                 :new-start 2 :new-count 1}]
               (:lines result))
            "mixed mode+content diff reports the content hunk")))))

(deftest changed-lines-by-sha-metacharacter-path-is-literal-succeeds
  ;; Task 011 R5b: a filename containing glob metacharacters or a
  ;; leading ':' is matched literally; only that file's ranges are
  ;; returned. The shim records each call's argv, so the test also
  ;; verifies the :(literal) prefix was passed (D15 pin at unit
  ;; level). An unescaped `star*.txt` would also match start.txt.
  (testing "star*.txt and :colon.txt report only their own hunks"
    (fs/with-temp-dir [temp-dir {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1 sha2]} (fx/create-tricky-names-fixture! temp-dir)]
        ;; Record-only shim (nil handler): every call still runs for
        ;; real; argv recording verifies the literal pathspec.
        (fx/with-git-diff-shim
          nil
          (let [star  (structdelta.git/changed-lines-by-sha
                       repo sha1 sha2 "star*.txt")
                colon (structdelta.git/changed-lines-by-sha
                       repo sha1 sha2 ":colon.txt")]

            (fx/assert-success star)
            (fx/assert-success colon)
            ;; The recorded pathspecs must carry the :(literal) prefix.
            (is (= 2 @fx/*git-diff-shim-fired*)
                "the record-only shim matched both diff calls")
            (is (every? (fn [{:keys [argv]}]
                          (some #(and (string? %)
                                      (str/starts-with? % ":(literal)"))
                                argv))
                        @fx/*git-diff-shim-calls*)
                "every git diff pathspec carries the :(literal) prefix")
            (is (= [{:old-start 2 :old-count 1
                     :new-start 2 :new-count 1}
                    {:old-start 5 :old-count 1
                     :new-start 5 :new-count 1}]
                   (:lines star))
                "star*.txt reports its own two hunks, no cross-talk")
            (is (= [{:old-start 2 :old-count 1
                     :new-start 2 :new-count 1}]
                   (:lines colon))
                "':-prefixed name reports only its own hunk")))))))

;; ---------------------------------------------------------------------
;; Task 014: new git-layer functions for diff ranges
;; ---------------------------------------------------------------------

(deftest changed-files-diff-index-vs-worktree-succeeds
  (testing "changed-files-diff with no args lists unstaged changes"
    (fs/with-temp-dir [td {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]} (fx/create-simple-fixture! td)
            ;; Modify a tracked file without staging.
            _   (fx/write-file! repo "file.txt" "modified\n")
            result (structdelta.git/changed-files-diff repo [])]
        (fx/assert-success result)
        (is (= [{:status :modified :path "file.txt"}]
               (:files result)))))))

(deftest changed-files-diff-cached-succeeds
  (testing "changed-files-diff with --cached lists staged changes"
    (fs/with-temp-dir [td {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]} (fx/create-simple-fixture! td)
            _   (fx/write-file! repo "file.txt" "staged change\n")
            _   (fx/run-git! repo "add" "file.txt")
            result (structdelta.git/changed-files-diff repo ["--cached"])]
        (fx/assert-success result)
        (is (= [{:status :modified :path "file.txt"}]
               (:files result)))))))

(deftest changed-files-diff-with-rev-succeeds
  (testing "changed-files-diff with a revision arg compares against that rev"
    (fs/with-temp-dir [td {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-simple-fixture! td)
            ;; HEAD is at sha2; compare against sha1 via git diff.
            result (structdelta.git/changed-files-diff repo [sha1])]
        (fx/assert-success result)
        ;; sha2 has file.txt with "version 2\n", working tree matches,
        ;; so no changes against HEAD... but we're comparing sha1 vs
        ;; worktree: file.txt differs.
        (is (= :modified (:status (first (:files result)))))))))

(deftest changed-files-diff-non-repo-gives-error
  (testing "changed-files-diff on non-repo returns error"
    (fx/assert-error-matching
     (structdelta.git/changed-files-diff "/nonexistent/path" [])
     #"not a git repository")))

(deftest show-index-path-returns-staged-content-succeeds
  (testing "show-index-path returns content from the index"
    (fs/with-temp-dir [td {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]} (fx/create-simple-fixture! td)
            _   (fx/write-file! repo "file.txt" "staged version\n")
            _   (fx/run-git! repo "add" "file.txt")
            result (structdelta.git/show-index-path repo "file.txt")]
        (is (= "staged version\n" (:content result)))))))

(deftest show-index-path-missing-file-returns-empty-succeeds
  (testing "show-index-path on a path not in the index returns empty content"
    (fs/with-temp-dir [td {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]} (fx/create-simple-fixture! td)
            result (structdelta.git/show-index-path repo "nonexistent.txt")]
        (is (= "" (:content result)))))))

(deftest read-worktree-path-existing-file-succeeds
  (testing "read-worktree-path reads content from disk"
    (fs/with-temp-dir [td {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]} (fx/create-simple-fixture! td)
            result (structdelta.git/read-worktree-path repo "file.txt")]
        (is (= "version 2\n" (:content result)))))))

(deftest read-worktree-path-missing-file-returns-empty-succeeds
  (testing "read-worktree-path on a missing file returns empty content"
    (fs/with-temp-dir [td {:prefix "structdelta-git-test"}]
      (let [{:keys [repo]} (fx/create-simple-fixture! td)
            result (structdelta.git/read-worktree-path repo "no-such.txt")]
        (is (= "" (:content result)))))))

(deftest merge-base-success-succeeds
  (testing "merge-base returns {:sha s} for related revisions"
    (fs/with-temp-dir [td {:prefix "structdelta-git-test"}]
      (let [fixture (fx/create-divergent-fixture! td)
            result (structdelta.git/merge-base
                    (:repo fixture) (:sha-main fixture) (:sha-side fixture))]
        (fx/assert-success result)
        (is (= (:base fixture) (:sha result))
            "merge base equals the common ancestor commit")))))

(deftest merge-base-unrelated-gives-error-succeeds
  (testing "merge-base on unrelated histories gives error"
    (fs/with-temp-dir [td {:prefix "structdelta-git-test"}]
      ;; Create two separate repos and add one as a remote.
      (let [repo1 (fx/init-repo! (str td "/r1"))
            _     (fx/write-file! repo1 "a.txt" "one\n")
            _     (fx/run-git! repo1 "add" ".")
            _     (fx/run-git! repo1 "commit" "-q" "-m" "first")
            sha1  (fx/run-git! repo1 "rev-parse" "HEAD")
            ;; Create an orphan branch with no shared history.
            _     (fx/run-git! repo1 "checkout" "--orphan" "unborn")
            _     (fx/run-git! repo1 "rm" "-rf" ".")
            _     (fx/write-file! repo1 "b.txt" "two\n")
            _     (fx/run-git! repo1 "add" ".")
            _     (fx/run-git! repo1 "commit" "-q" "-m" "unborn commit")
            sha2  (fx/run-git! repo1 "rev-parse" "HEAD")
            result (structdelta.git/merge-base repo1 sha1 sha2)]
        (fx/assert-error-matching result #"no merge base")))))

(deftest changed-lines-by-diff-basic-succeeds
  (testing "changed-lines-by-diff extracts hunks with caller-supplied args"
    (fs/with-temp-dir [td {:prefix "structdelta-git-test"}]
      (let [{:keys [repo sha1]} (fx/create-non-clojure-modification-fixture! td)
            ;; Compare working tree against sha1 for notes.md.
            result (structdelta.git/changed-lines-by-diff repo [sha1] "notes.md")]
        (fx/assert-success result)
        (is (vector? (:lines result)))
        (is (seq (:lines result))
            "at least one hunk reported")
        ;; The fixture changes l2→L2 and inserts 'new' after l3.
        ;; Verify the records carry the expected shape.
        (let [hunks (:lines result)]
          (is (every? #(and (integer? (:old-start %))
                            (integer? (:new-start %)))
                      hunks)
              "each hunk has numeric old-start and new-start"))))))

(deftest changed-lines-by-diff-non-repo-gives-error
  (testing "changed-lines-by-diff on non-repo gives error"
    (let [result (structdelta.git/changed-lines-by-diff "/nonexistent" [] "f.txt")]
      ;; The run-git inside handles the error path.
      (is (:error result)))))
