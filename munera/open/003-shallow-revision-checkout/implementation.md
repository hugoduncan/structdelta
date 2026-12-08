# Implementation notes

- Requirements/design review: added 1 new design step (abbreviated SHA handling ambiguity) to design-steps.md.
- Design review follow-up completed: abbreviated commit SHAs (7–39 hex chars) now explicitly rejected with dedicated error message in algorithm step 2 and D3. Decision recorded in task-decisions.md. Interface comment updated to clarify "full 40 hex characters". No SCOPE_QUESTION items present.
- Second requirements/design review: no new ambiguity or inconsistency feedback. Design is complete and ready to plan.
- Implementation completed: `structdelta.git/checkout-revision` implemented per design algorithm steps 1–7. All acceptance criteria tests passing under both Clojure CLI (`clj -M:test`) and Babashka (`bb test`). Test suite covers AC1–AC6 with real fixture repos in temp directories (no mocks).
- Review: added 3 follow-up items to steps.md
- Addressed 3 review follow-ups: fixed non-existent repo path to return error value (guard in run-git); added tests for HEAD rejection and relative specifier rejection (D3 coverage). All 44 tests pass under clj and bb.
- Review: added 1 step to be addressed
- Addressed final review follow-up: use fully qualified ref path (`refs/tags/<name>` or `refs/heads/<name>`) in `rev-parse` after tag/branch resolution to avoid ambiguity when both a tag and branch share the same name. Added test for tag/branch name collision. All 45 tests pass under clj and bb.
- Review: added 1 step (formatting regression in test_runner.clj)
- Fixed formatting regression in test_runner.clj: restored 2-space indent to `-main` body via `cljfmt fix`. All 45 tests pass under clj and bb; cljfmt check clean.
- Review: no new actionable issues found.
- Test-shaper review (simplicity, consistency, robustness facets): no new actionable issues found. Tests are simple (single concern, minimal setup, clear arrange/act/assert), consistent with project conventions, and robust (deterministic, behavior-focused, meaningful failures, comprehensive boundary coverage).
- Test review (task-test-review skill): no new actionable issues found. Tests are well-formed, cover all observable behaviours from the design, use real infrastructure without mocks, and follow project testing conventions. Implementation covers all requirements and acceptance criteria, is consistent with design decisions and codebase patterns, and has no simplification or performance concerns warranting action.
- Test review: added 1 step (use-fixtures/dynamic-var style violation)
- Addressed test review follow-up: replaced `use-fixtures :each` and dynamic var `*temp-dir*` with `with-temp-dir` macro using lexical binding. All 45 tests pass under clj and bb; cljfmt clean.- Test review (second pass): no new actionable issues found. Tests are well-formed, cover all acceptance criteria and design observable behaviors, follow testing-without-mocks convention, and pass under both runtimes.
- Test-shaper review: added 1 step (missing boundary test for empty existing checkout directory)
- Addressed final test-shaper follow-up: added test for empty existing checkout directory succeeding. All 46 tests pass under clj and bb; cljfmt clean.
- Review: no new actionable issues found.
