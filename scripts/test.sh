#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=scripts/_common.sh
source "$SCRIPT_DIR/_common.sh"

setup_java_env

echo "Компіляція main і client та запуск тестів..."
run_gradle compileJava compileClientJava test "$@"
print_test_summary
