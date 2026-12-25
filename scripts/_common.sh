#!/usr/bin/env bash
# Спільні функції для скриптів проєкту. Не запускається напряму — підключається через `source`.
set -euo pipefail

PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$PROJECT_ROOT"

# Мінімальна версія Java для ПРОЦЕСУ Gradle (вимога Fabric Loom 1.19+ / Gradle 9.8).
REQUIRED_GRADLE_JAVA=25
# Версія байткоду мода (задається в build.gradle через options.release).
TARGET_JAVA=17

# Друкує мажорну версію Java для переданого JAVA_HOME (наприклад, 25).
java_major_version() {
    local output
    output="$("$1/bin/java" -version 2>&1 || true)"
    echo "$output" | sed -nE '1s/.*version "([0-9]+).*/\1/p'
}

# Шукає JDK ${REQUIRED_GRADLE_JAVA}+: спершу системну, потім JBR з IntelliJ IDEA.
# Кожен кандидат перевіряється за фактичною версією.
resolve_gradle_jdk() {
    local candidate version
    local candidates=()

    if [ -x "/usr/libexec/java_home" ]; then
        candidate="$(/usr/libexec/java_home -v "${REQUIRED_GRADLE_JAVA}+" 2>/dev/null || true)"
        if [ -n "$candidate" ]; then
            candidates+=("$candidate")
        fi
    fi
    candidates+=("/Applications/IntelliJ IDEA.app/Contents/jbr/Contents/Home")

    for candidate in "${candidates[@]}"; do
        if [ -x "$candidate/bin/java" ]; then
            version="$(java_major_version "$candidate")"
            if [[ "$version" =~ ^[0-9]+$ ]] && [ "$version" -ge "$REQUIRED_GRADLE_JAVA" ]; then
                echo "$candidate"
                return 0
            fi
        fi
    done
    return 1
}

# JDK 17 необов'язкова (мод компілюється через --release 17), тому її відсутність не є помилкою.
resolve_optional_jdk17() {
    local jdk_path=""
    if [ -x "/usr/libexec/java_home" ]; then
        jdk_path="$(/usr/libexec/java_home -v "${TARGET_JAVA}" 2>/dev/null || true)"
    fi
    echo "$jdk_path"
}

setup_java_env() {
    local gradle_jdk
    if ! gradle_jdk="$(resolve_gradle_jdk)"; then
        echo "Помилка: не знайдено JDK ${REQUIRED_GRADLE_JAVA}+ для запуску Gradle (вимога Fabric Loom 1.19+)." >&2
        echo "Встанови Eclipse Temurin ${REQUIRED_GRADLE_JAVA} з https://adoptium.net/" >&2
        echo "(або через Homebrew: brew search temurin) чи скористайся JBR з актуальної IntelliJ IDEA." >&2
        return 1
    fi

    export GRADLE_JAVA_HOME="$gradle_jdk"
    export JAVA_HOME="$gradle_jdk"
    export PATH="$JAVA_HOME/bin:$PATH"

    JDK17_HOME="$(resolve_optional_jdk17)"
    export JDK17_HOME
}

# Єдина точка виклику Gradle: неінтерактивний режим консолі для IDE.
run_gradle() {
    ./gradlew --console=plain "$@"
}

# Підсумок тестів за XML-звітами Gradle.
# Повертає помилку, якщо не виконано жодного тесту: «зелена» збірка без тестів не є успіхом.
print_test_summary() {
    local results_dir="build/test-results/test"
    if ! ls "$results_dir"/*.xml >/dev/null 2>&1; then
        echo "ПОМИЛКА: звітів про тести не знайдено — жодного тесту не виконано." >&2
        return 1
    fi

    local total failed skipped
    total="$(grep -oh '<testcase ' "$results_dir"/*.xml | wc -l | tr -d ' ' || true)"
    failed="$(grep -oh '<failure ' "$results_dir"/*.xml | wc -l | tr -d ' ' || true)"
    skipped="$(grep -oh '<skipped' "$results_dir"/*.xml | wc -l | tr -d ' ' || true)"

    echo ""
    echo "Підсумок тестів: виконано=${total}, провалено=${failed}, пропущено=${skipped}"

    if [ "${total:-0}" -eq 0 ]; then
        echo "ПОМИЛКА: виконано 0 тестів. Додай тести або виправ їх виявлення." >&2
        return 1
    fi
    if [ "${failed:-0}" -gt 0 ]; then
        echo "ПОМИЛКА: є провалені тести." >&2
        return 1
    fi
    if [ "${skipped:-0}" -gt 0 ]; then
        echo "УВАГА: є пропущені тести. Це допустимо лише з обґрунтуванням у коді та у звіті." >&2
    fi
}
