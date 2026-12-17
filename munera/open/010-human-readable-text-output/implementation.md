
- 2026-12-16: design review — added 4 follow-up design steps (design-steps.md):
  D2a ref-threading gap, copy-status vs Q14 display inconsistency,
  short-SHA abbreviation unspecified, --help exit status undecided.

- 2026-12-16: all 4 design-review findings resolved per user decisions —
  :revisions assembly pinned to diff-revision-range success map (TD-05),
  copy statuses render as bare `? [status X]` + both paths, no ranges
  (TD-06), short-SHA fixed at first 8 chars (TD-07), --help exits 1 after
  malformed invocation (TD-08). design.md updated (D2a/D3/D4/D5/D8, risks
  note, test outline); all design-steps checked off. Ready to re-review.

- 2026-12-16: second review round — 2 new findings (renderer name
  inconsistency, :ref raw-SHA contradiction). Both resolved per user
  decisions: unified to render-result/render-entry (TD-09), :ref carries
  the input token verbatim in all cases with no SHA-vs-ref
  classification (TD-10). design.md Summary/D2/D9 updated; both new
  design-steps checked off. Ready to re-review again.

- 2026-12-16: third review round — 1 new finding (renderer behaviour
  when `:revisions` is absent, an AC7/D4 contract mismatch at the R6
  seam). Resolved per user decision: total renderer with explicit
  placeholder header `(no revision identity)`, per-side for partial
  maps (TD-11). design.md D4/D8/test outline updated; step checked off.
  Ready to re-review again.

- 2026-12-16: fourth review round — 1 new finding: PD-01 in
  project-decisions.md still carried the discarded `:ref nil`-for-raw-SHA
  rule, contradicting D2/TD-10. Fixed by rewriting PD-01 to the verbatim
  rule with a revision note; swept all task artifacts for other stale
  occurrences — none remain. All design-steps now checked off. Ready to
  re-review again.

- 2026-12-16: re-review (requirements frozen, design + requirements
  consistency only) — added 2 new follow-up design steps: renderer
  function name inconsistent between Summary/D9 and D1; `:ref` shape for
  raw-SHA input contradicts itself between D2 example and D2a.

- 2026-12-16: third review round (requirements frozen) — 1 new finding
  added to design-steps.md: renderer behaviour when `:revisions` is
  absent from the result map is unspecified (AC7 implies optional; D4
  assumes present). No scope questions raised.

- 2026-12-16: ambiguity re-review (requirements frozen; design + decision
  records only) — added 1 new design step: PD-01 still carries the stale
  `:ref` nil-for-raw-SHA rule, contradicting D2/TD-10's verbatim-token
  rule. No scope questions raised; no other inconsistencies found
  (design-steps TD-05..TD-11 resolutions are consistent with design.md).

- 2026-12-16: slice 1 implemented — git/resolve-pair carries verbatim
  :ref-a/:ref-b; diff-revision-range success map gains additive
  :revisions {:before {:sha :ref} :after {...}} assembled from `resolved`
  at the D2a point; doc strings updated. Tests pin verbatim refs for
  ref-style and raw-SHA inputs, :revisions shape on success, no
  :revisions on :error. Existing success-map pins re-pointed per AC1/AC8:
  empty-range pin (core_test), top-level key set (cli_test user.dir test),
  broadened-form equality now on :files + resolved SHAs (:ref legitimately
  differs by input spelling, TD-10), CLI equivalence likewise. Suite green
  under bb test and clj -M:test.

- 2026-12-16: slice 2 implemented — parse-name-status unknown-letter
  branch carries through {:status :unknown :raw-status <token>} with
  :path or :from/:to (two-path); status-without-path remains an error;
  changed-files doc string swept of "unknown-status error" wording.
  Two former gives-error pins re-pointed to carry-through assertions per
  AC9, plus new no-path-boundary pin. Suite green under both runtimes
  (153 tests).

- 2026-12-16: slice 1 Collator recon — java.text.Collator is NOT usable
  under this Babashka. bb v1.13.231 is a GraalVM native image; the class
  exists (Class/forName resolves it) but is stripped to an empty stub:
  zero declared methods, and reflective getInstance() throws
  NoSuchMethodException. Direct interop (java.text.Collator/getInstance)
  fails at bb analysis time. Workarounds attempted and failed: ICU4J jars
  from ~/.m2 via babashka.classpath/add-classpath — the resource is
  visible but Class/forName cannot define it, and URLClassLoader
  construction hits MissingReflectionRegistrationError (native image).
  java.text.Normalizer and BreakIterator do work, so the strip is
  Collator-specific. Consequence: design D9's "java.text.Collator runs on
  the JVM and in bb via Java interop" premise is false for this runtime;
  slice 3's locale-collation ordering (Q9/Q10) needs a human decision
  (e.g. plain compare under bb, ICU4J dependency, or revised ordering).

<!-- IMPLEMENTATION_BLOCKER: START -->
- blocker: design D9's collation ordering depends on java.text.Collator, which is stripped from the GraalVM native-image Babashka binary (v1.13.231): direct interop fails at analysis and reflection finds an empty stub; ICU4J classpath fallbacks also fail in the native image. Slices 3-5 cannot proceed without changing the ordering mechanism, which contradicts frozen design Q9/Q10.
- required-human-action: decide the cross-runtime collation approach — e.g. add an ICU4J dependency available to both runtimes, use plain compare under bb with Collator on JVM only (accepting order divergence across runtimes), or revise Q9/Q10 to a runtime-independent deterministic ordering — then update design D9 and resume slice 3.
<!-- IMPLEMENTATION_BLOCKER: END -->

