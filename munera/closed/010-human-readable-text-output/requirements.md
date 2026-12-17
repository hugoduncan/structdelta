# Requirements: Human-readable text output format

## Purpose

structdelta currently prints its `diff-revision-range` result as one
EDN form. EDN is machine-readable and composable, but it is hard for a
human to scan: which forms changed, in which namespace, and where they
are located.

As a user reading the output of `bb diff <before> <after>`, I need a
plain-text rendering of the same result that I can read quickly:

- code changes grouped by namespace, with one line per changed
  top-level form;
- each form line names the form, its type, and the line range it
  occupies, labelled as newer-version for added forms and old-version
  for removed forms (Q1, R2);
- non-code changes grouped by file extension, alphabetical, with each
  line naming the file and its changed line ranges.

The text format is a choice alongside the existing EDN output. EDN
output must keep working exactly as it does today (default behaviour is
unchanged).

This task also adds revision identity to the structured result: the
text report names the two revisions it diffs, and that information must
exist in the data before rendering can use it (R7).

## Context and project constraints

- docs/requirements.md requires "Versioned EDN output containing
  revision identities, structural changes, source locations,
  diagnostics and uncertainties" — this task adds an alternative human
  rendering; the EDN requirement stands untouched.
- Project quality requirements that constrain the text format:
  deterministic results; explicit representation of uncertainty and
  incomplete analysis (a text line must not silently pretend more or
  less than it knows); no loading or evaluation of analysed code;
  compatibility with both Clojure and Babashka.
- Task 009 delivered form identity: every `:added`/`:removed` entry in
  the `:diff` of a Clojure file carries always-present keys `:name`,
  `:type`, `:doc`, `:location`, `:occurrence`. The text renderer reads
  these fields; it must not re-derive any of them, and must not change
  the EDN schema.
- The per-side namespace context (`:before`/`:after`) is already in the
  result with `:namespace` (string or nil) and `:ns-analysis`
  (`:plain`, `:absent`, or `:incomplete`).
- Non-Clojure entries carry `:lines`: either a vector of changed-range
  records `{:old-start :old-count :new-start :new-count}` from
  `git diff -U0`, or `{:error msg}` when the diff cannot yield ranges
  (task 006 D10, refined by D20/D22 — for example binary changes).
  Mode-only changes and empty-file adds/deletes report an empty vector.
- The CLI's failure convention (one error line to stderr, exit 1,
  never throws) applies unchanged to the new format.

## Requirements

### Human rulings recorded (2026-12-16)

The following were asked of the human owner and answered; they are
binding for design:

- Q7 (a) [requirements review, requirements-questions.md]: extend the
  file-entry contract so every entry carries `:status`, including
  renames — an additive schema change to `changed-files`/
  `diff-revision-range`. Unknown or future status values get a defined
  text rendering rule under R4's no-silent-degradation rule. See R3,
  R8.
- Q8: the correct recording date for the rulings in this section is
  2026-12-16; earlier 2026-12-17 entries were a mistake and are
  corrected here and in requirements-questions.md.
- Q9 [revised 2026-12-16, after implementation blocker]: extension-group
  sort order uses simple alphabetical order — plain codepoint compare of
  the group labels (`compare`), not locale collation. The original
  ruling ("current locale's collation order") is withdrawn: `java.text.Collator`
  is unavailable under GraalVM native-image Babashka, and a runtime-
  independent ordering keeps output identical on both runtimes.
- Q10 [revised 2026-12-16, same reason]: code-change group headers are
  sorted (not first-appearance), using the same plain codepoint compare.
- Q11: deleted-file lines show old-side ranges, read from the existing
  `:old-start`/`:old-count` fields of the `:lines` records, clearly
  labelled as old — consistent with Q1's treatment of removed forms.
- Q12 [requirements review, requirements-questions.md]: the un-versioned
  status quo is accepted as-is. This task does not add a schema/version
  key to the result; R-06 stays partially met after this task (revision
  identities delivered by R7; the version marker remains deferred to a
  separate future task, as task 009 already scoped it). No requirement
  here may cite a version marker as satisfied.
- Q13 [requirements review, requirements-questions.md]: a renamed
  Clojure file's "ns-name file-path" group header shows both old and
  new paths (`:from` → `:to`), matching R3's rename treatment for
  non-code files. No acceptance criterion may skip a renamed Clojure
  file.
