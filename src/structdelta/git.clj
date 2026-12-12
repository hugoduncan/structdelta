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

(defn- resolve-revision
  "Resolve revision to a full commit SHA in repo-path.
  Returns {:sha s} or {:error msg}. Accepts only full 40-hex SHAs,
  tag names, and branch names (design D3)."
  [repo-path revision]
  (cond
    (re-find full-sha-re revision)
    (let [r (run-git repo-path "cat-file" "-e" (str revision "^{commit}"))]
      (if (zero? (:exit r))
        {:sha revision}
        {:error (str "revision not found: " revision)}))

    :else
    (let [tag-ref (str "refs/tags/" revision)
          branch-ref (str "refs/heads/" revision)
          tag (run-git repo-path "show-ref" "--verify" "--quiet" tag-ref)
          branch (when-not (zero? (:exit tag))
                   (run-git repo-path "show-ref" "--verify" "--quiet"
                            branch-ref))
          qualified-ref (cond
                          (zero? (:exit tag)) tag-ref
                          (some-> branch :exit zero?) branch-ref
                          :else nil)]
      (if qualified-ref
        (let [r (run-git repo-path "rev-parse"
                         (str qualified-ref "^{commit}"))]
          (if (zero? (:exit r))
            {:sha (:out r)}
            {:error (str "revision not found: " revision)}))
        ;; Ref lookup failed — check if it looks like an abbreviated SHA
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
        checkout-canonical (.getCanonicalPath (File. checkout-dir))]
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
  "Initialize repo, fetch revision, and checkout FETCH_HEAD in checkout-dir.
  Returns {:path s :sha s} on success, or {:error msg} on failure."
  [repo-path sha checkout-dir]
  (let [repo-canonical (.getCanonicalPath (File. repo-path))
        ;; Each step guards the next: a nil step means its predecessor
        ;; failed, and (:exit nil) returns nil, matching no condition below.
        init (run-git checkout-dir "init" "-q")
        fetch (when (zero? (:exit init))
                (run-git checkout-dir "fetch" "--depth" "1"
                         (str "file://" repo-canonical) sha))
        checkout (when (and (zero? (:exit init))
                            (zero? (:exit fetch)))
                   (run-git checkout-dir "checkout" "-q" "FETCH_HEAD"))]
    (cond
      (not= 0 (:exit init))
      {:error (str "git init failed: " (:err init))}

      (not= 0 (:exit fetch))
      {:error (str "git fetch failed: " (:err fetch))}

      (not= 0 (:exit checkout))
      {:error (str "git checkout failed: " (:err checkout))}

      :else
      {:path checkout-dir :sha sha})))

(defn checkout-revision
  "Check out one revision of a local git repository into checkout-dir.
  The checkout is shallow (depth 1) with a detached HEAD.

  Returns {:path s :sha s} on success, or {:error msg} on failure.
  Never throws for expected errors.

  repo-path    — path to a local git repository directory
  revision     — commit SHA (full 40 hex characters), tag name, or branch name
  checkout-dir — destination directory; created if absent (with parents);
                 must not be inside repo-path; must not already exist
                 and be non-empty"
  [repo-path revision checkout-dir]
  (let [repo-check (run-git repo-path "rev-parse" "--git-dir")]
    (if-not (zero? (:exit repo-check))
      {:error (str repo-path ": not a git repository")}
      (let [resolved (resolve-revision repo-path revision)]
        (if-let [err (:error resolved)]
          {:error err}
          (let [sha (:sha resolved)
                dir-error (prepare-checkout-dir repo-path checkout-dir)]
            (if dir-error
              dir-error
              (perform-checkout repo-path sha checkout-dir))))))))
