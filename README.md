**EventMine** — Flexible Event System for Minecraft Servers! ⛏️💎

Bring unique activities, rewards and experiences to your Minecraft server with **EventMine** — a configurable, expandable event plugin featuring scheduled mining events, treasure hunts, animated rewards, world protection and full multi-language support.

Create engaging server events for your players with automatic scheduling, custom locations, protection systems, GUI reward management and modern Bukkit-based server compatibility.

---

## 🚀 **Why EventMine?**

- ⛏️ **Multiple event types** — Obsidian Mine and Treasure Vault (Treasure Hunt)
- 🗺️ **Flexible locations** — Fixed coordinates or random spawn within a radius
- 🛡️ **World protection & restoration** — Automatic block protection and terrain cleanup
- 🎁 **Advanced reward system** — Configurable drops, chances, GUI reward storage and animated item drops
- 🖥️ **Modern displays** — Floating text with timers, remaining blocks and durability
- 🌍 **Automatic language detection** — Supports player client language + editable translation files
- ⚙️ **Deeply configurable** — Timers, materials, sounds, colors (including hex), messages, sizes and more
- 🔌 **Lightweight & performance-friendly** — Clean scheduling and region-aware design
- 📅 **Scheduled events** — Automatic cycles with configurable respawn and duration timers

---

## 🎲 **Available Events**

### ⛏️ **Obsidian Mine**
- Spawns a customizable mine made of Obsidian, Crying Obsidian, Gilded Blackstone and more
- Configurable size, material weights and drop tables
- Players mine the blocks to receive money, resources and rare items
- Real-time floating display showing remaining time and blocks left
- Full protection radius — players cannot place or break protected blocks nearby
- Automatic terrain restoration after the event ends
- Sounds, broadcasts and visual feedback

### 🏛️ **Treasure Vault (Treasure Hunt)**
- Builds an atmospheric structure with pillars, decorations and a central breakable core
- Players must break the central block (configurable hits + required tool)
- Animated reward drops with configurable velocity and timing
- Rich drop tables with chances, min/max amounts and many rare items
- Protection zones (no-build / no-break)
- Floating durability and timer displays
- Perfect for competitive or cooperative server events

---

## ⚡ **Platform & Version Support**

| Platform              | Status          |
|-----------------------|-----------------|
| Spigot                | ✅ Supported    |
| Paper                 | ✅ Supported    |
| Purpur                | ✅ Supported    |
| Bukkit-based forks    | ✅ Supported    |
| Folia                 | 🔜 Planned      |

**Minecraft versions:** `1.16.5 – 26.x`  
**Java requirement:** Compatible with the Java version required by your server (plugin is compiled for broad compatibility)

---

## 📦 **Dependencies**

| Plugin / Service       | Status     | Purpose                              |
|------------------------|------------|--------------------------------------|
| None required          | —          | Fully standalone                     |
| Vault (optional)       | Optional   | Economy support for money rewards    |
| PlayerPoints (optional)| Optional   | Alternative point-based rewards      |

---

## 🌍 **Available Languages**

- 🇬🇧 English (`en_US`)
- 🇷🇺 Russian (`ru_RU`)
- 🇩🇪 German (`de_DE`)
- 🇪🇸 Spanish (`es_ES`)
- 🇫🇷 French (`fr_FR`)
- 🇺🇦 Ukrainian (`uk_UA`)

Language is automatically detected from the player’s Minecraft client language (`settings.language: auto`).  
You can also force a specific language or edit any translation file freely.

---

## ⚙️ **Configuration & Customization**

Almost everything is configurable:

- Event schedules, respawn times and durations
- Mine size, materials and material weights
- Treasure structure appearance and core durability
- Drop tables, chances, min/max amounts
- GUI reward storage
- Protection radii and blocked blocks
- Floating displays and text
- Sounds, volumes and pitches
- Messages, prefixes and color scheme (including hex colors `#RRGGBB`)
- Random or fixed spawn locations
- Broadcast timing

---

## 📋 **Commands**

