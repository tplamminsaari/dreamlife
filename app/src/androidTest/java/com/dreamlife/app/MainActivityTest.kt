package com.dreamlife.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dreamlife.app.local.AppDatabase
import com.dreamlife.app.local.entity.BoardItem
import com.dreamlife.app.local.entity.BoardItemType
import com.dreamlife.app.local.entity.CachedVideo
import com.dreamlife.app.local.entity.JournalEntry
import com.dreamlife.app.local.entity.YoutubeChannel
import com.dreamlife.app.ui.journaling.JournalDates
import com.dreamlife.app.ui.screens.JOURNAL_DAY_PAGER_TAG
import com.dreamlife.app.ui.screens.JOURNAL_EDITOR_TAG
import com.dreamlife.app.ui.screens.JOURNAL_WEEK_PAGER_TAG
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
    fun clearAppData() {
        // Clean slate per test so a mid-test failure in a previous run cannot leave
        // rows that break selectors. Clearing through the app's OWN repositories
        // notifies their Room invalidation trackers, so the UI actually updates (a
        // second DB instance would not).
        val app = composeTestRule.activity.application as DreamlifeApplication
        runBlocking {
            app.boardRepository.deleteAllItems()
            app.journalRepository.deleteAllEntries()
            app.channelsRepository.deleteAllVideos()
            app.channelsRepository.deleteAllChannels()
        }
        composeTestRule.waitForIdle()
    }

    /** Enters visionboard edit mode via the app-bar pen (viewing mode is the default). */
    private fun enterVisionboardEditMode() {
        composeTestRule.onNodeWithContentDescription("Edit board").performClick()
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
        // The mode toggle lives in the journaling top app bar in every state, and
        // the empty state proves the content body rendered (@Before clears entries).
        composeTestRule.onNode(hasText("Week view", substring = false)).assertIsDisplayed()
        // Day mode opens on today; with no entries the day page shows its empty state.
        composeTestRule.onNodeWithText("No entries on this day. Tap + to write one.")
            .assertIsDisplayed()
    }

    @Test
    fun tappingYoutubeNavigatesToYoutube() {
        composeTestRule.onNodeWithText("YouTube").performClick()
        // The screen shows a spinner until the first Room emission, so wait for
        // the empty state instead of asserting immediately.
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithText("Add a channel to see the latest videos from your favorite creators.")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("Add a channel to see the latest videos from your favorite creators.")
            .assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Add channel").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Refresh videos").assertIsDisplayed()
    }

    @Test
    fun youtubeAddDialog_opensAndCancels() {
        composeTestRule.onNodeWithText("YouTube").performClick()
        composeTestRule.onNodeWithContentDescription("Add channel").performClick()

        // The dialog shows the URL/ID input; Add stays disabled while it is blank.
        composeTestRule.onNode(hasSetTextAction()).assertIsDisplayed()
        composeTestRule.onNode(hasText("Add", substring = false)).assertIsNotEnabled()

        composeTestRule.onNode(hasText("Cancel", substring = false)).performClick()
        composeTestRule.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun youtubeSeededChannelAndVideo_areShown() {
        // Seed through the app's own repository so its invalidation tracker notifies
        // the UI; the YouTube VM reads the current state when the tab is opened.
        val app = composeTestRule.activity.application as DreamlifeApplication
        runBlocking {
            app.channelsRepository.upsertChannel(
                YoutubeChannel(id = "uuid-yt-1", channelId = "UCtestchannel1234567890", title = "Test Channel")
            )
            app.channelsRepository.upsertVideo(
                CachedVideo(
                    channelId = "UCtestchannel1234567890",
                    videoId = "abc12345678",
                    title = "First Video",
                    thumbnailUrl = "https://i.ytimg.com/vi/abc12345678/hqdefault.jpg",
                    publishedAt = System.currentTimeMillis()
                )
            )
        }

        composeTestRule.onNodeWithText("YouTube").performClick()

        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithText("First Video").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("First Video").assertIsDisplayed()
        // The channel title appears as a filter chip and next to the video's date.
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithText("Test Channel").fetchSemanticsNodes().isNotEmpty()
        }
        // The empty-state text is replaced by the channel row + video list.
        composeTestRule.onNodeWithText("Add a channel to see the latest videos from your favorite creators.")
            .assertDoesNotExist()
    }

    @Test
    fun addSelectDeleteItem_flow() {
        enterVisionboardEditMode()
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
    fun visionboardArrangeMenu_changesStackingOrder() {
        val app = composeTestRule.activity.application as DreamlifeApplication
        enterVisionboardEditMode()
        try {
            // Two text items at distinct offsets so each is tappable without
            // overlap; "bottom" starts below "top" in the stack.
            runBlocking {
                app.boardRepository.upsertItems(
                    listOf(
                        BoardItem(id = "bottom", type = BoardItemType.TEXT, text = "Bottom item", offsetX = -100f, zIndex = 1f),
                        BoardItem(id = "top", type = BoardItemType.TEXT, text = "Top item", offsetX = 100f, zIndex = 2f)
                    )
                )
            }
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Bottom item").fetchSemanticsNodes().isNotEmpty()
            }
            // No selection: no Arrange action.
            composeTestRule.onNodeWithText("Arrange").assertDoesNotExist()

            // Select the bottom item and bring it to front.
            composeTestRule.onNodeWithText("Bottom item").performClick()
            composeTestRule.onNodeWithText("Arrange").performClick()
            composeTestRule.onNodeWithText("Bring to front").performClick()
            composeTestRule.waitUntil(5_000) {
                runBlocking(Dispatchers.IO) {
                    val items = app.boardRepository.getAllItemsSnapshot()
                    items.first { it.id == "bottom" }.zIndex > items.first { it.id == "top" }.zIndex
                }
            }

            // And back down again (selection is kept after the first action).
            composeTestRule.onNodeWithText("Arrange").performClick()
            composeTestRule.onNodeWithText("Send to back").performClick()
            composeTestRule.waitUntil(5_000) {
                runBlocking(Dispatchers.IO) {
                    val items = app.boardRepository.getAllItemsSnapshot()
                    items.first { it.id == "bottom" }.zIndex < items.first { it.id == "top" }.zIndex
                }
            }
        } finally {
            runBlocking { app.boardRepository.deleteAllItems() }
        }
    }

    @Test
    fun visionboardArrangeMenu_scalesSelectedItem() {
        val app = composeTestRule.activity.application as DreamlifeApplication
        enterVisionboardEditMode()
        try {
            runBlocking {
                app.boardRepository.upsertItem(
                    BoardItem(id = "scale", type = BoardItemType.TEXT, text = "Scale me", zIndex = 1f)
                )
            }
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Scale me").fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.onNodeWithText("Scale me").performClick()

            composeTestRule.onNodeWithText("Arrange").performClick()
            composeTestRule.onNodeWithText("Larger").performClick()
            composeTestRule.waitUntil(5_000) {
                runBlocking(Dispatchers.IO) {
                    val scale = app.boardRepository.getItemById("scale")?.scale ?: 0f
                    kotlin.math.abs(scale - 1.25f) < 0.001f
                }
            }

            // Selection is kept, so Smaller steps back down from the same item.
            composeTestRule.onNodeWithText("Arrange").performClick()
            composeTestRule.onNodeWithText("Smaller").performClick()
            composeTestRule.waitUntil(5_000) {
                runBlocking(Dispatchers.IO) {
                    val scale = app.boardRepository.getItemById("scale")?.scale ?: 0f
                    kotlin.math.abs(scale - 1f) < 0.001f
                }
            }
        } finally {
            runBlocking { app.boardRepository.deleteAllItems() }
        }
    }

    @Test
    fun visionboardEmptyCanvas_showsGestureHintUntilFirstItem() {
        val app = composeTestRule.activity.application as DreamlifeApplication
        try {
            // Viewing mode is the default: the hint points to the pen, not to +.
            composeTestRule.onNode(hasText("Tap the pen icon", substring = true))
                .assertIsDisplayed()
            composeTestRule.onNode(hasText("pinch an item to resize", substring = true))
                .assertDoesNotExist()

            enterVisionboardEditMode()
            composeTestRule.onNode(hasText("pinch an item to resize", substring = true))
                .assertIsDisplayed()

            composeTestRule.onNodeWithContentDescription("Add item").performClick()
            composeTestRule.onNode(hasText("Text", substring = false)).performClick()
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("New idea").fetchSemanticsNodes().isNotEmpty()
            }
            // Once an item exists, neither mode's hint is shown.
            composeTestRule.onNode(hasText("pinch an item to resize", substring = true))
                .assertDoesNotExist()
            composeTestRule.onNode(hasText("Tap the pen icon", substring = true))
                .assertDoesNotExist()
        } finally {
            runBlocking { app.boardRepository.deleteAllItems() }
        }
    }

    @Test
    fun visionboardEditMode_toggle_controlsEditingActions() {
        // Viewing mode by default: no editing actions, only the pen.
        composeTestRule.onNodeWithContentDescription("Add item").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Edit board").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Done editing").assertDoesNotExist()

        enterVisionboardEditMode()
        composeTestRule.onNodeWithContentDescription("Add item").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Done editing").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Edit board").assertDoesNotExist()

        composeTestRule.onNodeWithContentDescription("Done editing").performClick()
        composeTestRule.onNodeWithContentDescription("Add item").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Edit board").assertIsDisplayed()
    }

    @Test
    fun pinTextElement_persistsToDatabase() {
        enterVisionboardEditMode()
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
        enterVisionboardEditMode()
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
        enterVisionboardEditMode()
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
        enterVisionboardEditMode()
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

    @Test
    fun colorSwatches_recolorSelectedStampAndPersist() {
        val app = composeTestRule.activity.application as DreamlifeApplication
        enterVisionboardEditMode()
        try {
            // Pin a stamp from the add menu; it is auto-selected.
            composeTestRule.onNodeWithContentDescription("Add item").performClick()
            composeTestRule.onNodeWithContentDescription("Heart").performClick()
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithContentDescription("Delete item")
                    .fetchSemanticsNodes().isNotEmpty()
            }

            // The swatch row appears for the selected stamp.
            composeTestRule.onNodeWithContentDescription("Default color").assertIsDisplayed()
            composeTestRule.onNodeWithContentDescription("Red").assertIsDisplayed()

            val red = 0xFFE53935.toInt()
            composeTestRule.onNodeWithContentDescription("Red").performClick()
            // Persisted via the debounced flush (app VM uses the default debounce).
            composeTestRule.waitUntil(5_000) {
                runBlocking(Dispatchers.IO) {
                    app.boardRepository.getAllItemsSnapshot()
                        .firstOrNull { it.type == BoardItemType.STAMP }?.colorArgb == red
                }
            }

            // Default restores the theme primary (null).
            composeTestRule.onNodeWithContentDescription("Default color").performClick()
            composeTestRule.waitUntil(5_000) {
                runBlocking(Dispatchers.IO) {
                    app.boardRepository.getAllItemsSnapshot()
                        .firstOrNull { it.type == BoardItemType.STAMP }?.colorArgb == null
                }
            }

            // Ending the edit session clears the selection and hides the row.
            composeTestRule.onNodeWithContentDescription("Done editing").performClick()
            composeTestRule.onNodeWithContentDescription("Red").assertDoesNotExist()
        } finally {
            runBlocking { app.boardRepository.deleteAllItems() }
        }
    }

    @Test
    fun colorSwatches_hiddenForNonStampSelection() {
        val app = composeTestRule.activity.application as DreamlifeApplication
        enterVisionboardEditMode()
        try {
            // Text item selected: no color row (tint applies to shapes/stamps only).
            composeTestRule.onNodeWithContentDescription("Add item").performClick()
            composeTestRule.onNode(hasText("Text", substring = false)).performClick()
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("New idea").fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithContentDescription("Delete item")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.onNodeWithContentDescription("Red").assertDoesNotExist()
            composeTestRule.onNodeWithContentDescription("Default color").assertDoesNotExist()
        } finally {
            runBlocking { app.boardRepository.deleteAllItems() }
        }
    }

    @Test
    fun journalCreateEntry_appearsInDayAndWeekModes() {
        val app = composeTestRule.activity.application as DreamlifeApplication
        try {
            composeTestRule.onNodeWithText("Journaling").performClick()
            // Empty state before any entry exists (day mode opens on today).
            composeTestRule.onNodeWithText("No entries on this day. Tap + to write one.")
                .assertIsDisplayed()

            // Create an entry via the FAB + full-screen editor; back auto-saves.
            composeTestRule.onNodeWithContentDescription("New entry").performClick()
            composeTestRule.onNodeWithTag(JOURNAL_EDITOR_TAG).performTextInput("Dear diary")
            composeTestRule.onNodeWithContentDescription("Back").performClick()

            // Day mode shows the new entry's card.
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Dear diary").fetchSemanticsNodes().isNotEmpty()
            }
            // Persisted in Room.
            composeTestRule.waitUntil(5_000) {
                runBlocking(Dispatchers.IO) {
                    app.journalRepository.getAllEntriesSnapshot().any { it.text == "Dear diary" }
                }
            }

            // Week mode shows the day preview card; tapping it returns to day mode
            // (the toggle label flips back to "Week view", its day-mode label).
            composeTestRule.onNode(hasText("Week view", substring = false)).performClick()
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Dear diary").fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.onNode(hasText("Dear diary", substring = false)).performClick()
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Week view").fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.onNodeWithText("Dear diary").assertIsDisplayed()
        } finally {
            runBlocking { app.journalRepository.deleteAllEntries() }
        }
    }

    @Test
    fun journalWeekSwipe_skipsEmptyWeeks() {
        val app = composeTestRule.activity.application as DreamlifeApplication
        val zone = java.time.ZoneId.systemDefault()
        val thisMonday = JournalDates.weekStart(java.time.LocalDate.now(zone))
        try {
            // One entry this week, one two weeks ago; the week between them is empty.
            val recent = thisMonday.plusDays(1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            val old = thisMonday.minusWeeks(2).plusDays(1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            runBlocking {
                app.journalRepository.upsertEntry(JournalEntry(text = "Recent entry", createdAt = recent))
                app.journalRepository.upsertEntry(JournalEntry(text = "Old entry", createdAt = old))
            }

            composeTestRule.onNodeWithText("Journaling").performClick()
            composeTestRule.onNode(hasText("Week view", substring = false)).performClick()
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Recent entry").fetchSemanticsNodes().isNotEmpty()
            }

            // Swiping left must land on the old entry's week, skipping the empty one.
            composeTestRule.onNodeWithTag(JOURNAL_WEEK_PAGER_TAG).performTouchInput { swipeLeft() }
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Old entry").fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.onNodeWithText("Recent entry").assertDoesNotExist()
        } finally {
            runBlocking { app.journalRepository.deleteAllEntries() }
        }
    }

    @Test
    fun journalDaySwipe_switchesDays() {
        val app = composeTestRule.activity.application as DreamlifeApplication
        val zone = java.time.ZoneId.systemDefault()
        try {
            val today = java.time.LocalDate.now(zone)
            val now = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            val yesterday = today.minusDays(1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            runBlocking {
                app.journalRepository.upsertEntry(JournalEntry(text = "Today entry", createdAt = now))
                app.journalRepository.upsertEntry(JournalEntry(text = "Yesterday entry", createdAt = yesterday))
            }

            composeTestRule.onNodeWithText("Journaling").performClick()
            // Day mode opens on today; swiping right moves back to yesterday.
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Today entry").fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.onNodeWithTag(JOURNAL_DAY_PAGER_TAG).performTouchInput { swipeRight() }
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Yesterday entry").fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.onNodeWithText("Today entry").assertDoesNotExist()
        } finally {
            runBlocking { app.journalRepository.deleteAllEntries() }
        }
    }

    @Test
    fun journalDaySwipe_emptyDayShowsEmptyState() {
        val app = composeTestRule.activity.application as DreamlifeApplication
        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.now(zone)
        try {
            runBlocking {
                app.journalRepository.upsertEntry(
                    JournalEntry(text = "Today entry", createdAt = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli())
                )
            }
            composeTestRule.onNodeWithText("Journaling").performClick()
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Today entry").fetchSemanticsNodes().isNotEmpty()
            }

            // Swipe right to yesterday: no entries there, so the continuous calendar
            // shows the empty-day state instead of refusing to move.
            composeTestRule.onNodeWithTag(JOURNAL_DAY_PAGER_TAG).performTouchInput { swipeRight() }
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("No entries on this day. Tap + to write one.")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.onNodeWithText("Today entry").assertDoesNotExist()

            // Swipe left back to today: the entry is there again.
            composeTestRule.onNodeWithTag(JOURNAL_DAY_PAGER_TAG).performTouchInput { swipeLeft() }
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Today entry").fetchSemanticsNodes().isNotEmpty()
            }
        } finally {
            runBlocking { app.journalRepository.deleteAllEntries() }
        }
    }

    @Test
    fun journalCalendar_opensDatePicker() {
        composeTestRule.onNodeWithText("Journaling").performClick()
        composeTestRule.onNodeWithContentDescription("Calendar").performClick()
        composeTestRule.onNode(hasText("OK", substring = false)).assertIsDisplayed()
        composeTestRule.onNode(hasText("OK", substring = false)).performClick()
        composeTestRule.onNode(hasText("OK", substring = false)).assertDoesNotExist()
    }

    @Test
    fun journalModeToggle_mapsCurrentPageToOtherMode() {
        val app = composeTestRule.activity.application as DreamlifeApplication
        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.now(zone)
        try {
            // Same weekday this week and last week: two different weeks, and the
            // old entry is exactly 7 day-pages away from today's page.
            val recent = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            val old = today.minusWeeks(1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            runBlocking {
                app.journalRepository.upsertEntry(JournalEntry(text = "Recent entry", createdAt = recent))
                app.journalRepository.upsertEntry(JournalEntry(text = "Old entry", createdAt = old))
            }

            composeTestRule.onNodeWithText("Journaling").performClick()
            // Day mode opens on today.
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Recent entry").fetchSemanticsNodes().isNotEmpty()
            }

            // DAY -> WEEK maps the displayed day (today) to its week.
            composeTestRule.onNode(hasText("Week view", substring = false)).performClick()
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Recent entry").fetchSemanticsNodes().isNotEmpty()
            }

            // Week mode still skips empty weeks: one swipe left lands on last week.
            composeTestRule.onNodeWithTag(JOURNAL_WEEK_PAGER_TAG).performTouchInput { swipeLeft() }
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Old entry").fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Recent entry").fetchSemanticsNodes().isEmpty()
            }

            // WEEK -> DAY must map the displayed week back to a day with entries in
            // THAT week (a non-zero jump of 7 day-pages), not reset to the newest
            // day — otherwise "Recent entry" (today) would be shown here.
            composeTestRule.onNode(hasText("Day view", substring = false)).performClick()
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Old entry").fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Recent entry").fetchSemanticsNodes().isEmpty()
            }
        } finally {
            runBlocking { app.journalRepository.deleteAllEntries() }
        }
    }

    @Test
    fun journalCreateEntry_onBrowsedDay_savesToThatDay() {
        val app = composeTestRule.activity.application as DreamlifeApplication
        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.now(zone)
        val browsedDay = today.minusDays(2)
        try {
            // Entries on the two days before today, so day mode (which opens on
            // today) reaches them with one swipe each.
            val old = today.minusDays(1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            val older = browsedDay.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            runBlocking {
                app.journalRepository.upsertEntry(JournalEntry(text = "Old entry", createdAt = old))
                app.journalRepository.upsertEntry(JournalEntry(text = "Older entry", createdAt = older))
            }

            composeTestRule.onNodeWithText("Journaling").performClick()
            // Browse back to the oldest day (swipe right = past).
            composeTestRule.onNodeWithTag(JOURNAL_DAY_PAGER_TAG).performTouchInput { swipeRight() }
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Old entry").fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.onNodeWithTag(JOURNAL_DAY_PAGER_TAG).performTouchInput { swipeRight() }
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Older entry").fetchSemanticsNodes().isNotEmpty()
            }

            // The FAB must write to the browsed day, not today.
            composeTestRule.onNodeWithContentDescription("New entry").performClick()
            composeTestRule.onNodeWithTag(JOURNAL_EDITOR_TAG).performTextInput("Brand new entry")
            composeTestRule.onNodeWithContentDescription("Back").performClick()

            // The editor closes only after the save lands; then both of the
            // browsed day's entries are visible — no jump back to today.
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithTag(JOURNAL_EDITOR_TAG).fetchSemanticsNodes().isEmpty()
            }
            composeTestRule.onNodeWithText("Brand new entry").assertIsDisplayed()
            composeTestRule.onNodeWithText("Older entry").assertIsDisplayed()
            // Persisted with a timestamp on the browsed day.
            composeTestRule.waitUntil(5_000) {
                runBlocking(Dispatchers.IO) {
                    app.journalRepository.getAllEntriesSnapshot().any {
                        it.text == "Brand new entry" && JournalDates.dayOf(it, zone) == browsedDay
                    }
                }
            }

            // Swipe forward to today: the new entry is not there.
            composeTestRule.onNodeWithTag(JOURNAL_DAY_PAGER_TAG).performTouchInput { swipeLeft() }
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Old entry").fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.onNodeWithTag(JOURNAL_DAY_PAGER_TAG).performTouchInput { swipeLeft() }
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("No entries on this day. Tap + to write one.")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeTestRule.onNodeWithText("Brand new entry").assertDoesNotExist()
        } finally {
            runBlocking { app.journalRepository.deleteAllEntries() }
        }
    }

    @Test
    fun journalEditEntry_tapCardAutosavesOnBack() {
        val app = composeTestRule.activity.application as DreamlifeApplication
        try {
            runBlocking {
                app.journalRepository.upsertEntry(JournalEntry(text = "Original text"))
            }
            composeTestRule.onNodeWithText("Journaling").performClick()
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Original text").fetchSemanticsNodes().isNotEmpty()
            }

            // Tap the card: the full-screen editor opens pre-filled.
            composeTestRule.onNodeWithText("Original text").performClick()
            composeTestRule.onNodeWithTag(JOURNAL_EDITOR_TAG).assertTextEquals("Original text")

            composeTestRule.onNodeWithTag(JOURNAL_EDITOR_TAG).performTextClearance()
            composeTestRule.onNodeWithTag(JOURNAL_EDITOR_TAG).performTextInput("Updated text")
            composeTestRule.onNodeWithContentDescription("Back").performClick()

            // The editor closes only after the save lands (lastSavedEntry collector),
            // so its disappearance proves the write completed and the day page is back.
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithTag(JOURNAL_EDITOR_TAG).fetchSemanticsNodes().isEmpty()
            }
            composeTestRule.onNodeWithText("Updated text").assertIsDisplayed()
            composeTestRule.waitUntil(5_000) {
                runBlocking(Dispatchers.IO) {
                    app.journalRepository.getAllEntriesSnapshot().any { it.text == "Updated text" }
                }
            }
        } finally {
            runBlocking { app.journalRepository.deleteAllEntries() }
        }
    }

    @Test
    fun journalEditEntry_unchangedBackKeepsSingleEntry() {
        val app = composeTestRule.activity.application as DreamlifeApplication
        try {
            runBlocking {
                app.journalRepository.upsertEntry(JournalEntry(text = "Stay as is"))
            }
            composeTestRule.onNodeWithText("Journaling").performClick()
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Stay as is").fetchSemanticsNodes().isNotEmpty()
            }

            // Open the editor and leave without changing anything: no new entry,
            // no overwrite, just back to the day page.
            composeTestRule.onNodeWithText("Stay as is").performClick()
            composeTestRule.onNodeWithTag(JOURNAL_EDITOR_TAG).assertTextEquals("Stay as is")
            composeTestRule.onNodeWithContentDescription("Back").performClick()

            composeTestRule.onNodeWithTag(JOURNAL_EDITOR_TAG).assertDoesNotExist()
            composeTestRule.onNodeWithText("Stay as is").assertIsDisplayed()
            assertEquals(1, runBlocking(Dispatchers.IO) { app.journalRepository.getAllEntriesSnapshot().size })
        } finally {
            runBlocking { app.journalRepository.deleteAllEntries() }
        }
    }

    @Test
    fun journalCreateEntry_blankBackCreatesNothing() {
        val app = composeTestRule.activity.application as DreamlifeApplication
        try {
            composeTestRule.onNodeWithText("Journaling").performClick()
            composeTestRule.onNodeWithContentDescription("New entry").performClick()
            // Whitespace-only text counts as blank: back abandons the new entry.
            composeTestRule.onNodeWithTag(JOURNAL_EDITOR_TAG).performTextInput("   ")
            composeTestRule.onNodeWithContentDescription("Back").performClick()

            composeTestRule.onNodeWithTag(JOURNAL_EDITOR_TAG).assertDoesNotExist()
            composeTestRule.onNodeWithText("No entries on this day. Tap + to write one.")
                .assertIsDisplayed()
            assertEquals(0, runBlocking(Dispatchers.IO) { app.journalRepository.getAllEntriesSnapshot().size })
        } finally {
            runBlocking { app.journalRepository.deleteAllEntries() }
        }
    }

    @Test
    fun journalDeleteEntry_confirmRemoves() {
        val app = composeTestRule.activity.application as DreamlifeApplication
        try {
            runBlocking {
                app.journalRepository.upsertEntry(JournalEntry(text = "Delete me"))
            }
            composeTestRule.onNodeWithText("Journaling").performClick()
            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Delete me").fetchSemanticsNodes().isNotEmpty()
            }

            composeTestRule.onNodeWithContentDescription("Delete entry").performClick()
            composeTestRule.onNodeWithText("Delete entry?").assertIsDisplayed()
            composeTestRule.onNode(hasText("Delete", substring = false)).performClick()

            composeTestRule.waitUntil(5_000) {
                composeTestRule.onAllNodesWithText("Delete me").fetchSemanticsNodes().isEmpty()
            }
            composeTestRule.waitUntil(5_000) {
                runBlocking(Dispatchers.IO) { app.journalRepository.getAllEntriesSnapshot().isEmpty() }
            }
        } finally {
            runBlocking { app.journalRepository.deleteAllEntries() }
        }
    }
}
