# Active Mind Object Pascal

[![Build](https://github.com/francescotinti/activemind-pascal-intellij-plugin/actions/workflows/build.yml/badge.svg)](https://github.com/francescotinti/activemind-pascal-intellij-plugin/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/francescotinti/activemind-pascal-intellij-plugin)](https://github.com/francescotinti/activemind-pascal-intellij-plugin/releases/latest)
[![License: Artistic 2.0](https://img.shields.io/badge/license-Artistic%202.0-blue.svg)](LICENSE)

Native Object Pascal / Free Pascal support for IntelliJ IDEA: a real language plugin (parser, PSI, indices),
not an LSP wrapper. Free Pascal stays the compiler; the plugin is the IDE around it.

## Features

- **Navigation** — Go to Declaration across units and into the FPC standard library, Go to Symbol, Find Usages, Type Hierarchy.
- **Completion** — ranked by expected type, members on `.`, auto-import into `uses`, Parameter Info, Quick Documentation.
- **Refactorings** — Rename, Safe Delete, Change Signature, Extract Routine, Move to another unit.
- **Generation** — getters, setters, properties, derived classes, method overrides.
- **Class diagram** — inheritance and interface implementation for the whole project (needs the bundled Diagrams plugin, which requires an Ultimate subscription).
- **Analysis** — six inspections with quick fixes; `{$IFDEF}` branches evaluated, dead code greyed out.
- **Build and run** — FPC run configurations with clickable diagnostics; Lazarus `.lpi` import and `lazbuild`.
- **Pascal Server Pages** *(since 1.48.0)* — `.psp` pages open with HTML and Pascal side by side: the blocks `<% %>`, `<%= %>`, `<%! %>` are read as one script, with completion of the server's objects (`Request.`, `Response.`, `DB.`… since 1.49.0),
- **PasBuild and Blaise** — import a [PasBuild](https://github.com/graemeg/pasbuild) `project.xml`, run its goals, build Run and Debug through it; choose [Blaise](https://github.com/graemeg/blaise) as the project's compiler and the editor reads Blaise's dialect. *New Project* asks for the compiler, its path, PasBuild and what to start with (program, library, PasBuild modules), and can test the tools first.
- **Debugging** — GDB on Linux x86_64: breakpoints with Pascal conditions, exceptions, stepping, variables, Evaluate and watches.

Each of these is described in full in the **[user guide](docs/GUIDE.md)**.

## Requirements

- IntelliJ IDEA **2026.2 or 2026.3**; only the class diagram requires an Ultimate subscription
- Free Pascal **3.2.2+**, with its **sources** (`fpc-src` / `fpc-source` package) for the standard library
- Optional: Lazarus 4.8 (project import, `lazbuild`), GDB (debugging, Linux x86_64 only)

## Install

1. Download the ZIP from the [latest release](https://github.com/francescotinti/activemind-pascal-intellij-plugin/releases/latest).
2. **Settings → Plugins → ⚙ → Install Plugin from Disk…**, select the ZIP (do not extract it), restart.
3. **Settings → Tools → Free Pascal**: set the `fpc` path and press *Test toolchain*.

Not on the JetBrains Marketplace yet: to update, install the new release's ZIP the same way.

## Build from source

JDK 25 required.

```bash
./gradlew buildPlugin    # ZIP in build/distributions/
./gradlew test           # full suite, no toolchain needed
./gradlew runIde         # sandbox IDE with the plugin
```

## More

| | |
|---|---|
| [User guide](docs/GUIDE.md) | every feature in detail, installing, developing, the documentation index |
| [Changelog](CHANGELOG.md) | what each release changed |
| [Roadmap](docs/ROADMAP.md) | what is left |
| [Issues](https://github.com/francescotinti/activemind-pascal-intellij-plugin/issues) | bug reports: IDE build, plugin version, `fpc -iV`, the smallest source that shows it |

## License

Copyright © Active Mind. [Artistic License 2.0](LICENSE).
