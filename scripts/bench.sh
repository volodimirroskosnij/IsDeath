#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=scripts/_common.sh
source "$SCRIPT_DIR/_common.sh"

setup_java_env

echo "Запуск постійного бенчмарку рандомайзера..."
run_gradle test -Pbenchmark --rerun-tasks --tests "*RandomizerBenchmarkTest" "$@"
print_test_summary
