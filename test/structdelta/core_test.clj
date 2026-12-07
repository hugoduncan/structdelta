(ns structdelta.core-test
  (:require [clojure.test :refer [deftest is testing]]
            [structdelta.core]
            [structdelta.cli]
            [rewrite-clj.zip]))

(deftest core-namespace-loads
  (testing "structdelta.core loads"
    (is (find-ns 'structdelta.core))))

(deftest rewrite-clj-available
  (testing "rewrite-clj.zip is on the classpath"
    (is (find-ns 'rewrite-clj.zip))))

(deftest cli-main-exists
  (testing "structdelta.cli/-main exists"
    (is (fn? structdelta.cli/-main))))