package com.gharaudio.launcher

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*

internal enum class FileTool(val title: String) {
    MANUAL("Search a manual"), PHOTOS("Find a photo"), AUDIO("Check duplicate audio")
}

@Composable
internal fun FileAnalysisDialog(tool: FileTool, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var passages by remember { mutableStateOf(emptyList<Passage>()) }
    var photos by remember { mutableStateOf(emptyList<Triple<Uri,String,String>>()) }
    var duplicates by remember { mutableStateOf(emptyList<String>()) }
    var query by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var status by remember { mutableStateOf("") }
    fun load(files: List<Uri>) {
        if (files.isEmpty()) return
        job = scope.launch {
            try {
                val task = currentCoroutineContext()
                when (tool) {
                    FileTool.MANUAL -> {
                        passages = withContext(Dispatchers.IO) { loadPassages(context, files.single()) { task.ensureActive() } }
                        status = if (passages.isEmpty()) "No readable text in this file" else "Search the selected text"
                    }
                    FileTool.PHOTOS -> {
                        require(files.size <= 100) { "Select up to 100 images" }
                        photos = withContext(Dispatchers.IO) { val labels=context.assets.open("glide_vision_labels.txt").bufferedReader().use { it.readLines() }
                            val model=VisionPack.OBJECTS.file(context)
                            val runtime=if(model.isFile) org.tensorflow.lite.Interpreter(model,org.tensorflow.lite.Interpreter.Options().setNumThreads(1)) else null
                            try {files.distinct().map {uri ->
                                task.ensureActive()
                                val objects=runtime?.let { interpreter ->
                                    val image=previewBitmap(context,uri,256)
                                    try {objectLabels(interpreter,labels,image)} finally {image.recycle()}
                                }.orEmpty()
                                Triple(uri,itemName(context,uri),imageTags(context,uri)+" "+objects)
                            }} finally {runtime?.close()} }
                        status = "Indexed ${photos.size} images for this session"
                    }
                    FileTool.AUDIO -> {
                        duplicates = withContext(Dispatchers.IO) { duplicateAudio(context, files) { task.ensureActive() } }
                        status = if (duplicates.isEmpty()) "No byte-identical copies found" else "Identical files"
                    }
                }
            } catch (e: CancellationException) { status = "Cancelled"; throw e }
              catch (e: Exception) { status = e.message ?: "Could not read selection" }
              finally { job = null }
        }
    }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) load(listOf(uri)) }
    val many = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { load(it) }
    AlertDialog(onDismissRequest = close, title = { Text(tool.title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if(tool==FileTool.PHOTOS) ImportVisionPack(VisionPack.OBJECTS)
            TextButton(enabled = job == null, onClick = {
                when (tool) {
                    FileTool.MANUAL -> one.launch(arrayOf("text/*","application/pdf"))
                    FileTool.AUDIO -> many.launch(arrayOf("audio/*"))
                    FileTool.PHOTOS -> many.launch(arrayOf("image/*"))
                }
            }) { Text(if (tool == FileTool.MANUAL) "Choose manual" else "Choose files") }
            if (job != null) TextButton(onClick = { job?.cancel() }) { Text("Cancel scan") }
            Text(status)
            if (tool != FileTool.AUDIO) OutlinedTextField(query, { query = it.take(150) }, singleLine = true, label = { Text(if (tool == FileTool.MANUAL) "Find words" else "Object, colour or filename") })
            if (tool == FileTool.MANUAL && query.isNotBlank()) {
                val hits = remember(passages, query) { passageHits(passages, query) }
                if (hits.isEmpty()) Text("No matching passage")
                hits.forEach { SelectionContainer { Text("Page ${it.page}\n${it.text}") } }
            }
            if (tool == FileTool.PHOTOS && query.isNotBlank()) {
                val terms = query.trim().split(Regex("\\s+"))
                val hits = photos.filter { row -> terms.all { (row.second+" "+row.third).contains(it,true) } }
                if (hits.isEmpty()) Text("No matching image")
                hits.forEach { row -> TextButton(onClick={
                    try { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(row.first,"image/*").addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                    catch (_:android.content.ActivityNotFoundException){status="No image viewer available"}
                }) { Text(row.second+" · "+row.third) } }
            }
            duplicates.forEach { Text(it) }
        }
    }, confirmButton = { TextButton(onClick = close) { Text("Close") } })
}
