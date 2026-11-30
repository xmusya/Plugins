# antihack

Плагин для **Paper/Leaf 26.3**: запрещает обычным игрокам админские/ванильные
команды (`/give`, `/enchant`, `/gamemode`, `/tp` и т.д.). Без Gradle/Maven.

## Как работает

- Ловит `PlayerCommandPreprocessEvent` (до выполнения команды).
- Если команда из списка `commands` и у игрока **нет** права `antihack.bypass` —
  команда отменяется, игроку шлётся `message`.
- Кто имеет `antihack.bypass` (по умолчанию **op**) — не ограничен.

## Конфиг (`plugins/antihack/config.yml`)

- `enabled` — общий выключатель.
- `message` — сообщение при отказе (`&`-цвета).
- `commands` — **свой** список запрещённых команд (внутри уже встроенный набор).
  Удали лишнее или добавь своё. Регистр и `namespace:` не важны.

Обновление плагина само доливает новые ключи в конфиг (с сохранением твоих
значений и комментариев, копия `config.yml.bak`).

## Права

| Право | Кому | Что даёт |
|---|---|---|
| `antihack.bypass` | по умолчанию op | Обходит запрет (может всё) |
| `antihack.admin` | по умолчанию op | `/antihack reload|list` |

Выдать группе (пример для LuckPerms):
```
/lp group admin permission set antihack.bypass true
```

## Команды

- `/antihack reload` — перечитать конфиг.
- `/antihack list` — показать запрещённые команды.
- Алиасы: `/ah`.

## Установка

1. `BuiltPlugins/antihack-1.0.0.jar` → `<сервер>/plugins/`.
2. Полный перезапуск сервера.
3. Правки — в `config.yml`, затем `/antihack reload`.

## Сборка

```bash
cd antihack
TC=/путь/к/.toolchain ./build.sh   # → BuiltPlugins/antihack-<version>.jar
```