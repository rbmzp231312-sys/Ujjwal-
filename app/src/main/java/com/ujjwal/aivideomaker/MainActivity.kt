package com.ujjwal.aivideomaker

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { UjjwalApp() }
    }
}

@Composable
fun UjjwalApp() {
    val context = LocalContext.current
    var prompt by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("Text to Video") }
    var message by remember { mutableStateOf("अपना वीडियो बनाने का आइडिया लिखें।") }
    var selectedPhoto by remember { mutableStateOf<Uri?>(null) }
    var serverUrl by remember { mutableStateOf("https://ujjwal-ai-video-server-ffns.onrender.com") }
    var busy by remember { mutableStateOf(false) }
    var videoBytes by remember { mutableStateOf<ByteArray?>(null) }

    val saveVideo = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        val bytes = videoBytes
        if (uri != null && bytes != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                message = "वीडियो फोन में सेव हो गया है।"
            } catch (e: Exception) {
                message = "वीडियो सेव नहीं हुआ: ${e.localizedMessage ?: "Storage error"}"
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        selectedPhoto = uri
        message = if (uri != null) "फोटो चुन ली गई है।" else "फोटो नहीं चुनी गई।"
    }

    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("UJJWAL AI", style = MaterialTheme.typography.headlineLarge)
                Text("AI Video Maker • Version 1.5", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { mode = "Text to Video" }, modifier = Modifier.weight(1f)) { Text("Text to Video") }
                    Button(onClick = { mode = "Photo to Video" }, modifier = Modifier.weight(1f)) { Text("Photo to Video") }
                }
                Spacer(Modifier.height(14.dp))
                Text("चुना गया मोड: $mode")
                if (mode == "Photo to Video") {
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, modifier = Modifier.fillMaxWidth()) { Text("📷 फोटो चुनें") }
                    Text(if (selectedPhoto == null) "अभी कोई फोटो नहीं चुनी" else "फोटो चुन ली गई ✓")
                }
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = prompt, onValueChange = { prompt = it },
                    label = { Text("वीडियो का विवरण लिखें") },
                    placeholder = { Text("जैसे: बर्फीले पहाड़ों में दौड़ता हुआ सफेद शेर") },
                    modifier = Modifier.fillMaxWidth(), minLines = 3
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = serverUrl, onValueChange = { serverUrl = it.trim() },
                    label = { Text("AI Server URL") }, modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(6.dp))
                Text("सर्वर जुड़ गया है। AI वीडियो के लिए सर्वर पर HF_TOKEN सेट होना जरूरी है।", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(14.dp))
                Button(
                    enabled = !busy && prompt.isNotBlank() && mode == "Text to Video",
                    onClick = {
                        val base = serverUrl.trim().trimEnd('/')
                        val textPrompt = prompt.trim()
                        if (!base.startsWith("https://")) {
                            message = "सुरक्षा के लिए HTTPS सर्वर URL डालें।"
                        } else {
                            busy = true
                            message = "सर्वर से जुड़ रहे हैं और वीडियो बना रहे हैं…"
                            Thread {
                                var connection: HttpURLConnection? = null
                                try {
                                    connection = (URL("$base/generate").openConnection() as HttpURLConnection).apply {
                                        requestMethod = "POST"
                                        connectTimeout = 20000
                                        readTimeout = 600000
                                        doOutput = true
                                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                                    }
                                    val payload = JSONObject().put("prompt", textPrompt).toString()
                                    connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                                    val status = connection.responseCode
                                    if (status in 200..299) {
                                        val bytes = connection.inputStream.use { it.readBytes() }
                                        if (bytes.isEmpty()) throw Exception("सर्वर ने खाली वीडियो भेजा।")
                                        Handler(Looper.getMainLooper()).post {
                                            videoBytes = bytes
                                            busy = false
                                            message = "वीडियो तैयार है (${bytes.size / 1024 / 1024} MB)। सेव करने के लिए नीचे दबाएँ।"
                                        }
                                    } else {
                                        val err = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                                        val detail = try { JSONObject(err).optString("detail", "HTTP $status") } catch (_: Exception) { "HTTP $status" }
                                        throw Exception(detail)
                                    }
                                } catch (e: Exception) {
                                    Handler(Looper.getMainLooper()).post {
                                        busy = false
                                        message = "सर्वर से वीडियो नहीं बना: ${e.localizedMessage ?: "Connection error"}"
                                    }
                                } finally {
                                    connection?.disconnect()
                                }
                            }.start()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (busy) "वीडियो बन रहा है…" else "Text से वीडियो बनाएं")
                }
                if (videoBytes != null) {
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { saveVideo.launch("UJJWAL-video.mp4") }, modifier = Modifier.fillMaxWidth()) {
                        Text("MP4 वीडियो फोन में सेव करें")
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(message, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(24.dp))
                Text("UJJWAL AI Video Maker © 2026")
            }
        }
    }
}
