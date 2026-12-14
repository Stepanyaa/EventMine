**EventMine** — Flexible Event System for Minecraft Servers! ⛏️💎

Bring unique activities, rewards and experiences to your Minecraft server with **EventMine 3.0.0** — a configurable event plugin featuring mining events, treasure structures, supply drops and seasonal winter activities.

Create engaging server events with automatic scheduling, configurable spawn locations, world protection, reward management GUIs, animated effects and multi-language support.

***

## 🚀 **Why EventMine?**

*   ⛏️ **Five built-in event types** — Obsidian Mine, Treasure Vault, AirDrop, Frozen Mine and Ice Vault
*   🗺️ **Flexible locations** — Fixed coordinates or random spawn searches around a configurable center
*   🛡️ **World protection & restoration** — Protect event areas and restore temporary structures after events
*   🎁 **Advanced reward system** — Configurable drops, chances, min/max amounts and reward management GUIs
*   🖥️ **Modern displays** — Floating text, timers, boss bars, particles and sounds
*   🌍 **Automatic language detection** — Uses the player's Minecraft client language when a translation is available
*   ⚙️ **Deeply configurable** — Event timers, materials, sounds, messages, protection and spawn settings
*   📅 **Season scheduler** — Four seasons, weighted event selection and AUTO / MANUAL modes
*   🔌 **Optional integrations** — Vault, PlayerPoints, PlaceholderAPI and WorldGuard

***

## 🚀 Recommended Hosting

