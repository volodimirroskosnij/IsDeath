# Архитектура Is Death

Документ описывает высокоуровневое устройство мода, жизненный цикл модулей мобов, клиентский конвейер рендеринга и стратегию тестирования.

## 1. Общая схема взаимодействия

```mermaid
flowchart TD
    Spawn["Спавн моба / команда /isdeath spawn"] --> Service["MobModuleSpawnService"]
    Service --> Randomizer["ModuleGridRandomizer (16x16)"]
    Service --> NoneChance["NoneChanceService (1%-10% на игрока)"]
    Service --> Registry["ModuleRegistry (EntityType -> List&lt;MobModule&gt;)"]
    Service --> Data["IsDeathMobData (NBT + SynchedEntityData)"]

    Data --> ServerMixins["Серверные Mixins (Mob, LivingEntity, Entity, Zombie, Camel, ...)"]
    ServerMixins --> ActiveModule["Активный MobModule (Mole / Kamikaze / TinyBee / PufikBee / Stub)"]
    ActiveModule --> Controllers["Контроллеры поведения и RuntimeState"]

    Data -->|SynchedEntityData| ClientHooks["LivingEntityRendererMixin -> CustomMobRendererHook + scale"]
    ClientHooks --> MoleRender["ZombieRendererMixin -> MoleZombieGeoRenderer (GeckoLib 4)"]
    ClientHooks --> KamikazeRender["CamelRendererMixin -> KamikazeCamelGeoRenderer (GeckoLib 4)"]
    ClientHooks --> BeeRender["BeeRendererMixin -> PufikSaddleLayer (BeeModel.bone)"]
```

## 2. Ключевые подсистемы

### 2.1. Реестр и контракт модуля (`module/`)
- **`MobModule`** — единый интерфейс для всех модулей. Определяет идентификатор, целевой `EntityType<?>`, хуки жизненного цикла (`onAttach`, `onServerTick`, `onDeath`), модификаторы урона/иммунитетов (`allowDamage`, `ignoresExplosionKnockback`, `isImmuneToFluidSlowness` и др.) и работу с `CompoundTag`-состоянием.
- **`ModuleRegistry`** — потокобезопасный реестр модулей с индексацией по `EntityType<?>` и `O(1)`-поиском по строковому идентификатору (`byId`).
- **`IsDeathMobData` / `IsDeathPlayerData`** — duck-интерфейсы, внедряемые через Mixin в `Mob` и `Player`.
  - В `Mob` хранятся флаг `rolled`, строковый `moduleId` (синхронизируется с клиентом через `SynchedEntityData`), кэшированная ссылка на `MobModule` (исключает повторные lookup-и на каждом тике) и произвольный `state` (`CompoundTag`).
  - В `Player` хранится персональный шанс `none` (`1..10%`), сохраняемый в NBT и переносимый при возрождении (`PlayerEventsHandler`, `ServerPlayerMixin`).

### 2.2. Спавн и 16×16-рандомайзер (`spawn/`, `random/`)
- **`MobModuleSpawnService`** вызывается при появлении моба в мире (или через `/isdeath spawn`).
- **`ModuleGridRandomizer`** строит сетку `16×16` (256 ячеек), распределяет ячейки между `none` и модулями данного `EntityType<?>`, поддерживает детерминированный seed и битовую маску ячеек.
- **`GridPngExporter`** экспортирует сгенерированную сетку в PNG для отладки и визуальной проверки распределения.

### 2.3. Модуль Крота (`module/zombie/mole/`)
Модуль разбит по принципу единственной ответственности (SRP):
- **`MoleModule`** — связывает `MobModule`-хуки, экипировку, атрибуты, иммунитеты, разрушение лодок и перенаправление тиков.
- **`MoleRuntimeState`** — изменяемое состояние конкретного Крота в памяти (прогресс копания, кэши стен/руд, кулдауны, счётчики NBT).
- **`MoleMiningController`** — координатор копания (цели, тайминги прогресса, переход между фазами), делегирующий:
  - **`MoleBreakExecutor`** — фактическое накопление прогресса, интеграция с `MoleSharedBreakPool` (кооперативное копание ордой), сетевые пакеты трещин и разрушение блоков.
  - **`MoleTunnelPlanner`** — выбор следующего блока для тоннелей 1×2/1×3, ступенек, выхода из воды/ущелий и обхода защищённых блоков.
- **`MolePathingController`** + **`MoleNavigationHelper`** + **`MoleLadderHelper`** + **`MolePillarHelper`** — маршрутизация без прыжков (A* с лимитом 40 блоков и backoff), подъём по лестницам и подкоп изолированных 1×1-столбов.
- **`MoleOreController`** + **`MoleOreHelper`** — поиск и выработка связанных рудных жил в режиме простоя.
- **`MoleTargetGoal`**, **`MoleHurtByTargetGoal`**, **`MoleAttackGoal`**, **`MoleWanderGoal`** — AI-цели в `GoalSelector` / `TargetSelector`.

### 2.4. Модуль Верблюда-камикадзе (`module/camel/kamikaze/`)
- **`KamikazeModule`** — базовые параметры (1 HP), фильтрация урона (только игрок, снежки и яйца + пропуск `BYPASSES_INVULNERABILITY`), отключение отбрасывания от взрывов (`ignoresExplosionKnockback`), обработка смерти и тиков.
- **`KamikazeController`** — машина состояний `SLEEPING -> ACTIVE -> DETONATED`, проверка прямой видимости (20 блоков), расчёт баллистического либо прямолинейного горизонтального прыжка (`|ΔY| ≤ 1.0`, временное `NoGravity`), контроль посадки и триггер детонации.
- **`KamikazeExplosionHelper`** — расчёт и выполнение взрыва (`5× TNT` во сне / `10× кристаллов Энда` в активном состоянии).
- **`KamikazeRuntimeState`** — фаза, таймеры прыжка и полёта без гравитации, целевой вектор.

