💡 Reflog specifiers need the braced form in git commands and test fixtures

Task 008 (2026-12): on git 2.56, unbraced reflog specifiers fail as unresolvable — only the fully braced `HEAD@{0}` / `HEAD@{1}` spelling resolves. Two separate passes wrote the wrong brace form: once in test bodies and again in a fixture docstring (`create-revision-refs-fixture!`), where the first fix attempt used another wrong spelling before a review pass caught it.

Rules for this project:
- When writing any reflog specifier into git plumbing or tests, spell it with braces wrapping the whole `@N}` expression; grep existing tests for the established spelling rather than retyping from memory.
- A fixture's docstring is part of the drift surface: when a specifier spelling changes, sweep comments and docstrings too (grep found stale unbraced forms in git_test.clj comments still alive after the code fix).
- Reflog-dependent tests must pin their precondition first (≥2 distinct reflog entries) so the second entry's existence is not assumed.

Minor: this project has no test skip mechanism; sha256 "skip" is a reason-stating path — print a WARNING there but assert nothing (placeholder assertions inflate the pass count).
