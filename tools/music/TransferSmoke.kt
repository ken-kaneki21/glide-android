package com.gharaudio.launcher

import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyStore
import java.security.MessageDigest
import javax.net.ssl.*
import kotlin.math.sin

// Workstation-only fixture. A private test CA is scoped to this localhost connection.
fun main(args: Array<String>) {
    val password = "ephemeral-fixture".toCharArray()
    val keyStore = KeyStore.getInstance("PKCS12")
    File(args[0]).inputStream().use { keyStore.load(it, password) }
    val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
    keys.init(keyStore, password)
    val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    trust.init(keyStore)
    val tls = SSLContext.getInstance("TLS")
    tls.init(keys.keyManagers, trust.trustManagers, null)
    val samples = 16000
    val data = ByteBuffer.allocate(44 + 2 * samples).order(ByteOrder.LITTLE_ENDIAN)
    fun ascii(value: String) { data.put(value.toByteArray(Charsets.US_ASCII)) }
    ascii("RIFF"); data.putInt(36 + 2*samples); ascii("WAVEfmt "); data.putInt(16)
    data.putShort(1); data.putShort(1); data.putInt(16000); data.putInt(32000); data.putShort(2); data.putShort(16)
    ascii("data"); data.putInt(2*samples)
    repeat(samples) { data.putShort((1000*sin(it*2*Math.PI*220/16000)).toInt().toShort()) }
    val bytes = data.array()
    val server = HttpsServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.httpsConfigurator = HttpsConfigurator(tls)
    server.createContext("/track") { ex ->
        ex.responseHeaders.add("Location", "/fixture.wav"); ex.sendResponseHeaders(302, -1); ex.close()
    }
    server.createContext("/fixture.wav") { ex ->
        ex.responseHeaders.add("Content-Type", "audio/wav"); ex.sendResponseHeaders(200, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }
    server.start()
    val saved=File(args[1])
    try {
        fetchAudio("https://localhost:${server.address.port}/track", saved, { uri ->
            require(uri.host=="localhost")
            (uri.toURL().openConnection() as HttpsURLConnection).apply { sslSocketFactory=tls.socketFactory }
        }) {}
        check(bytes.contentEquals(saved.readBytes()))
        val digest=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        println("PASS trusted loopback HTTPS redirect and byte-exact synthetic WAV: ${bytes.size} bytes; sha256=$digest")
    } finally {server.stop(0)}
}