### 2.5. Модули Пчёл (`module/bee/`)
- **`BeeModule`** — общая база и утилиты избегания жидкостей (`WATER`, `LAVA`, `POWDER_SNOW`).
- **Малютка (`module/bee/tiny/`):** `TinyBeeModule`, `TinyBeeController`, `TinySwarmHiveManager` (`O(1)`-кэш численности ульев до 25, поводок 28 блоков, пополнение при близости игрока, бездомная стая и переселение), `TinyBeeAttackGoal`, `TinyBeeWanderGoal`, пробитие иммунитета нежити к `POISON` через thread-local в `LivingEntityMixin`.
- **Пуфик (`module/bee/pufik/`):** `PufikBeeModule`, `PufikBeeController` (3D-полёт, синхронизированное покачивание на седле, приручение 1–10 цветами, ломка `#minecraft:leaves`), `PufikRuntimeState`, `PufikFleeTinyBeesGoal`, `PufikFollowOwnerGoal`, `PufikFlockGoal`, `PufikBeeWanderGoal`.

### 2.6. Клиентский конвейер рендеринга (`src/client/`)
Клиент изолирован в отдельном source set (`loom.splitEnvironmentSourceSets()`):
- **`CustomMobRendererHook`** — полиморфный интерфейс, который реализуют клиентские Mixin-ы рендереров конкретных мобов (`ZombieRendererMixin`, `CamelRendererMixin`).
- **`LivingEntityRendererMixin`** — общий перехватчик `LivingEntityRenderer.render(...)` и `scale(...)`: делегирует кастомный рендер/подмену модели и применяет масштаб модели и радиуса тени из `MobModule`.
- **Крот (GeckoLib 4):** `ZombieRendererMixin` делегирует рендер в `MoleZombieGeoRenderer` (`GeoReplacedEntityRenderer<Zombie, MoleZombieGeoAnimatable>`) с сохранением всех 3 UUID-текстур (`undeadminer_a/b/c`), слоем свечения фонаря (`MoleHeadlampGeoLayer`), слоем удержания кирки (`MoleHeldItemGeoLayer`) и 6 анимациями (`idle`, `walk`, `chase`, `mining`, `attack`, `climb`).
- **Верблюд-камикадзе (GeckoLib 4):** `CamelRendererMixin` делегирует рендер в `KamikazeCamelGeoRenderer` (`GeoReplacedEntityRenderer<Camel, KamikazeCamelGeoAnimatable>`) с `AutoGlowingGeoLayer` для светящихся глаз и контроллером анимаций (`sleep`, `flight`, `anger`).
- **Пуфик (3D-седло):** `BeeRendererMixin` добавляет `PufikSaddleLayer`, привязанный к кости `BeeModel.bone` через `BeeModelAccessor`, что синхронизирует седло с масштабом `4.0×` и покачиванием тела.

## 3. Пирамида тестирования

| Уровень | Расположение | Инструменты | Назначение |
| --- | --- | --- | --- |
| Static Analysis | `config/checkstyle/` | Checkstyle 10 | Единый стиль кода, защита от неиспользуемых импортов, табов и типовых багов |
| Unit & Benchmark | `src/test/` | JUnit 5, `fabric-loader-junit` | Быстрая проверка чистой логики модулей, реестра, расчётов и распределения рандомайзера |
| Live GameTests | `src/gametest/` | Fabric GameTest + `player-simulator` | Реальная физика, ИИ, копание, прыжки, взрывы и граничные симуляции на живом сервере |
| Stress Tests | `src/gametest/` (`-Pstress`) | Fabric GameTest + метрики тиков | Нагрузочное тестирование орд и ботов с контролем MSPT, P95, max tick и Heap |

Общие примитивы GameTest-арен (боты, отслеживание блоков, уборка сущностей, сбор метрик MSPT/RAM) сосредоточены в `IsDeathTestHelper`, а `MoleTestHelper` и `CamelTestHelper` предоставляют доменные фасады для конкретных мобов.

## 4. Как добавить новый модуль моба

1. **Серверная логика:**
   - Создайте пакет `module/<mob>/<module_name>/` и класс, реализующий `MobModule` (или наследующий `ZombieModule` / `CamelModule`).
   - Зарегистрируйте модуль в `ModuleRegistry`.
   - При необходимости новых хуков движка добавьте минимальный метод по умолчанию в `MobModule` и один точечный Mixin в `src/main/java/.../mixin/` (зарегистрировав его в `isdeath.mixins.json`).
2. **Клиентская визуализация (если нужна):**
   - Создайте пакет `client/render/<mob>/<module_name>/`.
   - Если для этого типа моба ещё нет Mixin-а рендерера, добавьте его и реализуйте `CustomMobRendererHook` (`LivingEntityRendererMixin` править не нужно).
   - Поместите текстуры/модели/анимации в `src/client/resources/assets/isdeath/`.
3. **Тесты:**
   - Добавьте юнит-тесты в `src/test/java/.../module/<mob>/<module_name>/`.
   - Добавьте живые серверные GameTests в `src/gametest/java/.../gametest/<mob>/<module_name>/`, переиспользуя `IsDeathTestHelper`.
4. **Проверка:**
   - Выполните `./scripts/build.sh` и убедитесь, что Checkstyle, JUnit и все GameTests прошли без предупреждений и ошибок.
