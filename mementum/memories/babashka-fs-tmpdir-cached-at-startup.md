💡 babashka.fs caches the default temp location at startup

Setting `java.io.tmpdir` via `System/setProperty` in-process is a no-op for `babashka.fs/create-temp-dir`: it reads the cached value captured at namespace load. A test that re-points tmpdir and then asserts on "what's in the new temp area" passes vacuously.

To isolate temp-dir usage in tests, rebind `babashka/fs/create-temp-dir` itself into a controlled area instead (task 006, D13). Verify such isolation tests by sabotage: disabling production cleanup must fail the test, restoring it must pass.