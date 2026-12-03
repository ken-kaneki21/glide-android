package com.gharaudio.launcher

import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import java.util.Locale
import kotlinx.coroutines.*

@Composable
internal fun ImportVisionPack(pack:VisionPack) {
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var status by remember(pack) { mutableStateOf(if(pack.file(ctx).isFile) "Installed" else "Import required") }
    var busy by remember { mutableStateOf(false) }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) scope.launch {
            busy=true
            try {
                withContext(Dispatchers.IO) { val task=currentCoroutineContext();installVision(ctx,uri,pack){task.ensureActive()} }
                status="Installed"
            } catch(e:CancellationException){throw e} catch(e:Exception){status=e.message ?: "Import failed"}
            finally { busy=false }
        }
    }
    TextButton(enabled=!busy,onClick={picker.launch(arrayOf("*/*"))}){ Text("Import " + pack.filename + " · " + status) }
}

@Composable
internal fun TextReader(close:()->Unit) {
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var lines by remember { mutableStateOf(emptyList<String>()) }
    var selected by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var localVoice by remember { mutableStateOf(false) }
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(ctx) {
        var alive=true
        val engine=TextToSpeech(ctx.applicationContext){ code ->
            if(alive && code==TextToSpeech.SUCCESS) {
                val voice=tts?.voices?.firstOrNull { it.locale.language==Locale.ENGLISH.language && !it.isNetworkConnectionRequired && !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
                if(voice!=null) localVoice=tts?.setVoice(voice)==TextToSpeech.SUCCESS
            }
        }
        tts=engine
        onDispose {alive=false;engine.stop();engine.shutdown()}
    }
    var job by remember { mutableStateOf<Job?>(null) }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) job=scope.launch {
            status="Reading printed English"
            try {
                val text=withContext(Dispatchers.Default) { withEnglishOcr(ctx){api->
                    val image=previewBitmap(ctx,uri,1800)
                    try {api.setImage(image);api.getUTF8Text().orEmpty()} finally {image.recycle()}
                }}
                lines=text.lines().map(String::trim).filter(String::isNotEmpty)
                selected=lines.firstOrNull().orEmpty()
                status=if(lines.isEmpty()) "No printed text found" else "Select a line"
            } catch(e:CancellationException){throw e} catch(e:Exception){status=e.message ?: "Image could not be read"}
            finally {job=null}
        }
    }
    AlertDialog(onDismissRequest=close,title={Text("Read printed text")},text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            ImportVisionPack(VisionPack.ENGLISH)
            TextButton(enabled=job==null,onClick={picker.launch(arrayOf("image/*"))}){Text("Choose image")}
            Text(status)
            lines.forEach { line->TextButton(onClick={selected=line}){Text(line)} }
            if(selected.isNotEmpty()){
                Text(selected)
                TextButton(onClick={
                    val clipboard=ctx.getSystemService(android.content.ClipboardManager::class.java)
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Recognized text",selected))
                }){Text("Copy selected line")}
                if(localVoice) TextButton(onClick={tts?.speak(selected,TextToSpeech.QUEUE_FLUSH,null,"ocr-line")}){Text("Read aloud")}
            }
        }
    }, confirmButton={TextButton(onClick=close){Text("Close")}})
}
