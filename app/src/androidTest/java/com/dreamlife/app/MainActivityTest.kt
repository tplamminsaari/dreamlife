package com.dreamlife.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.dreamlife.app.ui.visionboard.VISIONBOARD_CANVAS_TAG
import org.junit.Rule
import org.junit.Test

class MainActivityTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun visionboardIsDefaultDestination() {
        composeTestRule.onNodeWithTag(VISIONBOARD_CANVAS_TAG).assertIsDisplayed()
    }

    @Test
    fun bottomNavShowsAllThreeDestinations() {
        // "Visionboard" also appears as the screen's top-app-bar title; match the
        // bottom-nav tabs by their click action so the two do not collide.
        composeTestRule.onNode(hasText("Visionboard") and hasClickAction()).assertIsDisplayed()
        composeTestRule.onNode(hasText("Journaling") and hasClickAction()).assertIsDisplayed()
        composeTestRule.onNode(hasText("YouTube") and hasClickAction()).assertIsDisplayed()
    }

    @Test
    fun tappingJournalingNavigatesToJournaling() {
        composeTestRule.onNodeWithText("Journaling").performClick()
        composeTestRule.onNodeWithText("Journal cards").assertIsDisplayed()
    }

    @Test
    fun tappingYoutubeNavigatesToYoutube() {
        composeTestRule.onNodeWithText("YouTube").performClick()
        composeTestRule.onNodeWithText("Latest videos").assertIsDisplayed()
    }
}
