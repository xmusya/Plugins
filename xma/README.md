# xma (xmusya-additions)

Плагин «vanilla+» ускорений для **Paper/Leaf 26.3**. Без Gradle/Maven.
Все ускорения включаются/выключаются и настраиваются в `config.yml`,
работают только в мирах из списка `worlds` (пусто = все миры).

## Что ускоряет

| Механика | Как | Конфиг |
|---|---|---|
| Печки / доменная / коптильня | `FurnaceStartSmeltEvent` → cookTime / multiplier | `furnaces` |
| Зельеварка | таймер (400т) опускается до 400/mult, ваниль сама завершает | `brewing` |
| Хопперы | `setTransferCooldown` (ваниль 8) | `hoppers` |
| Рыбалка | `FishHook.setWaitTime` / multiplier, **стакается с «Приманкой»** | `fishing` |
| Овцы: шерсть | после стрижки `setSheared(false)` через N тиков | `sheep` |
| Детёныши | `Ageable.setAge` быстрее | `babies` |
| Урожай / трава / листва | `randomTickSpeed` (ваниль 3) | `crops` |
| Бартер пиглинов | **мгновенный**: золото у пигина → сразу лут | `barter` |
| Торговцы у ботов | убивают `WANDERING_TRADER` в радиусе от игроков с тегом | `bots` |
| Железный голем | убирает мак из дропа (шанс настраивается) | `iron-golem` |
| Вагонетки | множитель скорости + разгон за каждый блок | `minecarts` |

## Команды

- `/xma reload` — перечитать config.yml на живом сервере.
- `/xma status` — текущие значения.
- Алиасы: `/xmusyaadditions`, `/xadd`. Право: `xma.admin` (по умолчанию op).

## Установка

1. `BuiltPlugins/xma-1.0.0.jar` → `<сервер>/plugins/`.
2. Полный перезапуск сервера (не `/reload`).
3. Правки — в `plugins/xma/config.yml`, затем `/xma reload`.

## Заметки / ограничения

- **Бартер**: скорость анимации зашита в коде, поэтому сделан «мгновенный»
  (перехват `EntityPickupItemEvent` у пигина). Лут берётся из `barter.outcomes`
  (по умолчанию повторяет ванильный бартер). Если рядом нет игрока — падает у пигина.
- **Зельеварка**: двигаем таймер через `BrewingStand#setBrewingTime`, рецепт
  подбирает сама ваниль (никакой реимплементации зелий).
- **Хопперы/зельеварки** сканируются в чанках вокруг игроков
  (`scan-chunk-radius`, `scan-interval-ticks`) — реже = меньше нагрузка на слабый сервер.
- **randomTickSpeed** влияет на весь мир (не только урожай) — это ожидаемо.
- Сборка: `./build.sh` (JDK 25 из `../.toolchain`, paper-api 26.3).

## Сборка

```bash
cd xma
TC=/путь/к/.toolchain ./build.sh   # → BuiltPlugins/xma-<version>.jar
```
Версия берётся из `src/main/resources/plugin.yml`.