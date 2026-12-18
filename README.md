# TechRadar AI

Локальный офлайн-агрегатор новостей, статей, видео и учебных гайдов для Android на базе **Kotlin**, **Jetpack Compose**, **Room (FTS4)** и **Gemini API** (напрямую или через прокси-шлюз **Google Apps Script**).

Приложение собирает материалы из статических JSON-фидов, RSS-лент и веб-поиска, сохраняет обложки и иллюстрации в WebP локально на устройстве и позволяет читать выжимки и полные статьи без интернета.

---

## Основные возможности

### 1. Мультитематическая лента (6 направлений)
Из коробки настроены 6 доменов (`DatabaseSeedData`) с собственными категориями, стартовыми RSS-источниками и дополнениями к системному промпту ИИ:
- **IT и ИИ** (`it`) — нейросети, разработка, архитектура, железо и технотренды (выбрано по умолчанию).
- **Экономика** (`economy`) — макроэкономика, рынки, бизнес, инфляция и промышленность.
- **Финансы и крипто** (`finance_crypto`) — инвестиции, акции, криптовалюты, Web3 и личные финансы.
- **Право и законы** (`law`) — новые законы, судебная практика, налоги и IT-регулирование.
- **Политика** (`politics`) — геополитика, международные отношения и дипломатия.
- **История** (`history`) — исторические эпохи, события, личности, наука и культура.

При первом запуске открывается экран выбора направлений (`OnboardingTopicsScreen`), который позже можно изменить из **Настроек**.

### 2. Режимы получения контента
- **Общая статическая лента (`StaticFeedsClient`)** — параллельная загрузка готовых JSON-фидов по выбранным доменам с настраиваемой базовой ссылкой (`sharedFeedsBaseUrl`), без расхода токенов Gemini.
- **Авто (`AUTO`)** — поиск через Gemini Search Grounding с автоматическим откатом на RSS + ИИ.
- **Grounding (`GROUNDING_ONLY`)** — поиск через Gemini API с инструментом Google Search.
- **RSS + ИИ (`RSS_HYBRID`)** — локальный сбор RSS-лент (`RssWebFetcher`) и отслеживаемых тем с последующей фильтрацией, переводом и структурированием через Gemini.

### 3. Подключение к Gemini API (`ConnectionMode`)
- **GAS-шлюз (`GAS_PROXY`)** — прокси через ваш Web App на Google Apps Script (`gasWebAppUrl`), опционально защищённый токеном `GAS_APP_SECRET` и передающий стабильный `deviceId` (UUID) для лимитирования запросов.
- **Прямой API (`DIRECT_GEMINI`)** — прямое подключение к `https://generativelanguage.googleapis.com/v1beta` с личным ключом Google AI Studio.
- В настройках поддерживаются динамическая загрузка списка моделей (`listModels`), проверка доступности модели/шлюза (`ping`) и резервный список моделей по умолчанию: `gemini-3.1-flash-lite` (по умолчанию), `gemini-3.5-flash-lite`, `gemini-4-hydrogen`.

### 4. Поиск, видео и офлайн-чтение
- **Локальный полнотекстовый поиск** через Room `FTS4` (`ArticleFtsEntity`) с сохранением истории запросов.
- **Живой веб-поиск** (`WebTopicSearcher`) и **поиск YouTube** (`YouTubeSearcher`).
- **Полная офлайн-загрузка статьи** (`FullArticleLoader`) с парсингом через Jsoup, кэшированием изображений в WebP (`MediaStorageManager`) и структурированием в Markdown.
- **Управление хранилищем** (`StorageScreen`) — статистика по БД и медиа, удаление отдельных синхронизаций (батчей) и очистка кэша.
- **Экспорт и импорт пресетов ниш** (`NichePresetManager`) в JSON.
- **Фоновые задачи (WorkManager)** (`SmartWorkers`) — периодическая авто-синхронизация и локальные уведомления-рекомендации (`SmartRecommendationEngine`, `NotificationHelper`).
- **Темы оформления** — системная, тёмная и светлая (Material Design 3), шрифты `Inter`, `Manrope`, `JetBrains Mono`.

---

## Технологический стек

- **Язык и сборка:** Kotlin `2.4.21`, AGP `9.1.1`, KSP `2.3.5`, Gradle `9.3.1`, `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36`, Java compatibility `11` (в CI — JDK `21`).
- **UI и навигация:** Jetpack Compose (BOM `2024.09.00`), Material Design 3, Navigation Compose `2.8.9` с типобезопасными `@Serializable`-маршрутами.
- **Архитектура:** MVVM (`MainViewModel` + `StateFlow`) и ручной DI-контейнер в `TechRadarApplication`.
- **Локальная БД:** Room `2.7.0` (SQLite, схема **v5** с миграциями `1 → 5` и `FTS4`).
- **Настройки и защита ключей:** DataStore Preferences `1.1.7` + шифрование `apiKey` и `gasAppSecret` через **Android Keystore (`AES/GCM/NoPadding`, 256-bit)** (`ApiKeyCrypto`).
- **Сеть и парсинг:** OkHttp `4.10.0`, Kotlinx Serialization JSON `1.8.0`, Jsoup `1.18.3`, Coil Compose `2.7.0`.
- **Фоновые задачи:** WorkManager `2.10.0`.
- **Тесты:** JUnit `4.13.2`, Kotlin Coroutines Test `1.10.2`, Robolectric `4.16.1`.
- **CI:** GitHub Actions (`.github/workflows/build-apk.yml`) — сборка debug APK и загрузка артефакта `TechRadar-debug-apk`.

