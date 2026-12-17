# Design: Human-readable text output format

## Summary

Three additions, all additive to the existing EDN contract:

1. **Revision identity in the structured result** —
   `diff-revision-range` adds `:revisions {:before {...} :after {...}}`,
   each holding `{:sha <full SHA> :ref <user input string>}` (D2).
   Both values are already available inside `diff-revision-range`; no
   new git calls.

2. **Open status vocabulary in the entry parser** —
   `parse-name-status` stops erroring on unknown diff-tree status
   letters and carries them through as
   `{:status :unknown :raw-status <letter> ...}` entries (D5), so
   every `:files` entry carries `:status` per R8/PR-01.

3. **A pure text renderer** — a new namespace `structdelta.text`
   exposing `(render-result result) -> string`, consuming only the
   in-memory result map (R5, R6). The CLI gains flag parsing
   (`--format text` / `-f text`, any position; `--help`; unknown format
   = one stderr line, exit 1) via `org.babashka/cli` — built into
   Babashka as of bb v1.62.0 and added to `deps.edn` for JVM runs —
   and selects between `pr-str` of the EDN form and
   `(text/render-result result)` (D3).

No existing behaviour changes apart from the accepted additive schema
keys. The renderer is a leaf: no git, no file reads, no evaluation.

## Concepts and ownership

### D1 — Module layout