- Q14 [requirements review, requirements-questions.md]: renamed
  non-Clojure lines show only `:from`/`:to` with no range claim. The
  whole-new-file ranges that task 006 D11 produces for renames are not
  rendered as changed-line data; a similarity-100 rename must not print
  a whole-file "changed" range. This keeps reports aligned with
  project requirement Q-02 (reported changes reflect real structural
  differences). The underlying `:lines` data is unchanged — this is a
  rendering rule only.

  Note on Q9/Q10: plain codepoint compare makes group order fully
  deterministic — identical per run, across machines, and across the
  JVM and Babashka runtimes. Per-run determinism (R5, byte-identical
  double-render) is a strict subset of this guarantee.

- Q1 (a): removed-form lines show the old-version line range, clearly
  labelled as old. The comparison result already carries the needed
  old-side position: removed entries hold before-side `:location`
  under task 009 PD-04 (see R2).
- Q2: code changes are grouped by namespace and file, with a
  "ns-name file-path" header per group. Files with unknown ns context
  get an explicit unknown marker in place of the ns name.
- Q3 (a): non-code lines carry a status marker plus changed line ranges
  where ranges exist. The structured data already carries `:status`
  (`:added`, `:modified`, `:deleted`, `:renamed`) for every entry;
  renames are rendered with their own marker, not folded into another.
- Q4 (a): the task adds revision identity to the structured result of
  `diff-revision-range`; the text report shows both revisions in a
  header (see R7). This scope increase is accepted knowingly.
- Q5 (a): format selection is a flag, `--format text` or `-f text`,
  accepted in any argument position. Updating the usage message and
  adding `--help` are in scope.
- Q6 (b): unnamed forms render as type plus line range only (for
  example `(:vector lines 40–45)`); no occurrence claim, matching the
  weak-occurrence ruling of task 009.

### R1 — Output-format choice

The tool offers two output formats for the same analysis: `edn` and
`text`. EDN remains the default when no format is requested; existing
invocations are unaffected. Selection is via a flag (`--format text`
or `-f text`) accepted in any argument position (Q5). The usage message
lists both formats, and `--help` prints the usage including format
selection. A malformed or unknown format value fails with one error
line to stderr and exit 1, per the existing CLI convention.

### R2 — Text rendering of code changes

For each changed Clojure file's `:diff`:

- Entries from `:added` and `:removed` are rendered one per line, in
  the deterministic source order the EDN result already guarantees.
- Each line carries: the form name (or an unnamed signal — type plus
  line range only, Q6), the form type, and a line range. Added forms
  show their range in the newer version from `:location`. Removed forms
  show the old-version range, clearly labelled as old (Q1). No schema
  addition is needed for this: task 009 PD-04 pins `:location` as
  always present on every `:added`/`:removed` entry, and removed
  entries already carry the before-side position
  (`compare-top-level-forms` pairs each `:removed` entry with the
  description from the before parse). How the renderer labels or groups
  that range (for example multi-line spans beyond start/end row) is a
  design decision.
- Code changes are grouped under "ns-name file-path" headers: one group
  per namespace/file pair (Q2). Group headers are sorted in simple
  alphabetical order — plain codepoint compare of the header labels
  (Q10). A renamed Clojure file's
  header shows both old and new paths (Q13). A file whose ns context is
  unknown (`:absent`/`:incomplete`) still renders, with an explicit
  unknown marker in the ns position of its header — never dropped,
  never silently attributed.
- The change category of each line (added vs removed) must be visible.

### R3 — Text rendering of non-code changes

Non-Clojure entries are grouped by file extension and groups sorted
in simple alphabetical order — plain codepoint compare of the group
labels (Q9):

- Each line names the file, carries a status marker (`:added`,
  `:modified`, `:deleted`, `:renamed` — from the entry's existing
  `:status`; renames keep their own marker), and lists its changed line
  ranges where ranges exist, rendered from the `:lines` records in the
  newer-version numbering. Deleted files show old-side ranges read from
  the existing `:old-start`/`:old-count` fields, clearly labelled as
  old (Q11); no ranges are invented. Renamed files show only their
  `:from`/`:to` paths with no range claim (Q14): the whole-new-file
  ranges in their `:lines` records (task 006 D11) are not rendered as
  changed-line data.
