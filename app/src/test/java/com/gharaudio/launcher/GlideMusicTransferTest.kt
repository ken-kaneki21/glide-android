package com.gharaudio.launcher

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GlideMusicTransferTest {
    @get:Rule val folder = TemporaryFolder()

    private class Response(private val code: Int, val data: ByteArray = byteArrayOf(),
                           private val destination: String? = null, val type: String = "audio/mpeg") :
        HttpURLConnection(URL("https://example.org/song")) {
        var closed = false
        override fun connect() {}
        override fun disconnect() { closed = true }
        override fun usingProxy() = false
        override fun getResponseCode() = code
        override fun getHeaderField(name: String?) = if (name == "Location") destination else null
        override fun getInputStream() = ByteArrayInputStream(data)
        override fun getContentLengthLong() = data.size.toLong()
        override fun getContentType() = type
    }

    @Test fun transfersExactBytesAndClosesEveryRedirectHop() {
        val jump = Response(302, destination = "/media/file")
        val data = Response(200, byteArrayOf(9,4,1,8))
        val file = folder.newFile()
        fetchAudio("https://example.org/song",file,{ if(it.path == "/song") jump else data }) {}
        assertArrayEquals(data.data,file.readBytes())
        assertTrue(jump.closed && data.closed)
    }

    @Test fun rejectsCleartextRedirectAndCredentials() {
        val jump=Response(307,destination="http://example.org/other")
        assertThrows(IllegalArgumentException::class.java) {
            fetchAudio("https://example.org/song",folder.newFile(),{jump}) {}
        }
        assertTrue(jump.closed)
        assertThrows(IllegalArgumentException::class.java) { MusicTransfer.address("https://user:pw@example.org/song") }
    }

    @Test fun sitePageAndHttpErrorProduceNoAudio() {
        for (reply in listOf(Response(200, "HTML".toByteArray(), type="text/html"),Response(404))) {
            val dest=folder.newFile()
            assertThrows(IllegalArgumentException::class.java) {
                fetchAudio("https://example.org/song",dest,{reply}) {}
            }
            assertEquals(0L,dest.length()); assertTrue(reply.closed)
        }
    }

    @Test fun unknownLengthIsBoundedBeforeWrite() {
        val out=ByteArrayOutputStream()
        assertThrows(IllegalArgumentException::class.java) {
            MusicTransfer.copy(byteArrayOf(1,2,3).inputStream(),out,-1,2) {}
        }
        assertEquals(0,out.size())
    }

    @Test fun truncatedOrEmptyDownloadsAreRejected() {
        for (data in listOf(byteArrayOf(),byteArrayOf(1))) {
            assertThrows(IllegalArgumentException::class.java) {
                MusicTransfer.copy(data.inputStream(),ByteArrayOutputStream(),2) {}
            }
        }
    }

    @Test fun cancellationStopsTheNextReadAndReleasesConnection() {
        val reply=Response(200,ByteArray(100000))
        val file=folder.newFile()
        assertThrows(CancellationException::class.java) {
            fetchAudio("https://example.org/song",file,{reply}) { if(it>0) throw CancellationException() }
        }
        assertTrue(file.length() in 1L until 100000L); assertTrue(reply.closed)
    }

    @Test fun outputNameKeepsUnicodeAndRejectsPathComponents() {
        assertEquals("गीत.flac",MusicTransfer.name("गीत","flac"))
        val name=MusicTransfer.name("../../foo/bar","mp3")
        assertFalse(name.contains('/')); assertFalse(name.startsWith('.'))
        assertEquals("Glide track.ogg",MusicTransfer.name(" ... ","ogg"))
    }

    @Test fun redirectCycleHasAFiniteLimit() {
        var count=0
        assertThrows(IllegalStateException::class.java) {
            fetchAudio("https://example.org/song",folder.newFile(),{count++;Response(301,destination="/song")}) {}
        }
        assertEquals(6,count)
    }
}
