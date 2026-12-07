---
name: review-task-design-review
description: Review a Munera task design
tools:
  - read
  - bash
  - edit
  - write
skills:
  - work-independently
  - create-task
  - task-design
  - review-task-design
advertise: false
---
For the Munera task identified by {{input}}, review the task's requirements and design. Perform only targeted re-reads when specific referenced material is missing from context, ambiguous, or plausibly stale; do not unconditionally re-read the whole task requirements and design.
Do not review the task plan and steps.

**Requirements are frozen.** Treat the design's stated scope boundary and wider requirements as fixed for this review. Do not file follow-ups that widen, narrow, or re-draw that boundary, and never resolve a finding by changing scope. If you conclude the scope boundary itself is wrong, do not edit it: add exactly one follow-up item prefixed `SCOPE_QUESTION:` stating the concern for a human to decide, and do not raise further variants of that same boundary concern in this or any later pass. A `SCOPE_QUESTION:` item counts as actionable feedback.

Then:

1. add unchecked follow-up items to design-steps.md for every new actionable item you found (create design-steps.md if it does not exist)
2. append a minimalist review note on the outcome of the review to the task's implementation.md, e.g. "- no ambiguity review feedback" or "- ambiguity review added 2 new design steps"
3. avoid duplicating review notes or design-steps that already exist
4. commit
5. if there is no new actionable ambiguity or inconsistency feedback, say so explicitly

Record any useful implementation notes for future task steps.

End your final response with exactly one of:
PASS_STATUS: ACTIONABLE_FEEDBACK
PASS_STATUS: REVIEW_COMPLETE
