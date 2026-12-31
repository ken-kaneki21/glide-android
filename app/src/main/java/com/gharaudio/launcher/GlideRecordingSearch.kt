package com.gharaudio.launcher

import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

internal data class SpeechWord(val text: String, val startMs: Int)

internal fun phraseOffsets(words: List<SpeechWord>, query: String): List<Int> {
    val tokens = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty() || tokens.size > words.size) return emptyList()
    return (0..words.size - tokens.size).filter { i ->
        tokens.indices.all { j -> words[i + j].text.equals(tokens[j], ignoreCase = true) }
    }.map { words[it].startMs }
}

@Composable
internal fun RecordingSearch(uri: Uri, words: List<SpeechWord>, busy: Boolean) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    fun stop() { player?.release(); player = null }
    DisposableEffect(uri, busy) { onDispose { stop() } }
    OutlinedTextField(query, { query = it.take(120) }, label = { Text("Find a spoken phrase") }, singleLine = true)
    val offsets = remember(query, words) { phraseOffsets(words, query) }
    if (query.isNotBlank() && offsets.isEmpty()) Text("No matching phrase in this clip")
    offsets.forEach { ms ->
        TextButton(enabled = !busy, onClick = {
            stop()
            val next = MediaPlayer()
            player = next
            try {
                next.setOnErrorListener { _, _, _ -> stop(); status = "Could not play this clip"; true }
                next.setOnCompletionListener { stop() }
                next.setOnPreparedListener {
                    if (player === it) {
                        it.seekTo(ms.toLong(), MediaPlayer.SEEK_CLOSEST)
                        it.start()
                    }
                }
                next.setDataSource(context, uri)
                next.prepareAsync()
                status = ""
            } catch (_: Exception) { stop(); status = "Could not open this clip" }
        }) { Text("Play from " + (ms / 1000.0) + " s") }
    }
    if (player != null) TextButton(onClick = { stop() }) { Text("Stop clip") }
    if (status.isNotBlank()) Text(status)
}
