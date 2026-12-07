# Implementation log

- ambiguity review added 2 new design steps (whitespace/comment filtering in top-level extraction; both-inputs-fail error behavior)
- resolved both design steps: Algorithm step 2 now filters whitespace/comment nodes (`node/whitespace?`/`node/comment?`) before `zip/of`; parse failures report one error, first-input-wins (`before` parsed first, short-circuit). Interface and D5 wording updated to match.
- ambiguity review: no new feedback; design consistent with frozen requirements (excess-occurrence choice is unobservable under structural equality; zip/of fallback already stated in D5)
