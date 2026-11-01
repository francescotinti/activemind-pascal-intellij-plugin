#!/usr/bin/env bash
# PreToolUse / Write|Edit: editing Pascal.bnf changes the shape of the stub tree,
# so PascalStubDefinition.stubVersion must be incremented in the same change.
# Not hypothetical: this broke member completion in 1.10.1 (docs/HISTORY.md),
# and the symptom named the wrong subsystem.
set -uo pipefail

path=$(jq -r '.tool_input.file_path // ""')

case "$path" in
  */src/main/grammar/Pascal.bnf|src/main/grammar/Pascal.bnf)
    stub="${CLAUDE_PROJECT_DIR:-.}/src/main/kotlin/com/activemind/intellij/pascal/stubs/PascalStubDefinition.kt"
    current=$(grep -oE 'stubVersion: Int get\(\) = [0-9]+' "$stub" 2>/dev/null | grep -oE '[0-9]+$')
    current=${current:-unknown}
    jq -nc --arg v "$current" '{
      systemMessage: ("Pascal.bnf is being edited — PascalStubDefinition.stubVersion (now " + $v + ") must be incremented in the same change."),
      hookSpecificOutput: {
        hookEventName: "PreToolUse",
        additionalContext: ("Pascal.bnf is being edited. CLAUDE.md 0-bis rule 2: increment PascalStubDefinition.stubVersion (currently " + $v + ") in this same change, even if the edit looks unrelated to stubs — a stub records which AST nodes carried one, so any grammar change invalidates every persisted stub. PascalStubVersionTest will fail otherwise. Then run ./gradlew generateParser generateLexer and ./gradlew test.")
      }
    }'
    ;;
esac
