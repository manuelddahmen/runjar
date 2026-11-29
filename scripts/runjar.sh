#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
NATIVE_BIN="$PROJECT_DIR/build/native/nativeCompile/runjar"

if [[ -x "$NATIVE_BIN" ]]; then
  exec "$NATIVE_BIN" "$@"
fi

# Fallback: run via Gradle if the native binary hasn't been built yet
cd "$PROJECT_DIR"
exec ./gradlew -q run --console=plain --args="$*"
