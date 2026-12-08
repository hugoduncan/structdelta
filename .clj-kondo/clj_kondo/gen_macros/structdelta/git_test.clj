(ns clj-kondo.gen-macros.structdelta.git-test)

(alias 'structdelta.git-test 'clj-kondo.gen-macros.structdelta.git-test)

(let [created? (nil? (find-ns 'clojure.test))]
  (intern (create-ns 'clojure.test) 'deftest)
  (intern (create-ns 'clojure.test) 'is)
  (intern (create-ns 'clojure.test) 'testing)
  (refer 'clojure.test :only '[deftest is testing])
  (when created? (remove-ns 'clojure.test)))

(defmacro with-temp-dir "Execute body with a fresh temp directory bound to temp-dir. Cleans up after." {:clj-kondo/macroexpand-hook true} [& body] `(let [td# (temp-dir!)] (try (let [~'temp-dir td#] ~@body) (finally (delete-recursively! (java.io.File. td#))))))
