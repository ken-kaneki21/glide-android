package com.gharaudio.launcher

import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.io.File
import kotlinx.coroutines.*

@Composable
internal fun VoiceCleanupDialog(close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf<Uri?>(null) }
    var result by remember { mutableStateOf<File?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var status by remember { mutableStateOf("Reduce noise in pauses between words. Output is mono PCM16 WAV at 16 kHz.") }
    var job by remember { mutableStateOf<Job?>(null) }
    var pending by remember { mutableStateOf(false) }
    fun stop() { player?.release(); player = null }
    DisposableEffect(Unit) { onDispose { stop(); result?.delete() } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pending = false
        if (uri != null) job = scope.launch {
            var tmp: File? = null
            try {
                status = "Cleaning clip"
                withContext(Dispatchers.IO) {
                    val task = currentCoroutineContext()
                    val pcm = context.contentResolver.openInputStream(uri)?.use { readSpeechWave(it) { task.ensureActive() } } ?: error("Unreadable WAV")
                    val cleaned = quietPauses(pcm.samples) { task.ensureActive() }
                    val file = File.createTempFile("glide-voice-", ".wav", context.cacheDir)
                    tmp = file
                    file.outputStream().use { writeMonoWave(it, cleaned) }
                }
                stop(); result?.delete(); result = tmp; tmp = null; source = uri
                status = "Ready to compare. Both previews use the same playhead."
            } catch (e: CancellationException) { status = "Cancelled"; throw e }
              catch (e: Exception) { status = e.message ?: "Could not clean clip" }
              finally { tmp?.delete(); job = null }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/wav")) { uri ->
        pending = false
        val file = result
        if (uri != null && source != null && (uri == source || runCatching {
            uri.authority == source?.authority && android.provider.DocumentsContract.getDocumentId(uri)==android.provider.DocumentsContract.getDocumentId(requireNotNull(source))
        }.getOrDefault(false))) { status="Choose a new filename to preserve the source";return@rememberLauncherForActivityResult }
        if (uri != null && file != null) job = scope.launch {
            try {
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")?.use { dst -> file.inputStream().use { it.copyTo(dst) } } ?: error("Cannot write copy") }
                status = "Cleaned copy saved"
            } catch (e: Exception) { status = "Save failed" }
            finally { job = null }
        }
    }
    var playing by remember { mutableStateOf(false) }
    fun preview(cleaned: Boolean) {
        val position = if (playing) runCatching { player?.currentPosition }.getOrNull() ?: 0 else 0
        stop(); playing = false
        val next = MediaPlayer()
        player = next
        try {
            if (cleaned) next.setDataSource(requireNotNull(result).path) else next.setDataSource(context, requireNotNull(source))
            next.setOnPreparedListener { if (player === it) { it.seekTo(position.toLong(),MediaPlayer.SEEK_CLOSEST); it.start(); playing = true } }
            next.setOnCompletionListener { if (player === it) { stop(); playing = false } }
            next.setOnErrorListener { mp, _, _ -> if (player === mp) { stop(); playing = false; status = "Preview failed" }; true }
            next.prepareAsync()
        } catch (_: Exception) { stop(); status = "Preview failed" }
    }
    val ready = job == null && !pending
    AlertDialog(onDismissRequest = close, title = { Text("Clean voice clip") }, text = {
        Column {
            Text(status)
            TextButton(enabled = ready, onClick = { pending = true; pick.launch(arrayOf("audio/*")) }) { Text("Choose WAV (up to 30 s)") }
            if (result != null) {
                TextButton(enabled = ready, onClick = { preview(false) }) { Text("Original") }
                TextButton(enabled = ready, onClick = { preview(true) }) { Text("Cleaned") }
                if (player != null) TextButton(onClick = { stop(); playing = false }) { Text("Stop preview") }
                TextButton(enabled = ready, onClick = { pending = true; save.launch("Glide-cleaned.wav") }) { Text("Save cleaned copy") }
            }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("Close") } })
}
