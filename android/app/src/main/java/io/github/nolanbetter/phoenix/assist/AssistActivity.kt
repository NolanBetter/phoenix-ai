package io.github.nolanbetter.phoenix.assist

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nolanbetter.phoenix.MainActivity
import io.github.nolanbetter.phoenix.ui.theme.PhoenixTheme
import kotlinx.coroutines.delay

/**
 * Opens when Phoenix is the phone's digital assistant and the power
 * button is held (Android sends ACTION_ASSIST). A see-through activity,
 * so the sheet sits over whatever app was open.
 */
class AssistActivity : ComponentActivity() {
    private val vm: AssistViewModel by viewModels()

    /** Set once the screen is up (a Compose launcher, since lint flags the Activity one here). */
    private var micPermission: ActivityResultLauncher<String>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        val fresh = savedInstanceState == null
        setContent {
            micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                if (ok) vm.listen()
            }
            LaunchedEffect(Unit) { if (fresh) start() }
            val settings by vm.g.settings.state.collectAsStateWithLifecycle()
            val ui by vm.ui.collectAsStateWithLifecycle()
            val now by produceState(System.currentTimeMillis()) {
                while (true) {
                    delay(30_000)
                    value = System.currentTimeMillis()
                }
            }
            PhoenixTheme(settings.theme) {
                AssistSheet(
                    ui, now,
                    AssistActions(
                        close = ::finish,
                        listen = ::listen,
                        doneListening = vm::doneListening,
                        cancelListening = vm::cancelListening,
                        ask = { vm.ask(it) },
                        stop = vm::stop,
                        toggleTask = vm::toggleTask,
                        removeTask = vm::removeTask,
                        toggleSpeaking = vm::toggleSpeaking,
                        openApp = {
                            val chat = vm.keep()
                            open(Intent(this, MainActivity::class.java).apply { chat?.let { putExtra(MainActivity.EXTRA_CHAT, it) } })
                        },
                        openTasks = { open(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_TASKS, true)) },
                    ),
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Held the power button again: start over.
        vm.reset()
        start()
    }

    private fun start() {
        vm.preload()
        listen()
    }

    private fun listen() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) vm.listen()
        else micPermission?.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun open(intent: Intent) {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    override fun onStop() {
        super.onStop()
        // Like other assistants, it goes away when you switch apps or go home.
        if (!isChangingConfigurations && !isFinishing) {
            vm.cancelListening()
            finish()
        }
    }
}
