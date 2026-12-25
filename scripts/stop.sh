#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=scripts/_common.sh
source "$SCRIPT_DIR/_common.sh"

setup_java_env

echo "Зупиняю всі демони Gradle та всі dev-екземпляри Fabric на цій машині..."
./gradlew --stop || true
pkill -f "scripts/run-" 2>/dev/null || true
pkill -f "net.fabricmc.devlaunchinjector.Main" 2>/dev/null || true
echo "Готово."
