package com.gharaudio.launcher

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.Color
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import kotlin.math.roundToInt

internal data class Passage(val page: Int, val text: String)
private val term = Regex("[\\p{L}\\p{M}\\p{N}]+")
internal fun passageHits(passages: List<Passage>, query: String): List<Passage> {
    val terms = term.findAll(query.lowercase()).map { it.value }.toSet()
    if (terms.isEmpty()) return emptyList()
    return passages.mapNotNull { p ->
        val tokens = term.findAll(p.text.lowercase()).map { it.value }.toSet()
        val hits = terms.count(tokens::contains)
        if (hits == terms.size) p to (hits.toDouble() / (tokens.size + 1)) else null
    }.sortedByDescending { it.second }.take(20).map { it.first }
}

internal fun splitPassages(text: String): List<Passage> = text.split('\u000c').flatMapIndexed { i, page ->
    page.split(Regex("\\n\\s*\\n")).map(String::trim).filter(String::isNotBlank).flatMap { s ->
        s.chunked(1000).map { Passage(i + 1, it) }
    }
}

internal fun itemName(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: "Selected file"

internal fun loadPassages(context: Context, uri: Uri, checkpoint: () -> Unit): List<Passage> {
    val resolver = context.contentResolver
    if (resolver.getType(uri) == "application/pdf" || itemName(context, uri).endsWith(".pdf", true)) {
        return requireNotNull(resolver.openFileDescriptor(uri,"r")).use { fd ->
            android.graphics.pdf.PdfRenderer(fd).use { doc ->
                require(doc.pageCount <= 30) { "Choose a PDF with at most 30 pages" }
                withEnglishOcr(context){ api ->
                    buildList {
                        for(i in 0 until doc.pageCount) {
                            checkpoint()
                            doc.openPage(i).use { page ->
                                val scale=1500.0/maxOf(page.width,page.height)
                                val bitmap=android.graphics.Bitmap.createBitmap((scale*page.width).toInt().coerceAtLeast(1),(scale*page.height).toInt().coerceAtLeast(1),android.graphics.Bitmap.Config.ARGB_8888)
                                try {
                                    bitmap.eraseColor(Color.WHITE)
                                    page.render(bitmap,null,null,android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    api.setImage(bitmap)
                                    api.getUTF8Text().orEmpty().chunked(1000).filter(String::isNotBlank).forEach {add(Passage(i+1,it))}
                                } finally {bitmap.recycle()}
                            }
                        }
                    }
                }
            }
        }
    }
    val bytes = ByteArrayOutputStream()
    requireNotNull(resolver.openInputStream(uri)).use { input ->
        val b = ByteArray(8192)
        while (true) {
            checkpoint()
            val n = input.read(b)
            if (n == -1) break
            require(bytes.size() + n <= 500000) { "Choose a text file under 500 KB" }
            bytes.write(b, 0, n)
        }
    }
    return splitPassages(bytes.toString("UTF-8"))
}

internal fun duplicateAudio(context: Context, uris: List<Uri>, checkpoint: () -> Unit): List<String> {
    require(uris.size in 2..30) { "Choose 2 to 30 audio files" }
    val groups = mutableMapOf<String, MutableList<String>>()
    val b = ByteArray(16384)
    var total = 0L
    for (uri in uris.distinct()) {
        val hash = MessageDigest.getInstance("SHA-256")
        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            while (true) {
                checkpoint()
                val n = input.read(b)
                if (n == -1) break
                total += n
                require(total <= 256L * 1024 * 1024) { "Selection exceeds 256 MiB" }
                hash.update(b, 0, n)
            }
        }
        groups.getOrPut(android.util.Base64.encodeToString(hash.digest(), android.util.Base64.NO_WRAP)) { mutableListOf() }
            .add(itemName(context, uri))
    }
    return groups.values.filter { it.size > 1 }.map { it.joinToString(" = ") }
}

internal fun imageTags(context: Context, uri: Uri): String {
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
        val scale = minOf(1.0, 96.0 / maxOf(info.size.width, info.size.height))
        d.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1), (info.size.height * scale).roundToInt().coerceAtLeast(1))
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    return try {
        val colors = mutableMapOf<String, Int>()
        val hsv = FloatArray(3)
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            val pixel = bitmap.getPixel(x, y)
            if (Color.alpha(pixel) < 128) continue
            Color.colorToHSV(pixel, hsv)
            val name = when {
                hsv[2] < .18 -> "black"
                hsv[1] < .17 -> if (hsv[2] > .82) "white" else "gray"
                hsv[0] < 20 || hsv[0] >= 340 -> "red"
                hsv[0] < 50 -> "orange"
                hsv[0] < 68 -> "yellow"
                hsv[0] < 165 -> "green"
                hsv[0] < 195 -> "cyan"
                hsv[0] < 255 -> "blue"
                else -> "purple"
            }
            colors[name] = (colors[name] ?: 0) + 1
        }
        val orientation = when { bitmap.width == bitmap.height -> "square"; bitmap.width < bitmap.height -> "portrait"; else -> "landscape" }
        (listOf(orientation) + colors.entries.sortedByDescending { it.value }.take(2).map { it.key }).joinToString(" ")
    } finally { bitmap.recycle() }
}
