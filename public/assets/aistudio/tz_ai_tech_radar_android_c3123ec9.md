# Техническое задание и план сборки: Локальное Android-приложение «TechRadar AI» (ИИ-агрегатор новостей, статей и книг)

> **Формат документа:** готовое ТЗ + поэтапный план разработки для передачи в [Google AI Studio (нативная сборка Android-приложений)](https://developer.android.com/blog/posts/build-native-android-apps-in-google-ai-studio) с использованием модели [Gemini 4 Neon](https://aistudio.google.com/docs/whats-new-gemini-4-neon) или [Gemini 4 Hydrogen](https://aistudio.google.com/docs/whats-new-gemini-4-hydrogen).

---

## 1. Анализ идеи, ограничения и важные нюансы до старта

### 1.1. Суть проекта
**TechRadar AI** — полностью локальное Android-приложение без собственного бэкенда. Оно работает напрямую с Gemini API по личному API-ключу пользователя, находит свежие материалы по IT, искусственному интеллекту, программированию, технологиям, бизнесу и книгам, раскладывает их по категориям, скачивает тексты и изображения в память телефона и позволяет читать всё это офлайн.

### 1.2. Что важно знать о тарифах и сборке (проверка реальности)
1. **Сборка без Android Studio действительно работает.** В [Google AI Studio доступна нативная сборка Android-приложений](https://developer.android.com/blog/posts/build-native-android-apps-in-google-ai-studio) прямо в браузере на **Kotlin + Jetpack Compose**: есть встроенный Android-эмулятор, прямая установка на телефон по USB через ADB, а также выгрузка проекта в ZIP или GitHub.
2. **Подписка Google AI Pro и API-ключ — разные вещи.** Потребительская подписка Pro даёт лимиты в веб-интерфейсе Gemini / AI Studio, но **не переносится** на API-ключ Gemini Developer API. Для запросов из самого Android-приложения действуют тарифы [Gemini Developer API Pricing](https://aistudio.google.com/docs/pricing) и лимиты [Rate Limits](https://aistudio.google.com/docs/rate-limits).
3. **Нюанс с выходом модели в интернет (Google Search Grounding) на бесплатном тарифе:**
   - Встроенный инструмент [Grounding with Google Search](https://aistudio.google.com/docs/google-search) на моделях Gemini 3 и выше включает **5 000 бесплатных поисковых запросов в месяц** на проекте с привязанным биллингом (Paid Tier, далее $14 за 1 000 запросов, базовый лимит 1 500 запросов в день).
   - На чистом **Free Tier** (без привязанной карты) [Grounding with Google Search может быть недоступен](https://aistudio.google.com/docs/pricing) для части моделей.
   - **Архитектурное решение в этом ТЗ:** заложить **гибридный движок сбора**. Если API-ключ поддерживает `google_search` + `url_context`, приложение использует их. Если приходит ошибка тарифа (или пользователь сам выбрал бесплатный режим), приложение автоматически переключается на **локальный RSS/Web-сборщик** на телефоне (OkHttp + Jsoup бесплатно скачивает свежие ленты с Habr, Hacker News, GitHub Trending, Dev.to, официальных блогов), а `gemini-3.1-flash-lite` (доступна бесплатно в рамках лимитов) фильтрует, переводит, делает выжимку и раскладывает всё по категориям. В обоих режимах запуск раз в 2–5 дней уложится в бесплатные квоты с огромным запасом.
4. **Выбор модели для парсинга:**
   - По умолчанию ставим [`gemini-3.1-flash-lite`](https://aistudio.google.com/docs/models/gemini-3.1-flash-lite) (стабильный ID, контекст 1 048 576 токенов, вывод до 65 536 токенов, поддерживает Structured Outputs, Function Calling, Thinking, URL Context и Grounding with Google Search).
   - По [рекомендациям Google по выбору моделей](https://aistudio.google.com/docs/choosing-a-model) также стоит поддержать переключение на `gemini-3.5-flash-lite` и бесплатную [`gemini-4-hydrogen`](https://aistudio.google.com/docs/whats-new-gemini-4-hydrogen) — поэтому в приложении будет экран **динамического списка и пинга моделей** прямо по API-ключу.
5. **Задел на продажу узкоспециализированных версий (White-Label):**
   - Категории, подкатегории, источники (RSS/сайты) и промпты **не хардкодятся в коде**, а хранятся как конфиг-пресет (JSON + таблицы БД). Чтобы сделать из этого приложения «радар для стоматологов», «радар для логистов» или «радар по авторынку», достаточно заменить один JSON-файл пресета и иконку приложения.

---

## 2. Технологический стек

Выбираем нативный стек Android, который стабильнее всего генерируется и компилируется в Google AI Studio:

| Слой | Технология / Библиотека | Зачем выбрана |
| :--- | :--- | :--- |
| Язык | **Kotlin** (Coroutines + Flow) | Стандарт Android, поддерживается нативно в AI Studio |
| UI | **Jetpack Compose + Material 3** | Декларативный UI, тёмная/светлая тема, меньше шаблонного кода |
| Архитектура | **MVVM + Clean Layers** (UI → ViewModel → Repository → Local/Remote) | Проще расширять и тестировать по этапам |
| Локальная БД | **Room (SQLite) + FTS4** | Надёжное офлайн-хранение статей, категорий, батчей + быстрый полнотекстовый поиск |
| Настройки и ключ | **DataStore Preferences** + шифрование ключа (Android Keystore) | Безопасное хранение API-ключа, выбранной модели и настроек |
| Сеть | **OkHttp 4** + **Kotlinx Serialization** | Прямые REST-запросы к Gemini API (`v1beta`) без конфликтов версий тяжёлых SDK |
| Парсинг и медиа | **Jsoup** + **Coil 3** | Извлечение `og:image`, чистого текста, RSS/Atom-лент и сохранение картинок на диск |
| Фон (опционально) | **WorkManager** | Мягкие напоминания или автообновление раз в 2–5 дней при подключении к Wi-Fi |
| Рендер текста | **Compose Markdown** (простой парсер заголовков, списков, блоков кода) | Удобное чтение технических статей и фрагментов кода офлайн |

**Минимальная версия Android:** `minSdk = 26` (Android 8.0+), `targetSdk = 35`.

---

## 3. Архитектура данных и локального хранилища

### 3.1. Сущности базы данных (Room)

1. **`SyncBatchEntity` (Таблица загрузок / батчей)**
   - `id: Long` (PK, autoGenerate)
   - `createdAt: Long` (Unix timestamp начала загрузки — ключевое поле для чистки по дате)
   - `modelUsed: String` (например, `gemini-3.1-flash-lite`)
   - `modeUsed: String` (`GROUNDING_SEARCH` | `RSS_HYBRID`)
   - `status: String` (`RUNNING` | `SUCCESS` | `PARTIAL` | `FAILED`)
   - `articlesCount: Int`
   - `mediaBytesSize: Long` (сколько байт картинок скачано в этом батче)
   - `errorMessage: String?`

2. **`CategoryEntity` (Категории и подкатегории)**
   - `id: String` (PK, стабильный slug, например `ai_news`, `articles_frameworks`)
   - `parentId: String?` (`null` для корневой категории, иначе ID родителя)
   - `title: String` (отображаемое название)
   - `iconName: String` (имя иконки Material Icons)
   - `searchPromptHint: String` (подсказка для ИИ, что именно искать в эту категорию)
   - `isEnabled: Boolean` (включать ли категорию при обновлении)
   - `sortOrder: Int`

3. **`ArticleEntity` (Сохранённые материалы)**
   - `id: Long` (PK, autoGenerate)
   - `batchId: Long` (FK → `SyncBatchEntity.id`, `ON DELETE CASCADE`)
   - `categoryId: String` (FK → `CategoryEntity.id`)
   - `contentType: String` (`NEWS` | `ARTICLE` | `BUG_CASE` | `BOOK` | `GUIDE`)
   - `title: String`
   - `summaryShort: String` (2–3 предложения для карточки в ленте)
   - `keyTakeawaysJson: String` (JSON-массив из 3–5 главных выводов)
   - `fullContentMarkdown: String` (подробный конспект/пересказ на русском с примерами кода и структурой)
   - `sourceName: String` (например, `Habr`, `Hacker News`, `Android Developers Blog`)
   - `sourceUrl: String` (уникальный индекс для защиты от дублей)
   - `remoteImageUrl: String?`
   - `localImagePath: String?` (путь вида `filesDir/media/batch_12/img_45.webp`)
   - `tagsJson: String` (JSON-массив тегов: `["Kotlin", "Compose", "LLM"]`)
   - `difficulty: String` (`BEGINNER` | `MIDDLE` | `ADVANCED` | `GENERAL`)
   - `publishedAt: Long?` (дата публикации оригинала)
   - `downloadedAt: Long` (дата сохранения на телефон)
   - `isRead: Boolean` (default `false`)
   - `isBookmarked: Boolean` (default `false`)

4. **`SourceFeedEntity` (Источники для бесплатного гибридного режима)**
   - `id: Long` (PK)
   - `name: String`
   - `url: String` (RSS/Atom/JSON URL)
   - `defaultCategoryId: String?`
   - `isEnabled: Boolean`

### 3.2. Файловое хранилище медиа и чистка по дате
- Все изображения (обложки статей, схемы, превью книг) скачиваются при синхронизации, сжимаются в WebP (максимум 1080px по ширине, качество 80%) и сохраняются в изолированные папки: `context.filesDir/media/batch_<batchId>/`.
- **Чистка «Удалить всё до даты X»:**
  - Пользователь выбирает дату в календаре (например, «удалить всё, что скачано до 15 ноября»).
  - Чекбокс **«Сохранить статьи из Избранного»** (по умолчанию включён).
  - Приложение сначала подсчитывает и показывает превью: *«Будет удалено 48 статей и 64 МБ изображений»*.
  - После подтверждения в одной транзакции удаляются статьи с `downloadedAt < cutoffTimestamp` (кроме избранных, если включён чекбокс), удаляются соответствующие файлы картинок с диска и осиротевшие пустые батчи.
- **Чистка по конкретному батчу:** в журнале загрузок можно удалить одну конкретную синхронизацию целиком в один клик.

---

## 4. ИИ-агент, протокол команд и пинг моделей

### 4.1. Динамический список моделей и «Пинг» по ключу
Для экрана настроек реализуется клиент к REST-методу [`GET /v1beta/models`](https://aistudio.google.com/api-reference/models):
- Запрос: `GET https://generativelanguage.googleapis.com/v1beta/models?key={API_KEY}&pageSize=100`
- Фильтрация: оставлять только модели, у которых в `supportedGenerationMethods` есть `"generateContent"`.
- Сортировка: наверх поднимать модели семейства `gemini-4-*`, `gemini-3.5-*`, `gemini-3.1-*`, `gemini-3-*`, помечая текущую выбранную и рекомендуемую (`gemini-3.1-flash-lite` / `gemini-3.5-flash-lite`).
- **Кнопка «Пропинговать модель»:**
  1. Отправляет лёгкий тестовый запрос `generateContent` (`"Reply with OK"`, `maxOutputTokens = 5`) → замеряет время ответа (мс) и проверяет, что ключ и модель живы.
  2. Отправляет второй лёгкий тест с `tools: [{"google_search": {}}]` → проверяет, доступен ли на этом ключе и модели встроенный поиск в интернете (`Grounding: Доступен / Недоступен на тарифе`).
  3. Выводит понятный статус-бейдж: `OK • 420 мс • Поиск: Да` или `OK • 380 мс • Поиск: Нет (будет использован RSS-режим)`.

### 4.2. Двухрежимный пайплайн сбора новостей и статей
При нажатии **«Обновить базу»** запускается `SyncRepository.runSync(selectedCategoryIds, customTopicQuery?)`:

1. **Режим A: `GROUNDING_SEARCH` (если ключ поддерживает Google Search Grounding)**
   - Приложение делает по 1 запросу на каждую выбранную корневую категорию (экономит квоту — всего 3–4 запроса за всю синхронизацию).
   - Используется `POST https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent` с:
     - `tools: [{"google_search": {}}, {"url_context": {}}]` ([Grounding](https://aistudio.google.com/docs/google-search) + [URL Context](https://aistudio.google.com/docs/url-context))
     - `generationConfig.responseMimeType = "application/json"` и строгой `responseJsonSchema` ([Structured Outputs поддерживаются вместе с инструментами на Gemini 3 и 4](https://aistudio.google.com/docs/structured-output)).
   - В промпт передаются текущая дата, список доступных `categoryId` (чтобы ИИ сам раскладывал материалы по полочкам) и список последних 30 уже сохранённых URL/заголовков (чтобы не дублировать старое).

2. **Режим B: `RSS_HYBRID` (100% бесплатный автономный режим / автоматический фолбэк)**
   - Приложение само скачивает RSS/Atom/JSON из включённых источников (`SourceFeedEntity`), например:
     - Habr (разработка, ИИ, менеджмент)
     - Hacker News (top stories API)
     - GitHub Trending / Dev.to RSS
     - Официальные блоги (Android Developers, Kotlin Blog, Google AI Blog)
   - Отбирает до 15–20 свежих ссылок, которых ещё нет в Room.
   - Jsoup вытягивает заголовок, превью-текст и картинку `og:image`.
   - Весь пакет отправляется в 1–2 батч-запроса в `gemini-3.1-flash-lite` с `responseMimeType = "application/json"` и той же самой JSON-схемой. ИИ отсеивает «воду», переводит на русский, пишет структурированный конспект и присваивает нужную категорию/подкатегорию.

3. **Локальная обработка картинок и сохранение**
   - Для каждой статьи из JSON-ответа ИИ, если нет `imageUrl`, Jsoup делает быстрый HEAD/GET-запрос к `sourceUrl` (таймаут 5 сек), чтобы вытащить `<meta property="og:image">`.
   - Картинка скачивается, сжимается в WebP и сохраняется в `filesDir/media/batch_<batchId>/`.
   - Все статьи сохраняются в Room, обновляется `SyncBatchEntity`.

### 4.3. Протокол команд / триггеров от ИИ (JSON Schema)
Чтобы приложение гарантированно и без сбоев раскладывало данные «по полочкам», модель обязана возвращать строго валидный JSON по следующей схеме:

```json
{
  "type": "object",
  "properties": {
    "actions": {
      "type": "array",
      "items": {
        "type": "object",
        "properties": {
          "command": {
            "type": "string",
            "enum": ["ADD_ITEM", "SUGGEST_SUBCATEGORY"]
          },
          "categoryId": { "type": "string" },
          "suggestedSubcategoryTitle": { "type": "string" },
          "contentType": {
            "type": "string",
            "enum": ["NEWS", "ARTICLE", "BUG_CASE", "BOOK", "GUIDE"]
          },
          "title": { "type": "string" },
          "summaryShort": { "type": "string" },
          "keyTakeaways": {
            "type": "array",
            "items": { "type": "string" }
          },
          "fullContentMarkdown": { "type": "string" },
          "sourceName": { "type": "string" },
          "sourceUrl": { "type": "string" },
          "imageUrl": { "type": "string" },
          "tags": {
            "type": "array",
            "items": { "type": "string" }
          },
          "difficulty": {
            "type": "string",
            "enum": ["BEGINNER", "MIDDLE", "ADVANCED", "GENERAL"]
          },
          "publishedDateIso": { "type": "string" }
        },
        "required": [
          "command",
          "categoryId",
          "contentType",
          "title",
          "summaryShort",
          "keyTakeaways",
          "fullContentMarkdown",
          "sourceName",
          "sourceUrl",
          "tags",
          "difficulty"
        ]
      }
    }
  },
  "required": ["actions"]
}
```

**Как приложение обрабатывает команды (`command`):**
- `ADD_ITEM` — проверяет `sourceUrl` на дубликат, проверяет существование `categoryId` (если пришёл неизвестный ID — кладёт в категорию «Разное»), скачивает картинку и сохраняет запись в БД.
- `SUGGEST_SUBCATEGORY` — если в настройках включено «Разрешить ИИ создавать новые подкатегории», приложение автоматически создаёт новую подкатегорию под указанным `categoryId` и сразу привязывает статью к ней.

---

## 5. Категории по умолчанию и экраны приложения (UI/UX)

### 5.1. Базовое дерево категорий (пресет «IT и Бизнес»)
1. **Новости ИИ** (`ai_news`)
   - Модели и релизы (`ai_models`)
   - ИИ-агенты и инструменты (`ai_agents`)
   - Как пользоваться ИИ на практике (`ai_howto`)
2. **Технологии и тренды** (`tech_news`)
   - Новые технологии и железо (`tech_emerging`)
   - IT-бизнес и стартапы (`tech_business`)
3. **Статьи и разработка** (`dev_articles`)
   - Языки программирования (`dev_languages`)
   - Фреймворки и библиотеки (`dev_frameworks`)
   - Баги и разборы инцидентов (`dev_bugs`)
   - Архитектура и практики (`dev_arch`)
4. **Книги и лонгриды** (`books_longreads`)
   - Новые технические книги и обзоры (`books_tech`)
   - Книги по бизнесу и росту (`books_business`)

### 5.2. Навигация и экраны (5 экранов)
Нижняя панель навигации (Bottom Navigation Bar) из 4 вкладок + экран читалки:

1. **Лента (`FeedScreen`)**
   - Сверху: горизонтальные чипы корневых категорий, ниже — чипы подкатегорий выбранного раздела.
   - Фильтры-переключатели: «Все», «Непрочитанные», «Избранное», фильтр по конкретной дате загрузки (батчу).
   - Кнопка **«Обновить»** (FAB или кнопка в TopAppBar) с возможностью указать ручной запрос (например: *«Найди свежее по Kotlin Compose и новым агентам за эту неделю»*). Во время работы показывает прогресс по шагам: *«Сбор источников → Обработка ИИ → Загрузка картинок → Готово (+12)»*.
   - Карточка материала: локальная обложка (если есть), бейдж типа (`Новость` / `Баг` / `Книга` / `Гайд`), заголовок, краткое описание, теги, дата батча.

2. **Читалка (`ArticleDetailScreen`)**
   - Полностью работает офлайн.
   - Обложка из локального хранилища, метаданные (источник, сложность, дата скачивания).
   - Выделенный блок **«Главное за 30 секунд»** (список `keyTakeaways`).
   - Основной текст конспекта с рендером Markdown (заголовки, списки, цитаты, моноширинные блоки кода).
   - Кнопки действий: «В избранное», «Отметить непрочитанным», «Открыть оригинал в браузере», «Поделиться текстом».

3. **Поиск (`SearchScreen`)**
   - Строка поиска с мгновенной локальной выдачей по Room FTS (заголовки, тексты, теги).
   - Быстрые фильтры по тегам и типам контента (`NEWS`, `BUG_CASE`, `BOOK` и т.д.).

4. **Хранилище и загрузки (`StorageScreen`)**
   - Карточка статистики: всего статей, объём БД и картинок на диске (в МБ).
   - Блок **«Очистка до даты»**: выбор даты через DatePicker + переключатель «Не удалять Избранное» + кнопка «Удалить старые данные» с диалогом подтверждения.
   - Список всех прошлых загрузок (батчей): дата/время, модель, режим, число статей, размер, кнопка удаления конкретного батча.

5. **Настройки и ИИ-агент (`SettingsScreen`)**
   - Поле ввода и проверки **Gemini API Key** (скрыто точками, кнопка «Показать»).
   - Блок **«Модель ИИ»**: выпадающий список загруженных моделей + кнопка **«Обновить список моделей»** + кнопка **«Пропинговать»** с отображением задержки и статуса Search Grounding.
   - Переключатель режима сбора: **Авто (Grounding → RSS фолбэк)** / **Только Grounding** / **Только RSS + ИИ**.
   - Настройка «Разрешить ИИ создавать новые подкатегории».
   - Редактор категорий и RSS-источников + кнопки **«Экспорт пресета в JSON»** / **«Импорт пресета»** (фундамент для создания нишевых версий приложения).
   - Настройка напоминаний/автообновления (выкл / каждые 2, 3 или 5 дней, только по Wi-Fi).

---


