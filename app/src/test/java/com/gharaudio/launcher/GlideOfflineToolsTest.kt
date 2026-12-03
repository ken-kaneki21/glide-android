package com.gharaudio.launcher

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class GlideOfflineToolsTest {
    @Test fun attenuatesPauseAndPreservesSource() {
        val samples=ShortArray(16000){ if(it in 5000..11000) 4000 else 100 }
        val before=samples.copyOf()
        val cleaned=quietPauses(samples)
        assertTrue(cleaned[4000]<50)
        assertTrue(cleaned[8000]>3900)
        assertArrayEquals(before,samples)
    }
    @Test fun constantLevelRemainsUnchanged() {
        val clip=ShortArray(781){1200}
        assertArrayEquals(clip,quietPauses(clip))
    }
    @Test fun exportedWaveRoundTrips() {
        val pcm=ShortArray(1600){(it-800).toShort()}
        val out=ByteArrayOutputStream()
        writeMonoWave(out,pcm)
        assertArrayEquals(pcm,readSpeechWave(out.toByteArray().inputStream()){}.samples)
    }
    @Test fun phraseSearchReturnsBothOffsets() {
        val words=listOf(SpeechWord("Open",100),SpeechWord("settings",230),SpeechWord("open",900),SpeechWord("settings",1100))
        assertEquals(listOf(100,900),phraseOffsets(words,"OPEN settings"))
        assertTrue(phraseOffsets(words,"open library").isEmpty())
    }
    @Test fun passagesKeepPageAndIgnorePartialWords(){
        val pages=splitPassages("Rebooting system\u000cUse reboot switch")
        assertEquals(listOf(2),passageHits(pages,"reboot").map{it.page})
        assertTrue(passageHits(pages,"reboot voltage").isEmpty())
    }
    @Test fun hintsHandleDarkGlareAndMalformedFrames(){
        assertEquals("Add light",pageHint(ByteArray(2500),50,50))
        assertEquals("Check for glare",pageHint(ByteArray(2500){255.toByte()},50,50))
        assertEquals("Waiting for preview",pageHint(ByteArray(5),50,50))
    }
}
