package io.github.nolanbetter.phoenix

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import io.github.nolanbetter.phoenix.ui.MainViewModel
import io.github.nolanbetter.phoenix.ui.PhoenixRoot

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_CHAT = "chat"
    }

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) open(intent)
        setContent { PhoenixRoot(vm) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        open(intent)
    }

    private fun open(intent: Intent?) {
        intent?.getStringExtra(EXTRA_CHAT)?.let { vm.openChat(it) }
    }
}
