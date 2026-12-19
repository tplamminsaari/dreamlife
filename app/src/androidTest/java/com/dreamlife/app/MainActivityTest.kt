package com.dreamlife.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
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

    @Test
    fun addSelectDeleteItem_flow() {
        // Add via the app bar action; the new item is auto-selected.
        composeTestRule.onNodeWithContentDescription("Add item").performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithText("New idea").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithContentDescription("Delete item")
                .fetchSemanticsNodes().isNotEmpty()
        }

        // Tap empty canvas space (bottom-left, clear of the rail and the centered
        // item): deselects, hiding the delete action.
        composeTestRule.onRoot().performTouchInput { down(Offset(400f, 900f)); up() }
        composeTestRule.onNodeWithContentDescription("Delete item").assertDoesNotExist()

        // Tap the item: selects it again. A select-then-deselect race between the
        // item and board tap detectors would fail here.
        val bounds = composeTestRule.onNodeWithText("New idea").getBoundsInRoot()
        val centerPx = with(composeTestRule.density) {
            Offset(
                ((bounds.left + bounds.right) / 2).toPx(),
                ((bounds.top + bounds.bottom) / 2).toPx()
            )
        }
        composeTestRule.onRoot().performTouchInput { down(centerPx); up() }
        composeTestRule.onNodeWithContentDescription("Delete item").assertIsDisplayed()

        // Delete via the app bar + confirmation dialog.
        composeTestRule.onNodeWithContentDescription("Delete item").performClick()
        composeTestRule.onNodeWithText("Delete this item? This cannot be undone.").assertIsDisplayed()
        composeTestRule.onNode(hasText("Delete", substring = false)).performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithText("New idea").fetchSemanticsNodes().isEmpty()
        }
    }
}
