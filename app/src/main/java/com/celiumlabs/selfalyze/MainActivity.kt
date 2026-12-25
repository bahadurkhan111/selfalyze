package com.celiumlabs.selfalyze

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.celiumlabs.selfalyze.data.Store
import com.celiumlabs.selfalyze.engine.Engine
import com.celiumlabs.selfalyze.net.Importer
import com.celiumlabs.selfalyze.net.Openings
import com.celiumlabs.selfalyze.ui.Root
import java.io.File
import java.lang.ref.WeakReference

/** Keeps the app's state while the screen turns or the phone changes theme. */
class Model(application: Application) : AndroidViewModel(application), Phone {
    var screen = WeakReference<MainActivity>(null)
    val app = App(
        Store(application.filesDir), Engine(File(application.applicationInfo.nativeLibraryDir, "libstockfish.so")),
        Importer(Openings { application.assets.open("openings.tsv") }), this, viewModelScope,
    ).also { it.start() }

    override fun listen(onText: (String) -> Unit) = screen.get()?.listen(onText) ?: false
    override fun share(name: String, text: String) { screen.get()?.share(name, text) }
    override fun open(url: String) { screen.get()?.openLink(url) }
    override fun onCleared() { app.flushNow(); app.engine.stop() }
}

class MainActivity : ComponentActivity() {
    private val model: Model by viewModels()
    private var onSpeech: ((String) -> Unit)? = null
    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { onSpeech?.invoke(it) }
        onSpeech = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val clear = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(SystemBarStyle.auto(clear, clear), SystemBarStyle.auto(clear, clear))
        model.screen = WeakReference(this)
        if (savedInstanceState == null) receive(intent)
        setContent {
            BackHandler(model.app.canGoBack) { model.app.back() }
            Root(model.app)
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); receive(intent) }

    /** A PGN shared from another app opens on the paste screen, where you say which side was yours. */
    private fun receive(i: Intent?) {
        val t = i?.takeIf { it.action == Intent.ACTION_SEND }?.getStringExtra(Intent.EXTRA_TEXT) ?: return
        model.app.pasted = t; model.app.go(Place.Paste)
    }

    override fun onStop() { super.onStop(); model.app.flushNow() }

    fun listen(onText: (String) -> Unit): Boolean = try {
        onSpeech = onText
        speech.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_PROMPT, "What were you thinking?"))
        true
    } catch (e: ActivityNotFoundException) { onSpeech = null; false }

    fun share(name: String, text: String) = startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, name).putExtra(Intent.EXTRA_TEXT, text), null))
    fun openLink(url: String) { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: ActivityNotFoundException) { } }
}
