#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=scripts/_common.sh
source "$SCRIPT_DIR/_common.sh"

setup_java_env

echo "Збірка мода..."
rm -f build/libs/*.jar
run_gradle build
print_test_summary

echo ""
echo "Збірка успішна! Артефакти:"
for jar_file in build/libs/*.jar; do
    case "$jar_file" in
        *-sources.jar|*-dev.jar) ;;
        *)
            if [ -f "$jar_file" ]; then
                echo "  $PROJECT_ROOT/$jar_file"
            fi
            ;;
    esac
done
