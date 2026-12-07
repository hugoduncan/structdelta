# Q-03 Failure isolation

Revision: 1

**Subject:** structdelta per-source analysis.

**Characteristic:** Isolation of individual source analysis failures, with no loading or evaluation of analysed code.

**Assessment method:** Feed a corpus containing unparseable or hostile sources; confirm the tool never loads or evaluates analysed code, that one failing source does not abort the run, and that the failure appears as a diagnostic in the output.