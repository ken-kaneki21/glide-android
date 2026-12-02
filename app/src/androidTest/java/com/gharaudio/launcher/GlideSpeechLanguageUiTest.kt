package com.gharaudio.launcher

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test

class GlideSpeechLanguageUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun selectionAndReopeningHaveDistinctDialogState() {
        compose.setContent {
            var open by remember { mutableStateOf(true) }
            if (open) GlideOfflineSpeech { open = false }
            else TextButton(onClick = { open = true }) { Text("Reopen speech") }
        }
        compose.onNodeWithText("हिन्दी (Hindi)").performScrollTo().performClick()
        compose.onNodeWithText("Speech language · हिन्दी (Hindi)").assertExists()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Reopen speech").performClick()
        compose.onNodeWithText("Speech language · English").assertExists()
    }
}
