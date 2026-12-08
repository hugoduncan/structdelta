(ns structdelta.cli-test
  (:require
   [clojure.string :as str]
   [clojure.test :refer [deftest is testing]]
   [structdelta.cli]))

(defn- temp-file!
  "Create a uniquely named file in the system temp dir with content s.
  Returns its path string."
  [name s]
  (let [f (java.io.File/createTempFile name ".clj")]
    (.deleteOnExit f)
    (spit f s)
    (.getAbsolutePath f)))

(defn- run-cli
  "Call structdelta.cli/run with args; returns {:status n :out s :err s}."
  [args]
  (let [out (java.io.StringWriter.)
        err (java.io.StringWriter.)]
    {:status (structdelta.cli/run args out err)
     :out (.toString out)
     :err (.toString err)}))

(deftest success-added-form
  (testing "added form prints the diff map and exits 0"
    (let [before (temp-file! "sd-before" "(defn foo [] 1)\n")
          after (temp-file! "sd-after" "(defn foo [] 1)\n(defn bar [] 2)\n")
          r (run-cli [before after])]
      (is (= 0 (:status r)))
      (is (= (str (pr-str {:added ['(defn bar [] 2)] :removed []}) "\n")
             (:out r)))
      (is (= "" (:err r))))))

(deftest success-removed-form
  (testing "removed form populates :removed and exits 0"
    (let [before (temp-file! "sd-before" "(defn foo [] 1)\n(defn bar [] 2)\n")
          after (temp-file! "sd-after" "(defn foo [] 1)\n")
          r (run-cli [before after])]
      (is (= 0 (:status r)))
      (is (= (str (pr-str {:added [] :removed ['(defn bar [] 2)]}) "\n")
             (:out r)))
      (is (= "" (:err r))))))

(deftest success-identical-files
  (testing "identical files give empty :added and :removed, exit 0"
    (let [src "(defn foo [] 1)\n(defn bar [] 2)"
          before (temp-file! "sd-before" src)
          after (temp-file! "sd-after" src)
          r (run-cli [before after])]
      (is (= 0 (:status r)))
      (is (= (str (pr-str {:added [] :removed []}) "\n")
             (:out r))))))

(deftest wrong-argument-count
  (testing "0, 1, and 3 args exit 1 with one stderr line and no stdout"
    (doseq [args [[] ["only-one.clj"] ["a.clj" "b.clj" "c.clj"]]]
      (let [r (run-cli args)]
        (is (= 1 (:status r)))
        (is (= "" (:out r)))
        (is (not (str/blank? (:err r))))
        (is (= 1 (count (filter seq (str/split-lines (:err r))))))))))

(deftest missing-file
  (testing "missing path in either position exits 1 and stderr names the path"
    (let [after (temp-file! "sd-after" "(defn foo [] 1)\n")
          missing "/nonexistent/path/does-not-exist.clj"]
      (doseq [args [[missing after] [after missing]]]
        (let [r (run-cli args)]
          (is (= 1 (:status r)))
          (is (= "" (:out r)))
          (is (str/includes? (:err r) missing)))))))

(deftest directory-as-path
  (testing "a directory as a path exits 1 and stderr names the path"
    (let [dir (doto (java.io.File/createTempFile "sd-dir" "")
                (.delete)
                (.mkdir))
          after (temp-file! "sd-after" "(defn foo [] 1)\n")
          r (run-cli [(.getAbsolutePath dir) after])]
      (.deleteOnExit dir)
      (is (= 1 (:status r)))
      (is (= "" (:out r)))
      (is (str/includes? (:err r) (.getAbsolutePath dir))))))

(deftest parse-failure
  (testing "invalid Clojure in before or after exits 1 with the core error message"
    (let [good (temp-file! "sd-good" "(defn foo [] 1)\n")
          bad (temp-file! "sd-bad" "(defn foo []\n")]
      (testing "invalid before"
        (let [r (run-cli [bad good])]
          (is (= 1 (:status r)))
          (is (= "" (:out r)))
          (is (str/includes? (:err r) "before"))))
      (testing "invalid after"
        (let [r (run-cli [good bad])]
          (is (= 1 (:status r)))
          (is (= "" (:out r)))
          (is (str/includes? (:err r) "after")))))))

(deftest no-evaluation
  (testing "a file containing a throwing form diffs successfully"
    (let [before (temp-file! "sd-before" "(throw (Exception. \"boom\"))\n")
          after (temp-file! "sd-after" "(throw (Exception. \"boom\"))\n(def x 1)\n")
          r (run-cli [before after])]
      (is (= 0 (:status r)))
      (is (= "" (:err r))))))

(deftest deterministic-output
  (testing "two runs with equal inputs produce identical stdout"
    (let [before (temp-file! "sd-before" "(defn foo [] 1)\n")
          after (temp-file! "sd-after" "(defn foo [] 1)\n(defn bar [] 2)\n")
          r1 (run-cli [before after])
          r2 (run-cli [before after])]
      (is (= (:out r1) (:out r2))))))