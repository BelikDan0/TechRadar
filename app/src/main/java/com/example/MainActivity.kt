package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.notifications.NotificationHelper
import com.example.data.preferences.ThemeMode
import com.example.ui.TechRadarApp
import com.example.ui.theme.TechRadarTheme
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val pendingArticleIdFlow = MutableStateFlow<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureNotificationDeepLink(intent)

        val container = (application as TechRadarApplication).container

        setContent {
            val viewModel: MainViewModel = viewModel(
                factory = MainViewModel.provideFactory(
                    appContext = applicationContext,
                    repository = container.techRadarRepository,
                    settingsRepository = container.settingsRepository,
                    geminiApiClient = container.geminiApiClient,
                    syncRepository = container.syncRepository,
                    webTopicSearcher = container.webTopicSearcher,
                    fullArticleLoader = container.fullArticleLoader,
                    smartRecommendationEngine = container.smartRecommendationEngine,
                    workScheduler = container.workScheduler,
                    nichePresetManager = container.nichePresetManager
                )
            )
            val appSettings by viewModel.appSettings.collectAsStateWithLifecycle()
            val pendingArticleId by pendingArticleIdFlow.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (appSettings.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }

            LaunchedEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                )
            }

            TechRadarTheme(darkTheme = darkTheme) {
                TechRadarApp(
                    viewModel = viewModel,
                    pendingOpenArticleId = pendingArticleId,
                    onConsumedPendingArticleId = { pendingArticleIdFlow.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureNotificationDeepLink(intent)
    }

    private fun captureNotificationDeepLink(intent: Intent?) {
        val articleId = intent?.getLongExtra(NotificationHelper.EXTRA_OPEN_ARTICLE_ID, -1L) ?: -1L
        if (articleId > 0L) {
            pendingArticleIdFlow.value = articleId
            intent?.removeExtra(NotificationHelper.EXTRA_OPEN_ARTICLE_ID)
        }
    }
}
