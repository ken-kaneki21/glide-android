package com.gharaudio.launcher

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

internal val speechMutex=Mutex()
internal data class SpeechResult(val text:String,val seconds:Double,val loadMs:Long,val recognitionMs:Long,val words:List<SpeechWord>)
internal suspend fun transcribeGlideWave(context:Context,uri:Uri,pack:SpeechPack = SpeechPack.ENGLISH):SpeechResult=withContext(Dispatchers.Default) {
    val job=currentCoroutineContext()
    val pcm=withContext(Dispatchers.IO){
        context.contentResolver.openInputStream(uri)?.use{readSpeechWave(it){job.ensureActive()}}
            ?:error("Could not open audio")
    }
    recognizeSpeechPcm(context,pcm,pack)
}
internal suspend fun recognizeSpeechPcm(context:Context,pcm:SpeechPcm,pack:SpeechPack):SpeechResult=withContext(Dispatchers.Default) {
    val job=currentCoroutineContext()
    val directory=pack.directory(context.filesDir)
    withContext(Dispatchers.IO){recoverSpeechPack(directory);validateSpeechModel(directory){job.ensureActive()}}
    val start=SystemClock.elapsedRealtime()
    Model(directory.absolutePath).use { model ->
        val loadMs=SystemClock.elapsedRealtime()-start
        job.ensureActive()
        Recognizer(model,16000f).use { recognizer ->
            recognizer.setWords(true)
            val words = mutableListOf<SpeechWord>()
            val text = mutableListOf<String>()
            fun appendResult(json: String) {
                val result = JSONObject(json)
                result.optString("text").takeIf { it.isNotBlank() }?.let(text::add)
                val rows = result.optJSONArray("result") ?: return
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    val startSeconds = row.optDouble("start")
                    if (startSeconds.isFinite() && startSeconds >= 0) {
                        words.add(SpeechWord(row.getString("word"), (startSeconds * 1000).toInt()))
                    }
                }
            }
            val begin=SystemClock.elapsedRealtime()
            var offset=0
            while(offset<pcm.samples.size){
                job.ensureActive()
                val end=minOf(offset+4096,pcm.samples.size)
                val block=pcm.samples.copyOfRange(offset,end)
                if(recognizer.acceptWaveForm(block,block.size)) {
                    appendResult(recognizer.result)
                }
                offset=end
            }
            job.ensureActive()
            appendResult(recognizer.finalResult)
            SpeechResult(text.joinToString(" "),pcm.seconds,loadMs,SystemClock.elapsedRealtime()-begin,words)
        }
    }
}

