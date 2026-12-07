# R-06 Versioned EDN output

Revision: 1

**Subject:** structdelta.

**Required outcome or constraint:** Results must be emitted as versioned EDN containing revision identities, structural changes, source locations, diagnostics and uncertainties. The tool must provide programmatic and command-line interfaces.

**Rationale/source:** docs/requirements.md functional scope; machine-readable, composable results are also a quality requirement.

**Satisfaction criterion:** Analysis output parses as EDN, carries a version marker and revision identities, and includes diagnostics for incomplete analysis; both interfaces produce the same result data.