| Command                          | Description                              | Permission          |
|----------------------------------|------------------------------------------|---------------------|
| `/eventmine`                     | Show current and upcoming event status   | Default             |
| `/eventmine reload`              | Reload config, languages and rewards     | `eventmine.admin`   |
| `/eventmine obsidian create`     | Manually create the Obsidian Mine        | `eventmine.admin`   |
| `/eventmine obsidian remove`     | Remove the Obsidian Mine                 | `eventmine.admin`   |
| `/eventmine obsidian tp`         | Teleport to the Obsidian Mine            | `eventmine.admin`   |
| `/eventmine treasure create`     | Manually create the Treasure Vault       | `eventmine.admin`   |
| `/eventmine treasure remove`     | Remove the Treasure Vault                | `eventmine.admin`   |
| `/eventmine treasure tp`         | Teleport to the Treasure Vault           | `eventmine.admin`   |
| `/eventmine rewards`             | Open the reward storage GUI              | `eventmine.admin`   |
| `/eventmine chances`             | Adjust reward chances in GUI             | `eventmine.admin`   |

Aliases: `/em`

---

## 🔐 **Permissions**

| Permission         | Description                                      | Default |
|--------------------|--------------------------------------------------|---------|
| `eventmine.admin`  | Full administrative access (all management commands) | OP      |

---

## 💡 **Development & Support**

EventMine is actively developed and designed to grow.

- Found a bug or have a suggestion? → Join our Discord
- Want to help with translations? → Contact us on Discord
- Want to contribute? → Visit the GitHub repository

**License:** MIT

---

**EventMine is built to grow. New events, new seasons and new experiences are just the beginning!**

---

<details>
<summary><strong>Русская версия (Russian version) ▼</strong></summary>

# **EventMine** — Гибкая система игровых событий для Minecraft-серверов! ⛏️💎

Добавьте на свой сервер уникальные активности, награды и впечатления с помощью **EventMine** — настраиваемого и расширяемого плагина событий с шахтёрскими ивентами, охотой за сокровищами, анимированными наградами, защитой мира и полной поддержкой нескольких языков.

Создавайте увлекательные серверные мероприятия для игроков с автоматическим расписанием, кастомными локациями, системой защиты, GUI-управлением наградами и совместимостью с современными Bukkit-серверами.

## 🚀 **Почему EventMine?**

- ⛏️ **Несколько типов событий** — Obsidian Mine и Treasure Vault (Охота за сокровищами)
- 🗺️ **Гибкие локации** — Фиксированные координаты или случайный спавн в радиусе
- 🛡️ **Защита и восстановление мира** — Автоматическая защита блоков и очистка территории
- 🎁 **Продвинутая система наград** — Настраиваемые дропы, шансы, GUI-хранилище наград и анимация выпадения
- 🖥️ **Современные дисплеи** — Парящий текст с таймерами, оставшимися блоками и прочностью
- 🌍 **Автоопределение языка** — Поддержка языка клиента игрока + редактируемые файлы переводов
- ⚙️ **Глубокая настройка** — Таймеры, материалы, звуки, цвета (включая hex), сообщения, размеры и многое другое
- 📅 **Автоматические события** — Циклы с настраиваемым временем респавна и длительностью

## 🎲 **Доступные события**

### ⛏️ **Obsidian Mine (Обсидиановая шахта)**
- Спавнит настраиваемую шахту из обсидиана, плачущего обсидиана, позолоченного чернокамня и других блоков
- Настраиваемый размер, веса материалов и таблицы дропа
- Игроки добывают блоки и получают деньги, ресурсы и редкие предметы
- Парящий дисплей с оставшимся временем и количеством блоков
- Полная защита радиуса — нельзя ставить и ломать защищённые блоки рядом
- Автоматическое восстановление территории после окончания
- Звуки, оповещения и визуальная обратная связь

