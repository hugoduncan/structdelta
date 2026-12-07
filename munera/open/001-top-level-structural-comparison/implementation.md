# Implementation log

- ambiguity review added 2 new design steps (whitespace/comment filtering in top-level extraction; both-inputs-fail error behavior)
- resolved both design steps: Algorithm step 2 now filters whitespace/comment nodes (`node/whitespace?`/`node/comment?`) before `zip/of`; parse failures report one error, first-input-wins (`before` parsed first, short-circuit). Interface and D5 wording updated to match.
- ambiguity review: no new feedback; design consistent with frozen requirements (excess-occurrence choice is unobservable under structural equality; zip/of fallback already stated in D5)
- plan review: plan/steps align with requirements and design; one gap added to design-steps.md — no test exercises reader-level constructs (tagged literals, reader conditionals), which are the requirements' main inherent risk and the concrete way to verify the "no evaluation" criterion. Add such a case during Slice 1 or Slice 2.
- resolved reader-constructs design step: added to plan.md Slice 2 edge cases and steps.md additional-criteria test. Demonstration of "no evaluation": comparison succeeds on source with `#foo {:x 1}` and `#?(:clj 1 :cljs 2)` while no user tag reader is registered — an evaluating pipeline would throw on the unknown tag; test asserts a success map, not an error.
