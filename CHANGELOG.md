# Changelog

Все заметные изменения проекта **Is Death** документируются в этом файле.
Формат основан на [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/), версионирование следует [Semantic Versioning](https://semver.org/).

## [1.16.0] - 2026-12-27

### Added
- **Модуль Лами — Мініган (`minigun`):**
  - `100 HP` (50 сердець), вічний пасивний Резист II (`-40%` шкоди без статус-ефекту зілля), повний імунітет до відкидання та штовхання (`KNOCKBACK_RESISTANCE = 1.0`, скасування `LivingEntity.knockback`, `Entity.push`, `isPushable = false` в `LivingEntityMixin`/`AbstractHorseMixin`, `ignoresExplosionKnockback = true`) як стоячи, так і в знесиленому стані; повна заборона їзди верхи.
  - Невідступна вендета до смерті кривдника, надшвидка черга харчків (`~10` пострілів/с) зі скороченням i-frame та зносом міцності щита й броні, а після `100` пострілів — знесилення на `10` секунд із повними 6-кадровими анімаціями падіння (`1.6 с`) та підйому (`1.8 с`).
  - 3D-модель на GeckoLib 4 (`minigun_llama.geo.json`), темні сталеві стволи, темно-червона glowmask-підсвітка очей/оптики, поворот усього корпусу як турелі під час стрільби та 2 незалежні контролери анімацій (`minigun_llama_body` + `minigun_llama_weapon`, 8 анімацій) для плавної ходьби під час стрільби.
- **Модуль Лами — Нежданчик (`surprise`) та заглушка `llama.stub.1`:**
  - Заборона їзди верхи; плювки накладають випадкові хаотичні ефекти зілля рівнів `I–IV` із пулу 12 ефектів.
  - Механіка 4 бокових колб самобафів: у бою стоячи раз на `10` секунд скидає по 1 колбі на землю (анімація падіння `drop_flask_0..3`), колба розбивається з бафом лише на ламу й зникає з 3D-моделі, а після 4-ї автоматично поповнює всі 4 колби.
  - 3D-модель алхіміка на GeckoLib 4 (`surprise_llama.geo.json`) із капелюхом із 3D-вирізами під вуха, роздільними верхніми колбами на спині без Z-fighting, випадковими 7 унікальними яскравими кольорами зілля на кожну ламу (`SurpriseLlamaGeoRenderer` + `SurpriseLlamaGlowLayer`) та 3 незалежними контролерами (`move` + `action` із `head_idle`/`charge_spit` + `flask`, 8 анімацій).
- **Масштабне розширення тестового покриття (`1127` JUnit, `154` GameTests, `166` у стрес-режимі):**
  - Нові набори для лам: `LlamaModulesTest`, `LlamaPhysicsAndExhaustiveMatrixTest`, `LlamaAnimationAndAssetTest` (включно з 240-кадровим тестом стабільності голови), `LlamaGeometryAndAnimationDeepTest`, `LlamaModuleGameTest`, `LlamaSimulationGameTest`, `LlamaStressGameTest`.
  - Нові загальнопроєктні набори: `ModContractAndIntegrityTest`, `MoleSubsystemsDeepTest`, `CoreRandomizerAndSpawnMathTest`, `CrossMobClientRenderContractTest`, `CorePlatformAndCrossMobGameTest`.
- Додано configuration-cache-безпечну Gradle-задачу `cleanGameTestWorld`, що очищає стан світу перед кожним запуском `runGameTest`.

### Fixed
- **Бджола-Малютка (`1.0×` біля вуликів):** виправлено отруєння клієнтського кешу в `MobMixin.isdeath$resolveActiveModule`, коли `ISDEATH_DATA_MODULE_ID` приходив у пакеті раніше за `DATA_BABY_ID`; форсовано синхронізацію `moduleId`, заборонено Малюткам жалити звичайних бджіл до конвертації та забезпечено дорослий `0.35×` масштаб при поповненні вулика й конвертації дитинчат.
- **Голова Нежданчика / Мінігана:** усунуто по-кадрове накопичення обертання `GeoBone.setRotX/Y()` у GeckoLib 4 (абсолютне виставлення кутів + постійний `head_idle`) та уніфіковано `Mth.wrapDegrees(...)` через межу ±180° для всіх 4 GeckoLib-мобів.

### Removed
- Видалено мертвий код: порожній `IsDeathClient` entrypoint, застарілий хук підміни ванільних моделей (`CustomMobRendererHook.isdeath$getReplacementModel` / `LivingEntityRendererMixin`), legacy `VisualState` у `MinigunLlamaRendererSupport`, невикористану обгортку `resolveDroppingFlaskIndex` та зайві проксі-методи в `MoleMiningController`.

## [1.15.0] - 2026-12-26

### Added
- **Универсальное масштабирование и верховые хуки в `MobModule`:** динамическое изменение размеров, хитбоксов, высоты глаз и радиуса тени (`EntityMixin`, `LivingEntityRendererMixin`, `EntityRendererAccessor`), а также кастомная верховая физика (`LivingEntityMixin`, `LivingEntityAccessor`, `BeeMixin`, `MobMixin`).
- **Модуль Пчелы — Малютка (`tiny`):**
  - Масштаб и хитбокс `0.35×`, `2 HP`, скорость `~2×`, вечная агрессия и бесконечное ядовитое жало без смерти, пробивающее ванильный иммунитет нежити (`MobType.UNDEAD`) к `MobEffects.POISON`.
  - Заражение ближайших обычных пчёл (включая детёнышей) с перманентным превращением в Малюток.
  - Экология улья (`TinySwarmHiveManager`): привязка к 1 улью (`#minecraft:beehives`), лимит `25` Малюток, поводок `28` блоков, пополнение потерь при возвращении к улью (в радиусе `64` блоков от игрока), блуждание сплочённой агрессивной стаей после разрушения улья и переселение в другой целый улей.
  - Строгое избегание воды, лавы и рыхлого снега (для обеих пчёл).
- **Модуль Пчелы — Пуфик (`pufik`):**
  - Гигант `4.0×`, `300 HP`, полностью мирный и иммунный к превращению Малюткой; убегает от Малюток, когда без всадника (`PufikFleeTinyBeesGoal`), и проламывает любую листву (`#minecraft:leaves`) на пути.
  - Дикие стаи (`PufikFlockGoal`): мигрируют высоко в небе (`Y = 115..185`), находят цветочные поляны/биомы, спускаются на `2–4` минуты, пасутся и лечатся, затем снова взлетают.
  - Приручение `1–10` любыми цветами (`#minecraft:flowers`) с видимым кольцом из 24 сердечек вокруг и над телом, лечение цветами с рук (`+30 HP`) и на поляне (`+15 HP`), следование за владельцем с безопасной телепортацией (`PufikFollowOwnerGoal`, `Shift + ПКМ` — ждать/следовать).
  - 3D-седло на клиенте (`PufikSaddleLayer`, `BeeRendererMixin`, `BeeModelAccessor`, `pufik_saddle.png`), обязательное для 3D-управления полётом (`WASD` по взгляду + `Space` вверх), дроп седла при смерти и синхронизированное покачивание всадника сверху на седле по формуле `BeeModel.bone.y`.
- **+375 юнит-тестов и +32 серверных GameTest-симуляции для пчёл** (итого **651 JUnit**, **123 GameTests**, **+2 stress-теста** на 50 Малюток и 12 Пуфиков): `BeeModulesTest`, `PufikFlightPhysicsAndBobbingTest`, `TinyBeeEcologyMathTest`, `PufikSaddleRenderAssetTest`, `BeeModuleGameTest`, `TinyBeeEcologyGameTest`, `PufikBeeSimulationGameTest`, `BeeStressGameTest`.

### Changed
- `MobMixin` перенесён на перехват `Mob.interact` до вызова `mobInteract`, чтобы `Animal.mobInteract` не перехватывал первый цветок и не включал ванильное размножение у Пуфика.
- Оптимизирована производительность: кэширование `MobModule` на клиенте (`MobMixin`), `O(1)`-кэш численности ульев, прямое воздушное руление Малюток вместо 3D A* на каждом патруле, per-entity кэш сканов `PufikRuntimeState`, отключение проверок листвы в пустом небе (`Y > 125`).

## [1.14.0] - 2026-12-26

### Added
- Перенесена 3D-модель Зомби-Крота (`Undead Miner`) на **GeckoLib 4** (`mole_zombie.geo.json`) с полным сохранением всех 3 UUID-скинов (`undeadminer_a/b/c.png`), свечения налобного фонаря (`MoleHeadlampGeoLayer`) и удержания железной кирки в правой руке (`MoleHeldItemGeoLayer`, кость `right_hand_item`).
- Добавлены 6 анимаций Зомби-Крота (`mole_zombie.animation.json`): `idle`, `walk`, `chase`, `mining`, `attack`, `climb` на едином контроллере `mole_main` с плавными переходами и отслеживанием взгляда головы.
- Добавлена синхронизация серверного флага копания (`ISDEATH_DATA_ACTION_FLAGS` / `MoleModule.ACTION_FLAG_MINING`) через `SynchedEntityData` со сглаживанием между соседними блоками тоннеля.
- Добавлено **+244 теста** для 3D-моделей и анимаций Зомби-Крота и Верблюда-камикадзе:
  - JUnit 5 (`271` тестов): `GeoModelAndAnimationAssetTest` (реальное запекание через GeckoLib 4, UV-границы каждого куба, попиксельная проверка текстур и glowmask-ов, швы циклов, easing-функции, анатомическая целостность), `MoleAnimationStateTest` (таблица истинности из 64 состояний, 256 байт-флагов, 12k UUID) и `KamikazeAnimationStateTest`.
  - Живые серверные GameTests (`91` тест): `MoleAnimationGameTest` (7 сценариев) и `KamikazeAnimationGameTest` (6 сценариев).

### Changed
- `ZombieRendererMixin` переведён на полиморфный `CustomMobRendererHook.isdeath$tryCustomRender` с `MoleZombieGeoRenderer` аналогично `CamelRendererMixin`.
- Тестовый source set (`src/test`) подключён к `client` output и `com.eliotlash.mclib:mclib:20` для прямого тестирования клиентских контроллеров и реального GeckoLib-парсера.

### Removed
- Удалены устаревшие ванильные классы рендера Крота: `MoleZombieModel`, `MoleHeadlampLayer`, `AbstractZombieRendererMixin`, `LivingEntityRendererAccessor`.

## [1.13.1] - 2026-12-25

### Added
- Прямолинейный горизонтальный прыжок Верблюда-камикадзе при нахождении игрока на одной высоте (`|ΔY| ≤ 1.0`, скорость `1.45`, временное `NoGravity` с гарантированным восстановлением гравитации).
- Юнит- и GameTest-симуляции для прямолинейного прыжка на одной высоте.
- Профессиональная инфраструктура репозитория:
  - `.gitignore`, `.gitattributes`, `LICENSE` (MIT).
  - Статический анализ **Checkstyle** (`config/checkstyle/checkstyle.xml`) для всех source sets (`main`, `client`, `test`, `gametest`).
  - Конвейер **GitHub Actions CI** (`.github/workflows/ci.yml`) с автоматической проверкой Checkstyle, JUnit, GameTests и опциональным ручным запуском stress-набора.
  - Скрипт автоматизации релизов `scripts/release.sh`.
  - Документация: `README.md`, `CHANGELOG.md`, `CONTRIBUTING.md`, `docs/ARCHITECTURE.md`.

### Changed
- Вынесен общий хелпер серверных GameTest-ов `IsDeathTestHelper`; `CamelTestHelper` и `MoleTestHelper` переведены на тонкие фасады.
- Клиентский рендеринг мобов унифицирован через полиморфный интерфейс `CustomMobRendererHook`, сделав `LivingEntityRendererMixin` полностью независимым от конкретных типов мобов.
- Крупный `MoleMiningController` (~820 строк) декомпозирован на `MoleBreakExecutor`, `MoleTunnelPlanner` и оркестратор `MoleMiningController` (~395 строк).

### Removed
- Удалён локальный каталог бинарных снапшотов `xistori/` (вся история версий перенесена в `CHANGELOG.md`), а также пустые временные директории в корне проекта.

## [1.13.0] - 2026-12-25

### Added
- Подключена внешняя зависимость **GeckoLib 4.8.6** (`geckolib >= 4.8.0` в `fabric.mod.json`).
- Создана кастомная 3D-модель Верблюда-камикадзе (`kamikaze_camel.geo.json`, 38 кубов, 15 костей, UV 128×256): связки TNT на корпусе и горбе, детонатор, хмурые брови (без фитиля).
- Добавлены текстура (`kamikaze_camel.png`) и маска свечения (`kamikaze_camel_glowmask.png`) с насыщенно-красными глазами и индикаторами через `AutoGlowingGeoLayer`.
- Реализованы 3 GeckoLib-анимации (`kamikaze_camel.animation.json`): `sleep`, `flight`, `anger`.
- Добавлена клиентская связка `KamikazeCamelGeoAnimatable`, `KamikazeCamelGeoModel`, `KamikazeCamelGeoRenderer` (`GeoReplacedEntityRenderer`), `KamikazeRendererSupport` и `CamelRendererMixin`.

## [1.12.1] - 2026-12-25

### Added
- Полный набор серверных симуляций, edge-case и stress GameTest-ов для Верблюда-камикадзе (`CamelTestHelper`, `KamikazeSimulationGameTest`, `KamikazeEdgeSimulationGameTest`, `KamikazeStressGameTest`).
- Расширены модульные JUnit-тесты `KamikazeModuleTest`.

### Fixed
- Добавлен `MobModule.ignoresExplosionKnockback(Mob)` и `ProtectionEnchantmentMixin`, устраняющие отбрасывание иммунных к взрывам Верблюдов-камикадзе от чужих детонаций.

## [1.12.0] - 2026-12-25

### Added
- Модуль **Верблюд-камикадзе (`kamikaze`)** (этап 1): 1 HP, полный иммунитет ко всем не-игровым источникам урона, корректная обработка `/kill` и бездны, пробуждение по прямой видимости (20 блоков), баллистический прыжок, детонация `5× TNT` во сне и `10× кристаллов Энда` в активном состоянии.
- Базовый класс `CamelModule` и заглушки `camel.stub.1`, `camel.stub.2`; заглушки `zombie.stub.1`, `zombie.stub.2` вместо `fantom`/`clon`.
- Универсальная команда `/isdeath spawn` без привязки к одному виду моба.

### Changed
- Переход на стабильный Fabric Loom `1.19.7`; `player-simulator` перенесён в `modGametestImplementation`.
- Извлечены контроллеры `MoleOreController` и `MolePathingController`.

### Fixed
- Исправлено масштабирование ближнего урона Крота, выпадение содержимого `ChestBoat` при разрушении лодки, а также граничные случаи `resolveFootPos` и `findTallBlockingInsideCell`.

## [1.11.0] - 2026-12-04

### Added
- Скрипт `./scripts/stress.sh` и стресс-тесты орды Кротов с замером MSPT, P95 и расхода Heap.

### Changed
- Оптимизация производительности: кэшированный `O(1)`-поиск активного модуля, ограничение A*-поиска без прыжков (40 блоков) с backoff, кэширование сканирования стен и руд, троттлинг сетевых пакетов и визуального фидбэка для LAN/мультиплеера.

## [1.10.0] - 2026-12-03

### Changed
- Реорганизация пакетов по типам мобов (`module/zombie/mole`, `client/render/zombie/mole`, `gametest/zombie/mole`).
- Строгая блокировка экипировки Крота.
- Полный иммунитет Крота к жидкостям, лаве, замерзанию и замедлению в рыхлом снегу (`EntityMixin`, `PowderSnowBlockMixin`).

## [1.9.0] - 2026-12-02

### Added
- Подкоп и осаживание изолированных 1×1-столбов (`MolePillarHelper`).
- Выход Крота из глубоких ущелий и широких пещер высотой до 20 блоков.

## [1.8.0] - 2026-12-02

### Fixed
- Выход Крота из глубокой воды через подкоп береговых нависаний.
- Пропуск недостижимых потолочных руд.

## [1.7.0] - 2026-12-02

### Added
- Проверка достижимости лестниц, обход тупиков из неразрушимых блоков и блокировка подбора лута Кротом.
- Очистка мёртвого кода.

## [1.6.0] - 2026-12-01

### Added
- Перенацеливание на ближней дистанции без залипания.
- Анти-зигзаг копание и A*-зондирование маршрута без прыжков (`MoleNavigationHelper`).
- Полная выработка связанных рудных жил с кулдауном 20–40 секунд.

## [1.5.0] - 2026-12-01

### Added
- Плавный подъём по выкопанным ступенькам 1×3 (`adjustMaxUpStep`) и выбор ближайшей 3D-руды.

## [1.4.0] - 2026-12-01

### Added
- Запрет прыжков и подводное копание (`LivingEntityMixin`).
- Коллективное разрушение блоков группой Кротов (`MoleSharedBreakPool`).
- Охота за рудами в режиме простоя (`MoleOreHelper`).

## [1.3.0] - 2026-11-30

### Added
- Прогрессивное копание 1×2 / 1×3 тоннелей (`MoleMiningController`, `MoleRuntimeState`), накопительное ускорение в NBT (`blocksBroken` + `aliveTicks`) и разрушение препятствий при блуждании.

## [1.2.0] - 2026-11-29

### Added
- Обнаружение игрока сквозь стены на 96 блоков (`FOLLOW_RANGE`), строгий приоритет игроков (`MoleTargetGoal`, `MoleHurtByTargetGoal`), спуск с обрывов (`getMaxFallDistance = 256`), преследование по лестницам (`MoleAttackGoal`, `MoleLadderHelper`).

## [1.0.0] - 2026-11-28

### Added
- Базовый каркас мода `isdeath`: сохранение модуля в NBT (`rolled`/`module`/`state`), 16×16-рандомайзер `ModuleGridRandomizer`, персональный шанс `none` (1%–10%), команда `/isdeath spawn` с маской сетки и экспортом PNG, `./scripts/bench.sh`.
- Модуль Крота (этапы 1–2): железная кирка, +20% скорости, урон `(2x + 3)`, иммунитет к падению/солнцу/утоплению, мгновенное разрушение лодок, кастомный дроп, синхронизация через `SynchedEntityData`, клиентский `IsDeathClient`, 3D-модель `MoleZombieModel` (96×96), UUID-текстуры `undeadminer_a/b/c` и светящийся фонарь `MoleHeadlampLayer`.
