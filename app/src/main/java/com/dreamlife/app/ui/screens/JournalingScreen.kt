package com.dreamlife.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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

private val dayHeaderFormat: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
private val dayCardFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d")
private val weekLabelFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d")
private val timeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalingScreen(
    journalRepository: JournalRepository,
    exportImportController: ExportImportController?
) {
    val context = LocalContext.current
    val zone = remember { ZoneId.systemDefault() }
    val factory = remember(journalRepository) { JournalingViewModelFactory(journalRepository) }
    val viewModel: JournalingViewModel = viewModel(factory = factory)
    val entries by viewModel.entries.collectAsState()
    val mode by viewModel.mode.collectAsState()
    val error by viewModel.error.collectAsState()

    // Pages are derived from entries: days/weeks without entries are not pages, so
    // swiping skips them naturally (CONCEPT: "goes to the previous/next week when
    // there is an entry").
    val dayPages = remember(entries, zone) { JournalDates.dayPages(entries, zone) }
    val weekPages = remember(entries, zone) { JournalDates.weekPages(entries, zone) }

    val scope = rememberCoroutineScope()
    val dayPagerState = rememberPagerState(pageCount = { dayPages.size })
    val weekPagerState = rememberPagerState(pageCount = { weekPages.size })

    var pendingDayTarget by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var pendingWeekTarget by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var editorText by rememberSaveable { mutableStateOf("") }
    var calendarOpen by rememberSaveable { mutableStateOf(false) }
    val datePickerState = rememberDatePickerState()

    LaunchedEffect(error) {
        if (error == JournalError.SAVE_FAILED) {
            Toast.makeText(context, context.getString(R.string.journal_save_failed), Toast.LENGTH_LONG).show()
            viewModel.dismissError()
        }
    }

    fun jumpToDay(day: LocalDate) {
        if (JournalDates.indexOfDay(dayPages, day) < 0) {
            Toast.makeText(context, context.getString(R.string.no_entries_day), Toast.LENGTH_SHORT).show()
        } else {
            viewModel.setMode(JournalMode.DAY)
            pendingDayTarget = day
        }
    }

    fun jumpToWeek(date: LocalDate) {
        if (JournalDates.indexOfWeek(weekPages, date) < 0) {
            Toast.makeText(context, context.getString(R.string.no_entries_week), Toast.LENGTH_SHORT).show()
        } else {
            viewModel.setMode(JournalMode.WEEK)
            pendingWeekTarget = date
        }
    }

    // Called from the editor's save coroutine, which can outlive the composition it
    // started in: never look up pages here (they may be stale and the Room emission
    // may not have landed). Set a target instead; the pager branch resolves it once
    // the pages actually contain the new entry's day/week.
    fun jumpToEntry(entry: JournalEntry) {
        val day = JournalDates.dayOf(entry, zone)
        when (mode) {
            JournalMode.DAY -> pendingDayTarget = day
            JournalMode.WEEK -> pendingWeekTarget = day
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_journaling)) },
                actions = {
                    // Label shows the mode a tap switches TO.
                    TextButton(onClick = {
                        viewModel.setMode(if (mode == JournalMode.DAY) JournalMode.WEEK else JournalMode.DAY)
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
            FloatingActionButton(onClick = {
                editorText = ""
                editorOpen = true
            }) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.new_entry))
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (entries.isEmpty()) {
                Text(
                    text = stringResource(R.string.empty_journal),
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
            } else when (mode) {
                JournalMode.DAY -> {
                    // Resolves the pending target once the pages contain it; re-runs
                    // when dayPages changes, so a just-saved entry's page is found
                    // as soon as its Room emission lands.
                    LaunchedEffect(pendingDayTarget, dayPages) {
                        val target = pendingDayTarget ?: return@LaunchedEffect
                        val index = JournalDates.indexOfDay(dayPages, target)
                        if (index >= 0) {
                            dayPagerState.animateScrollToPage(index)
                            pendingDayTarget = null
                        }
                    }
                    HorizontalPager(
                        state = dayPagerState,
                        modifier = Modifier.fillMaxSize().testTag(JOURNAL_DAY_PAGER_TAG)
                    ) { page ->
                        val day = dayPages[page]
                        DayPage(
                            day = day,
                            dayEntries = JournalDates.entriesForDay(entries, day, zone),
                            zone = zone
                        )
                    }
                }
                JournalMode.WEEK -> {
                    LaunchedEffect(pendingWeekTarget, weekPages) {
                        val target = pendingWeekTarget ?: return@LaunchedEffect
                        val index = JournalDates.indexOfWeek(weekPages, target)
                        if (index >= 0) {
                            weekPagerState.animateScrollToPage(index)
                            pendingWeekTarget = null
                        }
                    }
                    HorizontalPager(
                        state = weekPagerState,
                        modifier = Modifier.fillMaxSize().testTag(JOURNAL_WEEK_PAGER_TAG)
                    ) { page ->
                        val weekStart = weekPages[page]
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

    if (editorOpen) {
        AlertDialog(
            onDismissRequest = { editorOpen = false },
            title = { Text(stringResource(R.string.new_entry)) },
            text = {
                OutlinedTextField(
                    value = editorText,
                    onValueChange = { editorText = it },
                    minLines = 3,
                    maxLines = 6
                )
            },
            confirmButton = {
                TextButton(
                    enabled = editorText.isNotBlank(),
                    onClick = {
                        editorOpen = false
                        val text = editorText.trim()
                        scope.launch {
                            val entry = viewModel.addEntry(text)
                            if (entry != null) jumpToEntry(entry)
                        }
                    }
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { editorOpen = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (calendarOpen) {
        DatePickerDialog(
            onDismissRequest = { calendarOpen = false },
            confirmButton = {
                TextButton(onClick = {
                    calendarOpen = false
                    // Material3 date pickers report UTC-midnight millis.
                    datePickerState.selectedDateMillis?.let { millis ->
                        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        when (mode) {
                            JournalMode.DAY -> jumpToDay(date)
                            JournalMode.WEEK -> jumpToWeek(date)
                        }
                    }
                }) {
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

/** Day mode page: one day's entries as full-text cards, vertically scrollable. */
@Composable
private fun DayPage(day: LocalDate, dayEntries: List<JournalEntry>, zone: ZoneId) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Text(
            text = day.format(dayHeaderFormat),
            style = MaterialTheme.typography.headlineSmall
        )
        Spacer(Modifier.height(12.dp))
        dayEntries.forEach { entry ->
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        text = JournalDates.timeOf(entry, zone).format(timeFormat),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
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
                                text = stringResource(R.string.more_entries, dayEntries.size - 1),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
    }
}
