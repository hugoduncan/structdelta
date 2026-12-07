# R-01 Revision comparison

Revision: 1

**Subject:** structdelta.

**Required outcome or constraint:** The tool must compare two Git revisions, and a revision with the working tree.

**Rationale/source:** Core functional scope in docs/requirements.md; diffing between revisions is the primary use of the tool.

**Satisfaction criterion:** Given two revisions (or one revision and the working tree), the tool produces a structural change report covering the compared sources.