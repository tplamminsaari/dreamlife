package com.dreamlife.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.local.entity.BoardItemType
import com.dreamlife.app.ui.visionboard.VISIONBOARD_CANVAS_TAG
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class MainActivityTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun clearBoardItems() {
        // Clean slate per test so a mid-test failure in a previous run cannot leave
        // rows that break selectors. Clearing through the app's OWN repository
        // notifies its Room invalidation tracker, so the UI actually updates (a
        // second DB instance would not).
        val app = composeTestRule.activity.application as DreamlifeApplication
        runBlocking { app.boardRepository.deleteAllItems() }
        composeTestRule.waitForIdle()
    }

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
        // Add via the app bar add menu; the new item is auto-selected.
        composeTestRule.onNodeWithContentDescription("Add item").performClick()
        composeTestRule.onNode(hasText("Text", substring = false)).performClick()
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

    @Test
    fun pinTextElement_persistsToDatabase() {
        // Opens a second Room instance on the app's database file for one-shot reads.
        // One-shot queries always see the current file state, so no invalidation
        // tracking is needed across the two instances.
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.databaseBuilder(context, AppDatabase::class.java, DreamlifeApplication.DATABASE_NAME).build()
        val dao = db.boardItemDao()
        try {
            val idsBefore = runBlocking(Dispatchers.IO) { dao.getAllSnapshot() }.map { it.id }.toSet()

            composeTestRule.onNodeWithContentDescription("Add item").performClick()
            composeTestRule.onNode(hasText("Text", substring = false)).performClick()
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("New idea").fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithContentDescription("Delete item")
                    .fetchSemanticsNodes().isNotEmpty()
            }

            // The UI emission follows the Room write, so the row must exist already.
            val newItems = runBlocking(Dispatchers.IO) { dao.getAllSnapshot() }
                .filter { it.id !in idsBefore }
            assertEquals(1, newItems.size)
            assertEquals(BoardItemType.TEXT, newItems[0].type)
            assertEquals("New idea", newItems[0].text)

            // Clean up through the UI so no leftover rows leak into other tests.
            val createdId = newItems[0].id
            composeTestRule.onNodeWithContentDescription("Delete item").performClick()
            composeTestRule.onNode(hasText("Delete", substring = false)).performClick()
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("New idea").fetchSemanticsNodes().isEmpty()
            }
            assertNull(runBlocking(Dispatchers.IO) { dao.getById(createdId) })
        } finally {
            db.close()
        }
    }

    @Test
    fun editTextItem_dialogUpdatesCanvasAndDb() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.databaseBuilder(context, AppDatabase::class.java, DreamlifeApplication.DATABASE_NAME).build()
        val dao = db.boardItemDao()
        try {
            val idsBefore = runBlocking(Dispatchers.IO) { dao.getAllSnapshot() }.map { it.id }.toSet()

            // Pin a text item (auto-selected, so the Edit action is visible).
            composeTestRule.onNodeWithContentDescription("Add item").performClick()
            composeTestRule.onNode(hasText("Text", substring = false)).performClick()
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("New idea").fetchSemanticsNodes().isNotEmpty()
            }
            val created = runBlocking(Dispatchers.IO) { dao.getAllSnapshot() }.first { it.id !in idsBefore }

            // Edit via the app bar action + dialog.
            composeTestRule.onNodeWithContentDescription("Edit item").performClick()
            composeTestRule.onNode(hasSetTextAction()).performTextClearance()
            composeTestRule.onNode(hasSetTextAction()).performTextInput("Dream big")
            composeTestRule.onNode(hasText("Save", substring = false)).performClick()

            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Dream big").fetchSemanticsNodes().isNotEmpty()
            }
            // Persisted via the debounced flush (app VM uses the default debounce).
            composeTestRule.waitUntil(5_000) {
                runBlocking(Dispatchers.IO) { dao.getById(created.id)?.text == "Dream big" }
            }

            // Clean up through the UI.
            composeTestRule.onNodeWithContentDescription("Delete item").performClick()
            composeTestRule.onNode(hasText("Delete", substring = false)).performClick()
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Dream big").fetchSemanticsNodes().isEmpty()
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun editDialog_blankTextDisablesSave() {
        // Pin a text item (auto-selected, so the Edit action is visible).
        composeTestRule.onNodeWithContentDescription("Add item").performClick()
        composeTestRule.onNode(hasText("Text", substring = false)).performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithText("New idea").fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithContentDescription("Edit item").performClick()
        composeTestRule.onNode(hasSetTextAction()).performTextClearance()
        composeTestRule.onNode(hasText("Save", substring = false)).assertIsNotEnabled()

        // Cancel out and clean up through the UI.
        composeTestRule.onNode(hasText("Cancel", substring = false)).performClick()
        composeTestRule.onNodeWithContentDescription("Delete item").performClick()
        composeTestRule.onNode(hasText("Delete", substring = false)).performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithText("New idea").fetchSemanticsNodes().isEmpty()
        }
    }

    @Test
    fun pinShape_fromAddMenu_appearsOnCanvas() {
        composeTestRule.onNodeWithContentDescription("Add item").performClick()
        // Grid cell in the add menu; the menu closes on click.
        composeTestRule.onNodeWithContentDescription("Star").performClick()
        // The delete action appears only once the add has persisted and selected the
        // item, which also guarantees the menu has closed (single "Star" node below).
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithContentDescription("Delete item")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithContentDescription("Star").assertIsDisplayed()

        // Clean up through the UI (the new item is auto-selected after pinning).
        composeTestRule.onNodeWithContentDescription("Delete item").performClick()
        composeTestRule.onNode(hasText("Delete", substring = false)).performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithContentDescription("Star").fetchSemanticsNodes().isEmpty()
        }
    }
}
