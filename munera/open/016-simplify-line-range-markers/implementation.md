# Implementation log: 016 simplify line-range markers

- Requirements/design ambiguity review: no actionable feedback. Design aligns cleanly with all requirements; scope boundary is correct.
## Assessment corrections pass (post-review)

- Applied Groups A/B/C from the merged assessment of the five review reports. Group A: renamed `render-entry-removed-lines-labelled-old-succeeds` → `render-entry-removed-lines-show-bare-range-succeeds`, `...modified-line-shows-new-labelled-ranges...` → `...shows-new-ranges...`, `...deleted-line-shows-old-labelled-ranges...` → `...shows-old-ranges...`; updated four stale comments (lines ~113, 125, 264, 273 old numbering). Group B: `other-status-line` docstring now documents bare ranges, no em-dash. Group C: added one-sided degrade fixtures under "a one-sided location degrades to the endpoint that is present" — both `:start-row`-only and `:end-row`-only render `"  + foo :defn 7"` (R4/D20).
- Verification: 229 tests / 1020 assertions, 0 failures / 0 errors under both runners; greps for `labelled old` and `— ranges` clean. No exclusions, no new decisions required.
