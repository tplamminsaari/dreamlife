package com.dreamlife.app.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreamlife.app.R
import com.dreamlife.app.local.entity.JournalEntry
import com.dreamlife.app.repository.JournalRepository
import com.dreamlife.app.ui.export.ExportImportController
import com.dreamlife.app.ui.export.ExportImportMenu
import com.dreamlife.app.ui.journaling.JournalDates
import com.dreamlife.app.ui.journaling.JournalError
import com.dreamlife.app.ui.journaling.JournalMode
import com.dreamlife.app.ui.journaling.JournalingViewModel
import com.dreamlife.app.ui.journaling.JournalingViewModelFactory
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

const val JOURNAL_DAY_PAGER_TAG = "journal_day_pager"
const val JOURNAL_WEEK_PAGER_TAG = "journal_week_pager"
const val JOURNAL_EDITOR_TAG = "journal_editor"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalingScreen(
    journalRepository: JournalRepository,
    exportImportController: ExportImportController?
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    // Keyed on the configuration so a locale/timezone change re-derives grouping.
    val zone = remember(configuration) { ZoneId.systemDefault() }
    val factory = remember(journalRepository) { JournalingViewModelFactory(journalRepository) }
    val viewModel: JournalingViewModel = viewModel(factory = factory)
    val entries by viewModel.entries.collectAsState()
    val mode by viewModel.mode.collectAsState()
    val error by viewModel.error.collectAsState()
    val loadFailed by viewModel.loadFailed.collectAsState()

    // Week pages are derived from entries: weeks without entries are not pages, so
    // swiping skips them naturally (CONCEPT: "goes to the previous/next week when
    // there is an entry"). Day pages are instead a continuous calendar (see
    // JournalDates): every day is a page and empty days show an empty state.
    val weekPages = remember(entries, zone) { JournalDates.weekPages(entries, zone) }

    // Absolute page↔day mapping: the initial page is today, and a page restored
    // after process death still shows the same calendar day.
    val dayPagerState = rememberPagerState(
        initialPage = JournalDates.pageForDay(LocalDate.now(zone)),
        pageCount = { JournalDates.dayPageCount() }
    )
    val weekPagerState = rememberPagerState(pageCount = { weekPages.size })
    // Scrolls are launched in this scope, NOT awaited inside the LaunchedEffects
    // below: the pending targets are keys of those effects, so clearing a target
    // re-runs the effect and would cancel an animation awaited inside it.
    val scope = rememberCoroutineScope()

    var pendingDayTarget by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var pendingWeekTarget by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var editorText by rememberSaveable { mutableStateOf("") }
    // Null = creating a new entry; non-null = editing the entry with this id.
    var editingEntryId by rememberSaveable { mutableStateOf<String?>(null) }
    // Text the edited entry had when the editor opened; detects unchanged edits.
    var editingOriginalText by rememberSaveable { mutableStateOf("") }
    // The day the editor writes to: the selected day for new entries in day mode
    // (today in week mode), or the edited entry's own day. Shown as the header.
    var editorDay by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var saveRequested by rememberSaveable { mutableStateOf(false) }
    // Entry id pending delete confirmation; null = no dialog showing.
    var pendingDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var calendarOpen by rememberSaveable { mutableStateOf(false) }
    // Material3 pickers report UTC-midnight millis; default the selection to today
    // so OK always has a target instead of silently doing nothing.
    val todayMillis = remember(zone) {
        LocalDate.now(zone).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = todayMillis)

    // Called from the savedEntry collector, which can resume after the user has
    // switched modes: read the mode from the ViewModel (not composed state) and
    // clear the other mode's target so no stale jump fires later. Never looks up
    // pages here — they may be stale and the Room emission may not have landed;
    // the pager branch resolves the target once pages contain it.
    fun jumpToEntry(entry: JournalEntry) {
        val day = JournalDates.dayOf(entry, zone)
        when (viewModel.mode.value) {
            JournalMode.DAY -> {
                pendingWeekTarget = null
                pendingDayTarget = day
            }
            JournalMode.WEEK -> {
                pendingDayTarget = null
                pendingWeekTarget = day
            }
        }
    }

    // The write runs in the ViewModel's scope (survives navigation); this collects
    // the result to close the editor and jump to the new entry's page. lastSavedEntry
    // is a StateFlow, so a save completing while nobody collects (configuration
    // change, tab switch) is still delivered on re-subscription; consumeSavedEntry
    // clears it so re-collection never re-fires an old jump. saveRequested is reset
    // on (re)subscription so a restored dialog can never be left wedged.
    LaunchedEffect(viewModel) {
        saveRequested = false
        viewModel.lastSavedEntry.collect { entry ->
            if (entry != null) {
                saveRequested = false
                editorOpen = false
                editorText = ""
                editingEntryId = null
                editingOriginalText = ""
                editorDay = null
                jumpToEntry(entry)
                viewModel.consumeSavedEntry()
            }
        }
    }

    LaunchedEffect(error) {
        when (error) {
            JournalError.SAVE_FAILED -> {
                Toast.makeText(context, context.getString(R.string.journal_save_failed), Toast.LENGTH_LONG).show()
                saveRequested = false
                viewModel.dismissError()
            }
            JournalError.DELETE_FAILED -> {
                Toast.makeText(context, context.getString(R.string.journal_delete_failed), Toast.LENGTH_LONG).show()
                viewModel.dismissError()
            }
            JournalError.LOAD_FAILED -> {
                Toast.makeText(context, context.getString(R.string.journal_load_failed), Toast.LENGTH_LONG).show()
                viewModel.dismissError()
            }
            null -> {}
        }
    }

    // Reopening the calendar resets the selection to today instead of showing a
    // stale previous pick.
    LaunchedEffect(calendarOpen) {
        if (calendarOpen) datePickerState.selectedDateMillis = todayMillis
    }

    fun jumpToDay(day: LocalDate) {
        // Every day is a valid page in day mode, so no entries-check is needed.
        viewModel.setMode(JournalMode.DAY)
        pendingWeekTarget = null
        pendingDayTarget = day
    }

    fun jumpToWeek(date: LocalDate) {
        if (JournalDates.indexOfWeek(weekPages, date) < 0) {
            Toast.makeText(context, context.getString(R.string.no_entries_week), Toast.LENGTH_SHORT).show()
        } else {
            viewModel.setMode(JournalMode.WEEK)
            pendingDayTarget = null
            pendingWeekTarget = date
        }
    }

    /**
     * Exits the full-screen editor, auto-saving when there is something to persist.
     * Changed non-blank text is saved through the ViewModel; the lastSavedEntry
     * collector then closes the editor and jumps to the entry's day. Blank or
     * unchanged text just closes: a blank new entry is abandoned, and a blanked
     * existing entry keeps its original text. A failed save keeps the editor open
     * via the SAVE_FAILED error path, so no draft is ever lost silently.
     */
    fun requestCloseEditor() {
        if (saveRequested) return
        val id = editingEntryId
        val trimmed = editorText.trim()
        if (trimmed.isEmpty() || (id != null && trimmed == editingOriginalText)) {
            editorOpen = false
            editorText = ""
            editingEntryId = null
            editingOriginalText = ""
            editorDay = null
        } else {
            saveRequested = true
            if (id == null) {
                // New entries are dated to the day the editor was opened for (the
                // selected day in day mode, today in week mode), not necessarily
                // today — see JournalDates.createdAtForDay.
                val day = editorDay ?: LocalDate.now(zone)
                viewModel.saveEntry(editorText, JournalDates.createdAtForDay(day, zone))
            } else {
                viewModel.updateEntry(id, editorText)
            }
        }
    }

    Scaffold(
        topBar = {
            if (editorOpen) {
                // Editor chrome: the back arrow auto-saves (see requestCloseEditor);
                // the indicator shows while the write is in flight.
                TopAppBar(
                    title = {
                        Text(stringResource(if (editingEntryId == null) R.string.new_entry else R.string.edit_entry))
                    },
                    navigationIcon = {
                        IconButton(onClick = { requestCloseEditor() }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.back)
                            )
                        }
                    },
                    actions = {
                        if (saveRequested) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    }
                )
            } else TopAppBar(
                title = { Text(stringResource(R.string.nav_journaling)) },
                actions = {
                    // Label shows the mode a tap switches TO; the toggle also maps the
                    // currently displayed page to the other mode (same content, other
                    // zoom level) instead of resetting to the newest page.
                    TextButton(onClick = {
                        if (mode == JournalMode.DAY) {
                            val currentDay = JournalDates.dayForPage(dayPagerState.currentPage)
                            if (JournalDates.indexOfWeek(weekPages, currentDay) < 0) {
                                // Week mode only has pages for weeks with entries.
                                Toast.makeText(context, context.getString(R.string.no_entries_week), Toast.LENGTH_SHORT).show()
                            } else {
                                viewModel.setMode(JournalMode.WEEK)
                                pendingDayTarget = null
                                pendingWeekTarget = currentDay
                            }
                        } else {
                            val currentWeek = weekPages.getOrNull(weekPagerState.currentPage)
                            viewModel.setMode(JournalMode.DAY)
                            pendingWeekTarget = null
                            val day = currentWeek?.let { week ->
                                JournalDates.daysOfWeek(week).lastOrNull { d ->
                                    JournalDates.entriesForDay(entries, d, zone).isNotEmpty()
                                }
                            }
                            if (day != null) pendingDayTarget = day
                        }
                    }) {
                        Text(stringResource(if (mode == JournalMode.DAY) R.string.mode_week_view else R.string.mode_day_view))
                    }
                    IconButton(onClick = { calendarOpen = true }) {
                        Icon(Icons.Filled.DateRange, contentDescription = stringResource(R.string.calendar))
                    }
                    ExportImportMenu(exportImportController)
                }
            )
        },
        floatingActionButton = {
            if (!editorOpen) {
                FloatingActionButton(onClick = {
                    editorText = ""
                    editingEntryId = null
                    editingOriginalText = ""
                    // Day mode writes to the day currently on screen; week mode has
                    // no single selected day, so new entries there are dated today.
                    editorDay = if (mode == JournalMode.DAY) {
                        JournalDates.dayForPage(dayPagerState.currentPage)
                    } else {
                        LocalDate.now(zone)
                    }
                    saveRequested = false
                    editorOpen = true
                }) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.new_entry))
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (editorOpen) {
                JournalEditor(
                    day = editorDay ?: LocalDate.now(zone),
                    text = editorText,
                    onTextChange = { editorText = it }
                )
            } else when {
                loadFailed -> Text(
                    // A load failure must not masquerade as an empty journal.
                    text = stringResource(R.string.journal_load_failed),
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                // Day mode always shows the pager (empty days have their own empty
                // state); week mode has no pages at all when there are no entries.
                mode == JournalMode.WEEK && weekPages.isEmpty() -> Text(
                    text = stringResource(R.string.empty_journal),
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                else -> when (mode) {
                JournalMode.DAY -> {
                    // Every day is a valid target, so the lookup never depends on the
                    // entries emission. The target is cleared BEFORE scrolling: a
                    // cancelled animation must not re-fire later. Short distances
                    // animate; far jumps (calendar, save from a distant day) scroll
                    // instantly instead of animating through thousands of pages.
                    LaunchedEffect(pendingDayTarget) {
                        val target = pendingDayTarget ?: return@LaunchedEffect
                        pendingDayTarget = null
                        val index = JournalDates.pageForDay(target)
                        val distance = kotlin.math.abs(index - dayPagerState.currentPage)
                        scope.launch {
                            if (distance <= 2) dayPagerState.animateScrollToPage(index)
                            else dayPagerState.scrollToPage(index)
                        }
                    }
                    HorizontalPager(
                        state = dayPagerState,
                        modifier = Modifier.fillMaxSize().testTag(JOURNAL_DAY_PAGER_TAG)
                    ) { page ->
                        val day = JournalDates.dayForPage(page)
                        DayPage(
                            day = day,
                            dayEntries = JournalDates.entriesForDay(entries, day, zone),
                            zone = zone,
                            onEntryClick = { entry ->
                                editingEntryId = entry.id
                                editorText = entry.text
                                editingOriginalText = entry.text
                                editorDay = JournalDates.dayOf(entry, zone)
                                saveRequested = false
                                editorOpen = true
                            },
                            onEntryDelete = { entry -> pendingDeleteId = entry.id }
                        )
                    }
                }
                JournalMode.WEEK -> {
                    LaunchedEffect(pendingWeekTarget, weekPages) {
                        val target = pendingWeekTarget ?: return@LaunchedEffect
                        val index = JournalDates.indexOfWeek(weekPages, target)
                        if (index >= 0) {
                            pendingWeekTarget = null
                            scope.launch { weekPagerState.animateScrollToPage(index) }
                        }
                    }
                    HorizontalPager(
                        state = weekPagerState,
                        key = { index -> weekPages.getOrNull(index) ?: index },
                        modifier = Modifier.fillMaxSize().testTag(JOURNAL_WEEK_PAGER_TAG)
                    ) { page ->
                        val weekStart = weekPages.getOrNull(page) ?: return@HorizontalPager
                        WeekPage(
                            weekStart = weekStart,
                            weekEntries = JournalDates.entriesForWeek(entries, weekStart, zone),
                            zone = zone,
                            onDayTap = { day -> jumpToDay(day) }
                        )
                    }
                }
            }
        }
    }
    }

    // System back exits the editor the same way the top-bar arrow does.
    BackHandler(enabled = editorOpen) { requestCloseEditor() }

    if (pendingDeleteId != null) {
        val deleteId = pendingDeleteId
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text(stringResource(R.string.delete_entry_title)) },
            text = { Text(stringResource(R.string.delete_entry_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingDeleteId = null
                    if (deleteId != null) viewModel.deleteEntry(deleteId)
                }) {
                    Text(stringResource(R.string.delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (calendarOpen) {
        DatePickerDialog(
            onDismissRequest = { calendarOpen = false },
            confirmButton = {
                TextButton(
                    enabled = datePickerState.selectedDateMillis != null,
                    onClick = {
                        calendarOpen = false
                        // Material3 date pickers report UTC-midnight millis.
                        datePickerState.selectedDateMillis?.let { millis ->
                            val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            when (mode) {
                                JournalMode.DAY -> jumpToDay(date)
                                JournalMode.WEEK -> jumpToWeek(date)
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { calendarOpen = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

/**
 * Full-screen editor for new and existing entries. It replaces the pager content
 * rather than opening a dialog; the top bar swaps to a back arrow that auto-saves
 * on exit (see requestCloseEditor). The field grows with its text and the whole
 * page scrolls, so long entries need no nested scrolling; imePadding keeps the
 * text above the keyboard.
 */
@Composable
private fun JournalEditor(day: LocalDate, text: String, onTextChange: (String) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val headerFormat = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)
    }
    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            text = day.format(headerFormat),
            style = MaterialTheme.typography.headlineSmall
        )
        Spacer(Modifier.height(12.dp))
        BasicTextField(
            value = text,
            onValueChange = onTextChange,
            // Compose defaults to no capitalization hint (unlike native EditText);
            // Sentences lets the IME capitalize the first letter at the start of
            // text and after sentence-ending punctuation. This is a keyboard hint,
            // not app-side rewriting — existing text is never modified.
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = MaterialTheme.colorScheme.onSurface
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 240.dp)
                .testTag(JOURNAL_EDITOR_TAG),
            decorationBox = { inner ->
                Box {
                    if (text.isEmpty()) {
                        Text(
                            text = stringResource(R.string.editor_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    inner()
                }
            }
        )
    }
}

/** Day mode page: one day's entries as full-text cards, vertically scrollable. */
@Composable
private fun DayPage(
    day: LocalDate,
    dayEntries: List<JournalEntry>,
    zone: ZoneId,
    onEntryClick: (JournalEntry) -> Unit,
    onEntryDelete: (JournalEntry) -> Unit
) {
    val locale = LocalConfiguration.current.locales[0]
    val headerFormat = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale)
    }
    val timeFormat = remember(locale) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            text = day.format(headerFormat),
            style = MaterialTheme.typography.headlineSmall
        )
        Spacer(Modifier.height(12.dp))
        if (dayEntries.isEmpty()) {
            Text(
                text = stringResource(R.string.empty_day),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        dayEntries.forEach { entry ->
            Card(
                onClick = { onEntryClick(entry) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = JournalDates.timeOf(entry, zone).format(timeFormat),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        IconButton(onClick = { onEntryDelete(entry) }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.delete_entry)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(text = entry.text, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

/** Week mode page: the week's days that have entries as zoomed-out preview cards. */
@Composable
private fun WeekPage(
    weekStart: LocalDate,
    weekEntries: List<JournalEntry>,
    zone: ZoneId,
    onDayTap: (LocalDate) -> Unit
) {
    val locale = LocalConfiguration.current.locales[0]
    val weekLabelFormat = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    }
    val dayCardFormat = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale)
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(
            text = stringResource(R.string.week_of, weekStart.format(weekLabelFormat)),
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(12.dp))
        val daysWithEntries = JournalDates.daysOfWeek(weekStart).filter { day ->
            JournalDates.entriesForDay(weekEntries, day, zone).isNotEmpty()
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(daysWithEntries) { day ->
                val dayEntries = JournalDates.entriesForDay(weekEntries, day, zone)
                Card(
                    onClick = { onDayTap(day) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            text = day.format(dayCardFormat),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = dayEntries.first().text,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (dayEntries.size > 1) {
                            Text(
                                text = pluralStringResource(
                                    R.plurals.more_entries,
                                    dayEntries.size - 1,
                                    dayEntries.size - 1
                                ),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
    }
}
