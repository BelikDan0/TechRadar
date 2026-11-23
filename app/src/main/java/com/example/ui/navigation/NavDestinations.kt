package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object FeedRoute

@Serializable
data object SearchRoute

@Serializable
data object FavoritesRoute

@Serializable
data object StorageRoute

@Serializable
data object SettingsRoute

@Serializable
data class ArticleDetailRoute(val articleId: Long)

@Serializable
data class OnboardingTopicsRoute(val fromSettings: Boolean = false)
