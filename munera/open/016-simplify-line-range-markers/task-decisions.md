# Task decisions

## TD-1: Adopt the stash prototype's approach verbatim

The stashed diff already implements all requirements correctly and minimally. The design adopts its structure directly rather than redesigning.

## TD-2: No wording change to markers map for mode-only lines

R6 requires an "explicit marker." The existing `:mode-only` marker value is already distinct text; removing the `— ...` framing around it is sufficient — no new wording needed.