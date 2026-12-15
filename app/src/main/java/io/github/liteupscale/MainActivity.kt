package io.github.liteupscale

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import android.graphics.Bitmap

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val c = LocalContext.current
            // Material You: colors follow the wallpaper on Android 12+.
            val dark = isSystemInDarkTheme()
            val colors = if (android.os.Build.VERSION.SDK_INT >= 31) {
                if (dark) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c)
            } else if (dark) darkColorScheme() else lightColorScheme()
            MaterialTheme(colorScheme = colors) { Screen() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Screen() {
    val c = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var done by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var best by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Choose an image to begin") }

    fun work(block: suspend () -> Unit) {
        busy = true
        scope.launch {
            try { withContext(Dispatchers.Default) { block() } }
            catch (e: Throwable) { message = e.message ?: "Something went wrong" }
            busy = false
        }
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) work {
            image = decode(c, uri)
            done = false
            message = "${image!!.width} × ${image!!.height}"
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Lite Upscale") }) }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(Modifier.weight(1f).fillMaxWidth()) {
                image?.let { Image(it.asImageBitmap(), "Selected image", Modifier.fillMaxSize()) }
            }
            Text(message)
            if (busy) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!best, { best = false }, { Text("Fast") }, enabled = !busy)
                FilterChip(best, { best = true }, { Text("Quality (slow)") }, enabled = !busy)
            }
            OutlinedButton({ picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                Modifier.fillMaxWidth(), enabled = !busy) { Text("Choose image") }
            Button({
                progress = 0f
                message = "Upscaling… keep the app open"
                work {
                    val out = upscale(c, image!!, if (best) "upscayl-standard-4x" else "upscayl-lite-4x") { progress = it }
                    save(c, out)
                    image = out
                    done = true
                    message = "Saved to Pictures/LiteUpscale (${out.width} × ${out.height})"
                }
            }, Modifier.fillMaxWidth(), enabled = !busy && !done && image != null) { Text("Upscale 4× and save") }
        }
    }
}
