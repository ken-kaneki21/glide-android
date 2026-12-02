package com.gharaudio.launcher

import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import java.io.File
import java.util.UUID

private val downloadLock = Mutex()

private fun localMusicFolder(folder: Uri): Boolean {
    if (folder.authority != "com.android.externalstorage.documents" || !DocumentsContract.isTreeUri(folder)) return false
    val id = DocumentsContract.getTreeDocumentId(folder)
    return id == "primary:Music" || id.startsWith("primary:Music/")
}

private val audioTypes = mapOf("audio/mpeg" to "mp3", "audio/flac" to "flac", "audio/x-flac" to "flac",
    "audio/mp4" to "m4a", "audio/x-wav" to "wav", "audio/wav" to "wav", "audio/ogg" to "ogg",
    "application/ogg" to "ogg", "audio/aac" to "aac")

internal fun inspectAudio(file: File): Pair<String,String> {
    val meta = MediaMetadataRetriever()
    try {
        meta.setDataSource(file.absolutePath)
        val mime = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
        require(mime in audioTypes && meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes" &&
            meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes") { "Unsupported or unreadable audio file." }
        return (if (mime == "application/ogg") "audio/ogg" else mime) to audioTypes.getValue(mime)
    } finally { meta.release() }
}

private fun storeTrack(context: Context, file: File, title: String, tree: Uri?, check: () -> Unit) {
    val (mime, ext) = inspectAudio(file)
    val name = MusicTransfer.name(title, ext)
    val resolver = context.contentResolver
    val media = Build.VERSION.SDK_INT >= 29
    val uri = if (media) {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, mime)
            put(MediaStore.Audio.Media.IS_MUSIC, 1)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/Glide")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
    } else {
        val folder = requireNotNull(tree)
        val id = DocumentsContract.getTreeDocumentId(folder)
        val parent = DocumentsContract.buildDocumentUriUsingTree(folder, id)
        DocumentsContract.createDocument(resolver, parent, "application/octet-stream", ".glide-${UUID.randomUUID()}.part")
    } ?: error("Could not create a music file.")
    var committed = false
    try {
        resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { input ->
            MusicTransfer.copy(input, out, file.length()) { check() }
        } } ?: error("Cannot write to the music folder.")
        check()
        if (media) {
            val ready = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
            check(resolver.update(uri, ready, null, null) == 1) { "Could not publish the completed audio." }
            committed = true
        } else {
            val saved = DocumentsContract.renameDocument(resolver, uri, name) ?: error("Could not finalize the music file.")
            committed = true
            val relative = DocumentsContract.getDocumentId(saved).substringAfter("primary:")
            val path = File(Environment.getExternalStorageDirectory(), relative)
            MediaScannerConnection.scanFile(context, arrayOf(path.path), arrayOf(mime), null)
        }
    } finally {
        if (!committed) {
            if (media) resolver.delete(uri, null, null) else DocumentsContract.deleteDocument(resolver, uri)
        }
    }
}

@Composable
internal fun GlideMusicDownload(onClose: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var link by rememberSaveable { mutableStateOf("") }
    var title by rememberSaveable { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val busy = job?.isActive == true
    fun start(tree: Uri?) {
        if (busy) return
        job = scope.launch {
            if (!downloadLock.tryLock()) { status = "Another download is finishing."; return@launch }
            try {
                status = "Downloading and checking audio…"
                withContext(Dispatchers.IO) {
                    val active = currentCoroutineContext()
                    val staging = File(context.cacheDir, "music-import")
                    check(staging.isDirectory || staging.mkdir()) { "Cannot prepare temporary storage." }
                    // The mutex excludes live transfers. A killed process may have left its cache file here.
                    val file = File(staging, "current.part")
                    try {
                        fetchAudio(link, file) { active.ensureActive() }
                        active.ensureActive()
                        storeTrack(context, file, title, tree) { active.ensureActive() }
                    } finally { file.delete() }
                }
                status = "Saved to Music. Glide will pick it up when Android indexes it."
                link = ""
                onSaved()
            } catch (e: CancellationException) {
                status = "Download cancelled."
                throw e
            } catch (e: Exception) {
                status = when (e) {
                    is java.net.SocketTimeoutException -> "Server timed out. Try again."
                    is java.io.IOException -> "Transfer failed. Check the connection and available storage."
                    is IllegalArgumentException, is IllegalStateException -> e.message?.take(130) ?: "Invalid audio link."
                    else -> "Could not save this track."
                }
            } finally { downloadLock.unlock(); job = null }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        picking = false
        if (tree != null) {
            if (localMusicFolder(tree)) start(tree)
            else status = "Choose Music or one of its folders on internal shared storage."
        }
    }
    AlertDialog(onDismissRequest = { if (!busy) onClose() }, title = { Text("Download music") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Paste a direct audio link from your server or a publisher offering downloads. Keep this window open. Maximum 128 MiB.")
            OutlinedTextField(link, { link = it }, enabled = !busy && !picking, singleLine = true, label = { Text("HTTPS audio link") })
            OutlinedTextField(title, { title = it }, enabled = !busy && !picking, singleLine = true, label = { Text("File name") })
            if (Build.VERSION.SDK_INT < 29) Text("Choose the Music folder on internal shared storage when prompted.")
            if (status.isNotBlank()) Text(status)
        } },
        confirmButton = { TextButton(enabled = !busy && !picking && title.isNotBlank() && link.isNotBlank(), onClick = {
            if (runCatching { MusicTransfer.address(link) }.isFailure) status = "Enter a direct HTTPS audio link."
            else if (Build.VERSION.SDK_INT >= 29) start(null)
            else { picking = true; picker.launch(null) }
        }) { Text("Download") } },
        dismissButton = { TextButton(onClick = { if (busy) job?.cancel() else onClose() }) { Text(if (busy) "Cancel download" else "Close") } })
}
