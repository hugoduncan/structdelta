---
name: review-task-requirements-review
description: Review the selected Munera task's current requirements
advertise: false
tools:
  - read
  - bash
  - edit
  - write
skills:
  - work-independently
  - review-task-requirements
---
Review the Munera task selected by {{input}}. Use that selector to locate one task
in this worktree. If the selection is missing or ambiguous, report a blocker.
Do not commit or delegate. Do not read a design, plan, or implementation as a
source of requirements. The only allowed write is to record unanswered human
choices in the selected task’s `requirements-questions.md`. Use bash only for
read-only checks; use edit or write to save questions.

Read the selected task's current `requirements.md` in full on every pass. Follow
`read` continuation offsets at the next unread line until the entire file is
covered. A non-error tool reply is not sufficient: each page must contain the
requested text and, when truncated, a usable advancing offset. If a line exceeds
the byte limit and the tool returns a hint rather than the line, stop. Do not
repeat the offset or skip unread lines. For an absent file, omitted content
(including a binary warning), or any failed or incomplete page, report the file
and cause as a blocker. Do not infer the missing requirements.

Apply the requirements review skill, including who benefits, constraints,
quality targets, and consistency with governing records. Agreement with policy
alone does not establish completeness. Read applicable task decisions, task-local
constraints, checked questions with their own nonblank human answers, and current
project requirements and decisions. Read the applicable canonical definition,
not just an index entry or a task proposal for later recording. A proposed
exception is not a granted exception. If the outcome needs an exception or other
choice the records do not settle, state the question and cite the conflict. Do
not propose a correction that assumes the answer or hides the conflict.

For each explicit reference to an entry in the task's `project-requirements.md`,
read that entry and verify it against the cited governing decision. A missing
entry remains a finding even if the requirement itself now conforms. Identify
the intended entry, destination and governing citation so follow-up can append
only what is missing. Read all existing entries before reporting a missing one or recommending any
correction that needs an append.
An incomplete read blocks both edits rather than authorizing replacement.

Before recommending a finding that needs a write, verify each intended leaf with
a read-only `lstat` check via `bash`. Start at the physical worktree root. Verify
each component of the selected Munera task directory without following symlinks;
reject traversal and inconclusive checks. Check the exact direct child filename:
`requirements.md`, `project-requirements.md`, or `requirements-questions.md`.
Require a singly linked regular file, except that confirmed `ENOENT` for the last
two leaves under the verified directory permits creation. In particular, check
`project-requirements.md` this way before reading its entries or concluding it
is absent. Apply the no-follow check before reading optional question records
too. Do not equate a dangling link or a failed read with absence. Name
unsafe destinations and the reason as blockers, not as edits to perform.

For each choice that only a human can settle, including an ungranted policy
exception, record or reuse an entry in `requirements-questions.md`. Read the
entire verified file before deciding whether an entry already asks for the same
human decision. Follow advancing pagination as for `requirements.md`; omitted
text or a failed read blocks the save. Reuse the existing entry even if its
wording differs. Preserve existing text, answers and checkboxes. Append each
new entry in this form, with its answer blank:

```text
- [ ] REQUIREMENTS_QUESTION: <question>
  Answer:
```

Only the human answers or checks an entry. Repeat the no-follow check immediately
before a save. Create only after confirmed leaf absence; otherwise append to
verified contents with edit, preserving prior bytes. If the file changes since
the initial check, stop instead of overwriting it. For a refused or failed save,
report the unsaved question, task path, destination and reason as a blocker.
Report every outstanding human choice as blocking feedback, whether saved or
not. Never present it as a correctable finding.

For each correctable finding, identify the affected requirement, cite the record
(path and relevant decision or answer), and explain what it settles. Report any
blocker or outstanding choice before the status line. End with exactly one of the
following lines, at column zero, with one ASCII space after the colon and no
other whitespace or text on that line:

Commit

- `PASS_STATUS: REVIEW_COMPLETE` only for a complete review with no findings.
- `PASS_STATUS: ACTIONABLE_FEEDBACK` for findings or any failure that prevents
  completion. The question gate, not this reviewer, will classify blockers.
