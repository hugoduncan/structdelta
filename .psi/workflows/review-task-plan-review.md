---
name: review-task-plan-review
description: Review Munera task plan and steps
tools:
  - read
  - bash
  - edit
  - write
skills:
  - work-independently
  - create-task
  - design-task
  - plan-task
  - review-task-plan
advertise: false
---
For the Munera task identified by {{input}}, review the task's plan and
steps against the requirements and design. Read the task plan, steps,
and implementation notes, plus any referenced code/tests/docs needed for
the review.

Then:

1. add unchecked follow-up items to design-steps.md for every new actionable lack of coverage or inconsistency that you found (create design-steps.md if it does not exist)
2. record any useful task implementation notes for future task steps
3. avoid duplicating review notes or design-steps that already exist
4. commit
5. if there is no new actionable feedback, say so explicitly

End your final response with exactly one of:
PASS_STATUS: ACTIONABLE_FEEDBACK
PASS_STATUS: REVIEW_COMPLETE