Need a reliable server to run **EventMine**? Try **[purrlybox](https://purrlybox.com/?ref=STEPANYA)** — fast Paper & Fabric hosting with 1-click Modrinth plugin installation and zero port forwarding.

Use code **`STEPANYA`** at checkout to get **40% off your first month** (or **3 months free** on yearly plans)!

***

## 🎲 **Available Events**

### ⛏️ **Obsidian Mine**

*   Spawns a customizable mine using configurable block materials and material weights
*   Supports fixed locations or random spawn searches
*   Players mine blocks to receive configured rewards, resources and effects
*   Displays remaining time and blocks
*   Protects the event area and restores the terrain when the event ends

### 🏛️ **Treasure Vault (Treasure Hunt)**

*   Builds a decorative treasure structure with a central breakable core
*   Configurable core durability and required tool
*   Animated reward drops with configurable reward tables and chances
*   Protection around the event structure
*   Floating durability and timer displays

### 🎁 **AirDrop**

*   Delivers a supply chest with a parachute and visual effects
*   Players compete to capture the drop and claim its rewards
*   Configurable flight, capture duration, radius, sounds and chest behaviour
*   Includes a winter-themed variant

### ❄️ **Frozen Mine**

*   Spawns a temporary winter-themed mine with configurable blocks and rewards
*   Supports event duration, effects and mob waves
*   Cleans up the event structure when the event ends

### 🧊 **Ice Vault**

*   Builds an ice-themed structure with a blue-ice core
*   Configurable durability, rewards and required tool
*   Includes visual effects, protection and event boss-bar display

***

## ⚡ **Platform & Version Support**

| Platform           | Status |
| ------------------ | ------ |
| Spigot             | ✅ Supported |
| Paper              | ✅ Supported |
| Purpur             | ✅ Supported |
| Bukkit-based forks | ✅ Supported |
| Folia              | ✅ Scheduler bridge included; test your server build |

**Minecraft versions:** No Minecraft version check, hard-coded minimum or maximum is enforced at startup. Versions newer than 26.4 (including 26.5 and later) are allowed to attempt startup.

**Compatibility note:** EventMine attempts to start on any server exposing the Bukkit API it uses. This does not guarantee compatibility if a future Minecraft release changes or removes an API used by the plugin; such changes may require an update.

**Java requirement:** Use the Java version required by your Minecraft server. EventMine is compiled for Java 8 bytecode compatibility.

***

## 📦 **Dependencies**

| Plugin / Service | Status | Purpose |
| ---------------- | ------ | ------- |
| None required | — | EventMine can run standalone |
| Vault | Optional | Economy support for configured money rewards |
| PlayerPoints | Optional | Alternative point-based rewards |
| PlaceholderAPI | Optional | EventMine placeholders |
| WorldGuard | Optional | Region-aware spawn and protection checks |

***

## 🌍 **Available Languages**

*   🇬🇧 English (`en_US`)
*   🇷🇺 Russian (`ru_RU`)
*   🇩🇪 German (`de_DE`)
*   🇪🇸 Spanish (`es_ES`)
*   🇫🇷 French (`fr_FR`)
*   🇺🇦 Ukrainian (`uk_UA`)

Language is detected from the player's Minecraft client locale when `settings.language: auto` is enabled. You can also force a specific language or edit any translation file.

***

## ⚙️ **Configuration & Customization**

Almost every part of the plugin can be configured:

*   Event schedules, respawn times and durations
*   Event worlds, fixed locations and random spawn centers / radii
*   Mine dimensions, materials and material weights
*   Treasure Vault structure, core durability and required tool
*   AirDrop flight, parachute, capture and chest settings
*   Frozen Mine and Ice Vault materials, rewards and effects
*   Reward tables, chances and min/max amounts
*   Protection radii and blocked blocks
*   Floating displays, boss bars, particles and sounds
*   Messages, prefixes and language files
*   Seasonal event weights and scheduler mode

Main files:

*   `config.yml` — plugin settings and event configuration
*   `seasons.yml` — seasons, event weights and scheduler settings
*   `rewards.yml` and `rewards/` — reward defaults and per-event reward files
*   `languages/*.yml` — translations

***

## 📋 **Commands**

Alias: `/em` (same as `/eventmine`).

| Command | Description | Permission |
| ------- | ----------- | ---------- |
| `/em` | Show current and upcoming event status | Everyone |
| `/em season` | Show the current season and scheduler mode | Everyone |
| `/em season auto` | Enable automatic calendar-based season selection | `eventmine.admin` |
| `/em season set <winter\|spring\|summer\|autumn>` | Set the season manually | `eventmine.admin` |
| `/em rewards` | Open event reward selection and reward storage | `eventmine.admin` |
| `/em chances` | Open reward chance settings | `eventmine.admin` |
| `/em reload` | Reload configuration, languages and rewards | `eventmine.admin` |
| `/em spawn <event> <create\|tp\|remove>` | Create, teleport to or remove an event | `eventmine.admin` |
| `/em spawn airdrop winter <create\|tp\|remove>` | Manage the winter AirDrop variant | `eventmine.admin` |

Supported event IDs for `/em spawn`: `obsidian`, `treasure`, `airdrop`, `frozen_mine`, `ice_vault`.

***

## 🔐 **Permissions**

| Permission | Description | Default |
| ---------- | ----------- | ------- |
| `eventmine.admin` | Full administrative access to events, rewards, settings and reload | OP |

***

## 💡 **Development & Support**

EventMine is actively developed and designed to grow.

*   Found a bug or have a suggestion? → Join our Discord
*   Want to help with translations? → Contact us on Discord
*   Want to contribute? → Visit the GitHub repository

**License:** MIT

***

**EventMine brings mining, exploration and seasonal activities together in one configurable event system!**

***

<details>
<summary>**Русская версия (Russian version) ▼**</summary>

# **EventMine 3.0.0** — Гибкая система игровых событий для Minecraft-серверов! ⛏️💎

Добавьте на свой сервер уникальные активности и награды с помощью **EventMine 3.0.0** — настраиваемого плагина с шахтами, сокровищницами, аирдропами и зимними сезонными событиями.

Создавайте игровые мероприятия с автоматическим расписанием, гибким поиском локаций, защитой мира, GUI управления наградами, визуальными эффектами и поддержкой нескольких языков.

## 🚀 **Почему EventMine?**

*   ⛏️ **Пять встроенных событий** — Obsidian Mine, Treasure Vault, AirDrop, Frozen Mine и Ice Vault
*   🗺️ **Гибкие локации** — Фиксированные координаты или случайный поиск вокруг заданного центра
*   🛡️ **Защита и восстановление мира** — Защита территории события и восстановление временных построек
*   🎁 **Система наград** — Настраиваемые дропы, шансы, min/max количество и GUI управления наградами
*   🖥️ **Визуальные эффекты** — Парящие надписи, таймеры, босс-бары, частицы и звуки
*   🌍 **Автоопределение языка** — Использует язык клиента Minecraft игрока, если доступен перевод
*   ⚙️ **Гибкая настройка** — Таймеры, материалы, звуки, сообщения, защита и параметры спавна
*   📅 **Сезонный планировщик** — Четыре сезона, веса событий и режимы AUTO / MANUAL
*   🔌 **Необязательные интеграции** — Vault, PlayerPoints, PlaceholderAPI и WorldGuard

## 🎲 **Доступные события**

### ⛏️ **Obsidian Mine (Обсидиановая шахта)**

*   Создаёт настраиваемую шахту из выбранных блоков с заданными весами генерации
*   Поддерживает фиксированную локацию или случайный поиск места
*   Игроки добывают блоки и получают настроенные награды, ресурсы и эффекты
*   Отображает оставшееся время и количество блоков
*   Защищает территорию и восстанавливает её после завершения события

### 🏛️ **Treasure Vault (Сокровищница)**

*   Строит декоративную структуру с разрушаемым центральным ядром
*   Настраиваемая прочность ядра и необходимый инструмент
*   Анимированное выпадение наград и гибкие таблицы дропа
*   Защита территории события
*   Парящие индикаторы прочности и времени

### 🎁 **AirDrop (Аирдроп)**

*   Доставляет сундук снабжения с парашютом и визуальными эффектами
*   Игроки соревнуются за захват точки и получение наград
*   Настраиваемые полёт, захват, радиус, звуки и поведение сундука
*   Доступен зимний вариант

### ❄️ **Frozen Mine (Ледяная шахта)**

*   Создаёт временную зимнюю шахту с настраиваемыми блоками и наградами
*   Поддерживает длительность события, эффекты и волны мобов
*   Удаляет временную структуру после завершения

### 🧊 **Ice Vault (Ледяное хранилище)**

*   Строит ледяную структуру с ядром из синего льда
*   Настраиваемая прочность, награды и необходимый инструмент
*   Визуальные эффекты, защита и босс-бар события

## ⚡ **Поддержка платформ и версий**

| Платформа | Статус |
| --------- | ------ |
| Spigot | ✅ Поддерживается |
| Paper | ✅ Поддерживается |
| Purpur | ✅ Поддерживается |
| Bukkit-ядра и форки | ✅ Поддерживаются |
| Folia | ✅ Добавлен scheduler bridge; проверьте конкретную сборку |

**Версии Minecraft:** Проверка версии Minecraft полностью отключена: нет жёсткого списка разрешённых версий, минимального или максимального ограничения. Версии новее 26.4, включая 26.5 и последующие, допускаются к запуску.

**Важно о совместимости:** EventMine пытается запуститься на сервере, предоставляющем используемый Bukkit API. Это не гарантирует работу при изменении или удалении API в будущих версиях Minecraft — такие изменения могут потребовать обновления плагина.

**Java:** Используйте версию Java, необходимую вашему серверу Minecraft. Байткод EventMine совместим с Java 8.

## 📦 **Зависимости**

| Плагин / Сервис | Статус | Назначение |
| --------------- | ------ | ---------- |
| Не требуется | — | EventMine может работать самостоятельно |
| Vault | Опционально | Экономика для денежных наград |
| PlayerPoints | Опционально | Альтернативная система очков |
| PlaceholderAPI | Опционально | Плейсхолдеры EventMine |
| WorldGuard | Опционально | Проверка регионов при поиске места и защите |

## 🌍 **Доступные языки**

*   🇬🇧 English (`en_US`)
*   🇷🇺 Русский (`ru_RU`)
*   🇩🇪 Deutsch (`de_DE`)
*   🇪🇸 Español (`es_ES`)
*   🇫🇷 Français (`fr_FR`)
*   🇺🇦 Українська (`uk_UA`)

При `settings.language: auto` язык определяется по языку клиента Minecraft, если соответствующий перевод доступен. Также можно задать язык вручную и редактировать файлы переводов.

## ⚙️ **Настройка**

Почти всё можно настроить:

*   Расписание событий, время респавна и длительность
*   Миры, фиксированные локации и параметры случайного поиска
*   Размер шахты, материалы и веса генерации
*   Структура Treasure Vault, прочность ядра и необходимый инструмент
*   Полёт AirDrop, парашют, захват и настройки сундука
*   Материалы, награды и эффекты Frozen Mine и Ice Vault
*   Таблицы наград, шансы, min/max количество
*   Радиусы защиты и запрещённые блоки
*   Парящие дисплеи, босс-бары, частицы и звуки
*   Сообщения, префиксы и файлы языков
*   Веса сезонных событий и режим планировщика

Основные файлы: `config.yml`, `seasons.yml`, `rewards.yml`, `rewards/` и `languages/*.yml`.

## 📋 **Команды**

Алиас: `/em` (эквивалент `/eventmine`).

| Команда | Описание | Право |
| ------- | -------- | ----- |
| `/em` | Показать статус текущего и предстоящих событий | Все |
| `/em season` | Показать текущий сезон и режим планировщика | Все |
| `/em season auto` | Включить автоматический выбор сезона по календарю | `eventmine.admin` |
| `/em season set <winter\|spring\|summer\|autumn>` | Установить сезон вручную | `eventmine.admin` |
| `/em rewards` | Открыть выбор события и хранилище наград | `eventmine.admin` |
| `/em chances` | Открыть настройки шансов наград | `eventmine.admin` |
| `/em reload` | Перезагрузить конфигурацию, языки и награды | `eventmine.admin` |
| `/em spawn <event> <create\|tp\|remove>` | Создать событие, телепортироваться к нему или удалить его | `eventmine.admin` |
| `/em spawn airdrop winter <create\|tp\|remove>` | Управлять зимним вариантом AirDrop | `eventmine.admin` |

Поддерживаемые ID событий для `/em spawn`: `obsidian`, `treasure`, `airdrop`, `frozen_mine`, `ice_vault`.

## 🔐 **Права**

| Право | Описание | По умолчанию |
| ----- | -------- | ------------ |
| `eventmine.admin` | Полное административное управление событиями, наградами и настройками | OP |

## 💡 **Разработка и поддержка**

EventMine развивается и рассчитан на дальнейшее расширение.

*   Нашли ошибку или есть идея? → Discord
*   Хотите помочь с переводом? → Напишите в Discord
*   Хотите внести вклад? → GitHub

**Лицензия:** MIT

***

**EventMine объединяет шахты, исследование и сезонные активности в единой настраиваемой системе событий!**

</details>
