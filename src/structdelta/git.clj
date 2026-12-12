(ns structdelta.git
  "Shallow checkout of a single revision from a local git repository."
  (:require [babashka.process :as process]
            [clojure.string :as str])
  (:import (java.io File)))

(def ^:private full-sha-re #"^[0-9a-f]{40}$")
(def ^:private abbreviated-sha-re #"^[0-9a-f]{7,39}$")

(defn- run-git
  "Run git with args in dir. Returns {:exit n :out s :err s}.
  Never throws for non-zero git exits or missing directories."
  [dir & args]
  (if-not (.isDirectory (File. dir))
    {:exit 128 :out "" :err (str "not a directory: " dir)}
    (let [{:keys [exit out err]}
          (apply process/shell
                 {:dir dir :out :string :err :string :continue true
                  :env {"GIT_CONFIG_GLOBAL" "" "GIT_CONFIG_SYSTEM" ""}}
                 "git" args)]
      {:exit exit :out (str/trim out) :err (str/trim err)})))

(defn- git-ok?
  "Return true when the git result map indicates success."
  [r]
  (zero? (:exit r)))

(defn- resolve-tag-or-branch!
  "Look up revision as a tag or branch in repo-path.
  Returns the qualified ref string if found, or nil."
  [repo-path revision]
  (let [tag-ref    (str "refs/tags/" revision)
        branch-ref (str "refs/heads/" revision)]
    (cond
      (git-ok? (run-git repo-path "show-ref" "--verify" "--quiet"
                        tag-ref))
      tag-ref

      (git-ok? (run-git repo-path "show-ref" "--verify" "--quiet"
                        branch-ref))
      branch-ref

      :else nil)))

(defn- resolve-revision
  "Resolve revision to a full commit SHA in repo-path.
  Returns {:sha s} or {:error msg}. Accepts only full 40-hex SHAs,
  tag names, and branch names (design D3)."
  [repo-path revision]
  (cond
    ;; Full 40-hex SHA: verify it exists
    (re-find full-sha-re revision)
    (let [r (run-git repo-path "cat-file" "-e"
                     (str revision "^{commit}"))]
      (if (git-ok? r)
        {:sha revision}
        {:error (str "revision not found: " revision)}))

    ;; Named ref: try tag first, then branch
    :else
    (let [qualified-ref (resolve-tag-or-branch! repo-path revision)]
      (if qualified-ref
        (let [r (run-git repo-path "rev-parse"
                         (str qualified-ref "^{commit}"))]
          (if (git-ok? r)
            {:sha (:out r)}
            {:error (str "revision not found: " revision)}))
        ;; Ref lookup failed - distinguish abbreviated SHA from unknown
        (if (re-find abbreviated-sha-re revision)
          {:error (str "abbreviated commit SHAs are not accepted;"
                       " provide the full 40-character SHA, got: "
                       revision)}
          {:error (str "revision not found: " revision)})))))

(defn- prepare-checkout-dir
  "Validate and create checkout-dir.
  Returns nil on success, or {:error msg}."
  [repo-path checkout-dir]
  (let [repo-canonical (.getCanonicalPath (File. repo-path))
        checkout-canonical
        (.getCanonicalPath (File. checkout-dir))]
    (cond
      (or (= checkout-canonical repo-canonical)
          (str/starts-with? checkout-canonical
                            (str repo-canonical File/separator)))
      {:error "checkout directory must not be inside the source repository"}

      (let [f (File. checkout-dir)]
        (and (.exists f) (.isDirectory f) (seq (.list f))))
      {:error "checkout directory already exists and is not empty"}

      :else
      (let [f (File. checkout-dir)]
        (if (.mkdirs f)
          nil
          (when-not (.isDirectory f)
            {:error (str "could not create checkout directory: "
                         checkout-dir)}))))))

(defn- perform-checkout
  "Initialize repo, fetch revision, and checkout FETCH_HEAD in
  checkout-dir. Returns {:path s :sha s} on success, or {:error msg}
  on failure."
  [repo-path sha checkout-dir]
  (let [repo-canonical (.getCanonicalPath (File. repo-path))
        init (run-git checkout-dir "init" "-q")]
    (if (git-ok? init)
      (let [fetch (run-git checkout-dir "fetch" "--depth" "1"
                           (str "file://" repo-canonical) sha)]
        (if (git-ok? fetch)
          (let [result (run-git checkout-dir "checkout" "-q"
                                "FETCH_HEAD")]
            (if (git-ok? result)
              {:path checkout-dir :sha sha}
              {:error (str "git checkout failed: " (:err result))}))
          {:error (str "git fetch failed: " (:err fetch))}))
      {:error (str "git init failed: " (:err init))})))

(defn checkout-revision
  "Check out one revision of a local git repository into checkout-dir.
  The checkout is shallow (depth 1) with a detached HEAD.

  Returns {:path s :sha s} on success, or {:error msg} on failure.
  Never throws for expected errors.

  repo-path    - path to a local git repository directory
  revision     - commit SHA (full 40 hex characters), tag name, or
                 branch name
  checkout-dir - destination directory; created if absent (with
                 parents); must not be inside repo-path; must not
                 already exist and be non-empty"
  [repo-path revision checkout-dir]
  (let [repo-check (run-git repo-path "rev-parse" "--git-dir")]
    (if (git-ok? repo-check)
      (let [resolved (resolve-revision repo-path revision)]
        (if-let [err (:error resolved)]
          {:error err}
          (let [sha       (:sha resolved)
                dir-error (prepare-checkout-dir repo-path
                                                checkout-dir)]
            (if dir-error
              dir-error
              (perform-checkout repo-path sha checkout-dir)))))
      {:error (str repo-path ": not a git repository")})))
