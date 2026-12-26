# Архітектура Is Death

Документ описує будову мода, життєвий цикл модулів мобів, клієнтський конвеєр рендерингу та піраміду тестування.

## 1. Загальна схема взаємодії

```mermaid
flowchart TD
    Spawn["Спавн моба / команда /isdeath spawn"] --> Service["MobModuleSpawnService"]
    Service --> Randomizer["ModuleGridRandomizer (16x16)"]
    Service --> NoneChance["NoneChanceService (1%-10% на гравця)"]
    Service --> Registry["ModuleRegistry (EntityType -> List of MobModule)"]
    Service --> Data["IsDeathMobData (NBT + SynchedEntityData)"]

    Data --> ServerMixins["Серверні Mixins (Mob, LivingEntity, Entity, Bee, Camel, LlamaSpit, ...)"]
    ServerMixins --> ActiveModule["Активний MobModule (Mole / Kamikaze / Tiny / Pufik / Minigun / Surprise / Stubs)"]
    ActiveModule --> Controllers["Контролери поведінки та RuntimeState"]

    Data -->|SynchedEntityData| ClientHooks["LivingEntityRendererMixin -> CustomMobRendererHook + scale"]
    ClientHooks --> MoleRender["ZombieRendererMixin -> MoleZombieGeoRenderer (GeckoLib 4)"]
    ClientHooks --> KamikazeRender["CamelRendererMixin -> KamikazeCamelGeoRenderer (GeckoLib 4)"]
    ClientHooks --> LlamaRender["LlamaRendererMixin -> MinigunLlama / SurpriseLlama GeoRenderers (GeckoLib 4)"]
    ClientHooks --> BeeRender["BeeRendererMixin -> PufikSaddleLayer (BeeModel.bone)"]
```

## 2. Ключові підсистеми

### 2.1. Реєстр і контракт модуля (`module/`)
- **`MobModule`** — єдиний інтерфейс для всіх модулів. Визначає `getId()`, `supports(Mob)`, `supportsEntityType(EntityType<?>)`, хуки життєвого циклу (`onAttach`, `onTick`, `onBeforeSave`, `onCleanup`), бойові/фізичні перехоплювачі (`interceptHurt`, `adjustIncomingDamageAfterMagic`, `ignoresExplosionKnockback`, `canAcceptPassenger`, `onLlamaSpitHitEntity`, `handleCustomBeeAttack` тощо) та масштабування (`getWidthScale`, `getHeightScale`, `getShadowScale`).
- **`ModuleRegistry`** — глобальний реєстр модулів із версіонуванням (`generation`) для миттєвої інвалідації кешів у `MobMixin`.
- **`IsDeathMobData` / `IsDeathPlayerData`** — duck-інтерфейси, що впроваджуються через Mixin у `Mob` та `ServerPlayer`.
  - У `Mob` зберігаються `rolled`, `moduleId` (синхронізується через `SynchedEntityData`), `actionFlags` (бітова маска анімацій/станів), поколіннєвий кеш `MobModule` та `CompoundTag`-стан.
  - У `ServerPlayer` зберігається персональний шанс `none` (`1..10%`), що переноситься між вимірами та скидається при смерті (`PlayerEventsHandler`, `ServerPlayerMixin`).

### 2.2. Спавн і 16×16-рандомайзер (`spawn/`, `random/`)
- **`MobModuleSpawnService`** перехоплює завантаження сутностей (`ServerEntityEvents.ENTITY_LOAD`) і керує явним/випадковим спавном з `/isdeath spawn`.
- **`ModuleGridRandomizer`** будує детерміновану 4-шарову сітку `16×16` (256 клітин) із каскадом тай-брейкерів (кількість → парні шахові клітини → 3 верхні + 3 нижні рядки → `luckyTieFailure`).
- **`GridPngExporter`** кодує зіграну сітку в 256×256 RGB PNG у директорію `random_png/`.

