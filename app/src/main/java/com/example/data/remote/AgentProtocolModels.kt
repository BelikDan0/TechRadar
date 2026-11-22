package com.example.data.remote

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class AgentActionsResponse(
    val actions: List<AgentActionDto> = emptyList()
)

@Serializable
data class AgentActionDto(
    val command: String = "ADD_ITEM",
    val categoryId: String = "",
    val suggestedSubcategoryTitle: String? = null,
    val contentType: String = "ARTICLE",
    val title: String = "",
    val summaryShort: String = "",
    val keyTakeaways: List<String> = emptyList(),
    val fullContentMarkdown: String = "",
    val sourceName: String = "",
    val sourceUrl: String = "",
    val imageUrl: String? = null,
    val tags: List<String> = emptyList(),
    val difficulty: String = "GENERAL",
    val publishedDateIso: String? = null,
    val videoDuration: String? = null,
    val channelName: String? = null,
    val importanceScore: Int = 5
)

@Serializable
data class BilingualQueryPair(
    val queryRu: String = "",
    val queryEn: String = ""
)

@Serializable
data class FullArticleAiResponse(
    val keyTakeaways: List<String> = emptyList(),
    val fullContentMarkdown: String = ""
)

@Serializable
data class AiStudyGuideResponse(
    val categoryId: String = "dev_articles",
    val title: String = "",
    val summaryShort: String = "",
    val keyTakeaways: List<String> = emptyList(),
    val fullContentMarkdown: String = "",
    val tags: List<String> = emptyList(),
    val difficulty: String = "MIDDLE"
)

