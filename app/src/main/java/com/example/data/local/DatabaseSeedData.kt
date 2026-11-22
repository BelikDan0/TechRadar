package com.example.data.local

import com.example.data.local.entity.ArticleEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.SourceFeedEntity
import com.example.data.local.entity.SyncBatchEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object DatabaseSeedData {
    private val json = Json { encodeDefaults = true }

    val defaultCategories: List<CategoryEntity> = listOf(
        // 1. Новости ИИ
        CategoryEntity(
            id = "ai_news",
            parentId = null,
            title = "Новости ИИ",
            iconName = "AutoAwesome",
            searchPromptHint = "Свежие новости искусственного интеллекта, LLM, мультимодальные модели и ИИ-инструменты",
            isEnabled = true,
            sortOrder = 10
        ),
        CategoryEntity(
            id = "ai_models",
            parentId = "ai_news",
            title = "Модели и релизы",
            iconName = "Memory",
            searchPromptHint = "Релизы новых языковых и мультимодальных моделей, бенчмарки, открытые веса",
            isEnabled = true,
            sortOrder = 11
        ),
        CategoryEntity(
            id = "ai_agents",
            parentId = "ai_news",
            title = "ИИ-агенты и инструменты",
            iconName = "SmartToy",
            searchPromptHint = "Автономные ИИ-агенты, MCP, инструменты для разработчиков, IDE-ассистенты",
            isEnabled = true,
            sortOrder = 12
        ),
        CategoryEntity(
            id = "ai_howto",
            parentId = "ai_news",
            title = "Как пользоваться ИИ на практике",
            iconName = "Lightbulb",
            searchPromptHint = "Практические гайды, промпт-инжиниринг, кейсы внедрения ИИ в рабочие процессы",
            isEnabled = true,
            sortOrder = 13
        ),

        // 2. Технологии и тренды
        CategoryEntity(
            id = "tech_news",
            parentId = null,
            title = "Технологии и тренды",
            iconName = "Radar",
            searchPromptHint = "Технологические тренды, новое железо, облака, IT-бизнес и стартапы",
            isEnabled = true,
            sortOrder = 20
        ),
        CategoryEntity(
            id = "tech_emerging",
            parentId = "tech_news",
            title = "Новые технологии и железо",
            iconName = "Devices",
            searchPromptHint = "Чипы, NPU, робототехника, мобильное железо, протоколы и прорывные технологии",
            isEnabled = true,
            sortOrder = 21
        ),
        CategoryEntity(
            id = "tech_business",
            parentId = "tech_news",
            title = "IT-бизнес и стартапы",
            iconName = "TrendingUp",
            searchPromptHint = "Инвестиции в IT, продуктовые стратегии, кейсы стартапов и технологический рынок",
            isEnabled = true,
            sortOrder = 22
        ),

        // 3. Статьи и разработка
        CategoryEntity(
            id = "dev_articles",
            parentId = null,
            title = "Статьи и разработка",
            iconName = "Code",
            searchPromptHint = "Глубокие статьи по разработке ПО, языкам программирования, архитектуре и разборам багов",
            isEnabled = true,
            sortOrder = 30
        ),
        CategoryEntity(
            id = "dev_languages",
            parentId = "dev_articles",
            title = "Языки программирования",
            iconName = "Terminal",
            searchPromptHint = "Kotlin, Rust, Go, TypeScript, Python, компиляторы и новые возможности языков",
            isEnabled = true,
            sortOrder = 31
        ),
        CategoryEntity(
            id = "dev_frameworks",
            parentId = "dev_articles",
            title = "Фреймворки и библиотеки",
            iconName = "Extension",
            searchPromptHint = "Jetpack Compose, Android SDK, KMP, веб-фреймворки, базы данных и библиотеки",
            isEnabled = true,
            sortOrder = 32
        ),
        CategoryEntity(
            id = "dev_bugs",
            parentId = "dev_articles",
            title = "Баги и разборы инцидентов",
            iconName = "BugReport",
            searchPromptHint = "Постмортемы, разборы сложных багов в продакшне, утечки памяти и отказы систем",
            isEnabled = true,
            sortOrder = 33
        ),
        CategoryEntity(
            id = "dev_arch",
            parentId = "dev_articles",
            title = "Архитектура и практики",
            iconName = "Architecture",
            searchPromptHint = "Системный дизайн, Clean Architecture, offline-first, тестирование и производительность",
            isEnabled = true,
            sortOrder = 34
        ),

        // 4. Книги и лонгриды
        CategoryEntity(
            id = "books_longreads",
            parentId = null,
            title = "Книги и лонгриды",
            iconName = "MenuBook",
            searchPromptHint = "Обзоры и конспекты новых технических книг, бизнес-литературы и глубоких лонгридов",
            isEnabled = true,
            sortOrder = 40
        ),
        CategoryEntity(
            id = "books_tech",
            parentId = "books_longreads",
            title = "Новые технические книги и обзоры",
            iconName = "AutoStories",
            searchPromptHint = "Новые книги по архитектуре ПО, алгоритмам, ML/AI и системному дизайну",
            isEnabled = true,
            sortOrder = 41
        ),
        CategoryEntity(
            id = "books_business",
            parentId = "books_longreads",
            title = "Книги по бизнесу и росту",
            iconName = "WorkspacePremium",
            searchPromptHint = "Книги по продуктовому менеджменту, лидерству, стратегии и росту стартапов",
            isEnabled = true,
            sortOrder = 42
        )
    )

    val defaultSourceFeeds: List<SourceFeedEntity> = listOf(
        SourceFeedEntity(
            name = "Habr — Разработка",
            url = "https://habr.com/ru/rss/flows/develop/articles/?fl=ru",
            defaultCategoryId = "dev_articles",
            isEnabled = true
        ),
        SourceFeedEntity(
            name = "Habr — ИИ и ML",
            url = "https://habr.com/ru/rss/hubs/artificial_intelligence/articles/?fl=ru",
            defaultCategoryId = "ai_news",
            isEnabled = true
        ),
        SourceFeedEntity(
            name = "Habr — Блог Яндекса",
            url = "https://habr.com/ru/rss/companies/yandex/articles/?fl=ru",
            defaultCategoryId = "dev_arch",
            isEnabled = true
        ),
        SourceFeedEntity(
            name = "Habr — Блог VK",
            url = "https://habr.com/ru/rss/companies/vk/articles/?fl=ru",
            defaultCategoryId = "dev_arch",
            isEnabled = true
        ),
        SourceFeedEntity(
            name = "Tproger",
            url = "https://tproger.ru/feed/",
            defaultCategoryId = "dev_articles",
            isEnabled = true
        ),
        SourceFeedEntity(
            name = "VC.ru — Бизнес и IT",
            url = "https://vc.ru/rss/all",
            defaultCategoryId = "tech_business",
            isEnabled = true
        ),
        SourceFeedEntity(
            name = "CNews — Технологии",
            url = "https://www.cnews.ru/inc/rss/news.xml",
            defaultCategoryId = "tech_news",
            isEnabled = true
        ),
        SourceFeedEntity(
            name = "Hacker News",
            url = "https://hnrss.org/frontpage",
            defaultCategoryId = "tech_news",
            isEnabled = true
        ),
        SourceFeedEntity(
            name = "Dev.to",
            url = "https://dev.to/feed",
            defaultCategoryId = "dev_articles",
            isEnabled = true
        ),
        SourceFeedEntity(
            name = "Android Developers Blog",
            url = "https://android-developers.googleblog.com/feeds/posts/default?alt=rss",
            defaultCategoryId = "dev_frameworks",
            isEnabled = true
        ),
        SourceFeedEntity(
            name = "Kotlin Blog",
            url = "https://blog.jetbrains.com/kotlin/feed/",
            defaultCategoryId = "dev_languages",
            isEnabled = true
        ),
        SourceFeedEntity(
            name = "Google AI Blog",
            url = "https://blog.google/technology/ai/rss/",
            defaultCategoryId = "ai_news",
            isEnabled = true
        )
    )

    fun createDemoBatch(now: Long): SyncBatchEntity = SyncBatchEntity(
        id = 1L,
        createdAt = now - 3_600_000L,
        modelUsed = "gemini-3.1-flash-lite",
        modeUsed = "RSS_HYBRID",
        status = "SUCCESS",
        articlesCount = 3,
        mediaBytesSize = 0L,
        errorMessage = null
    )

    fun createDemoArticles(batchId: Long, now: Long): List<ArticleEntity> = listOf(
        ArticleEntity(
            batchId = batchId,
            categoryId = "ai_agents",
            contentType = "NEWS",
            title = "ИИ-агенты с контекстом 1M токенов: как меняется локальный анализ кода и новостей",
            summaryShort = "Компактные модели нового поколения обрабатывают десятки RSS-лент и репозиториев за один структурированный JSON-запрос без серверного бэкенда.",
            keyTakeawaysJson = json.encodeToString(
                listOf(
                    "Контекстное окно в 1M токенов позволяет передавать целый дайджест источников за один вызов.",
                    "Structured Outputs гарантируют строгий JSON без ручного парсинга свободного текста.",
                    "Гибридный режим RSS + LLM резко снижает расходы и работает даже на базовых лимитах API."
                )
            ),
            fullContentMarkdown = """
                ## Почему локальные ИИ-агрегаторы становятся нормой
                
                Современные лёгкие модели вроде `gemini-3.1-flash-lite` сочетают большое контекстное окно и высокую скорость генерации. Вместо того чтобы поднимать собственный серверный бэкенд с базой данных и очередями, мобильное приложение может само собирать RSS/Atom-потоки и отправлять их на фильтрацию напрямую.
                
                ### Архитектурный паттерн «Тонкий гибрид»
                - **Сбор на устройстве:** OkHttp и Jsoup вытягивают заголовки, чистый текст и `og:image`.
                - **Умная классификация:** модель отбрасывает дубликаты, переводит материал и раскладывает по `categoryId`.
                - **Полный офлайн:** итоговые конспекты индексируются в Room FTS4 и мгновенно ищутся без сети.
                
                ```kotlin
                // Пример контракта Structured Output
                @Serializable
                data class AgentAction(
                    val command: String,
                    val categoryId: String,
                    val title: String
                )
                ```
            """.trimIndent(),
            sourceName = "Habr",
            sourceUrl = "https://habr.com/ru/articles/demo-ai-agents-1m-context/",
            tagsJson = json.encodeToString(listOf("AI Agents", "LLM", "Structured Output", "Android")),
            difficulty = "MIDDLE",
            publishedAt = now - 7_200_000L,
            downloadedAt = now - 3_500_000L,
            isRead = false,
            isBookmarked = true
        ),
        ArticleEntity(
            batchId = batchId,
            categoryId = "dev_bugs",
            contentType = "BUG_CASE",
            title = "Разбор инцидента: почему Room FTS4 и тяжёлые транзакции блокировали первый запуск",
            summaryShort = "Постмортем реального сбоя в offline-first приложении: как внешняя таблица контента FTS4 и корректный Dispatchers.IO устранили зависание UI.",
            keyTakeawaysJson = json.encodeToString(
                listOf(
                    "Аннотация @Fts4(contentEntity = ArticleEntity::class) избавляет от дублирования текстов в SQLite.",
                    "Предзаполнение БД через RoomDatabase.Callback должно выполняться асинхронно на Dispatchers.IO.",
                    "Индексация уникального sourceUrl защищает базу от повторной вставки при обрыве синхронизации."
                )
            ),
            fullContentMarkdown = """
                ## Контекст проблемы
                
                При хранении тысяч технических статей локально классический `LIKE '%query%'` быстро деградирует до сотен миллисекунд. Переход на SQLite FTS4 ускоряет поиск на порядок, но требует аккуратной настройки схемы.
                
                ### Что пошло не так
                1. Первоначальный импорт категорий и источников выполнялся синхронно при открытии первого экрана.
                2. Без `contentEntity` виртуальная таблица копировала полный Markdown каждой статьи второй раз.
                
                ### Исправление
                ```kotlin
                @Fts4(contentEntity = ArticleEntity::class)
                @Entity(tableName = "articles_fts")
                data class ArticleFtsEntity(
                    val title: String,
                    val summaryShort: String,
                    val fullContentMarkdown: String,
                    val tagsJson: String,
                    val sourceName: String
                )
                ```
                
                После перехода на внешнюю таблицу контента размер БД сократился на 42%, а полнотекстовый поиск отвечает быстрее 15 мс.
            """.trimIndent(),
            sourceName = "Android Developers Blog",
            sourceUrl = "https://android-developers.googleblog.com/demo-room-fts4-postmortem",
            tagsJson = json.encodeToString(listOf("Kotlin", "Room", "FTS4", "SQLite", "Postmortem")),
            difficulty = "ADVANCED",
            publishedAt = now - 18_000_000L,
            downloadedAt = now - 3_400_000L,
            isRead = false,
            isBookmarked = false
        ),
        ArticleEntity(
            batchId = batchId,
            categoryId = "books_tech",
            contentType = "BOOK",
            title = "Designing Data-Intensive Applications (2-е изд.): конспект ключевых архитектурных сдвигов",
            summaryShort = "Выжимка главных идей обновлённой классики по распределённым системам: локальные движки синхронизации, эволюция схем и наблюдаемость данных.",
            keyTakeawaysJson = json.encodeToString(
                listOf(
                    "Local-first архитектура возвращает SQLite в центр клиентских приложений.",
                    "Идемпотентность операций записи важнее попыток гарантировать однократную доставку.",
                    "Чёткое разделение сырых событий (батчей) и витрин чтения упрощает очистку устаревших данных."
                )
            ),
            fullContentMarkdown = """
                ## О чём новое издание
                
                За последнее десятилетие индустрия прошла путь от монолитных облачных баз к гибридным системам, где клиент хранит полноценную реплику данных и умеет работать автономно.
                
                ### Три принципа для мобильного архитектора
                - **Храните метаданные пакетов загрузки:** отдельный `SyncBatchEntity` позволяет откатить или очистить старые данные одной транзакцией.
                - **Проектируйте схемы под эволюцию:** JSON-пресеты категорий и источников позволяют перенастраивать продукт под новую нишу без переписывания кода.
                - **Отделяйте тяжёлые медиафайлы от SQLite:** храните WebP-обложки на файловой системе, а в базе держите только относительный путь и размер в байтах.
            """.trimIndent(),
            sourceName = "Hacker News",
            sourceUrl = "https://news.ycombinator.com/demo-ddia-2nd-edition-notes",
            tagsJson = json.encodeToString(listOf("Архитектура", "Книги", "Local-First", "System Design")),
            difficulty = "MIDDLE",
            publishedAt = now - 43_200_000L,
            downloadedAt = now - 3_300_000L,
            isRead = true,
            isBookmarked = false
        )
    )
}
