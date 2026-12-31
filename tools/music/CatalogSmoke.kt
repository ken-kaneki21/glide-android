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
fun catalogSmoke(args: Array<String>) {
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
    fun json(path: String, body: () -> String) {
        server.createContext(path) { ex ->
            val payload=body().toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
    }
    var allowed = true
    val registry = """{"version":1,"sources":[{"name":"Fixture","search":"/search","resolve":"/resolve"}]}"""
    json("/registry", { registry })
    json("/search", { """{"tracks":[{"id":"ok","title":"Fixture","artist":"Glide","download_allowed":true,"license":"CC0"},{"id":"blocked","title":"Blocked","download_allowed":false,"license":"CC0"}]}""" })
    json("/resolve", { """{"id":"ok","download_allowed":${allowed},"download_url":"https://localhost:${server.address.port}/track"}""" })
    server.start()
    val saved=File(args[1])
    try {
        val connect: (java.net.URI) -> HttpsURLConnection = { uri ->
            require(uri.host == "localhost")
            (uri.toURL().openConnection() as HttpsURLConnection).apply { sslSocketFactory=tls.socketFactory }
        }
        val read = { uri: java.net.URI -> GlideMusicCatalog.json(uri, connect) }
        val address=java.net.URI("https://localhost:${server.address.port}/registry")
        val source=GlideMusicCatalog.registry(address,read(address)).single()
        val track=GlideMusicCatalog.search("fixture + test", "", source, read).single()
        check(track.id=="ok")
        val jamendo=org.json.JSONObject("""{"headers":{"status":"success"},"results":[{"id":"ok","name":"Fixture","artist_name":"Glide","license_ccurl":"CC0","audiodownload_allowed":true,"audiodownload":"https://localhost:${server.address.port}/track"},{"id":"stream","name":"Blocked","license_ccurl":"CC0","audiodownload_allowed":false}]}""")
        val jamendoTrack=GlideMusicCatalog.search("fixture", "fixture-id", null) { uri ->
            check(uri.host=="api.jamendo.com" && "search=fixture" in uri.rawQuery)
            jamendo
        }.single()
        check(GlideMusicCatalog.resolve(jamendoTrack,"fixture-id",null) { uri ->
            check("id=ok" in uri.rawQuery)
            jamendo
        }.endsWith("/track"))
        val url=GlideMusicCatalog.resolve(track,"",source,read)
        fetchAudio(url,saved,connect) {}
        allowed=false
        check(runCatching { GlideMusicCatalog.resolve(track,"",source,read) }.isFailure)
        check(bytes.contentEquals(saved.readBytes()))
        val digest=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        println("PASS registry → HTTPS search → permission → resolution → HTTPS redirect → byte-exact WAV; revoked permission blocked; Jamendo API contract fixture: ${bytes.size} bytes; sha256=$digest")
    } finally {server.stop(0)}
}

fun main(args: Array<String>) = catalogSmoke(args)
