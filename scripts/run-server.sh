#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=scripts/_common.sh
source "$SCRIPT_DIR/_common.sh"

setup_java_env

mkdir -p run
EULA_FILE="run/eula.txt"
PROPS_FILE="run/server.properties"

echo "eula=true" > "$EULA_FILE"

if [ ! -f "$PROPS_FILE" ]; then
    cat > "$PROPS_FILE" <<EOF
online-mode=false
spawn-protection=0
gamemode=survival
difficulty=easy
motd=Test Server (1.20.1)
EOF
else
    # sed -i '' — синтаксис BSD sed (macOS).
    sed -i '' 's/^online-mode=true/online-mode=false/' "$PROPS_FILE" 2>/dev/null || true
    sed -i '' 's/^spawn-protection=16/spawn-protection=0/' "$PROPS_FILE" 2>/dev/null || true
fi

echo "Запуск виділеного сервера Minecraft 1.20.1..."
run_gradle runServer
