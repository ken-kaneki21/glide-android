package com.gharaudio.launcher

import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GlideSpeechPackTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun upgradeFindsEnglishAndRoutesHindiToDifferentStorage() {
        val parent = folder.root
        assertEquals(File(parent, "glide-speech-$SPEECH_MODEL_SHA"), SpeechPack.ENGLISH.directory(parent))
        assertNotEquals(SpeechPack.ENGLISH.directory(parent), SpeechPack.HINDI.directory(parent))
    }

    @Test fun wrongLanguageArchiveCannotReplaceAnInstalledPack() {
        val old = SpeechPack.HINDI.directory(folder.root)
        assertTrue(old.mkdir())
        val marker = File(old, "prior")
        marker.writeText("keep")
        val english = File(System.getProperty("glideSpeechModelFixture"))
        assertThrows(IllegalArgumentException::class.java) {
            english.inputStream().use { importSpeechModel(it, old, SpeechPack.HINDI) }
        }
        assertEquals("keep", marker.readText())
    }

    @Test fun pinnedHindiArchiveSurvivesInterruptedReplacementAndEnglishRemainsDiscoverable() {
        val parent = folder.root
        val english = SpeechPack.ENGLISH.directory(parent)
        assertTrue(english.mkdir())
        val marker = File(english, "existing")
        marker.writeText("keep")
        val hindi = SpeechPack.HINDI.directory(parent)
        val archive = File(checkNotNull(System.getProperty("glideHindiModelFixture")))
        archive.inputStream().use { importSpeechModel(it, hindi, SpeechPack.HINDI) }
        validateSpeechModel(hindi)
        var checkpoints = 0
        assertThrows(CancellationException::class.java) {
            archive.inputStream().use {
                importSpeechModel(it, hindi, SpeechPack.HINDI) {
                    if (++checkpoints == 20) throw CancellationException()
                }
            }
        }
        validateSpeechModel(hindi)
        assertEquals("keep", marker.readText())
    }

    @Test fun cancellationDuringHindiImportRetainsBothLanguages() {
        for (pack in SpeechPack.values()) assertTrue(pack.directory(folder.root).mkdir())
        assertThrows(CancellationException::class.java) {
            importSpeechModel(ByteArrayInputStream(ByteArray(80)), SpeechPack.HINDI.directory(folder.root), SpeechPack.HINDI) {
                throw CancellationException()
            }
        }
        assertEquals(SpeechPack.values().map { it.directory(folder.root).name }.toSet(), folder.root.list()!!.toSet())
    }

    @Test fun interruptedDirectorySwapRestoresLastWorkingPack() {
        val destination = SpeechPack.HINDI.directory(folder.root)
        val previous = File(folder.root, destination.name + ".previous")
        assertTrue(previous.mkdir())
        File(previous, "receipt").writeText("old")
        recoverSpeechPack(destination)
        assertEquals("old", File(destination, "receipt").readText())
        assertFalse(previous.exists())
    }

    @Test fun removingOneLanguagePreservesTheOther() {
        for (pack in SpeechPack.values()) assertTrue(pack.directory(folder.root).mkdir())
        removeSpeechPack(folder.root, SpeechPack.HINDI)
        assertTrue(SpeechPack.ENGLISH.directory(folder.root).exists())
        assertFalse(SpeechPack.HINDI.directory(folder.root).exists())
        removeSpeechPack(folder.root, SpeechPack.HINDI)
    }

    @Test fun emptyRecognitionPreservesUnicodeAndItsLanguage() {
        val previous = SpeechTranscript().accept(SpeechPack.HINDI, "आज बारिश हो रही है।")
        assertEquals(previous, previous.accept(SpeechPack.ENGLISH, " "))
        assertEquals("आज बारिश हो रही है।", previous.text)
        assertEquals(SpeechPack.HINDI, previous.pack)
        assertEquals("", SpeechTranscript().text)
    }
}
