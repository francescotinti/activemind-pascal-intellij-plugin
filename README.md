# Object Pascal for IntelliJ IDEA

Native Object Pascal / Free Pascal language support for IntelliJ IDEA — a PSI-based
language plugin (not an LSP wrapper, not a syntax highlighter). Free Pascal remains the
final authority for compilation; the plugin provides the interactive IDE experience.

- **Target IDE:** IntelliJ IDEA 2026.2.0.1 (build 262.8665.337)
- **Toolchain:** Java 25, Gradle 9.5.0, Kotlin 2.4.10, IntelliJ Platform Gradle Plugin 2.18.1
- **Primary Pascal toolchain:** Free Pascal Compiler 3.2.3 (minimum supported: 3.2.2)
- **Status:** pre-implementation / bootstrap — see `docs/STATUS.md`
- **License:** Artistic License 2.0 (see `LICENSE`)

## Current state

This branch is in the **sharpening** phase: the specification was verified against
authoritative sources before any code, and the Milestone-0 bootstrap files were authored.
Nothing has been built or validated in CI yet — that happens on a local machine with the
IntelliJ Platform available (see the environment note in `docs/VERIFICATION.md` §7).

## Building locally (Milestone 0)

The Gradle wrapper JAR/scripts are generated locally with Gradle 9.5.0 (they are not
committed to avoid pinning a wrong-version JAR):

```bash
gradle wrapper \
  --gradle-version 9.5.0 \
  --distribution-type bin \
  --gradle-distribution-sha256-sum 553c78f50dafcd54d65b9a444649057857469edf836431389695608536d6b746
```

Then run the Milestone-0 acceptance commands:

```bash
./gradlew --version                         # must report JVM 25
./gradlew clean test
./gradlew verifyPluginProjectConfiguration
./gradlew verifyPluginStructure
./gradlew buildPlugin                        # ZIP under build/distributions
./gradlew runIde                             # sandbox IDE
```

## Documentation

| Doc | Contents |
|---|---|
| `docs/STATUS.md` | Current phase, decisions, spec deltas, next steps |
| `docs/VERIFICATION.md` | Fact-check of versions/APIs/toolchain + legal + environment, with sources |
| `docs/GRAMMAR-DESIGN.md` | Lexer/parser foundational decisions |
| `docs/decisions/ADR-0001-native-psi-plugin.md` | Architecture decision record |

The binding project specification is `CLAUDE.md` (to be added to the repository in Task 1).