- Per Q7 (R8): every file entry carries `:status` as part of the entry
  contract, renames included. Rename entries keep their existing
  `:from`/`:to`/`:similarity` fields; a rename line names both paths so
  the old and new names are visible. The contract extension is
  additive: it may widen what statuses exist (see R8), not reshape what
  today's entries carry.
- Entries with no changed lines (mode-only change, empty-file add or
  delete) still appear; they are changes the user must see. How such a
  line reads is a design decision, provided it is explicit and not
  mistaken for "no data".
- Files without an extension form their own group; its placement in
  the sort order is a design decision that must be deterministic.
- An entry whose `:lines` carries `{:error msg}` instead of range
  records (task 006 D10, refined by D20/D22 — for example a binary
  change) still appears, with an explicit no-ranges/error marker per
  R4; the line must not be mistaken for "no changed lines".

### R7 — Revision identity in the structured result

`diff-revision-range` gains revision identity: the result names both
revisions (the resolved endpoint identities, whose exact representation
— SHA, input ref, or both — is a design decision). The text report
opens with a header naming the two revisions. The addition is
additive to the existing EDN contract: consumers that read `:files`
keep working; tests pinning today's shape are updated to the additive
change, and this schema growth is recorded as an accepted decision
(Q4).

### R4 — Uncertainty and diagnostics are visible

Where the structured result reports uncertainty or failure, the text
output must surface it rather than drop it:

- `:error` results (range-level or per-file) render as an explicit,
  greppable line; the CLI error convention for top-level failures is
  unchanged. This includes a non-Clojure entry whose `:lines` holds
  `{:error msg}` instead of range records (task 006 D10/D20/D22 —
  for example binary changes): the renderer must handle both shapes of
  `:lines`, never assume a vector only, and must render the error as
  an explicit marker per no-silent-degradation.
- A file whose namespace context is `:absent` or `:incomplete`, and a
  Clojure file whose `:diff` carries `:error`, must not be rendered as
  if fully analysed. The exact wording is a design decision; the rule
  is: no silent degradation.
- An entry whose `:status` is outside the known set (for example a
  future status letter for symlinks or submodules) renders with an
  explicit unknown-status marker naming the raw status, never a guessed
  label and never silently dropped (Q7).

### R8 — File-entry contract: every entry carries :status

The file-entry contract is extended so every `:files` entry carries
`:status`, renames included (Q7). Today's rename entries already carry
`:status :renamed`; the work is to make the contract explicit and to
handle status values the current parser does not know instead of
failing on them:

- The entry parser must accept status values beyond today's known set
  rather than erroring, carrying them through so renderers can apply
  the unknown-status rule (R4). This supersedes task 005 PD-02's
  candidate convention ("Closed status keyword vocabulary with
  unknown-is-error rule"), which remains a candidate only: under the
  granted Q7(a) ruling (2026-12-16) this task's contract binds, and no
  other record contradicts it. The supersession is recorded at project
  level in project-requirements.md (PR-01), with the accepted additive
  schema changes; R8 also records PR-02, the Q12-accepted position that
  revision identity lands without an R-06 version marker.
- The exact shape of carried unknown statuses is a design decision; it
  must preserve the raw information and be additive to the existing
  entry schema.
- Consumers of `changed-files`/`diff-revision-range` see only additive
  changes; tests pinning today's shapes are updated to the additive
  change, recorded as an accepted decision.

### R5 — Compatibility and purity

The text renderer consumes only the in-memory result map; it performs
no git calls, no file reads, and no evaluation of analysed code. It
works under both Clojure (`clj -M`) and Babashka. Output is fully
deterministic: same input map, byte-identical text.

### R6 — Library seam

The renderer is a library function taking the structured result (and
producing text), not something baked into `run`. The CLI selects
between formats by calling one of the two renderings. This keeps both
formats independently testable.

## Failure semantics

- Rendering never fails for a well-formed result map; it produces
  text, possibly with explicit unknown/unnamed markers (R4).
- A per-file `:error` inside the result is data to render, not an
  exception to raise (existing convention, R4).
- The renderer does not add new failure modes to the CLI contract.

## Inputs and outputs

Input: one `diff-revision-range` result map — type as per the existing
schema, cardinality one, arbitrary depth of nested entries; all fields
already computed. Output: one string (or byte stream) of lines —
cardinality one, unbounded length, streaming over files is acceptable
but not required. All collections in the input are realised in full
before rendering (the result map is already fully realised).

## Acceptance criteria

1. `bb diff <before> <after>` (or equivalent default invocation) still
   prints one EDN form; a test pins unchanged behaviour apart from the
   accepted additive revision-identity keys (R7). (R1, R7)
2. `--format text` / `-f text`, in any argument position, selects the
   text format; an unknown or malformed format value exits 1 with one
   error line. The usage message lists both formats; `--help` prints it
   including format selection. (R1)
3. With text format selected, code changes appear under "ns-name
   file-path" headers sorted in simple alphabetical order (plain
   codepoint compare), with one line
   per added/removed form showing name (or type-plus-range for unnamed
   forms), type, and a labelled line range — newer version for added,
   old version for removed. A test pins this for a fixture diff with
   named and unnamed forms, at least one removal, and one renamed
   Clojure file whose header shows both old and new paths (Q13). (R2)