- resolution (2026-12-16, human decision): use simple alphabetical sort — plain codepoint `(compare a b)` on group labels, file-path tiebreak kept; no collation library, identical ordering on both runtimes. Q9/Q10 revised in requirements.md, design D9 and grouping section amended, plan slice 3 step 5 updated, steps.md ordering item unblocked (commit d01f504). Resume implementation from slice 3.

- 2026-12-16: slice 3 implemented — structdelta.text with public
  render-result/render-entry (TD-09 names) and the D8 marker table as
  one private map; total on its argument (pathless entries, foreign
  :diff/:lines shapes and non-map arguments all render markers, never
  throw — TD-11). Header short-SHA fixed at 8 chars with per-slot and
  whole-map absence placeholders (D4/TD-07/TD-11); code section
  renders named/unnamed forms (Q6), added-before-removed, old-labelled
  removal ranges (Q1), renamed-file `<from> → <to>` headers (Q13) and
  `(unknown ns)` / `[ns analysis incomplete]` markers read from the
  :after side; other-changes section renders M/A/D lines with
  old/new-labelled spans, rename paths-only (Q14), mode-only explicit
  marker, `:lines {:error}` error line, unknown/copy status markers
  (D5/D8); groups ordered by plain codepoint compare with file-path
  tiebreak (D9). 25 new unit tests in text_test pin every D8 condition,
  Q6/Q13/Q14 rulings, header shapes and double-render determinism.
  Suite green under bb test and clj -M:test (178 tests). Note: a
  keyword-as-cond-test truthiness bug found during development — the
  status dispatch now uses equality tests with an explanatory comment.

- 2026-12-16: slice 4 CLI wiring completed (replacing the broken WIP
  in f3f03d9). The WIP wrapped `cli/parse-opts` in hand-written layers
  (help-token scan, `--` stripper, `-f` rewrite) that crashed with an
  ArityException under bb whenever the namespace was loaded via the
  test runner — every CLI invocation failed. Rewrote to a single
  `cli/parse-opts` call: spec keys `:format` (`:alias :f`,
  `:coerce :string`, `:validate` against `#{edn text}` with the R1
  `:ex-msg`) and `:help` (`:alias :h`, `:coerce :boolean`);
  `:restrict true` makes unknown flags one-line parse errors;
  positionals come from `(meta result) [:org.babashka/cli :args]`.
  Usage text rendered by `cli/format-command-help` from the spec
  `:desc`s — no hand-written listing. TD-08 preserved by checking the
  positional count before the help branch. Re-pointed task 008's
  `failure-option-looking-revision` test per TD-13 (unknown options
  fail at the parse layer; `--help` is a real flag). Suite green under
  both runtimes: 178 tests, 808 assertions, 0 failures/errors
  (`bb test` and `clj -M:test`). Remaining slice-4 work: the text
  integration fixture test (AC3/AC4) — `create-text-report-fixture!`
  exists but no test consumes it yet.

- 2026-12-16: slice 4 completed — the text integration fixture test
  (AC3/AC4) lands in cli_test as a full-body rendering pin over
  create-text-report-fixture! (header with verbatim refs + 8-char
  short SHAs; code section incl. `(unknown ns)` groups, named and
  unnamed forms, old-labelled removal, renamed-Clojure header with no
  form changes; other-changes extension groups with mode-only,
  deletion, rename-with-edit paths-only, and added-file lines), plus an
  EDN-run pin on the additive `:revisions` shape. Fixture build exposed
  a core-reporting gap: prefix-operator nodes (`'[0]`, `@x`) were all
  typed :unknown-head, hiding the wrapped shape in text output; fixed
  per TD-14 (type follows the wrapped form; change detection untouched,
  no value collisions) with a dedicated core_test pin. Suite green
  under bb test and clj -M:test: 181 tests, 822 assertions, 0 failures/
  errors; cljfmt clean. Remaining slice-5 work: README/doc-string sweep
  and final verification record.

- 2026-12-16: slice 5 completed — README Approach/Maturity/Usage now
  document `--format`/`-f`, both formats, help semantics, the additive
  `:revisions` key, open status vocabulary, and the library seam
  (structdelta.text/render-result); docs/architecture.md's EDN-representation
  bullet amended to name the text format. No stale "unknown status is an
  error" wording remains in README/src/docs. Final verification: suite
  green under clj -M:test and bb test — 181 tests, 822 assertions, 0
  failures, 0 errors; cljfmt check clean. All steps.md items done.

- 2026-12-16: implementation-review corrections batch (4 authorised IDs).
  RT-IMPL-01/task-test-review-1/CS-A1/TS-ADVISORY-01 (Material, merged):
  two new cli_test pins — invalid format per spelling and position via
  assert-cli-failure!, and text-success spellings in leading/trailing
  positions; each verified to fail under a broken valid-formats set.
  CS-A2: render-result now emits `? [entry data unavailable]` markers for
  non-map :files elements after both sections (D8 no-silent); unit pin
  fails under plain (filter map? …). TS-ADVISORY-02: grouping test pins
  txt→clj rename under `code changes:`; new assertion fails when
  clojure-entry? reads :path. RTD-010-A1: docs/requirements.md scope and
  current-scope note document text output and flag selection (no new
  obligations). Excluded from the batch: RTD-010-M1, TS-MECHANICAL-03,
  un-IDed mechanical notes (mechanical never authorises work); CS-A3
  (Advisory) blocked on a human design decision — text is a pure leaf
  per PD-03/R5/D6, so a shared entry predicate changes the pinned
  dependency structure. Suite green under clj -M:test and bb test: 184
  tests, 865 assertions, 0 failures, 0 errors; cljfmt clean.
