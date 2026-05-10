package com.timife.paddleocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.timife.paddleocr.ocr.OcrEngine
import com.timife.paddleocr.ocr.OcrResult
import com.timife.paddleocr.ui.theme.PaddleOCRTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private lateinit var engine: OcrEngine

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = OcrEngine(applicationContext)
        enableEdgeToEdge()
        setContent {
            PaddleOCRTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
                    OcrSmokeTestScreen(
                        engine = engine,
                        modifier = Modifier.padding(padding)
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        engine.close()
        super.onDestroy()
    }
}

@Composable
private fun OcrSmokeTestScreen(
    engine: OcrEngine,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var status by remember { mutableStateOf("Initializing engine…") }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var results by remember { mutableStateOf<List<OcrResult>>(emptyList()) }
    var engineReady by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            scope.launch(Dispatchers.IO) {
                try {
                    val inputStream = context.contentResolver.openInputStream(it)
                    val selectedBitmap = BitmapFactory.decodeStream(inputStream)
                    withContext(Dispatchers.Main) {
                        bitmap = selectedBitmap
                        results = emptyList()
                        status = "Image loaded. Tap Run OCR."
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        status = "Error loading image: ${e.message}"
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        val ok = withContext(Dispatchers.Default) { engine.init() }
        engineReady = ok
        if (ok) {
            // Load default image initially
            val loadedBitmap = withContext(Dispatchers.IO) {
                try {
                    context.assets.open("images/test.jpg").use { BitmapFactory.decodeStream(it) }
                } catch (e: Exception) {
                    null
                }
            }
            bitmap = loadedBitmap
            status = "Ready. Select an image or use default."
        } else {
            status = "Init failed — see Logcat."
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(text = status, style = MaterialTheme.typography.bodyLarge)

        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = "Selected image",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 240.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                modifier = Modifier.weight(1f),
                onClick = { launcher.launch("image/*") }
            ) {
                Text("Pick Image")
            }

            Button(
                modifier = Modifier.weight(1f),
                enabled = engineReady && bitmap != null && !running,
                onClick = {
                    val src = bitmap ?: return@Button
                    running = true
                    status = "Running OCR…"
                    scope.launch {
                        val t0 = System.currentTimeMillis()
                        val out = withContext(Dispatchers.Default) { engine.recognize(src) }
                        val ms = System.currentTimeMillis() - t0
                        results = out
                        status = "Done in ${ms}ms — ${out.size} regions"
                        running = false
                    }
                }
            ) {
                Text(if (running) "Running…" else "Run OCR")
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(results) { r ->
                Column {
                    Text(
                        text = r.text.ifBlank { "(no text decoded)" },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "conf=%.2f  rot=%d°  pts=%d".format(
                            r.confidence, r.orientationDegrees, r.polygon.size
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
