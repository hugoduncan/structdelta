# SD-cli Command-line interface

## Definition

The command-line entry point for structdelta (`structdelta.cli`). Accepts revision arguments and options from a shell, invokes the shared analysis capability, and renders results (for example EDN output or diagnostics) to the terminal. It is a thin layer over the same implementation as the core interface.

## Boundary

Covers argument parsing, option handling, and result rendering for command-line use. Excludes analysis logic, which belongs to the shared implementation behind the core interface, and excludes any separate CLI-only behaviour.

## Identity rationale

Command-line consumers reference this entry point independently of library use; its contract (arguments in, rendered results out) needs a stable identity.

## Kind labels

- interface

## Source locators

- src/structdelta/cli.clj

## Relationships

### uses SD-core-interface

Relies on the core interface for analysis; command-line concerns are kept separate from the programmatic interface.

### returns SD-delta-report

Can return results described by the delta report abstraction, rendered for command-line consumption.