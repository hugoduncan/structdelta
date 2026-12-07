# R-04 Configurable structural equivalence

Revision: 1

**Subject:** structdelta.

**Required outcome or constraint:** Structural equivalence must be configurable, including the treatment of comments and metadata. Reader conditionals and evaluation-relevant distinctions must be preserved.

**Rationale/source:** docs/requirements.md functional scope; readers may need different equivalence rules for their use of the results.

**Satisfaction criterion:** Equivalence configuration changes the reported result in the configured way (for example comment-only differences can be ignored or reported), and reader conditionals survive analysis unchanged.