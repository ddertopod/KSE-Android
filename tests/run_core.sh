#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
if [[ "$#" -ne 9 ]]; then
  echo "Usage: $0 source-slot tlk-dir r4-fixture r5-fixture r4-reference r5-reference r3-fixture appearance.2da new-output-directory" >&2
  exit 2
fi
classes="$(mktemp -d)"
trap 'rm -rf "$classes"' EXIT
javac -source 17 -target 17 -d "$classes" "$root"/app/src/main/java/org/kseandroid/core/*.java "$root"/tests/CoreTest.java
java -cp "$classes" CoreTest "$@"
