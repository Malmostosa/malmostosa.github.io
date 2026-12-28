package com.malmostosa

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.malmostosa.ui.MalmostosaApp

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleShare(intent)
        setContent { MalmostosaApp(vm) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** "Condividi" from Instagram: a shared message lands in Rispondi; shared screenshots open the reader. */
    private fun handleShare(intent: Intent?) {
        intent ?: return
        val type = intent.type.orEmpty()
        when {
            intent.action == Intent.ACTION_SEND && type.startsWith("text/") ->
                intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let(vm::onShared)
            intent.action == Intent.ACTION_SEND && type.startsWith("image/") ->
                intent.parcelable(Intent.EXTRA_STREAM)?.let { vm.readShots(listOf(it)) }
            intent.action == Intent.ACTION_SEND_MULTIPLE && type.startsWith("image/") ->
                (intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.getParcelableArrayExtra(Intent.EXTRA_STREAM, Uri::class.java)?.toList())?.let { vm.readShots(it) }
        }
        setIntent(Intent())   // handled: a rotation must not read the same screenshots again
    }

    private fun Intent.parcelable(key: String): Uri? = getParcelableExtra(key, Uri::class.java)
}
