# Design steps — follow-ups from ambiguity review (2026-12-17)

- [x] Fix D1 wording: `label-occurrences` keeps named entries too
  (attaching `:occurrence nil`), so the parenthetical "labelled lists
  only carry unnamed entries" is inaccurate. Clarify that pairing
  operates on the description maps regardless of occurrence labelling,
  and excludes on `name` nil per D1 itself.
- [x] Extend the documentation changes beyond docs/architecture.md:
  update the `compare-top-level-forms` docstring and the public-API
  summary in core.clj to describe the new `:updated` key, its always-
  present/empty-vector convention, and the unified entry shape (D3),
  so the code's stated contract does not contradict R3/D2.