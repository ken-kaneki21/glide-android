package com.gharaudio.launcher

import java.io.InputStream
import java.io.OutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI

internal object MusicTransfer {
    const val maxBytes = 128L * 1024 * 1024

    fun address(value: String): URI {
        val uri = URI(value.trim())
        require(uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() &&
            uri.userInfo == null && uri.fragment == null) { "Use a direct HTTPS audio link without a login or fragment." }
        return uri
    }

    fun name(title: String, extension: String): String {
        val stem = title.replace(Regex("""[^\p{L}\p{M}\p{N} ._()-]"""), "_")
            .trim(' ', '.').take(72).trimEnd(' ', '.')
        return "${stem.ifBlank { "Glide track" }}.$extension"
    }

    fun copy(input: InputStream, output: OutputStream, expected: Long, limit: Long = maxBytes,
             checkpoint: (Long) -> Unit): Long {
        require(expected <= limit) { "Track exceeds the 128 MiB limit." }
        val buffer = ByteArray(32 * 1024)
        var bytes = 0L
        while (true) {
            checkpoint(bytes)
            val n = input.read(buffer)
            if (n == -1) break
            bytes += n
            require(bytes <= limit) { "Track exceeds the size limit." }
            output.write(buffer, 0, n)
        }
        require(bytes > 0 && (expected < 0 || expected == bytes)) { "Incomplete or empty audio file." }
        return bytes
    }
}

internal fun fetchAudio(url: String, file: File,
    connect: (URI) -> HttpURLConnection = { it.toURL().openConnection() as HttpURLConnection },
    checkpoint: (Long) -> Unit) {
    var uri = MusicTransfer.address(url)
    repeat(6) {
        checkpoint(0)
        val connection = connect(uri)
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10000
            connection.readTimeout = 10000
            connection.setRequestProperty("Accept-Encoding", "identity")
            val status = connection.responseCode
            if (status in listOf(301,302,303,307,308)) {
                val location = connection.getHeaderField("Location") ?: error("Redirect has no destination.")
                uri = MusicTransfer.address(uri.resolve(location).toString())
            } else {
                require(status == 200) { "Audio server returned HTTP $status." }
                require(connection.contentType?.startsWith("text/", true) != true) { "This link opens a page. Choose a direct audio file." }
                connection.inputStream.use { input -> file.outputStream().use { output ->
                    MusicTransfer.copy(input, output, connection.contentLengthLong, checkpoint = checkpoint)
                } }
                return
            }
        } finally { connection.disconnect() }
    }
    error("Too many redirects.")
}
