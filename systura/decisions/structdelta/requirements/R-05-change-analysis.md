# R-05 Net and historical change analysis

Revision: 1

**Subject:** structdelta.

**Required outcome or constraint:** The tool must support net change analysis between revisions, and historical change analysis across a commit range, including changes that were subsequently reverted. It must support filtering by path, namespace and form type.

**Rationale/source:** docs/requirements.md functional scope; consumers need both the current delta and the history of deltas.

**Satisfaction criterion:** Given a commit range, the report includes net changes between endpoints and per-commit changes, including reverted changes; filters restrict results to the selected paths, namespaces or form types.