@Composable
internal fun GlideOfflineSpeech(onClose:()->Unit) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var pack by rememberSaveable { mutableStateOf(SpeechPack.ENGLISH) }
    var status by remember{mutableStateOf("")}
    var transcript by remember { mutableStateOf(SpeechTranscript()) }
    var recording by remember { mutableStateOf<Pair<Uri,List<SpeechWord>>?>(null) }
    var busy by remember{mutableStateOf(false)}
    var pickerPending by rememberSaveable{mutableStateOf(false)}
    var work by remember{mutableStateOf<Job?>(null)}
    var modelReady by remember(pack){mutableStateOf(false)}
    var refresh by remember { mutableIntStateOf(0) }
    var confirmRemoval by remember(pack) { mutableStateOf(false) }
    LaunchedEffect(pack, refresh) {
        try {
            modelReady = withContext(Dispatchers.IO) {
                speechMutex.withLock {
                    val directory = pack.directory(context.filesDir)
                    recoverSpeechPack(directory)
                    File(directory, "verified-files.txt").isFile
                }
            }
        } catch (failure: IllegalStateException) {
            status = failure.message.orEmpty()
        }
    }
    fun launchSpeech(operation:suspend ()->Unit){
        if(busy || pickerPending)return
        busy=true
        work=scope.launch {
            if(!speechMutex.tryLock()){busy=false;status="Another transcription operation is finishing.";return@launch}
            try { operation() }
            catch(cancelled:CancellationException){status="Cancelled. The previous transcript is unchanged.";throw cancelled}
            catch(_:LinkageError){status="The native recognizer could not load on this device."}
            catch(failure:Exception){status=failure.message?.take(180) ?: "Could not process this file. The previous transcript is unchanged."}
            finally {speechMutex.unlock();busy=false;work=null;refresh++}
        }
    }
    val modelPicker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri ->
        pickerPending=false
        if(uri!=null)launchSpeech {
            status="Verifying and importing model…"
            val job=currentCoroutineContext()
            withContext(Dispatchers.IO){context.contentResolver.openInputStream(uri)?.use{
                importSpeechModel(it,pack.directory(context.filesDir),pack){job.ensureActive()}
            } ?: error("Could not open model archive")}
            status="Verified ${pack.label} model imported locally."
        }
    }
    val audioPicker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri ->
        pickerPending=false
        if(uri!=null)launchSpeech {
            status="Transcribing on this phone…"
            val result=transcribeGlideWave(context,uri,pack)
            currentCoroutineContext().ensureActive()
            transcript=transcript.accept(pack,result.text)
            recording = uri to result.words
            status=if(result.text.isBlank())"No speech recognized."
                else "${"%.1f".format(result.seconds)} s audio; model load ${result.loadMs} ms; recognition ${result.recognitionMs} ms."
        }
    }
    AlertDialog(onDismissRequest={work?.cancel();onClose()},title={Text("Offline transcription")},
        text={Column(Modifier.verticalScroll(rememberScrollState())){
            Text("Speech language · ${pack.label}")
            SpeechPack.values().forEach { option ->
                TextButton(enabled=!busy && !pickerPending && option!=pack, onClick={
                    pack=option; status=""
                }) { Text(option.label) }
            }
            val installedMiB = if (pack == SpeechPack.ENGLISH) 68 else 79
            Text("Import ${pack.root}.zip (${"%.1f".format(pack.bytes / 1048576.0)} MiB). The installed pack uses about $installedMiB MiB. Import needs space for both the ZIP and unpacked copy. Once imported, recognition runs offline.")
            if(pack == SpeechPack.HINDI) Text("Hindi recognition quality is under evaluation.")
            Text(if(modelReady) "Selected pack installed" else "Selected pack unavailable")
            if(status.isNotEmpty()) Text(status)
            Text("PCM16 WAV only: mono/stereo, 8–48 kHz, at most 30 seconds and 8 MiB. Resampled to 16 kHz. AAC/MP3 and other containers are not supported in this preview.")
            Text("No microphone access or audio focus. Transcripts are kept only in this dialog and discarded when closed. Recognition may be inaccurate.")
            if(transcript.text.isNotEmpty()) {
                Text("Last transcript · ${transcript.pack.label}")
                SelectionContainer{Text(transcript.text)}
                recording?.let { (uri, words) -> key(uri, words) { RecordingSearch(uri, words, busy) } }
            }
            TextButton(enabled=!busy && !pickerPending,onClick={pickerPending=true;modelPicker.launch("application/zip")}){Text("Import verified model")}
            TextButton(enabled=modelReady && !busy && !pickerPending,onClick={pickerPending=true;audioPicker.launch("audio/*")}){Text("Choose WAV file")}
            if(modelReady && !busy && !pickerPending) {
                if(confirmRemoval) {
                    TextButton(onClick={
                        confirmRemoval=false
                        launchSpeech {
                            withContext(Dispatchers.IO){removeSpeechPack(context.filesDir,pack)}
                            status="Removed the ${pack.label} pack."
                        }
                    }) { Text("Confirm removal of ${pack.label}") }
                    TextButton(onClick={confirmRemoval=false}) { Text("Keep pack") }
                } else TextButton(onClick={confirmRemoval=true}) { Text("Remove selected pack") }
            }
            if(busy)TextButton(onClick={work?.cancel()}){Text("Cancel")}
        }},confirmButton={TextButton(onClick={work?.cancel();onClose()}){Text("Close")}})
}