4. Non-code lines appear grouped by extension, groups in simple
   alphabetical order (plain codepoint compare), each naming its file with a status
   marker and its changed line ranges where they exist; deleted files
   show old-side ranges labelled as old; renamed files show only their
   `:from`/`:to` paths with no range claim even when their `:lines`
   records hold whole-new-file ranges (Q14); mode-only/empty changes
   still produce an explicit line. A test pins this for a fixture with
   at least two extensions, one mode-only change, one deletion, and one
   rename whose line carries no range. (R3)
5. An unknown namespace state, a per-file error, a non-Clojure entry
   whose `:lines` is `{:error msg}` (binary or forced-error fixture),
   and an unknown entry status all render as visible markers, never
   silently omitted or guessed. Tests pin each; the unknown-status test
   feeds an entry with a status outside the known set through the
   parser without error. (R4, R8)
6. Two renders of the same result map produce byte-identical text;
   tests assert determinism by double-render. (R5)
7. The renderer is callable from library code with a hand-built result
   map, no git repository required, and prints both revisions in its
   header when the result carries revision identity. (R5, R6, R7)
8. `diff-revision-range` results carry revision identity for both
   endpoints; existing tests pass with only additive schema changes.
   (R7)
9. Every file entry produced by `changed-files` carries `:status`; the
   parser accepts unknown status values without error and preserves
   them for rendering. Tests pin the contract and the unknown-status
   passthrough. (R8)

## Review notes

Normal-operation coverage: R1–R3 cover the happy path for both file
kinds; R4 covers the adverse conditions present in today's schema
(unknown ns state, per-file error, range-level error via existing CLI
path) plus unknown entry statuses; R7 covers the accepted revision
identity schema growth; R8 covers the accepted entry-contract
extension. Lifecycle: none required — this is a rendering addition plus
additive schema changes.
Failure tracing: R4 traces to docs/requirements.md "Isolation of
individual source analysis failures" and "Explicit representation of
uncertainty"; R5 traces to determinism and no-evaluation requirements;
R1's unchanged default traces to not breaking the existing EDN
contract; R7 traces to "Versioned EDN output containing revision
identities"; R8 traces to "Extensibility to additional source languages
and structural entity types" and to explicit uncertainty handling.

Complexity causes: inherent — two file categories with different shape
of data, unnamed forms and unknown states that must still be legible.
Incidental — none identified if the renderer stays a pure function of
the result map; any git or filesystem access in the renderer would add
incidental complexity and violates R5/R6. The Q1 ruling adds inherent
complexity in labelling only: removed entries already carry before-side
`:location` (task 009 PD-04; see R2), and the renderer must present it
as clearly labelled old-version ranges. Q7 adds scope beyond rendering:
an entry-contract extension in `changed-files`, though it is additive
and small.

## Open questions for design (not scope-changing)

- Header wording for each line kind, group headers, and markers for
  unnamed forms, mode-only changes, unknown ns state, renamed files,
  and per-file errors.
- Exact schema shape of the revision-identity addition (SHA, input
  ref, or both; key names).
- How old-side locations for removed entries are rendered (labeling
  and any multi-line span presentation under R2/Q1); the positions
  themselves are already in each removed entry's `:location` (task 009
  PD-04), so no schema addition is needed.
- Shape of unknown-status carry-through in the entry contract (R8):
  what a parsed-but-unknown entry looks like in EDN.