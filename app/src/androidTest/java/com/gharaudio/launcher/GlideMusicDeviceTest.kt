package com.gharaudio.launcher

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class GlideMusicDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun audioInspectorReadsPcmAndRejectsAnHtmlResponse() {
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val file = File.createTempFile("music-fixture-", ".part", dir)
        try {
            val pcmBytes = 32000
            val wav = ByteBuffer.allocate(44 + pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
            wav.put("RIFF".toByteArray()).putInt(36 + pcmBytes).put("WAVEfmt ".toByteArray())
            wav.putInt(16).putShort(1).putShort(1).putInt(16000).putInt(32000).putShort(2).putShort(16)
            wav.put("data".toByteArray()).putInt(pcmBytes)
            file.writeBytes(wav.array())
            assertEquals("wav", inspectAudio(file).second)
            file.writeText("<html>listen online</html>")
            val failed = runCatching { inspectAudio(file) }
            assertTrue(failed.isFailure)
        } finally { file.delete() }
    }

    @Test fun manualLyricsBrowsingCanRejoinTheCurrentLine() {
        val rows = (0 until 80).map { LyricLine(it * 1000L, "fixture line $it", listOf(LyricWord(it * 1000L, "fixture line $it"))) }
        compose.setContent { ZuneLyricsFull(PlayerInfo(title = "Fixture", position = 3000), Lyrics(rows,true,"fixture")) {} }
        compose.onNode(hasScrollAction()).performTouchInput { swipeUp() }
        compose.onNodeWithText("Follow current line").assertIsDisplayed().performClick()
        compose.onNodeWithText("Follow current line").assertDoesNotExist()
        compose.onNodeWithText("fixture line 3").assertIsDisplayed()
    }
}
