#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=scripts/_common.sh
source "$SCRIPT_DIR/_common.sh"

rm -rf bin build/classes build/libs build/resources build/tmp build/generated \
       build/reports build/test-results build/run/gameTest/world
find . \( -path ./run -o -path ./minecraft \) -prune -o -name ".DS_Store" -type f -delete
[ -d mods ] && rmdir mods 2>/dev/null || true
if [ -d logs ] && [ -z "$(find logs -type f -size +0c)" ]; then
    rm -rf logs
fi
echo "Артефакти збірки та тимчасовий світ тестів очищено (кеші Loom збережено)."
