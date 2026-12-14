💡 Always prefix repo-controlled pathspecs with `:(literal)`

When passing a tracked file's path to git as a pathspec (`git diff -- <path>`), the path is interpreted for glob magic (`*`, `?`) and `:`-prefixed magic syntax. A filename containing `star.txt`'s pattern chars pulls in other files; a `:weird.txt` name parses as magic and matches nothing — both verified empirically (task 006, D15).

Fix: prefix with `":(literal)"`, which disables all magic; ordinary names behave identically. Keep quoting the original path in error messages. This applies to any future structdelta git plumbing that takes filenames from a listing rather than literals.