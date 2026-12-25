# Руководство контрибьютора

Спасибо за интерес к развитию **Is Death**! Ниже собраны требования к окружению, стандарты кода, порядок тестирования и регламент релизов.

## 1. Требования к окружению

- **JDK 25+** для запуска Gradle `9.8.2` и Fabric Loom `1.19.7` (рекомендуется Eclipse Temurin 25 или JBR актуальной IntelliJ IDEA).
- **Java 17** в качестве целевого байткода — выставляется автоматически в `build.gradle` через `options.release = 17`, отдельно устанавливать JDK 17 не обязательно.
- Проверить окружение можно командой:

```bash
./scripts/check-java.sh
```

## 2. Структура проекта

```text
src/
├── main/       # Серверная и общая логика мода (модули, ИИ, миксины, команды, рандомайзер)
├── client/     # Клиентский рендеринг, GeckoLib-модели, анимации, текстуры, клиентские миксины
├── test/       # Быстрые JUnit 5 юнит-тесты и бенчмарк рандомайзера
└── gametest/   # Живые серверные Fabric GameTests (симуляции, edge-cases, stress-тесты)
config/
└── checkstyle/ # Правила статического анализа Java-кода
scripts/        # Обёртки для сборки, тестов, стресс-прогонов и релизов
docs/           # Архитектурная документация
```

## 3. Стиль кода и Checkstyle

- Конфигурация редактора зафиксирована в `.editorconfig` (UTF-8, LF, 4 пробела для Java/Gradle/Bash, 2 пробела для JSON/YAML).
- Каждая сборка (`./gradlew build` / `./scripts/build.sh`) запускает **Checkstyle** по всем 4 source sets (`main`, `client`, `test`, `gametest`) с `maxWarnings = 0`.
- Основные требования (`config/checkstyle/checkstyle.xml`):
  - Без табов, без star-импортов (`import foo.*;`), без неиспользуемых импортов.
  - Максимальная длина строки — **140 символов** (исключая `package`, `import` и URL).
  - Обязательные фигурные скобки `{}` для `if`/`else`/`for`/`while`.
  - Финальный перевод строки LF в конце файла.
  - Для методов Mixin допускается префикс `isdeath$...`.

Быстрая проверка только стиля без прогона GameTests:

```bash
./gradlew checkstyleMain checkstyleClient checkstyleTest checkstyleGametest
```

## 4. Тестирование

Изменения считаются готовыми только при «зелёной» проверке всех уровней:

1. **Юнит-тесты** (`./scripts/test.sh`): быстрая проверка логики рандомайзера, реестра и вычислений контроллеров (JUnit 5).
2. **Полная сборка и GameTests** (`./scripts/build.sh`): Checkstyle + компиляция + JUnit + все серверные симуляции и edge-case GameTests.
3. **Стресс-тесты** (`./scripts/stress.sh`): запускать при изменениях в ИИ, поиске пути, копании, взрывах или тиковой логике (проверяет MSPT, P95, максимум тика и расход Heap).
4. **Бенчмарк рандомайзера** (`./scripts/bench.sh`): запускать при изменениях в `ModuleGridRandomizer` или `NoneChanceService`.

Общие утилиты для новых GameTests находятся в `IsDeathTestHelper` (`src/gametest/.../gametest/common/IsDeathTestHelper.java`) — не дублируйте спавн ботов, очистку арен и метрики тиков в хелперах отдельных мобов.

## 5. Соглашение о коммитах и релизах

Рекомендуемый формат сообщений коммитов (Conventional Commits):

- `feat(camel): add straight-line flat leap`
- `fix(mole): prevent stuck retargeting on 1x1 pillars`
- `refactor(client): unify custom mob renderer hook`
- `test(kamikaze): add snowball volley stress simulation`
- `docs: document architecture and release workflow`
- `chore(ci): add GitHub Actions workflow and Checkstyle`

### Процесс выпуска новой версии

1. Добавьте секцию `## [X.Y.Z] - YYYY-MM-DD` в `CHANGELOG.md`.
2. Зафиксируйте изменения в `main`.
3. Выполните:
   ```bash
   ./scripts/release.sh X.Y.Z --tag
   ```
   Скрипт проверит чистоту Git и наличие записи в `CHANGELOG.md`, обновит `mod_version` в `gradle.properties`, прогонит полный `./scripts/build.sh`, выведет SHA-256 готового JAR и создаст коммит `release: vX.Y.Z` с анотованим тегом `vX.Y.Z`.
4. Отправьте изменения на удалённый репозиторий:
   ```bash
   git push origin main --follow-tags
   ```
