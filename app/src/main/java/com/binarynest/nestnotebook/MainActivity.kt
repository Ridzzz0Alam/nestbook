package com.binarynest.nestnotebook

import android.content.ContentResolver
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.IntentCompat
import com.binarynest.nestnotebook.ui.NestNavigation
import com.binarynest.nestnotebook.ui.NestTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // After a rotation this is still the old intent, which was already handled.
        if (savedInstanceState == null) receive(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        setContent {
            NestTheme {
                NestNavigation()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        // Reopening from the recent apps list delivers the old share again.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val files = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE ->
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> {
                intent.getLongExtra(EXTRA_RECORDING, 0).takeIf { it > 0 }?.let { nest.opening.value = it }
                return
            }
        }
        // Only content links: a file path could point at this app's own private files.
        nest.shared.value = files.filter { it.scheme == ContentResolver.SCHEME_CONTENT }
    }

    companion object {
        const val EXTRA_RECORDING = "recording"
    }
}
