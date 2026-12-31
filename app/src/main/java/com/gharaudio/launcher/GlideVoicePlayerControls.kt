package com.gharaudio.launcher

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock

internal enum class VoiceAction(val phrase: String) {
    PAUSE("pause music"), PLAY("play music"), BACK("rewind ten seconds"), REPEAT("repeat this line")
}

@android.annotation.SuppressLint("MissingPermission")
private suspend fun captureCommand(held: AtomicBoolean): ShortArray = withContext(Dispatchers.IO) {
    val rate = 16000
    val minimum = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    require(minimum > 0) { "Microphone format unavailable" }
    val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, 4096))
    try {
        check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone unavailable" }
        val data = ShortArray(rate * 5)
        val deadline = SystemClock.elapsedRealtime() + 5000
        var n = 0
        recorder.startRecording()
        while (held.get() && n < data.size && SystemClock.elapsedRealtime() < deadline) {
            currentCoroutineContext().ensureActive()
            val count = recorder.read(data, n, minOf(data.size - n, 1024), AudioRecord.READ_NON_BLOCKING)
            check(count >= 0) { "Microphone read failed" }
            n += count
            if (count == 0) delay(10)
        }
        data.copyOf(n)
    } finally {
        if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
        recorder.release()
    }
}

@Composable
internal fun VoicePlayerControls(player: PlayerInfo, lyrics: Lyrics?) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var permission by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permission = it }
    val held = remember { AtomicBoolean(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var action by remember(player.title, player.artist) { mutableStateOf<VoiceAction?>(null) }
    var status by remember { mutableStateOf("") }
    fun close() { held.set(false); job?.cancel(); action = null; status = ""; open = false }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) close() }
        owner.lifecycle.addObserver(observer)
        onDispose { held.set(false); job?.cancel(); owner.lifecycle.removeObserver(observer) }
    }
    TextButton(onClick = { open = true }) { Text("Voice controls") }
    if (!open) return
    AlertDialog(onDismissRequest = { close() }, title = { Text("Voice controls") }, text = {
        Column {
            Text("Use the installed English pack. Say play music, pause music, rewind ten seconds or repeat this line.")
            if (!permission) TextButton(onClick = { request.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Allow microphone") }
            else Text("Hold to speak · 5 s max", Modifier.pointerInput(Unit) {
                detectTapGestures(onPress = {
                    if (job?.isActive == true) return@detectTapGestures
                    action = null; held.set(true); status = "Listening"
                    job = scope.launch {
                        try {
                            val samples = captureCommand(held)
                            if (samples.size < 1600) { status = "Hold while speaking"; return@launch }
                            status = "Recognizing locally"
                            val result = speechMutex.withLock {
                                recognizeSpeechPcm(context, SpeechPcm(samples,16000,samples.size/16000.0),SpeechPack.ENGLISH)
                            }
                            action = VoiceAction.values().find { it.phrase == result.text.trim().lowercase() }
                            status = if (action == null) "No matching command" else "Heard: " + result.text
                        } catch (e: CancellationException) { throw e }
                          catch (e: Exception) { status = e.message ?: "Recognition failed" }
                          catch (_: LinkageError) { status = "Speech runtime unavailable" }
                          finally { held.set(false) }
                    }
                    try { if (!tryAwaitRelease()) job?.cancel() } finally { held.set(false) }
                })
            }.padding(16.dp))
            Text(status)
            val active = action
            if (active != null && player.controller != null) TextButton(onClick = {
                val controls = player.controller.transportControls
                val pos = player.livePositionMs()
                when (active) {
                    VoiceAction.PAUSE -> controls.pause()
                    VoiceAction.PLAY -> controls.play()
                    VoiceAction.BACK -> controls.seekTo((pos-10000).coerceAtLeast(0))
                    VoiceAction.REPEAT -> lyrics?.lines?.lastOrNull { it.startMs in 0..pos }?.let { controls.seekTo(it.startMs) }
                }
                close()
            }, enabled = active != VoiceAction.REPEAT || lyrics?.synced == true) { Text("Apply " + active.phrase) }
        }
    }, confirmButton = { TextButton(onClick = { close() }) { Text("Close") } })
}
