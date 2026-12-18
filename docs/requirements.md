# Requirements

This document records the requirements for structdelta. It is kept
separate from architectural decisions, which are recorded in
[architecture.md](architecture.md).

## Functional scope

The eventual tool must support:

- Comparison of two Git revisions.
- Comparison of a revision with the working tree.
- Analysis of `.clj`, `.cljs` and `.cljc` files.
- Identification of added, removed, updated and renamed source files.
- Identification of added, removed and updated namespaces.
- Namespace declaration and dependency changes.
- All top-level forms, including unnamed forms.
- Added, removed, updated, moved and renamed forms.
- Form ordering changes.
- Distinction between form content changes and source location changes.
- Configurable structural equivalence, including the treatment of
  comments and metadata.
- Preservation of reader conditionals and evaluation-relevant
  distinctions.
- Net change analysis between revisions.
- Historical change analysis across a commit range, including changes
  that were subsequently reverted.
- Filtering by path, namespace and form type.
- Versioned EDN output containing revision identities, structural
  changes, source locations, diagnostics and uncertainties.
- Human-readable text output presenting the same result for direct
  reading.
- Selection of the output format on the command line, defaulting to
  the structured format.
- Programmatic and command-line interfaces.

## Quality requirements

- Deterministic results.
- Sound structural change identification.
- Complete consideration of top-level forms.
- Explicit representation of uncertainty and incomplete analysis.
- Machine-readable, composable results.
- No loading or evaluation of analysed code.
- Isolation of individual source analysis failures.
- Reproducible analysis.
- Extensibility to additional source languages and structural entity
  types.
- Compatibility with both Clojure and Babashka.

## Current scope note

The initial scope is Clojure source code only. The tool supports
structural comparison of two Git revisions, a revision against the
working tree, the index against HEAD or a revision, and the working
tree against the index. Accepted argument forms: no arguments (index vs
working tree), one revision (`<rev>` vs working tree), two revisions
(`<a> <b>` commit-to-commit), range tokens `<a>..<b>` and
`<a>...<b>` (merge-base). A `--cached`/`--staged` flag compares staged
index content instead of the working tree. The command line selects the
output format with `--format`, `-f` or `--format=`: the default EDN
form, or `text` for a human-readable report. The text rendering is also
available to library code as `structdelta.text/render-result`. Listing
files changed between two revisions is available as
`structdelta.core/changed-files-between`, and top-level form comparison
of two sources remains available as the library function
`compare-top-level-forms`. Namespace-level analysis and a versioned
output schema remain future work.