---

## Структура проекта

```text
app/src/main/java/com/example/
├── MainActivity.kt
├── TechRadarApplication.kt          # Ручной DI-контейнер приложения
├── data/
│   ├── local/
│   │   ├── AppDatabase.kt           # Room v5 и миграции 1 → 5
│   │   ├── DatabaseSeedData.kt      # 6 доменов, категории и стартовые RSS-источники
│   │   ├── dao/                     # ArticleDao, CategoryDao, SourceFeedDao, SyncBatchDao, TopicDomainDao, TrackedTopicDao
│   │   └── entity/                  # Сущности Room и ArticleFtsEntity (FTS4)
│   ├── media/
│   │   └── MediaStorageManager.kt   # Загрузка и локальное хранение медиа
│   ├── notifications/               # NotificationHelper, SmartRecommendationEngine, SmartWorkers
│   ├── preferences/
│   │   ├── ApiKeyCrypto.kt          # Android Keystore (AES-256-GCM)
│   │   └── SettingsRepository.kt    # DataStore и настройки подключения
│   ├── presets/
│   │   └── NichePresetManager.kt    # Экспорт/импорт пресетов ниш
│   ├── remote/                      # AgentProtocolModels, FullArticleLoader, GeminiApiClient, GeminiModels,
│   │                                # GroundingAgentService, RssWebFetcher, StaticFeedsClient, WebTopicSearcher, YouTubeSearcher
│   └── repository/                  # SyncRepository, TechRadarRepository
└── ui/
    ├── TechRadarApp.kt              # Корневой Scaffold и NavHost
    ├── components/RadarComponents.kt
    ├── navigation/NavDestinations.kt
    ├── screens/                     # Feed, Search, Favorites, Storage, Settings (+ Gateway/Niche sections),
    │                                # ArticleDetail, OnboardingTopics
    ├── theme/                       # Color, Theme, Type
    └── viewmodel/MainViewModel.kt
```

---

## Требования и сборка

- **JDK:** 21 (как в CI; `compileOptions` настроены на Java 11).
- **Android Studio** с поддержкой AGP `9.1.1`.
- **Android SDK:** `compileSdk = 36`, `minSdk = 26`, `targetSdk = 36`.

### Настройка `.env`
Проект использует `secrets-gradle-plugin` с файлом `.env` (по образцу `.env.example`):

```bash
cp .env.example .env
```

Переменные:
- `GEMINI_API_KEY` — необязательно (закомментировано по умолчанию, чтобы ключ не вшивался в APK; пользователь может ввести ключ прямо в **Настройках** приложения).
- `GAS_APP_SECRET` — необязательный секретный токен для собственного Google Apps Script прокси-шлюза (по умолчанию `GAS_APP_SECRET_PLACEHOLDER` игнорируется приложением).

Для **release**-подписи (`app/build.gradle.kts`) используются переменные окружения:
- `KEYSTORE_PATH` (по умолчанию `${rootDir}/my-upload-key.jks`),
- `STORE_PASSWORD`,
- `KEY_PASSWORD`.

### Команды сборки
```bash
# С помощью установленного Gradle (в CI используется Gradle 9.3.1)
gradle assembleDebug
gradle testDebugUnitTest
```

В GitHub Actions (`.github/workflows/build-apk.yml`) при каждом push в `main` или ручном запуске (`workflow_dispatch`) генерируется временный `debug.keystore`, выполняется `gradle assembleDebug`, и готовый APK загружается в артефакты как `TechRadar-debug-apk`.

---

## Приватность и безопасность

- Статьи, закладки, история поиска и загруженные изображения хранятся локально на устройстве.
- Пользовательские `apiKey` и `gasAppSecret` шифруются с помощью **Android Keystore (`AES/GCM/NoPadding`, 256-bit)** перед записью в DataStore.
- Файлы `.env`, `.env.*` (кроме `.env.example`), `local.properties`, `google-services.json`, `*.jks`, `*.keystore`, `*.p12`, `*.pfx`, `*.pem`, `*.key`, `secrets/`, `*.apk`, `*.aab` исключены в `.gitignore`.
- При развёртывании собственного форка задайте актуальные `GAS_WEB_APP_URL` / `SHARED_FEEDS_BASE_URL` в **Настройках** приложения (или замените значения по умолчанию в `SettingsRepository.kt`).
