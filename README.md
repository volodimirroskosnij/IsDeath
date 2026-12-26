# Is Death

Модульний Fabric-мод для **Minecraft 1.20.1**, який додає кастомні варіанти мобів із власним ШІ, 3D-моделями та системою випадкового спавну.

## Моби

- **Зомбі — Крот (`mole`)**: бачить гравця крізь стіни (96 блоків), копає 1×2 / 1×3 тунелі, підкопує стовпи, видобуває руду в простої, має імунітет до сонця, падіння та рідин, а також 3D-модель зі світловим ліхтарем і анімаціями на GeckoLib 4.
- **Верблюд — Камікадзе (`kamikaze`)**: 1 HP, імунітет до всього крім атак гравця, сніжків та яєць; спить до виявлення гравця (20 блоків), стрибає в ціль і вибухає (`5× TNT` уві сні / `10× кристалів Енду` в активному стані), має 3D-модель та анімації на GeckoLib 4.

## Залежності (Minecraft 1.20.1 / Fabric)

- **Fabric Loader** `>= 0.20.1` — [fabricmc.net](https://fabricmc.net/use/installer/)
- **Fabric API** `0.92.12+1.20.1` — [Modrinth](https://modrinth.com/mod/fabric-api/versions?g=1.20.1&l=fabric)
- **GeckoLib** `>= 4.8.0` (протестовано на `4.8.6`) — [Modrinth](https://modrinth.com/mod/geckolib/versions?g=1.20.1&l=fabric)
- **Java 17+**

## Команда

```text
/isdeath spawn <mob> <module|?> [count] [gridMask]
```

## Документація

- [Історія змін](CHANGELOG.md)
- [Архітектура](docs/ARCHITECTURE.md)
- [Розробка та збірка](CONTRIBUTING.md)
