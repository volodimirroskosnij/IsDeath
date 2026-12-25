#!/usr/bin/env bash
# Автоматизована підготовка релізу:
#   ./scripts/release.sh <version> [--tag] [--allow-dirty] [--skip-changelog-check]
#
# Приклад:
#   ./scripts/release.sh 1.14.0 --tag
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=scripts/_common.sh
source "$SCRIPT_DIR/_common.sh"

usage() {
    cat <<'EOF'
Використання:
  ./scripts/release.sh <version> [--tag] [--allow-dirty] [--skip-changelog-check]

Параметри:
  <version>               SemVer-версія релізу (наприклад, 1.14.0 або 1.14.0-rc.1)
  --tag                   Створити git-коміт release: v<version> та анотований тег v<version>
  --allow-dirty           Дозволити запуск із незакоміченими змінами у робочому дереві
  --skip-changelog-check  Пропустити перевірку секції ## [<version>] у CHANGELOG.md
EOF
}

if [ $# -lt 1 ]; then
    usage >&2
    exit 1
fi

NEW_VERSION=""
CREATE_TAG=false
ALLOW_DIRTY=false
SKIP_CHANGELOG_CHECK=false

for arg in "$@"; do
    case "$arg" in
        -h|--help)
            usage
            exit 0
            ;;
        --tag)
            CREATE_TAG=true
            ;;
        --allow-dirty)
            ALLOW_DIRTY=true
            ;;
        --skip-changelog-check)
            SKIP_CHANGELOG_CHECK=true
            ;;
        -*)
            echo "Помилка: невідомий прапорець '$arg'." >&2
            usage >&2
            exit 1
            ;;
        *)
            if [ -n "$NEW_VERSION" ]; then
                echo "Помилка: очікується лише одна версія релізу." >&2
                usage >&2
                exit 1
            fi
            NEW_VERSION="$arg"
            ;;
    esac
done

if ! [[ "$NEW_VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$ ]]; then
    echo "Помилка: некоректний формат версії '$NEW_VERSION'. Очікується SemVer (наприклад, 1.14.0)." >&2
    exit 1
fi

IN_GIT=false
if git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
    IN_GIT=true
fi

if [ "$CREATE_TAG" = true ] && [ "$IN_GIT" = false ]; then
    echo "Помилка: прапорець --tag потребує ініціалізованого Git-репозиторію." >&2
    exit 1
fi

if [ "$IN_GIT" = true ] && [ "$ALLOW_DIRTY" = false ]; then
    if [ -n "$(git status --porcelain)" ]; then
        echo "Помилка: робоче дерево Git містить незакомічені зміни." >&2
        echo "Закоміть їх перед релізом або передай --allow-dirty." >&2
        exit 1
    fi
fi

if [ "$CREATE_TAG" = true ] && git rev-parse "v${NEW_VERSION}" >/dev/null 2>&1; then
    echo "Помилка: тег 'v${NEW_VERSION}' вже існує." >&2
    exit 1
fi

if [ "$SKIP_CHANGELOG_CHECK" = false ]; then
    if [ ! -f CHANGELOG.md ] || ! grep -q "^## \[${NEW_VERSION}\]" CHANGELOG.md; then
        echo "Помилка: у CHANGELOG.md не знайдено секцію '## [${NEW_VERSION}]'." >&2
        echo "Додай опис релізу в CHANGELOG.md або передай --skip-changelog-check." >&2
        exit 1
    fi
fi

CURRENT_VERSION="$(sed -nE 's/^mod_version=(.+)$/\1/p' gradle.properties)"
echo "Підготовка релізу Is Death: ${CURRENT_VERSION} -> ${NEW_VERSION}"

python3 - "$NEW_VERSION" <<'PY'
import pathlib, re, sys
version = sys.argv[1]
path = pathlib.Path("gradle.properties")
text = path.read_text(encoding="utf-8")
updated, count = re.subn(r"(?m)^mod_version=.*$", f"mod_version={version}", text)
if count != 1:
    raise SystemExit("Не вдалося оновити mod_version у gradle.properties")
path.write_text(updated, encoding="utf-8")
PY

echo "Оновлено gradle.properties (mod_version=${NEW_VERSION}). Запуск повної збірки та перевірок..."
"$SCRIPT_DIR/build.sh"

MOD_JAR="$PROJECT_ROOT/build/libs/isdeath-${NEW_VERSION}.jar"
if [ ! -f "$MOD_JAR" ]; then
    echo "Помилка: очікуваний артефакт не знайдено: $MOD_JAR" >&2
    exit 1
fi

echo ""
echo "Релізний JAR готовий:"
echo "  $MOD_JAR"
if command -v shasum >/dev/null 2>&1; then
    echo "SHA-256: $(shasum -a 256 "$MOD_JAR" | awk '{print $1}')"
elif command -v sha256sum >/dev/null 2>&1; then
    echo "SHA-256: $(sha256sum "$MOD_JAR" | awk '{print $1}')"
fi

if [ "$CREATE_TAG" = true ]; then
    git add gradle.properties
    if [ -f CHANGELOG.md ] && ! git diff --quiet -- CHANGELOG.md; then
        git add CHANGELOG.md
    fi
    if ! git diff --cached --quiet; then
        git commit -m "release: v${NEW_VERSION}"
    fi
    git tag -a "v${NEW_VERSION}" -m "Release v${NEW_VERSION}"
    echo ""
    echo "Створено анотований тег v${NEW_VERSION}."
    echo "Щоб опублікувати реліз на віддалений репозиторій, виконай:"
    echo "  git push origin main --follow-tags"
fi
