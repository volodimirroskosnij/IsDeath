#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=scripts/_common.sh
source "$SCRIPT_DIR/_common.sh"

setup_java_env

echo "JDK для запуску Gradle (потрібна ${REQUIRED_GRADLE_JAVA}+): $GRADLE_JAVA_HOME"
"$GRADLE_JAVA_HOME/bin/java" -version

if [ -n "$JDK17_HOME" ]; then
    echo "JDK ${TARGET_JAVA} (необов'язкова): $JDK17_HOME"
else
    echo "JDK ${TARGET_JAVA} не знайдено — це нормально: мод компілюється через --release ${TARGET_JAVA}."
fi
