# Task decisions: task 010

Execution-internal decisions for this task only. Not promoted.

## TD-01: exact line wording is deferred to implementation/tests

Design fixes marker semantics and greppability (D8 table) but not the
final literal strings; exact wording will be pinned by tests during
implementation and adjusted in one place (the private marker table).

## TD-02: code lines ordered added-before-removed per file, plus +/-

Marker carries the category so order is presentational only; source
order within each of :added/:removed is preserved verbatim from the
result map.

## TD-03: CLI validates format before repository discovery

Bad-format errors precede `repo-root`/resolve work so argument mistakes
fail fast and never touch the filesystem beyond usage text.

## TD-04: no-extension group placement

`(no extension)` sorts first within the extension-group ordering. Chosen
for determinism; collation of a synthetic label is not locale-stable,
so a fixed position avoids machine-dependent order for this one group.
Still in force after the 2026-12-16 plain-compare revision (Q9/Q10): a
fixed first position remains deterministic and avoids the synthetic
label's leading `(` sorting unpredictably among codepoint labels.

## TD-05: :revisions assembled in diff-revision-range's success map

Review follow-up. `core/diff-revision-range` builds its only success
value inside the `with-two-checkouts` body; `:revisions` is conj-ed onto
that map there, sourced directly from the `resolved` pair already in
scope (D2a). No new plumbing, no extra git calls. Recorded in design.md
D2a.

## TD-06: copy statuses render as bare marker + both paths

Review follow-up. Unknown two-path entries (git copy statuses, C100)
render `? [status C100] from → to` — no similarity, no ranges, no
rename framing. Resolves the Q14 conflict; replaces the withdrawn
"treat like renames" risks note. Recorded in design.md D5/D8.

## TD-07: short-SHA pinned at first 8 characters

Review follow-up. Header `<short-sha>` = first 8 chars of each resolved
full `:sha` from `:revisions`. Fixed length chosen over git's variable
"auto" abbreviation for AC6 byte-stability; identical prefixes on both
endpoints cannot mislabel because each renders in its own labelled
position. Recorded in design.md D4.

## TD-08: --help exits 1 after a malformed invocation

Review follow-up. `-h`/`--help` returns 0 only when the invocation is
otherwise well-formed; combined with any validation failure it prints
the error and exits 1. Usage text is never a success path over an
error. Recorded in design.md D3.

## TD-09: public renderer name unified as render-result

Re-review follow-up. Summary and D9 previously said `render` while D1
pinned `render-result`/`render-entry`. Unified to `render-result`
(full map) / `render-entry` (one file) everywhere, per user decision.
Library seam R6 keeps the name stable. Recorded in design.md Summary/D9.

## TD-10: :ref carries the input token verbatim in all cases

Re-review follow-up. D2's earlier `:ref nil`-for-raw-SHA example
contradicted D2a's "record the user-input string" rule. Resolved per
user decision: `:ref` is the user-supplied token verbatim, always — no
SHA-vs-ref classification (which would need extra git work or
heuristics D2a avoids). On success both sides carry a non-nil `:ref`.
Any collapsing of a `:ref` equal to its SHA is renderer presentation
policy, not data shape. Recorded in design.md D2.

## TD-11: missing :revisions renders an explicit placeholder header

Third-round review follow-up. AC7 makes revision identity conditional,
so hand-built maps may omit `:revisions`; D4 previously assumed it was
always present. Resolved per user decision: `render-result` stays total
(never errors/throws on its argument map); a missing key replaces the
header line with `structdelta: (no revision identity)`, and a partial
`:revisions` applies the same placeholder per missing side/slot. Chosen
over silent skip (R4 no-silent-degradation) and over erroring (renderer
must be total; missing optional key is not corruption). Consistent with
TD-10's boundary: identity presentation lives in the renderer, data
contract keeps `:revisions` optional. Recorded in design.md D4/D8 and
the renderer test outline.

## TD-12: CLI flag parsing uses org.babashka/cli

User decision 2026-12-16. Replaces the hand-written `split-args` loop:
use `org.babashka/cli {:mvn/version "0.12.92"}`, which is built into
Babashka (no install under bb) and provides built-in help support, so
the usage listing and `-h`/`--help` handling come from the library. The
dep line exists only for JVM runs (`deps.edn`). CLI-level contract is
unchanged: exactly two positional revisions; unknown format → one
stderr line + exit 1; help exits 0 only on an otherwise well-formed
invocation (TD-08 still holds, realised around the parse); `run`
never throws. Recorded in design.md Summary/D1/D3 and plan/steps slice 4.

## TD-13: cli owns every flag token; option-looking revisions fail at the parse layer

Follow-up to TD-12, recorded 2026-12-16 during slice-4 completion.
The earlier WIP kept hand-written layers around `cli/parse-opts` (a
manual `-h`/`--help` token scan, a `--` stripper, and an `-f` →
`--format` rewrite) on the belief that cli could not resolve short
aliases or own help. Babashka 1.13's built-in cli does both:
`:alias :f` / `:alias :h` resolve natively, and a boolean `:help`
spec key with `:coerce :boolean` parses `-h`/`--help` in any position
without consuming the following revision tokens. All rewriting layers
are therefore removed; `cli/parse-opts` is the only parser, with
`:restrict true` so unknown flags become one-line parse errors.

Two contract consequences, both already implied by TD-12:

1. Unknown option-looking inputs (e.g. `--upload-pack=evil`) now fail
   at the parse layer ("Unknown option: ...") instead of reaching git
   and failing as "cannot resolve revision". Task 007's A3 shape
   (one stderr line, exit 1, empty stdout) is unchanged; only the
   rejecting layer moved. `--` still passes option-looking tokens
   through as plain positionals, so task 007's escape hatch survives.
2. `--help`/`-h` are real flags wherever they appear (TD-13 fixes the
   ambiguity TD-12 left open). Task 008's test that pinned `--help` in
   revision position as an unresolvable ref is re-pointed: unknown
   options fail at the parse layer, and `--help` selects help — exit 0
   with usage when the invocation is otherwise well-formed, error path
   per TD-08 otherwise.

Format validation moved into the spec's `:validate` with a custom
`:ex-msg`, so the R1 message and its precedence over git work are
unchanged. Usage text now comes from `cli/format-command-help` fed by
the same `:desc` strings (design D3: no hand-written usage listing).

## TD-14: prefix-operator node types follow the wrapped form

Found while building the slice-4 integration fixture: `describe-node`
reported every prefix-operator node (`'x`, `@x`, `` `x ``, `~x`,
`#=(...)` read-time eval — tags `:quote`/`:var`/`:deref`/`:unquote`/
`:unquote-splicing`/`:syntax-quote`/`:eval`) as `:unknown-head`, so a
quoted vector like the fixture's unnamed `'[0]` forms rendered in the
text report with no shape information at all. Chosen fix (this task,
renderer-adjacent): the reported type follows the wrapped operand —
nested sentinel shapes (`:vector`/`:map`/`:set`) get their own type;
everything list-like and any unenumerated shape keeps `:unknown-head`
(no recursion into head naming). Change detection is untouched:
converted values stay distinct, so quoted and bare forms never collide
(pinned by compare-prefix-node-types-follow-the-wrapped-form-
succeeds). Not promoted to project level as-is; the fixture surfaced
it, but it is a small presentation-truth fix consistent with task 009
TD-04's "explicit representation, never silent" rule. Task 010 scope:
the integration fixture (AC3/AC4) needs unnamed forms whose real shape
is visible in output.