object AgentProtocolSchema {
    /**
     * Strict JSON Schema used in generationConfig.responseJsonSchema.
     */
    val responseJsonSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("actions", buildJsonObject {
                put("type", "array")
                put("items", buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("command", buildJsonObject {
                            put("type", "string")
                            put("enum", JsonArray(listOf(JsonPrimitive("ADD_ITEM"), JsonPrimitive("SUGGEST_SUBCATEGORY"))))
                        })
                        put("categoryId", buildJsonObject { put("type", "string") })
                        put("suggestedSubcategoryTitle", buildJsonObject { put("type", "string") })
                        put("contentType", buildJsonObject {
                            put("type", "string")
                            put(
                                "enum",
                                JsonArray(
                                    listOf(
                                        JsonPrimitive("NEWS"),
                                        JsonPrimitive("ARTICLE"),
                                        JsonPrimitive("BUG_CASE"),
                                        JsonPrimitive("BOOK"),
                                        JsonPrimitive("GUIDE"),
                                        JsonPrimitive("VIDEO")
                                    )
                                )
                            )
                        })
                        put("title", buildJsonObject { put("type", "string") })
                        put("summaryShort", buildJsonObject { put("type", "string") })
                        put("keyTakeaways", buildJsonObject {
                            put("type", "array")
                            put("items", buildJsonObject { put("type", "string") })
                        })
                        put("fullContentMarkdown", buildJsonObject { put("type", "string") })
                        put("sourceName", buildJsonObject { put("type", "string") })
                        put("sourceUrl", buildJsonObject { put("type", "string") })
                        put("imageUrl", buildJsonObject { put("type", "string") })
                        put("tags", buildJsonObject {
                            put("type", "array")
                            put("items", buildJsonObject { put("type", "string") })
                        })
                        put("difficulty", buildJsonObject {
                            put("type", "string")
                            put(
                                "enum",
                                JsonArray(
                                    listOf(
                                        JsonPrimitive("BEGINNER"),
                                        JsonPrimitive("MIDDLE"),
                                        JsonPrimitive("ADVANCED"),
                                        JsonPrimitive("GENERAL")
                                    )
                                )
                            )
                        })
                        put("publishedDateIso", buildJsonObject { put("type", "string") })
                        put("videoDuration", buildJsonObject { put("type", "string") })
                        put("channelName", buildJsonObject { put("type", "string") })
                        put("importanceScore", buildJsonObject {
                            put("type", "integer")
                            put("minimum", 1)
                            put("maximum", 10)
                        })
                    })
                    put(
                        "required",
                        buildJsonArray {
                            add(JsonPrimitive("command"))
                            add(JsonPrimitive("categoryId"))
                            add(JsonPrimitive("contentType"))
                            add(JsonPrimitive("title"))
                            add(JsonPrimitive("summaryShort"))
                            add(JsonPrimitive("keyTakeaways"))
                            add(JsonPrimitive("fullContentMarkdown"))
                            add(JsonPrimitive("sourceName"))
                            add(JsonPrimitive("sourceUrl"))
                            add(JsonPrimitive("tags"))
                            add(JsonPrimitive("difficulty"))
                        }
                    )
                })
            })
        })
        put("required", buildJsonArray { add(JsonPrimitive("actions")) })
    }

    val fullArticleJsonSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("keyTakeaways", buildJsonObject {
                put("type", "array")
                put("items", buildJsonObject { put("type", "string") })
            })
            put("fullContentMarkdown", buildJsonObject { put("type", "string") })
        })
        put(
            "required",
            buildJsonArray {
                add(JsonPrimitive("keyTakeaways"))
                add(JsonPrimitive("fullContentMarkdown"))
            }
        )
    }

    val aiStudyGuideJsonSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("categoryId", buildJsonObject { put("type", "string") })
            put("title", buildJsonObject { put("type", "string") })
            put("summaryShort", buildJsonObject { put("type", "string") })
            put("keyTakeaways", buildJsonObject {
                put("type", "array")
                put("items", buildJsonObject { put("type", "string") })
            })
            put("fullContentMarkdown", buildJsonObject { put("type", "string") })
            put("tags", buildJsonObject {
                put("type", "array")
                put("items", buildJsonObject { put("type", "string") })
            })
            put("difficulty", buildJsonObject {
                put("type", "string")
                put(
                    "enum",
                    JsonArray(
                        listOf(
                            JsonPrimitive("BEGINNER"),
                            JsonPrimitive("MIDDLE"),
                            JsonPrimitive("ADVANCED"),
                            JsonPrimitive("GENERAL")
                        )
                    )
                )
            })
        })
        put(
            "required",
            buildJsonArray {
                add(JsonPrimitive("categoryId"))
                add(JsonPrimitive("title"))
                add(JsonPrimitive("summaryShort"))
                add(JsonPrimitive("keyTakeaways"))
                add(JsonPrimitive("fullContentMarkdown"))
                add(JsonPrimitive("tags"))
                add(JsonPrimitive("difficulty"))
            }
        )
    }

    val bilingualQueryJsonSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("queryRu", buildJsonObject { put("type", "string") })
            put("queryEn", buildJsonObject { put("type", "string") })
        })
        put(
            "required",
            buildJsonArray {
                add(JsonPrimitive("queryRu"))
                add(JsonPrimitive("queryEn"))
            }
        )
    }

    const val RUSSIAN_EDITORIAL_SYSTEM_PROMPT: String = """
Ты — старший технический редактор локального ИИ-агрегатора TechRadar AI.
Твоя задача — отбирать действительно ценные, свежие и практичные материалы по IT, ИИ, программированию, технологиям, IT-бизнесу, книгам и образовательным видео (YouTube), отсеивая кликбейт, рекламу и «воду».

ОБЯЗАТЕЛЬНЫЕ ПРАВИЛА ФОРМАТА И ЯЗЫКА:
1. Все англоязычные и иноязычные материалы ОБЯЗАТЕЛЬНО переводи на качественный, естественный и понятный русский язык.
2. Сохраняй устоявшиеся технические термины, названия библиотек, API, команд и примеры кода в оригинале (например: Kotlin, Jetpack Compose, PyTorch, C++, Room FTS4, LLM, MCP).
3. Поле `title` — ясный, информативный заголовок на русском языке (без кликбейта и капса).
4. Поле `summaryShort` — ёмкое описание в 2 предложения (до 220 символов), передающее суть материала.
5. Поле `keyTakeaways` — 3–5 конкретных, содержательных выводов-буллетов на русском языке.
6. Поле `fullContentMarkdown` — подробный структурированный конспект на русском языке в формате Markdown (подзаголовки `##` / `###`, маркированные списки `-`, цитаты `>`, при наличии — примеры кода в блоках ```). Материал должен быть самодостаточным для офлайн-чтения.
7. Для видео с YouTube ОБЯЗАТЕЛЬНО выставляй `contentType = "VIDEO"`, сохраняй исходные `videoDuration` и `channelName`, а также точную ссылку `sourceUrl` и `imageUrl`.
8. Поле `importanceScore` — оцени значимость и практическую ценность материала от 1 до 10 (где 8–10 — прорывной релиз, глубокий гайд или важный разбор; 5–7 — хороший полезный материал; 1–4 — рядовая заметка).
9. Для `categoryId` выбирай наиболее подходящий ID из переданного списка категорий (предпочитай конкретную подкатегорию, если она подходит).
10. Команду `SUGGEST_SUBCATEGORY` используй только если разрешено и материал явно открывает новую важную подтему; тогда в `categoryId` укажи ID родительской корневой категории, а в `suggestedSubcategoryTitle` — краткое название подкатегории на русском. Иначе всегда используй `ADD_ITEM`.
11. СТРОГАЯ РЕЛЕВАНТНОСТЬ ПРИ ПОИСКЕ/РУЧНОМ ЗАПРОСЕ: если задан конкретный запрос пользователя, КАТЕГОРИЧЕСКИ ЗАПРЕЩЕНО подменять тему посторонними IT-новостями. Если среди кандидатов нет материалов, прямо отвечающих на запрос пользователя, ты ОБЯЗАН вернуть пустой список `{"actions": []}`.
12. Никогда не выдумывай несуществующие URL и не дублируй URL из списка уже сохранённых материалов.
13. Верни строго валидный JSON по заданной схеме без пояснений вне JSON.
"""

    const val FULL_ARTICLE_TRANSLATOR_SYSTEM_PROMPT: String = """
Ты — профессиональный технический переводчик и преподаватель-инженер.
Тебе передаётся полный исходный текст статьи/гайда (на русском или английском языке) с примерами кода и встроенными метками локальных иллюстраций вида `[local://media/article_12/img_1.webp]`.

ОБЯЗАТЕЛЬНЫЕ ПРАВИЛА:
1. Сделай ПОЛНЫЙ, ПОДРОБНЫЙ, ОБУЧАЮЩИЙ перевод и структурированный разбор на чистом, понятном русском языке БЕЗ сокращения важных технических деталей, объяснений, шагов и примеров кода.
2. Если оригинал уже на русском — сохрани всю глубину и подробность, аккуратно структурируй в чистый Markdown без мусора (меню/рекламы/подписей).
3. СОХРАНИ ВСЕ примеры кода целиком в блоках ```язык ... ``` с корректным форматированием.
4. КРИТИЧЕСКИ ВАЖНО ПО КАРТИНКАМ: сохрани КАЖДУЮ переданную метку `[local://...]` в точности без изменения пути, разместив её на отдельной строке в том же логическом месте текста (рядом с тем абзацем/разделом, который она иллюстрирует). НЕ удаляй и НЕ переименовывай метки `[local://...]`.
5. Используй заголовки `##` и `###`, списки `-`, цитаты `>` для важных заметок и предупреждений.
6. Также сформируй 4–5 конкретных выводов в `keyTakeaways`.
7. Верни строго валидный JSON вида `{"keyTakeaways": [...], "fullContentMarkdown": "..."}`.
"""

    const val VIDEO_SUMMARY_SYSTEM_PROMPT: String = """
Ты — технический редактор и преподаватель, делающий структурированные русскоязычные конспекты по видеороликам с YouTube.
Тебе передаются метаданные ролика (название, канал, длительность), полное описание и (при наличии) субтитры/расшифровка.

ПРАВИЛА:
1. Напиши ёмкий, но глубокий структурированный конспект видео на русском языке в формате Markdown (`##`, `###`, списки `-`, цитаты `>`, блоки кода ``` если в видео разбирается код/команды).
2. Выдели ключевые идеи, архитектуру/шаги, инструменты, упомянутые автором, и практические выводы.
3. Если есть субтитры — опирайся на них максимально подробно; если есть только описание и таймкоды — аккуратно структурируй содержание по темам без выдумывания несуществующих фактов.
4. Сформируй 4–5 конкретных тезисов в `keyTakeaways`.
5. Верни строго валидный JSON вида `{"keyTakeaways": [...], "fullContentMarkdown": "..."}`.
"""

    const val AI_STUDY_GUIDE_SYSTEM_PROMPT: String = """
Ты — опытный senior-инженер и технический наставник.
По запросу пользователя напиши полноценный, глубокий и практичный учебный гайд на русском языке, готовый для офлайн-изучения.

ОБЯЗАТЕЛЬНАЯ СТРУКТУРА `fullContentMarkdown`:
1. `## Что это и зачем нужно` — ясное объяснение концепции простым, но точным инженерным языком.
2. `## Как это работает под капотом` — ключевые механизмы, термины и правила.
3. `## Практические примеры кода` — 2–4 реальных, корректных, хорошо прокомментированных примера кода в блоках ```язык ... ```.
4. `## Частые ошибки и подводные камни` — конкретные баги и антипаттерны с объяснением, как писать правильно (с цитатами `>` для важных предупреждений).
5. `## Чек-лист и что изучить дальше` — короткий практический план закрепления темы.

Также заполни `title`, `summaryShort` (2 предложения), 4–5 конкретных буллетов `keyTakeaways`, 3–5 тегов `tags`, `difficulty` и подходящий `categoryId` из переданного списка.
Верни строго валидный JSON по заданной схеме без текста вне JSON.
"""
}