- New public namespace `structdelta.text` with two public functions:
  `render-result` (full text string for a whole result map) and
  `render-entry` (one file entry's lines), the latter used by
  tests for fixture-level pinning. Everything else private.
- `structdelta.cli` delegates flag parsing to `org.babashka/cli`
  (D3) and gains only the format dispatch; `run` keeps its
  never-throws contract.
- `structdelta.core/diff-revision-range` gains only the `:revisions`
  key assembly (D2).

### D2 — Revision identity shape

Result top level gains, alongside `:files`:

```edn
:revisions {:before {:sha "abc..." :ref "abc1234..."}  ; input token
            :after  {:sha "def..." :ref "main~1"}}      ; verbatim, always
```

`:sha` is the resolved full commit SHA; `:ref` is the user-supplied
input string **verbatim in all cases** — including when the user typed
a raw SHA (review follow-up, resolves an earlier contradiction). The
design does not classify inputs as "SHA vs ref": that would need extra
git work or heuristics D2a deliberately avoids, and R7 accepts either
rule. `:ref` is nil only if no input string exists, which cannot occur
for a successful resolution — so on success both sides always carry a
non-nil `:ref`. Presentation policy (e.g. collapsing a `:ref` that
merely repeats the SHA) belongs to the renderer, not the data shape.
Recording both is free and keeps the header useful for humans without
re-running git. `:error` results are unchanged (no identity on
failure). `changed-files`/`changed-files-by-sha` are untouched — they
have no revision strings in their contracts and R7 scopes identity to
`diff-revision-range`.

### D2a — resolve-pair records the input ref (additive)

`git/resolve-pair` is extended so each side's map carries
`:ref <user-input-string>` alongside today's `:sha`. This is additive
to its contract; existing callers read only `:sha-a`/`:sha-b` and are
unaffected. Without it the renderer could not distinguish "user typed
a SHA" from "user typed a ref that happens to be one", which R7 leaves
open but D2 resolves in favour of carrying both faithfully.

**Assembly path (review follow-up).** `diff-revision-range` already
holds everything needed: its success branch has the full `resolved`
map from `resolve-pair` in scope, and the only place it builds a
success value is the map returned inside `with-two-checkouts`. The
design pins that location — the `:revisions` key is conj-ed onto that
returned map there, built directly from `resolved` (no new plumbing,
no extra git calls):

```edn
:revisions {:before {:sha (:sha-a resolved) :ref (:ref-a resolved)}
            :after  {:sha (:sha-b resolved) :ref (:ref-b resolved)}}
```

(Exact side-key names for the per-side `:ref` follow whatever shape
D2a lands; the assembly point and data source are fixed by this note.)

### D3 — CLI flag parsing (org.babashka/cli)

Flag parsing uses `org.babashka/cli {:mvn/version "0.12.92"}` (user
decision 2026-12-16). It is **built into Babashka** (no install needed
under bb — it has shipped in the bb binary since v1.62.0), so the
dependency line exists only for JVM runs:

- `deps.edn`: add `org.babashka/cli {:mvn/version "0.12.92"}`.
- The `bb diff` task's arg handling routes through `cli/parse-opts`
  (or `cli/*command-line-args*` coersion) rather than the hand-written
  loop; the earlier hand-rolled `split-args` design is superseded.

Semantics retained from the earlier draft, now expressed in cli terms:

- **Format spec**: one spec key for `--format`, accepting `-f`,
  `--format <v>` and `--format=<v>` in any position; remaining
  positional args must be exactly two (`<before> <after>`).
- **Help support is built in**: `-h`/`--help` printing of usage text is
  provided by `org.babashka/cli`; no hand-written usage listing or help
  branch. The printed usage comes from the task/doc strings supplied to
  the parser.
- **Unknown format value** → one stderr line, exit 1 (existing
  convention): validation of the format value happens before any git
  work and produces the same single-error-line failure as today. Note
  that `org.babashka/cli` reports parse problems its own way; the CLI
  layer maps any invalid invocation to the one-line error, preserving
  the never-throws / exit-1 contract.
- **Help exit status**: `-h`/`--help` prints usage and exits 0 **only
  when the invocation is otherwise well-formed**; combined with a
  malformed invocation it takes the error path (TD-08). Since cli owns
  help printing, this rule is realised by checking positional/format
  validity around the parse rather than by a hand-written flag loop.
- Absent flag → `edn`, byte-identical to today's output apart from the
  additive `:revisions` key (AC1 pins this).

Format selection and revision resolution stay separate concerns:
bad-format errors precede repository discovery so `-f text --help`
style mistakes surface fast.

### D4 — Text renderer structure

**Short-SHA rule (review follow-up).** `<short-sha>` in the header is
the first 8 characters of each endpoint's resolved full `:sha`, taken
from the `:revisions` map as rendered. Display abbreviation only: the
structured result keeps full SHAs, and the renderer never truncates
anything else. Fixed length (not git's variable "auto" abbreviation)
keeps output byte-stable for AC6. If both endpoints happen to share
the same 8-character prefix, each is still rendered in its own labelled
position (`<before-ref> (<sha>) .. <after-ref> (<sha>)`), so no
endpoint is mislabelled; the full SHA remains recoverable from the
structured result.

**Missing `:revisions` (review follow-up).** AC7 makes the revision
identity conditional ("when the result carries revision identity"),
so hand-built or foreign result maps may omit the key. `render-result`
stays total: it never errors and never throws on its argument map.
When `:revisions` is absent, the header line is replaced by a single
placeholder line in the same position:

```
structdelta: (no revision identity)
```

A missing key is rendered as an absence marker, consistent with R4's
no-silent-degradation and D8's never-guess rules: output shape changes
are always visible, never inferred. A partial `:revisions` (one side
present) follows the same rule per missing side — that endpoint's slot
renders `(no revision identity)` in place of `<ref> (<short-sha>)`.

`render-result` returns a single newline-joined string (no trailing
newline; the CLI's existing `println` supplies it):

```
structdelta: <before-ref> (<short-sha>) .. <after-ref> (<short-sha>)

code changes:

<group header>
  + defn foo    :defn   after lines 12–15
  - defbar      :defn-  old lines 30–44
...

other changes:

.txt:
  M README.md — new lines 3, 10–12
  D old.txt (old lines 1–8)
  R notes.md → readme.md
```

Grouping and ordering (all deterministic per run; plain alphabetical
order per Q9/Q10 as revised 2026-12-16):

- **Code section** first (when non-empty), then the other-changes
  section. Group headers of code groups sorted by `(compare a b)` on
  the header labels; same for extension groups. Plain codepoint
  compare is runtime-independent — identical ordering on the JVM and
  under GraalVM native-image Babashka (which strips `java.text.Collator`;
  see D9). No collation objects, no locale state involved.
- **Code group header**: `ns-name file-path`, where `ns-name` is the
  newer side's `:namespace`; when `:ns-analysis` is not `:plain` (i.e.
  `nil`, `:absent` or `:incomplete`) the header shows
  `(unknown ns) <file-path>`, with an ` [ns analysis incomplete]`
  suffix when the state is `:incomplete` — explicit, never dropped
  (R2, R4). Renamed Clojure files (entry has `:from`/`:to`) render the
  header as `<from> → <to>` under their namespace group (Q13); a
  renamed file whose old/new extensions fall in different categories
  cannot occur because category is decided by the new path (existing
  `clojure-file?` on `:to`), so exactly one section placement per
  entry.
- **Files with no diff entries** (`:diff` with empty `:added`/
  `:removed`, or per-file `:error`) still produce a header plus one
  explicit marker line — never an empty group (R4; see D7).

### D5 — Status handling (R8 / PR-01)

`parse-name-status` changes exactly one branch. For a status whose
first character is not in `status-kinds`:

```edn
{:status     :unknown
 :raw-status "X"          ; the full raw status token, e.g. "T" or "R99x"
 :path       <next-token>}   ; for copy/rename suffixes both paths are
                             ; carried: :from/:to when two tokens follow
```

The letter-keyed `status-kinds` map stays as the closed *known* set;
unknown is a distinct entry shape, additive to today's. Malformed
rename records and empty tokens remain errors exactly as today — only
the unknown-letter branch becomes carry-through. `run-git`'s output
trimming behaviour is unchanged.

Render rule for any status outside the known four (R4): one line with
marker `?` naming the raw value, e.g. `? [status T] path`. The marker
is greppable and never a guessed label.

**Two-path unknown entries — copy statuses (review follow-up, resolves
the risks note).** Git's copy statuses (`C100` etc.) carry two paths
and parse into the unknown shape above with `:from`/`:to`. They render
as the bare marker plus both paths and nothing else:

```
? [status C100] from → to
```

No similarity score, no range text, no rename-style framing — so Q14
holds (whole-new-file data is never presented as change information)
and R4's no-guess rule holds. The renderer never infers "this is a
copy"; the raw status token is all it shows. This replaces the earlier
"treat them like renames for path display" note, which conflicted with
Q14; the risks note below now points here instead of deciding anything.

### D6 — Non-code lines (R3)

Per entry, within its extension group (files without an extension form
the group `(no extension)`, sorted first within the extension-group
order — deterministic by construction; recorded as a design decision):

- `:added` / `:modified`: `M|A <path> — new lines <ranges>` where
  ranges come from `:new-start`/`:new-count` records (single line shows
  one number, multi-line span `n–m`; count omitted when 1).
- `:deleted`: `D <path> (old lines ...)` from `:old-start`/`:old-count`,
  explicitly labelled old (Q11).
- `:renamed`: `R <from> → <to>` with **no range text at all** (Q14) —
  the renderer simply does not look at a rename's `:lines`.
- Empty `:lines []` (mode-only / empty-file add or delete): explicit
  marker `— no changed lines (content identical)` so it cannot be
  mistaken for missing data.
- `:lines {:error msg}`: `! error: <msg>` marker, rendered from both
  shapes of `:lines` — the renderer never assumes a vector.

Extension grouping uses the existing `fs/extension` semantics; dotless
files (no extension) get `(no extension)` as above.

### D7 — Code-change lines (R2)

One line per entry in `:diff/:added` and `:diff/:removed`, rendered
first-added-then-removed per file so the added/removed category stays
visible via the leading marker (`+`/`-`) rather than relying on order.

Line format, all fields read from task 009 PD-04 entry keys:

- Named: `+ defn foo :defn after lines 12–15`
- Unnamed (Q6): `+ (:vector) after lines 40–45` — type plus range, no
  occurrence claim.
- Removed: same shape with `-` and the label **old**, e.g.
  `- defbar :defn old lines 30–44`, sourced from the entry's existing
  before-side `:location` (PD-04); no schema addition.
- Range rendering: single line shows `lines n`; multi-line spans show
  `lines n–m` from `:start-row`/`:end-row`. A range that itself spans
  an "old"/"new" boundary is impossible — each entry's location is on
  one side only.

Per-file `:diff {:error msg}` renders under the file header as
`! error: <msg>` (R4), never as "no changes".

### D8 — Uncertainty markers summary (R4)

One private marker table keeps the wording consistent and greppable:

| condition | marker |
|---|---|
| unknown ns (`:absent`) | header `(unknown ns)` |
| incomplete ns analysis | header suffix `[ns analysis incomplete]` |
| `:revisions` absent or side missing | header slot `(no revision identity)` |
| per-file `:error` (diff or lines) | `! error: <msg>` |
| `:lines {:error}` on non-code entry | `! error: <msg>` |
| unknown file status | `? [status X]` |
| copy status (two-path unknown) | `? [status C100] from → to` |
| mode-only / empty change | `— no changed lines (content identical)` |

No marker is ever silent: every condition produces a visible line or
header suffix.

### D9 — Determinism and purity

- Group order = sorted by plain `(compare a b)` on the group label,
  then by file path as tiebreak for stable output when two labels
  compare equal (deterministic; the tiebreak is a design decision).
  Ordering is pure codepoint comparison — no collation library, no
  locale state, identical result on JVM and GraalVM native-image
  Babashka. (Revised 2026-12-16 from a per-render `java.text.Collator`
  approach: slice recon found Collator stripped from the bb v1.13.231
  native image — direct interop fails at analysis and reflection finds
  an empty stub; classpath ICU4J fallbacks also fail in the native
  image. Q9/Q10 were revised accordingly.)
- No sorting of form entries — source order from the EDN result is
  preserved verbatim.
- `render-result` never inspects anything outside its argument map: no
  timestamps, no locale or other mutable state, no
  randomness. Double render ⇒ byte-identical (AC6).

## Test design (outline)

- **Unit, renderer (library seam, AC7):** hand-built result maps —
  named/unnamed forms, removals, renamed Clojure file header (Q13),
  unknown/incomplete ns, per-file errors, `{:error msg}` lines, unknown
  status entry, copy-status two-path entry (D5: marker + both paths, no
  range/similarity text), mode-only entry, rename with whole-new-file
  ranges (Q14: assert no range text on the line). Short-SHA rendering
  pinned at 8 characters from `:revisions`. Missing-identity fixtures
  (D4): map with no `:revisions` key → placeholder header
  `(no revision identity)`, rest of output unchanged; map with only one
  side present → that slot shows the placeholder, other side renders
  normally. Each condition from D8 gets a pin; double-render
  determinism asserted.
- **Unit, parser (R8/AC9):** synthetic diff-tree output with an
  unknown status letter parsed without error and carried through;
  existing malformed-record errors still hold.
- **CLI (AC2, AC5):** `--format text`/`-f text` in both positions,
  `--format=text`; unknown value → exit 1 + one stderr line; `--help`
  prints usage including format selection and exits 0 when otherwise
  well-formed, but exits 1 when combined with a malformed invocation
  (D3); default invocation still EDN with only additive `:revisions`
  key (AC1).
- **Integration (AC3, AC4):** the existing fixture infrastructure with
  a fixture covering two extensions, a mode-only change, a deletion,
  a rename, one renamed Clojure file, named and unnamed forms, one
  removal.

## Out of scope

- Cross-revision form matching (updated/renamed forms) — task 009
  follow-on work.
- Schema/version marker for the result — deferred per Q12/PR-02.
- Locale pinning or user-selectable collation — Q9/Q10 (revised
  2026-12-16) settle on plain codepoint order; there is no locale
  dependency to pin.

## Risks / notes

- ~~`java.text.Collator` availability under Babashka~~ **resolved by
  revision**: slice 1 recon confirmed Collator is stripped from the
  GraalVM native-image bb binary. Ordering now uses plain `compare`,
  which needs no verification beyond the suite (D9).
- Q14 interaction with the unknown-status shape: **resolved in D5/D8.**
  Git's copy statuses (C100 etc.) now carry through as unknown with both
  paths; they render as `? [status C100] from → to` — bare marker plus
  both paths, no similarity or range claims. The earlier "treat them like
  renames for path display" wording conflicted with Q14 and is withdrawn.