### 🏛️ **Treasure Vault (Охота за сокровищами)**
- Строит атмосферную структуру с колоннами, декорациями и центральным разрушаемым ядром
- Игроки должны сломать центральный блок (настраиваемое количество ударов + требуемый инструмент)
- Анимированное выпадение наград с настраиваемой скоростью и интервалом
- Богатые таблицы дропа со шансами, min/max количеством и редкими предметами
- Зоны защиты (запрет строительства / разрушения)
- Парящие дисплеи прочности и таймера
- Отлично подходит для соревновательных и кооперативных ивентов

## ⚡ **Поддержка платформ и версий**

| Платформа              | Статус          |
|------------------------|-----------------|
| Spigot                 | ✅ Поддерживается |
| Paper                  | ✅ Поддерживается |
| Purpur                 | ✅ Поддерживается |
| Bukkit-ядра и форки    | ✅ Поддерживаются |
| Folia                  | 🔜 В планах     |

**Версии Minecraft:** `1.16.5 – 26.x`

## 📦 **Зависимости**

| Плагин / Сервис        | Статус       | Назначение                           |
|------------------------|--------------|--------------------------------------|
| Не требуется           | —            | Полностью автономный                 |
| Vault (опционально)    | Опционально  | Поддержка экономики для денежных наград |
| PlayerPoints (опционально) | Опционально | Альтернативная система очков         |

## 🌍 **Доступные языки**

- 🇬🇧 English (`en_US`)
- 🇷🇺 Русский (`ru_RU`)
- 🇩🇪 Deutsch (`de_DE`)
- 🇪🇸 Español (`es_ES`)
- 🇫🇷 Français (`fr_FR`)
- 🇺🇦 Українська (`uk_UA`)

Язык определяется автоматически по языку клиента игрока (`settings.language: auto`).  
Вы можете принудительно указать один язык или свободно редактировать любые файлы переводов.

## ⚙️ **Настройка**

Почти всё можно настроить:

- Расписание событий, время респавна и длительность
- Размер шахты, материалы и их веса
- Внешний вид структуры сокровищницы и прочность ядра
- Таблицы дропа, шансы, min/max количество
- GUI-хранилище наград
- Радиусы защиты и запрещённые блоки
- Парящие дисплеи и текст
- Звуки, громкость и высоту тона
- Сообщения, префиксы и цветовую схему (включая hex `#RRGGBB`)
- Случайные или фиксированные локации спавна
- Время оповещений

## 📋 **Команды**

| Команда                          | Описание                                      | Право               |
|----------------------------------|-----------------------------------------------|---------------------|
| `/eventmine`                     | Показать статус текущего и следующего события | По умолчанию        |
| `/eventmine reload`              | Перезагрузить конфиг, языки и награды         | `eventmine.admin`   |
| `/eventmine obsidian create`     | Вручную создать Обсидиановую шахту            | `eventmine.admin`   |
| `/eventmine obsidian remove`     | Удалить Обсидиановую шахту                    | `eventmine.admin`   |
| `/eventmine obsidian tp`         | Телепортироваться к шахте                     | `eventmine.admin`   |
| `/eventmine treasure create`     | Вручную создать Сокровищницу                  | `eventmine.admin`   |
| `/eventmine treasure remove`     | Удалить Сокровищницу                          | `eventmine.admin`   |
| `/eventmine treasure tp`         | Телепортироваться к сокровищнице              | `eventmine.admin`   |
| `/eventmine rewards`             | Открыть GUI хранилища наград                  | `eventmine.admin`   |
| `/eventmine chances`             | Настроить шансы наград в GUI                  | `eventmine.admin`   |

Алиасы: `/em`

## 🔐 **Права**

| Право              | Описание                                         | По умолчанию |
|--------------------|--------------------------------------------------|--------------|
| `eventmine.admin`  | Полный доступ к управлению событиями и наградами | OP           |

## 💡 **Разработка и поддержка**

EventMine активно развивается и создан с расчётом на расширение.

- Нашли ошибку или есть идея? → Discord
- Хотите помочь с переводом? → Напишите в Discord
- Хотите внести вклад? → GitHub

**Лицензия:** MIT

---

**EventMine — проект, который будет развиваться вместе с вашим сервером. Новые события, новые сезоны и новые впечатления — это только начало!**

</details>