# Project decisions: task 010

Decisions from this task for promotion to the project's Systura model.
Format is suitable for later inclusion in a systura model. Created at
design time; may be revised during execution.

## PD-01 (candidate): revision identity shape — SHA plus input ref

`diff-revision-range` results carry `:revisions {:before {:sha :ref}
:after {:sha :ref}}` where `:sha` is the resolved full commit SHA and
`:ref` is the user-supplied input token **verbatim in all cases** — no
SHA-vs-ref classification, so a raw-SHA input still yields the token
as typed (`:ref` is non-nil on every successful resolution). Rationale:
both values exist at assembly time; SHA guarantees identity, ref gives
humans a readable header without re-running git; recording the token
verbatim avoids extra git work or heuristics to classify inputs. Any
collapse of a `:ref` that repeats its SHA is renderer presentation
policy, not data shape. Key names chosen for symmetry with per-entry
before/after naming in file diffs (task 009). Supporting additive
change: `git/resolve-pair` records the input string per side.

(Revised 2026-12-16 after design review: an earlier version of this
record said `:ref` is `nil` when the input was already a raw SHA; that
rule was discarded in favour of verbatim recording — see task 010
TD-10.)

## PD-02 (candidate): unknown status carry-through shape

Unknown diff-tree status letters parse to entries of shape
`{:status :unknown :raw-status <full-token> :path ...}`, with
`:from`/`:to` carried when the record has two following path tokens
(copy/rename-like letters). The known letter map stays closed;
malformed rename records and empty status tokens remain hard errors.
Implements PR-01's open-vocabulary contract (task 010 R8) with the
raw token preserved verbatim for rendering.

## PD-03 (candidate): text renderer is a pure leaf module

`structdelta.text/render-result` consumes only the result map — no
git, no filesystem, no evaluation — and group ordering uses plain
`(compare a b)` on group labels, with file path as tiebreak when
labels compare equal. Revised 2026-12-16 from per-render Collator to
plain codepoint compare after slice recon found `java.text.Collator`
stripped from the GraalVM native-image Babashka binary; human decision
amended Q9/Q10 accordingly. Determinism is now cross-runtime: JVM and
bb produce identical ordering.

## PD-04 (candidate): renamed entries render no range data

The text renderer never reads `:lines` of a `:renamed` entry. This
makes the Q14 rendering rule structural rather than conditional: the
whole-new-file ranges from task 006 D11 cannot leak into output even
if future code produces them for renames.