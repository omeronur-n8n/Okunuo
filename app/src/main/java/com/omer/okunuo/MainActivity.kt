package com.omer.okunuo

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.omer.okunuo.data.Auth
import com.omer.okunuo.data.Cloud
import com.omer.okunuo.data.Repo
import com.omer.okunuo.ui.LoginScreen
import com.omer.okunuo.ui.HomeScreen
import com.omer.okunuo.ui.OkunuoTheme
import com.omer.okunuo.ui.ReaderScreen
import com.omer.okunuo.ui.SourcesScreen

class MainActivity : ComponentActivity() {
    /** Başka uygulamadan paylaşılan site adresi. */
    private val sharedUrl = mutableStateOf<String?>(null)
    /** Bildirim ya da widget'tan açılacak yazı. */
    private val openArticle = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent {
            OkunuoTheme {
                App(sharedUrl.value, openArticle.value, consumeShared = { sharedUrl.value = null }, consumeOpen = { openArticle.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        i?.getStringExtra(com.omer.okunuo.data.Notifier.EXTRA_ARTICLE)?.let { openArticle.value = it }
        if (i?.action == Intent.ACTION_SEND) {
            val text = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
            sharedUrl.value = Regex("https?://\\S+").find(text)?.value ?: text.trim()
        }
    }
}

@Composable
private fun App(sharedUrl: String?, openArticle: String?, consumeShared: () -> Unit, consumeOpen: () -> Unit) {
    val ctx = LocalContext.current
    val repo = remember { Repo.get(ctx) }
    // "home", "sources", "read:<id>"
    var screen by rememberSaveable { mutableStateOf("home") }
    var prefill by remember { mutableStateOf<String?>(null) }

    val notifPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) {}
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33) notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    LaunchedEffect(openArticle) {
        if (openArticle != null) {
            screen = "read:$openArticle"
            consumeOpen()
        }
    }
    LaunchedEffect(sharedUrl) {
        if (sharedUrl != null) {
            prefill = sharedUrl
            screen = "sources"
            consumeShared()
        }
    }
    val prefs = remember { ctx.getSharedPreferences("okunuo", android.content.Context.MODE_PRIVATE) }
    var needLogin by remember {
        mutableStateOf(Auth.available(ctx) && Auth.user(ctx) == null && !prefs.getBoolean("login_skipped", false))
    }
    LaunchedEffect(Unit) {
        if (Auth.user(ctx) != null) runCatching { Cloud.sync(repo) }
        repo.refreshAll()
    }

    if (needLogin) {
        LoginScreen(
            repo,
            onDone = { needLogin = false },
            onSkip = { prefs.edit().putBoolean("login_skipped", true).apply(); needLogin = false }
        )
        return
    }

    BackHandler(enabled = screen != "home") { screen = "home" }

    when {
        screen == "sources" -> SourcesScreen(repo, prefill, onPrefillUsed = { prefill = null }, onBack = { screen = "home" })
        screen.startsWith("read:") -> ReaderScreen(repo, screen.removePrefix("read:"), onBack = { screen = "home" })
        else -> HomeScreen(
            repo,
            onOpen = { screen = "read:$it" },
            onSources = { screen = "sources" }
        )
    }
}
