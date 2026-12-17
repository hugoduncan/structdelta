🔁 Don't run `poly test` — this repo is not a Polylith workspace

There is no `workspace.edn`; `poly test :dev` fails with "The command can
only be executed from the workspace root". This obstacle was hit in two
separate tasks (009, 011) before being noted each time. Run the equivalent
dev-alias suites instead: `clj -M:test`, `clj -M:dev:test`, and
`bb test` / `bb -A:test`. Do not waste a session attempt re-discovering
the Polylith layout assumption.