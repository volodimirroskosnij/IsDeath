#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=scripts/_common.sh
source "$SCRIPT_DIR/_common.sh"

setup_java_env

echo "Запуск важких стрес-тестів (боти з max view/simulation distance, орда Кротів, MSPT/RAM)..."
run_gradle runGameTest -Pstress --rerun "$@"
