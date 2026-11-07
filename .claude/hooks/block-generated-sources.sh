#!/usr/bin/env bash
# PreToolUse / Write|Edit: refuse to touch Grammar-Kit generated sources.
# docs/REPOSITORY.md §5.1 (ex CLAUDE.md 5.1): generated code is never edited by hand and never versioned —
# the fix belongs in Pascal.bnf, Pascal.flex, a Kotlin mixin or build.gradle.kts.
set -uo pipefail

path=$(jq -r '.tool_input.file_path // ""')

case "$path" in
  */build/generated/*|build/generated/*)
    jq -nc '{
      hookSpecificOutput: {
        hookEventName: "PreToolUse",
        permissionDecision: "deny",
        permissionDecisionReason: "Generated source under build/generated/. Never edit it by hand (docs/REPOSITORY.md §5.1): change src/main/grammar/Pascal.bnf, src/main/grammar/Pascal.flex, a Kotlin mixin or build.gradle.kts, then run ./gradlew generateParser generateLexer."
      }
    }'
    ;;
esac
