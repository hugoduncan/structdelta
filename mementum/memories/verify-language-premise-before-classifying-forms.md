💡 Verify a library/API shape premise empirically before classifying it

Task 012 classified `deftest` as a docstring-taking head on an untested
premise ("Midje's deftest mirrors defn"). The owner challenged it;
verification showed clojure.test's `deftest` string becomes
`:description` metadata (var `:doc` is nil) and Midje defines no
`deftest` at all. The whole design, tests, and docs had to be re-cut
(PD-06 superseded PD-05).

For structdelta's head classification, "a form accepts a docstring" is
not inferable from macro shape — it depends on how the defining library
expands it. Before adding a head to `docstring-definition-heads`, run
the smallest empirical check: compile a sample `(head name "str" ...)`
and inspect the resulting var metadata (or enumerate the library's
public vars). A nil var `:doc` settles it in seconds.

Recurrence: task 012 is already the second head-set ruling that turned
on an unverified docstring assumption.