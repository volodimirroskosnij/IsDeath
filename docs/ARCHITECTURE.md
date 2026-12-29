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
    ServerMixins --> ActiveModule["Активний MobModule (Mole / Kamikaze / Tiny / Pufik / Minigun / Surprise / FatSheep / Sektant / FreakCat / Minmin / Silence / Phantom / Stubs)"]
    ActiveModule --> Controllers["Контролери поведінки та RuntimeState"]

    Data -->|SynchedEntityData| ClientHooks["LivingEntityRendererMixin -> CustomMobRendererHook + scale"]
    ClientHooks --> MoleRender["ZombieRendererMixin -> MoleZombieGeoRenderer (GeckoLib 4)"]
    ClientHooks --> KamikazeRender["CamelRendererMixin -> KamikazeCamelGeoRenderer (GeckoLib 4)"]
    ClientHooks --> LlamaRender["LlamaRendererMixin -> MinigunLlama / SurpriseLlama GeoRenderers (GeckoLib 4)"]
    ClientHooks --> SheepRender["SheepRendererMixin -> FatSheepGeoRenderer (3 стадії, GeckoLib 4)"]
    ClientHooks --> CowRender["CowRendererMixin -> SacredCow / CowGuardian GeoRenderers (GeckoLib 4)"]
    ClientHooks --> CatRender["CatRendererMixin -> FreakCatGeoRenderer + VictimRenderHelper (GeckoLib 4)"]
    ClientHooks --> SpiderRender["CaveSpiderRendererMixin -> MinminSpiderGeoRenderer (GeckoLib 4)"]
    ClientHooks --> CreeperRender["CreeperRendererMixin + EntityRendererMixin -> 0-cost hidden Silence"]
    ClientHooks --> BeeRender["BeeRendererMixin -> PufikSaddleLayer + PufikCargoChestLayer"]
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
  - **Пуфик (`pufik/`):** масштаб `4.0×`, 300 HP, мирний, приручення 1–10 квітами, 3D-польоти в сідлі з синхронізованим гойданням, 4 бічні скрині (`PufikCargoHelper`, по 2 на сторону), ламання `#minecraft:leaves`, міграція зграями й втеча від Малюток.
- **Лами (`module/llama/`):**
  - **Мініган (`minigun/`):** 100 HP (50 сердець), пасивний Resistance II без іконки ефекту, розкрутка + надшвидкі черги плювків, ламання міцності щита й броні, виснаження на 10 с після 100 пострілів (`fall_down` → `exhausted` → `stand_up`), заборона їзди верхи.
  - **Нежданчик (`surprise/`):** хаотичні плювки з випадковими ефектами зілля, 4 бокові колби самобафів (скидаються по одній раз на 10 с у бою, коли стоїть, зникають з 3D-моделі й поповнюються після використання всіх 4), заборона їзди верхи.
