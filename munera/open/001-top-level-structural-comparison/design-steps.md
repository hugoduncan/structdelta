# Design steps (review follow-ups)

- [x] Specify how top-level extraction filters whitespace and comment nodes from the parsed root, so R3 holds (D5 currently assumes conversion discards them, but raw top-level node sequences include them).
- [x] Define the error-map behavior when both input strings fail to parse: report one failure or both, and fix the wording for tests.