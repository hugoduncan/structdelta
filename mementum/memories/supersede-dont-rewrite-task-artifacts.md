🔁 Supersede task artifacts in place; never rewrite history

Task 012's design was invalidated mid-flight (PD-06 superseded PD-05
after the owner challenged the deftest premise). The artifacts were not
rewritten: design.md/plan.md got top-of-file "superseded by" banners
pointing at the governing decision, steps.md gained an authoritative
"ruling pass" section with a pointer note, and requirements wording was
amended in its own commit (`2e5a1e6`). The contradicting task-009 TD-09
was amended in place with a pointer.

This pattern keeps git history and decision records as the source of
truth while preventing agents (and reviewers) from acting on stale text:
every superseded section still says what was once decided, and every
pointer names the ruling that governs. Applies to any future mid-task
premise invalidation or decision reopen in Munera tasks.