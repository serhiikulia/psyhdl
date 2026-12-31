# PsyHDL 1.0.0

PsyHDL 1.0.0 is the first stable release of the domain-specific language and its command-line tools.

## Included

- A Java-based compiler and simulator for continuous state, signals, memory, events, finite state machines, multi-agent environments, and probabilistic experiments.
- Standalone C23 code generation and trace parity checks.
- CLI commands for checking, running, testing, compiling, viewing, and opening Studio.
- English and Ukrainian language specification, reference, tutorial, and formal EBNF grammar.
- A VS Code extension with syntax highlighting, bracket pairing, and snippets.
- Apache-2.0 license for PsyHDL. ANTLR 4.13.2 retains its separate license.

## Requirements

Runnable binary distributions require JDK 25. Building from source uses the included Gradle Wrapper. Compiling generated C requires a C23-capable compiler.

The bundled psychological coefficients and examples are illustrative and have not been empirically validated. A passing assertion describes a model trace under its equations, inputs, and time step.

See the [README](README.md) and the [English](docs/en/specification.md) or [Ukrainian](docs/uk/specification.md) specification for details.
