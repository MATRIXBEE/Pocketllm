package com.pocketllm.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Launches the app and visits every primary destination. Needs no model. */
@RunWith(AndroidJUnit4::class)
class NavigationTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun allFiveDestinationsOpen() {
        rule.onNodeWithContentDescription("New chat").assertIsDisplayed()

        rule.onNodeWithContentDescription("Models").performClick()
        rule.onAllNodesWithText("Download").onFirst().performClick()
        rule.onNodeWithText("Qwen3 1.7B").assertIsDisplayed()

        rule.onNodeWithContentDescription("History").performClick()
        rule.onNodeWithText("Search titles and messages").assertIsDisplayed()

        rule.onNodeWithContentDescription("Benchmarks").performClick()
        rule.onNodeWithText("Run benchmark").assertIsDisplayed()

        rule.onNodeWithContentDescription("Settings").performClick()
        rule.onAllNodesWithText("Temperature").onFirst().assertIsDisplayed()

        rule.onNodeWithContentDescription("Chat").performClick()
        rule.onNodeWithContentDescription("New chat").assertIsDisplayed()
    }
}
