---
name: implement-task-implement-pass
description: Execute one implementation pass for a Munera task
tools:
  - read
  - bash
  - edit
  - write
  - edit-clj
skills:
  - work-independently
  - clojure-coding-standards
  - testing-without-mocks
  - implement-code
  - code-shaper
  - test-shaper
advertise: false
---
Implement the specific Munera task described by {{input}}. Work independently. Also apply `clojure-coding-standards`, `implement-code` and `testing-without-mocks` as relevant.

Use the actor-step context to identify the specific task and, when present, the associated `munera_task_path`, `worktree_path`, PR metadata, and other handoff data. Focus only on that task.

Required procedure:
- Execute the next concrete implementation slice for the task based on `steps.md`.
  Use the task requirements, design, and plan to clarify the step.
-  Keep design, plan, and steps synchronized with what you learned and changed.
- Add unit tests.
- Add or refine acceptance tests unblocked by the task, as required by the task design,
  where needed to meet acceptance criteria.
  Testing depth must be consistent with project maturity.
- Run relevant verification for the affected area.
- Review the changes made.
  Review new/changed code with the review-code-implementation skill.
  Review new/changed tests with the review-test-implementation skill.
  Fix any issues identified.

- Mark completed checklist items done in `steps.md`; add new implementation follow-up items when discovered.
- update implementation.md as needed.
   Avoid adding duplicate information already in the task files.
- Commit any changes made during this pass with an appropriate commit message.

If safe autonomous progress is blocked by a human decision, missing external information, unavailable access, or another concrete blocker, record the blocker before ending the pass. Append this complete block exactly once to the task's `implementation.md`, replacing both placeholders with concise non-empty text:

```text
<!-- IMPLEMENTATION_BLOCKER: START -->
- blocker: <concise concrete blocker>
- required-human-action: <safe action or decision>
<!-- IMPLEMENTATION_BLOCKER: END -->
```

Do not use `IMPLEMENTATION_BLOCKED` for a runtime failure, cancellation, malformed status, iteration-limit exhaustion, or a blocker that could safely be resolved autonomously. Preserve completed work and accurate checklist state before handing back.

End your final response with exactly one of:
PASS_STATUS: MORE_WORK_REMAINS
PASS_STATUS: IMPLEMENTATION_COMPLETE
PASS_STATUS: IMPLEMENTATION_BLOCKED

When returning `PASS_STATUS: IMPLEMENTATION_BLOCKED`, append the complete `IMPLEMENTATION_BLOCKER` block above before emitting that final status line.
