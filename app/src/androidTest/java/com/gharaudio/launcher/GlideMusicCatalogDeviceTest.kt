package com.gharaudio.launcher

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class GlideMusicCatalogDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun registryUsesSameOriginAndRejectsForeignOrInsecureEndpoints() {
        val base = MusicTransfer.address("https://example.org/music/registry.json")
        fun registry(resolve: String) =
            JSONObject("""{"version":1,"sources":[{"name":"Fixture","search":"search","resolve":"$resolve"}]}""")
        assertEquals("https://example.org/music/search",
            GlideMusicCatalog.registry(base, registry("track")).single().search.toString())
        for (url in listOf("https://other.org/track", "http://example.org/track", "/track?hidden=1")) {
            assertThrows(IllegalArgumentException::class.java) { GlideMusicCatalog.registry(base, registry(url)) }
        }
    }

    @Test fun onlyExplicitDownloadPermissionProducesJamendoResults() {
        val payload = JSONObject("""{"headers":{"status":"success"},"results":[
            {"id":"1","name":"Allowed","artist_name":"Fixture","audiodownload_allowed":true,
            "audiodownload":"https://example.org/one.wav","license_ccurl":"https://creativecommons.org/licenses/by/4.0/"},
            {"id":"2","name":"Stream only","audiodownload_allowed":false,
            "audiodownload":"https://example.org/two.wav","license_ccurl":"CC BY 4.0"},
            {"id":"3","name":"Missing permission","audiodownload":"https://example.org/three.wav","license_ccurl":"CC BY 4.0"}
        ]}""")
        assertEquals(listOf("1"), GlideMusicCatalog.tracks(payload, true).map { it.id })
    }

    @Test fun sourcePickerShowsTheChosenWorkflowAndStartsWithDownloadDisabled() {
        compose.setContent { GlideMusicDownload(onClose = {}, onSaved = {}) }
        compose.onNodeWithText("Download", substring = false).assertIsNotEnabled()
        compose.onNodeWithText("Source registry", substring = false).performClick()
        compose.onNodeWithText("HTTPS Glide registry URL").assertExists()
        compose.onNodeWithText("Direct link", substring = false).performClick()
        compose.onNodeWithText("HTTPS audio link").assertExists()
    }
}
