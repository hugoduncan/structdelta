---
name: review-follow-up-steps
description: Execute newly added review follow-up items for a Munera task (steps profile)
tools:
  - read
  - bash
  - edit
  - write
skills:
  - work-independently
  - clojure-coding-standards
  - testing-without-mocks
  - implement-code
  - review-code-implementation
  - review-test-implementation
advertise: false
---
For the Munera task identified by {{input}}, execute any unchecked,
actionable, follow-up items in steps.md. Work independently.

Read the task's requirements, design and plan as context when
needed. Read and update the task's plan.md, steps.md as needed. When a
follow-up item requires it, also update the code, tests, and docs the
item references.

Review the changes made.
  Review new/changed code with the review-code-implementation skill.
  Review new/changed tests with the review-test-implementation skill.
  Fix any issues identified.

Changes to design.md are only permitted when they are consistent with
the requirements.

If a step is completed, mark it done in steps.md. If a step cannot yet
be completed, leave it unchecked and record the blocking reason tersely,
concisely and precisely in implementation.md.

Append a minimal entry to implementation.md, e.g. "- addressed 3 review steps".

Commit when done.
