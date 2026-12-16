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
  occupies in the newer version;
- non-code changes grouped by file extension, alphabetical, with each
  line naming the file and its changed line ranges.

The text format is a choice alongside the existing EDN output. EDN
output must keep working exactly as it does today (default behaviour is
unchanged).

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
- Non-Clojure entries carry `:lines`: changed-range records
  `{:old-start :old-count :new-start :new-count}` from `git diff -U0`.
  Mode-only changes and empty-file adds report an empty vector.
- The CLI's failure convention (one error line to stderr, exit 1,
  never throws) applies unchanged to the new format.

## Requirements

### R1 — Output-format choice

The tool offers two output formats for the same analysis: `edn` and
`text`. EDN remains the default when no format is requested; existing
invocations are unaffected. The mechanism for selecting the format
(flag syntax, argument position) is a design decision, not required
here.

### R2 — Text rendering of code changes

For each changed Clojure file's `:diff`:

- Entries from `:added` and `:removed` are rendered one per line, in
  the deterministic source order the EDN result already guarantees.
- Each line carries, at minimum: the form name (or an explicit unnamed
  signal), the form type, and the line range of the form in the newer
  version, taken from `:location`. For a removed form there is no
  newer-version location; what a removed line shows for location is a
  design decision recorded by the task.
- Code changes are grouped under namespace header lines. Grouping
  derives from data already in the result; how the renderer maps files
  and entries onto namespaces (for example, whether it reuses
  `:before`/`:after` ns context or form-level information) is a design
  decision, provided the grouping is deterministic.
- The change category of each line (added vs removed) must be visible.

### R3 — Text rendering of non-code changes

Non-Clojure entries are grouped by file extension and groups sorted
alphabetically:

- Each line names the file and lists its changed line ranges, rendered
  from the `:lines` records in the newer-version numbering.
- Entries with no changed lines (mode-only change, empty-file add or
  delete) still appear; they are changes the user must see. How such a
  line reads is a design decision, provided it is explicit and not
  mistaken for "no data".
- Files without an extension form their own group; its placement in
  the sort order is a design decision that must be deterministic.

### R4 — Uncertainty and diagnostics are visible

Where the structured result reports uncertainty or failure, the text
output must surface it rather than drop it:

- `:error` results (range-level or per-file) render as an explicit,
  greppable line; the CLI error convention for top-level failures is
  unchanged.
- A file whose namespace context is `:absent` or `:incomplete`, and a
  Clojure file whose `:diff` carries `:error`, must not be rendered as
  if fully analysed. The exact wording is a design decision; the rule
  is: no silent degradation.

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
   prints one EDN form; a test pins unchanged behaviour. (R1)
2. With text format selected, output contains a namespace header and
   one line per added/removed form, each showing name (or unnamed
   signal), type, and the newer-version line range. A test pins this
   for a fixture diff with named and unnamed forms. (R2)
3. Non-code lines appear grouped by extension, groups alphabetical,
   each naming its file and changed line ranges; mode-only/empty
   changes still produce an explicit line. A test pins this for a
   fixture with at least two extensions and one mode-only change.
   (R3)
4. An unknown namespace state and a per-file error both render as
   visible markers, never silently omitted. Tests pin each. (R4)
5. Two renders of the same result map produce byte-identical text;
   tests assert determinism by double-render. (R5)
6. The renderer is callable from library code with a hand-built result
   map, no git repository required. (R5, R6)

## Review notes

Normal-operation coverage: R1–R3 cover the happy path for both file
kinds; R4 covers the adverse conditions present in today's schema
(unknown ns state, per-file error, range-level error via existing CLI
path). Lifecycle: none required — this is a pure rendering addition.
Failure tracing: R4 traces to docs/requirements.md "Isolation of
individual source analysis failures" and "Explicit representation of
uncertainty"; R5 traces to determinism and no-evaluation requirements;
R1's unchanged default traces to not breaking the existing EDN
contract.

Complexity causes: inherent — two file categories with different shape
of data, unnamed forms and unknown states that must still be legible.
Incidental — none identified if the renderer stays a pure function of
the result map; any git or filesystem access in the renderer would add
incidental complexity and violates R5/R6.

## Open questions for design (not scope-changing)

- Exact flag/argument mechanism for format selection.
- What a removed-form line shows for location (no newer version).
- Namespace grouping strategy and header wording.
- Wording for unnamed forms, mode-only changes, unknown ns state, and
  per-file errors.