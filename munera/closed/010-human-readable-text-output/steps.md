# Steps: Human-readable text output format

## Slice 1: revision identity in the structured result

- [x] Confirm `java.text.Collator` works under Babashka (`bb -e` check);
      record result/blocker in implementation.md (D9 risks note) —
      **fails**: class stripped from the native-image bb; see
      implementation.md blocker below
- [x] Extend `git/resolve-pair` with verbatim per-side input tokens
      `:ref-a` / `:ref-b` alongside `:sha-a` / `:sha-b` (D2a, PD-01);
      update doc string; add test incl. raw-SHA input recorded verbatim
      (TD-10)
- [x] Add `:revisions {:before {:sha :ref} :after {:sha :ref}}` to the
      `diff-revision-range` success map at the D2a assembly point, from
      `resolved` in scope; `:error` results unchanged; update doc string
- [x] Test: `:revisions` shape and verbatim refs on success for ref and
      raw-SHA inputs (AC1 additive-key check); re-point existing pins
      on today's success-map shape (e.g. empty-range `{:files []}`) to
      the additive key — suite green post-update (AC1/AC8)

## Slice 2: open status vocabulary in the entry parser

- [x] Change `parse-name-status`'s unknown-letter branch to carry
      through `{:status :unknown :raw-status <token> :path ...}` with
      `:from`/`:to` for two-path records; keep existing error cases
      (D5, PD-02); sweep doc strings for stale "unknown errors" wording
- [x] Tests on synthetic diff-tree output: unknown letter parses
      without error; two-token record carries both paths; malformed
      rename and empty-status-token records still error (R8/AC9).
      Re-point the two existing pins that assert unknown statuses
      error (`parse-name-status-*-gives-error`) to carry-through
      assertions per AC9 — suite green post-update

## Slice 3: the text renderer

- [x] Create `structdelta.text` with public `render-result` /
      `render-entry`, private D8 marker table; total function — never
      throws on its argument map (AC7, TD-11)
- [x] Header rule: short-SHA = first 8 chars of `:sha`; missing or
      partial `:revisions` → `(no revision identity)` placeholder per
      slot (D4/TD-11); pin in fixtures
- [x] Code section: group headers incl. `(unknown ns)`,
      `[ns analysis incomplete]`, `<from> → <to>` renamed-file header
      (Q13); `+`/`-` lines, added-before-removed per file, named vs
      unnamed shape (Q6), old-labelled removal ranges from PD-04
      `:location`, `lines n` / `lines n–m` ranges; per-file
      `:diff {:error msg}` → `! error:` marker (D7)
- [x] Other-changes section: extension groups, `(no extension)` group
      first; M/A/D lines with old/new-labelled ranges; rename renders
      `R <from> → <to>` with no range text (Q14); mode-only/empty
      explicit marker; `:lines {:error msg}` marker; unknown status
      `? [status X]`; copy-style two-path unknowns `? [status C100]
      from → to` (D5/D6/D8)
- [x] Ordering: plain `(compare a b)` on group labels with file-path
      tiebreak, code section first; double render byte-identical (D9,
      AC6) — **unblocked 2026-12-16**: human decided simple alphabetical
      (plain codepoint compare); Q9/Q10 and design D9 amended

## Slice 4: CLI format selection and integration coverage

- [x] `org.babashka/cli` wiring in `structdelta.cli`: add
      `org.babashka/cli {:mvn/version "0.12.92"}` to `deps.edn` (built
      into bb); one spec key for `-f` / `--format <v>` / `--format=text`,
      exactly two remaining positionals; format validated before repo
      discovery; help from cli's built-in support (D3) — single
      `parse-opts` call, `:restrict true`, no hand-written flag layers
      (TD-13); unknown-format message via the spec's `:validate`/`:ex-msg`
- [x] Help semantics: `-h`/`--help` prints usage and exits 0 only when
      the rest of the invocation validates; malformed + help → error,
      exit 1 (TD-08); unknown format → one stderr line, exit 1 — usage
      rendered by `cli/format-command-help` from the spec `:desc`s;
      task 008's option-looking-revision test re-pointed per TD-13
- [x] Wire dispatch: absent flag → today's EDN output (plus additive
      `:revisions`), `-f text` → `(text/render-result result)`; keep
      `run` never-throws (AC1, AC2/AC5)
- [x] Integration fixture per test outline (two extensions, mode-only
      change, deletion, rename, renamed Clojure file, named/unnamed
      forms, one removal); assert text sections and EDN `:revisions`
      (AC3/AC4) — full-body pin in cli_test plus the EDN identity pin;
      required a TD-14 fix so prefix-wrapped unnamed forms report their
      real type (`'[0]` → `:vector`, not `:unknown-head`)

## Slice 5: doc sweep and final verification

- [x] Sweep README usage and CLI doc strings for `--format`/`-f`,
      `--help`, both output formats; remove stale wording — README
      Approach/Maturity/Usage updated (format flag, help semantics,
      text format description, `:revisions`, open status vocabulary);
      docs/architecture.md EDN bullet amended; CLI/core doc strings
      already current from slices 1/3
- [x] Final suite green under `clj -M:test` and `bb test`; record counts
      in implementation.md — 181 tests, 822 assertions, 0 failures/
      errors on both runtimes; cljfmt clean

## Implementation review corrections (one batch)

- [x] RT-IMPL-01 + task-test-review-1 + CS-A1 + TS-ADVISORY-01
      (Material): CLI format-failure/positive pins — invalid-format
      cases per spelling (`--format xml`, `--format=xml`, `-f xml`) in
      both positions via `assert-cli-failure!` ("unknown format"), plus
      leading and trailing `=`-form text successes reusing the
      text-report fixture; verified failing under a broken
      `valid-formats`; suite green — done
- [x] CS-A2 (Advisory): non-map elements of `:files` render one
      explicit marker line each (`? [entry data unavailable]`) after
      both sections, never a silent drop; pinned in text_test with
      double-render determinism; pin fails under a plain `(filter
      map? …)` revert — done
- [x] TS-ADVISORY-02 (Advisory): grouping test now pins section
      membership too — txt→clj rename asserted under `code changes:`
      in `render-result`; added assertion fails when `clojure-entry?`
      reads `:path` instead of the newer-tree path — done
- [x] RTD-010-A1 (Advisory): docs/requirements.md functional scope and
      current scope note document the text format, flag selection and
      library renderer; consistent with README Usage — done
