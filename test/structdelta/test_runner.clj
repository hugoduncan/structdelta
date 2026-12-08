(ns structdelta.test-runner
  (:require [clojure.test :as t]
            [structdelta.core-test]
            [structdelta.cli-test]
            [structdelta.git-test]))

(defn -main
  "Run the test suite. Exit with status 1 if any test fails."
  []
  (let [summary  (t/run-tests 'structdelta.core-test
                              'structdelta.cli-test
                              'structdelta.git-test)
        failures (+ (:fail summary 0) (:error summary 0))]
    (when (pos? failures)
      (System/exit 1))))