- **Вівця — Жирич (`module/sheep/fat/`):** 20 HP на старті, швидке поїдання трави/грядок/листя/сіна, ріст моделі й хітбоксу через 3 стадії аж до `5×5` блоків із падінням швидкості до повної нерухомості й голодування, 4× урон від вогню, стрижка зменшує розмір із ризиком зламати ножиці.
- **Корова — Сектант (`module/cow/sektant/`):** 1% Свята корова (вічний ефект «Тотем» `TotemBlessingEffect`, ходить по рідинах, тікає від гравців, роздає благословення в радіусі 10 блоків) + 99% Покровителі (10 сільських скінів, шукають Святу, оточують і захищають її, без дропу та розмноження).
- **Кіт — Фріки (`module/cat/freak/`):** зовні звичайний мирний кіт, що тікає від мобів; при наближенні впритул запускає 5-фазну невразливу катсцену (`rise → approach → flip → rip → return_normal`), розриває жертву навпіл і повертається в звичайного кота.
- **Печерний павук — Minmin (`module/spider/minmin/`):** масштаб `0.10×` (хітбокс `0.07×0.05`, дальність рендеру 48 блоків), `0.5 HP`, швидкість `0.34`, без звуку кроків, імунітет до падіння та тисняви (`maxEntityCramming`), уникнення води/лави, нульовий дроп, укуси суворо впритул (`0.1` урону без вібрації/відкидання/i-frames + 4 с летальної отрути, що пробиває імунітет павуків та нежиті), 24/7 агресія в радіусі 10 блоків із розподілом у разнобій, вільне 3D-повзання всередині павутини, орди по `5..30` особин із ексклюзивною прив'язкою (1 орда на 1 павутину-гніздо, автоспавн із гнізда раз на 4 с до ліміту, повідок ≤10 блоків, заповзання в гніздо без ворогів).
- **Кріпер — Тиша (`module/creeper/silence/`):** повна невидимість (ранній вихід у `EntityRendererMixin.shouldRender` з 0% GPU/VRAM, без тіні, вогню, підсвітки, частинок і стріл), повна беззвучність, хітбокс `0.6×2.0` (проходить у двері), проліт усіх снарядів наскрізь (`ProjectileMixin`), повний імунітет до зілль і відкидання, абсолютна невразливість (вбивають лише власний вибух, пустота або `/kill`), об’єднаний zero-alloc `O(P)` LOD-скан і миттєвий **німий вибух** сили `3.0` без попередження (навіть крізь стіни).
- **Курка — Фантом (`module/chicken/phantom/`):** зовні звичайна доросла курка (`0%` GPU/VRAM). Поки жива, у радіусі `100` блоків усі нові та існуючі тварини (`Animal`, `WaterAnimal`, `Bat`, включно з модульними, які втрачають усі здібності, але **зберігають свою 3D-модель, варіант/стадію та хітбокс** через розділення `getActiveModule` / `getVisualModule`; із захистом приручених, іменних, акваріумних `fromBucket()` та будь-яких модулів із `MobModule.isProtectedFromPhantomization`) стають фантомами, прив’язаними до її `UUID` (`O(1)` swap-remove трекінг, кластерна дедуплікація `24` блоки, черга замін `<= 4/тік`, `SavedData` для самоочищення вивантажених чанків, універсальний перенос варіантів через `VariantHolder<T>` та структурний захист від повторного навішування модулів у `MobMixin`). При будь-якому уроні, снаряді (пролітає далі) або фарм-взаємодії фантоми миттєво тихо зникають без звуку, дропу та XP; при смерті курки миттєво зникають усі її фантоми.

### 2.4. Клієнтський конвейєр рендерингу (`src/client/`)
Клієнт ізольовано в окремому source set (`loom.splitEnvironmentSourceSets()`):
- **`CustomMobRendererHook`** + **`LivingEntityRendererMixin`** — єдина точка делегування GeckoLib-рендерерів (`ZombieRendererMixin`, `CamelRendererMixin`, `LlamaRendererMixin`, `SheepRendererMixin`, `CowRendererMixin`, `CatRendererMixin`, `CaveSpiderRendererMixin`) та масштабування моделі й тіні.
- **GeckoLib 4 рендерери:** `MoleZombieGeoRenderer`, `KamikazeCamelGeoRenderer`, `MinigunLlamaGeoRenderer`, `SurpriseLlamaGeoRenderer`, `FatSheepGeoRenderer` (3 стадії + 16 кольорів/`jeb_`), `SacredCowGeoRenderer` + `CowGuardianGeoRenderer` (10 варіантів), `FreakCatGeoRenderer` + `FreakCatVictimRenderHelper`, `MinminSpiderGeoRenderer` (emissive glowmask + 5 анімацій).
- **Пуфик:** `BeeRendererMixin` додає `PufikSaddleLayer` та `PufikCargoChestLayer`, прив'язані до анімованої кістки `BeeModel.bone` через `BeeModelAccessor`.

## 3. Піраміда тестування

| Рівень | Розташування | Інструменти | Призначення |
| --- | --- | --- | --- |
| Static Analysis | `config/checkstyle/` | Checkstyle 10 | Єдиний стиль коду та захист від зайвих імпортів |
| Unit & Asset | `src/test/` | JUnit 5, `fabric-loader-junit` | Перевірка логіки, контрактів, активів GeckoLib, рандомайзера та фізики |
| Live GameTests | `src/gametest/` | Fabric GameTest + `player-simulator` | Жива фізика, AI, NBT, команди, крос-моб взаємодії на реальному сервері |
| Stress Tests | `src/gametest/` (`-Pstress`) | Fabric GameTest + метрики тиків | Навантажувальні сценарії з контролем MSPT, P95, max tick і Heap |
