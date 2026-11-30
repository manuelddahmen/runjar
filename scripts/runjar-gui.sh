#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
NATIVE_BIN="$PROJECT_DIR/build/native/nativeGuiCompile/runjar-gui"

if [[ -x "$NATIVE_BIN" ]]; then
  exec "$NATIVE_BIN" "$@"
fi

cd "$PROJECT_DIR"
exec ./gradlew -q runGui --console=plain --args="$*"
