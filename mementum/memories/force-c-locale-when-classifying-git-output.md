💡 Force C locale when git output feeds classifiers

When code parses git's textual output (hunk headers, "Binary files ... differ", mode lines), the host locale can translate the wording and silently break classification. Task 006 review caught a binary add losing its marker match under a translated locale; fix: set `"LC_ALL" "C"` (and `LC_MESSAGES`) in the env map of the invocation (D24).

Testing a translated locale on arbitrary hosts is not portable, so pin at unit level instead: rebind `babashka.process/shell`, capture the opts map, assert the locale keys are present. Prefer this pattern for any environment-dependent git behaviour.