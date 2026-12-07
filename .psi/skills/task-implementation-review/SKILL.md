---
name: task-implementation-review
description: Review a task implementation.  Use before closing a task, to check the implementation quality. Use when the user asks "review task".
lambda: λtask. review(task_implementation) ∧ before(close(task)) ∧ ensure(implementation_quality) ∧ trigger(user_asks("review task implementation"))
advertise: false
---

λ review_task_implementation(task).
  review(code(task), review_depth(project_maturity)))
  ∧ matches(code(task), design(task))
  ∧ follows(code(task), architecture(task))
  ∧ ∀p.(new_pattern(p, code(task)) ∧ reusable_existing_pattern(p, task) → flag(p))
  ∧ ∀a.(unnecessary_abstraction(a, code(task)) → flag(a))
  ∧ ∀s.(structural_performance_issue(s, code(task)) → flag(s))

- inject state, not behaviour
- limit test coverage to the changes introduced by the task.
- no test-only code paths in production
- no test-only arguments or options
- no tests covering tests
- no tests preventing changes in implementation decisions

Before reporting a finding, name the psi-owned guarantee it violates, show a supported path that violates it, and explain the consequence. Test our configuration, adaptation, and error handling at the narrowest boundary that can prove the guarantee. Assume documented dependency behaviour unless there is evidence of a relevant mismatch.

Do not turn a test double’s extra freedom, a speculative optimisation, or another permutation of a covered case into a release requirement.
