package io.github.yutils.suishengji.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import io.github.yutils.suishengji.core.update.AppUpdateManager
import io.github.yutils.suishengji.ui.components.AppUpdateController
import io.github.yutils.suishengji.ui.components.AppUpdateOverlay
import io.github.yutils.suishengji.SuiShengJiApp
import kotlinx.coroutines.delay

/** Debug-only harness to exercise production AppUpdateController & AppUpdateOverlay against local mock server. */
class UpdateQaActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val apiUrl = intent.getStringExtra("apiUrl") ?: "http://127.0.0.1:18080/repos/yutils/suishengji/releases"
        val manual = intent.getStringExtra("manual")?.toBoolean() ?: true
        setContent {
            val container = (application as SuiShengJiApp).container
            val scope = rememberCoroutineScope()
            val controller = remember(apiUrl) { AppUpdateController(AppUpdateManager(container.context, apiUrl), scope) }
            androidx.compose.runtime.CompositionLocalProvider(io.github.yutils.suishengji.ui.theme.LocalContainer provides container) {
              MaterialTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    Text("Update QA Harness (local mock, not production)", modifier = Modifier.fillMaxSize().let { Modifier })
                    AppUpdateOverlay(controller)
                }
              }
            }
            LaunchedEffect(apiUrl, manual) {
                delay(600)
                controller.check(manual = manual)
            }
        }
    }
}
