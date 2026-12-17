💡 Public wrappers over a guarded helper need their own guard-path pins

`run-git` widens the never-throws guarantee with pre-spawn guards (NUL
byte in repo path, non-existent directory → synthetic exit-128 result).
Behaviour tests of a public function built on `run-git` never reach those
guards, so the guard paths stay unpinned at that public seam unless each
wrapper gets its own unit-level test (task 011 TTR-01: review added
NUL-byte and missing-directory deftests for `changed-lines-by-sha` after
implementation shipped without them). Rule: when adding any public fn on
top of a private helper that carries error guards, add matching guard-path
pins in the same slice — tests at the helper's own boundary do not count.