### 2.3. Модулі мобів
- **Зомбі — Крот (`module/zombie/mole/`):** `MoleModule`, `MoleRuntimeState`, `MoleMiningController`, `MoleBreakExecutor`, `MoleSharedBreakPool`, `MoleTunnelPlanner`, `MolePathingController`, `MoleNavigationHelper`, `MoleLadderHelper`, `MolePillarHelper`, `MoleOreController`, `MoleOreHelper` + AI-цілі (`MoleAttackGoal`, `MoleTargetGoal`, `MoleHurtByTargetGoal`, `MoleWanderGoal`).
- **Верблюд — Камікадзе (`module/camel/kamikaze/`):** `KamikazeModule`, `KamikazeController`, `KamikazeExplosionHelper`, `KamikazeRuntimeState` — сон до виявлення гравця в радіусі 20 блоків, прямий або балістичний стрибок і підрив (`5× TNT` у сні / `10×` кристалів в активному стані).
- **Бджоли (`module/bee/`):**
  - **Малютка (`tiny/`):** масштаб `0.35×`, 2 HP, прив'язка до вулика (до 25 особин, поповнення, бездомна зграя), уникнення рідин, пробиття імунітету нежиті до отрути, зараження сусідніх звичайних бджіл.
  - **Пуфик (`pufik/`):** масштаб `4.0×`, 300 HP, мирний, приручення 1–10 квітами, 3D-польоти в сідлі з синхронізованим гойданням, ламання `#minecraft:leaves`, міграція зграями й втеча від Малюток.
- **Лами (`module/llama/`):**
  - **Мініган (`minigun/`):** 100 HP (50 сердець), пасивний Resistance II без іконки ефекту, розкрутка + надшвидкі черги плювків, ламання міцності щита й броні, виснаження на 10 с після 100 пострілів (`fall_down` → `exhausted` → `stand_up`), заборона їзди верхи.
  - **Нежданчик (`surprise/`):** хаотичні плювки з випадковими ефектами зілля, 4 бокові колби самобафів (скидаються по одній раз на 10 с у бою, коли стоїть, зникають з 3D-моделі й поповнюються після використання всіх 4), заборона їзди верхи.

### 2.4. Клієнтський конвейєр рендерингу (`src/client/`)
Клієнт ізольовано в окремому source set (`loom.splitEnvironmentSourceSets()`):
- **`CustomMobRendererHook`** + **`LivingEntityRendererMixin`** — єдина точка делегування GeckoLib-рендерерів (`ZombieRendererMixin`, `CamelRendererMixin`, `LlamaRendererMixin`) та масштабування моделі й тіні.
- **GeckoLib 4 рендерери:** `MoleZombieGeoRenderer` (3 UUID-скіни, фонарик, кирка), `KamikazeCamelGeoRenderer` (glowmask очей), `MinigunLlamaGeoRenderer` (2 незалежні контролери `body` + `weapon`, glowmask), `SurpriseLlamaGeoRenderer` (3 незалежні контролери `move` + `action` + `flask`, рандомні кольори 7 колб).
- **Пуфик:** `BeeRendererMixin` додає `PufikSaddleLayer`, прив'язаний до анімованої кістки `BeeModel.bone` через `BeeModelAccessor`.

## 3. Піраміда тестування

| Рівень | Розташування | Інструменти | Призначення |
| --- | --- | --- | --- |
| Static Analysis | `config/checkstyle/` | Checkstyle 10 | Єдиний стиль коду та захист від зайвих імпортів |
| Unit & Asset | `src/test/` | JUnit 5, `fabric-loader-junit` | Перевірка логіки, контрактів, активів GeckoLib, рандомайзера та фізики |
| Live GameTests | `src/gametest/` | Fabric GameTest + `player-simulator` | Жива фізика, AI, NBT, команди, крос-моб взаємодії на реальному сервері |
| Stress Tests | `src/gametest/` (`-Pstress`) | Fabric GameTest + метрики тиків | Навантажувальні сценарії з контролем MSPT, P95, max tick і Heap |
