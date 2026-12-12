package com.omer.okunuo.ui

import android.app.Activity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.omer.okunuo.data.Auth
import com.omer.okunuo.data.Cloud
import com.omer.okunuo.data.Repo
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(repo: Repo, onDone: () -> Unit, onSkip: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    GlassBackground {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            OkunuoLogo(110.dp)
            Spacer(Modifier.height(22.dp))
            GradientTitle("Okunuo", 44.sp)
            Text(
                "Takip ettiğin siteler tek akışta.\nUygulamada oku, yabancı dildekileri Türkçeye çevir, sakla.",
                color = InkSoft, fontSize = 15.sp, textAlign = TextAlign.Center, lineHeight = 22.sp,
                modifier = Modifier.padding(top = 10.dp)
            )
            Spacer(Modifier.height(36.dp))
            GradientButton(if (busy) "Bağlanıyor…" else "Google ile giriş yap", Modifier.fillMaxWidth(), enabled = !busy) {
                val activity = ctx as? Activity ?: return@GradientButton
                busy = true; error = null
                scope.launch {
                    try {
                        Auth.signIn(activity)
                        runCatching { Cloud.sync(repo) }
                        onDone()
                    } catch (e: GetCredentialCancellationException) {
                    } catch (e: NoCredentialException) {
                        error = "Telefonda Google hesabı bulunamadı."
                    } catch (e: Exception) {
                        error = "Giriş başarısız: ${e.message ?: e.javaClass.simpleName}"
                    } finally {
                        busy = false
                    }
                }
            }
            error?.let { Text(it, color = Danger, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp)) }
            Text(
                "Girişsiz devam et",
                color = InkSoft, fontSize = 14.sp,
                modifier = Modifier.padding(top = 14.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onSkip).padding(10.dp)
            )
            Text(
                "Giriş yaparsan kaynakların, kategorilerin ve kaydettiğin yazılar hesabına yedeklenir.",
                color = InkFaint, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}
