🔁 Behaviour changes must update old behaviour's pins in the same slice

structdelta's core reporting has evolved across tasks (012 docstring
handling, 013 unified `:updated` entries), so literal-result pins from earlier
tasks encode superseded behaviour. Ruling repeated across those tasks: a test
still passing against old behaviour after a deliberate change is a missed
update, not compatibility to preserve. Update (not delete, not work around) the
pins in the same slice that changes the behaviour, and add coverage for every
outcome the change introduces — including degradation rows (missing/foreign key
values), which are easy to leave unpinned.

Practical scan when a reporting shape changes: grep test fixtures for the old
shape across `core_test` and `text_test` literal pins before declaring the
slice green. A wording-only refactor makes this worse, not better: task 016
changed only output text, so all assertions updated cleanly and stayed green —
yet deftest names, docstrings, and comments still described the old wording and
were caught only in review. Widen the grep to test symbol names and prose
(docstrings/comments), not just pinned strings.