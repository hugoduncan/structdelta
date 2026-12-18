🎯 When documented precedence contradicts code, rule on coherence first

Task 012 found the recorded doc-precedence ("`^{:doc}` beats a legacy
leading string") contradicted actual `pre-name-walk` behaviour (the
leading string wins), pre-existing since task 009. The owner ruled:
amend documents to match code, keep the code — because the code's other
precedence already made "position, not kind" the operative rule, so the
actual behaviour was coherent and a code fix would regress `defn` for a
doubly-rare input shape. TD-10 is the precedent; task 009 TD-09 was
amended in place with a pointer rather than rewritten history.

Pattern for future discrepancies: ask which side is internally coherent
with its own other rules before assuming the code is wrong; if the code
is coherent, amend docs and record an owner ruling that amends the
contradicted decision record in place, preserving a traceable pointer.