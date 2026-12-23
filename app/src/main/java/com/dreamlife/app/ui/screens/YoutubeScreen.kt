package com.dreamlife.app.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dreamlife.app.R
import com.dreamlife.app.local.entity.CachedVideo
import com.dreamlife.app.local.entity.YoutubeChannel
import com.dreamlife.app.remote.ChannelResolver
import com.dreamlife.app.repository.ChannelsRepository
import com.dreamlife.app.ui.export.ExportImportController
import com.dreamlife.app.ui.export.ExportImportMenu
import com.dreamlife.app.ui.youtube.YouTubeError
import com.dreamlife.app.ui.youtube.YouTubeViewModel
import com.dreamlife.app.ui.youtube.YouTubeViewModelFactory
import com.dreamlife.app.work.FeedRefreshScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YoutubeScreen(
    channelsRepository: ChannelsRepository,
    channelResolver: ChannelResolver,
    exportImportController: ExportImportController?
) {
    val context = LocalContext.current
    val zone = remember { ZoneId.systemDefault() }
    val scope = rememberCoroutineScope()
    val factory = remember(channelsRepository, channelResolver) {
        YouTubeViewModelFactory(channelsRepository, channelResolver)
    }
    val viewModel: YouTubeViewModel = viewModel(factory = factory)
    val channels by viewModel.channels.collectAsState()
    val videos by viewModel.videos.collectAsState()
    val channelsLoaded by viewModel.channelsLoaded.collectAsState()
    val error by viewModel.error.collectAsState()
    val loadFailed by viewModel.loadFailed.collectAsState()
    val addInFlight by viewModel.addInFlight.collectAsState()

    var addDialogOpen by rememberSaveable { mutableStateOf(false) }
    var channelInput by rememberSaveable { mutableStateOf("") }

    val channelsById = remember(channels) { channels.associateBy { it.channelId } }

    // WorkManager.getInstance() does disk I/O on first use; enqueue off the main
    // thread with the application context (not the Activity).
    fun requestRefresh() {
        scope.launch {
            withContext(Dispatchers.IO) {
                FeedRefreshScheduler.enqueueNow(context.applicationContext)
            }
        }
    }

    // The add runs in the ViewModel's scope (survives navigation); this collects the
    // result to close the dialog and trigger an immediate feed refresh. On failure
    // the dialog stays open with the input intact (error toast below).
    LaunchedEffect(viewModel) {
        viewModel.lastAddedChannel.collect { channel ->
            if (channel != null) {
                addDialogOpen = false
                channelInput = ""
                requestRefresh()
                viewModel.consumeAddedChannel()
            }
        }
    }

    LaunchedEffect(error) {
        when (error) {
            YouTubeError.ADD_FAILED -> {
                Toast.makeText(context, context.getString(R.string.youtube_add_failed), Toast.LENGTH_LONG).show()
                viewModel.dismissError()
            }
            YouTubeError.LOAD_FAILED -> {
                Toast.makeText(context, context.getString(R.string.youtube_load_failed), Toast.LENGTH_LONG).show()
                viewModel.dismissError()
            }
            null -> {}
        }
    }

    fun openVideo(video: CachedVideo) {
        // Built with Uri.Builder so an imported row with an unusual videoId cannot
        // break out of the query parameter.
        val uri = Uri.Builder()
            .scheme("https")
            .authority("www.youtube.com")
            .path("watch")
            .appendQueryParameter("v", video.videoId)
            .build()
        val intent = Intent(Intent.ACTION_VIEW, uri)
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, context.getString(R.string.no_app_to_open_video), Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_youtube)) },
                actions = {
                    IconButton(onClick = {
                        requestRefresh()
                        Toast.makeText(context, context.getString(R.string.refresh_started), Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh_videos))
                    }
                    IconButton(onClick = {
                        channelInput = ""
                        addDialogOpen = true
                    }) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.add_channel))
                    }
                    ExportImportMenu(exportImportController)
                }
            )
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                loadFailed -> Text(
                    text = stringResource(R.string.youtube_load_failed),
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                !channelsLoaded -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                channels.isEmpty() -> Text(
                    text = stringResource(R.string.empty_channels),
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                else -> Column(Modifier.fillMaxSize()) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(channels, key = { it.id }) { channel ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = channel.title,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (videos.isEmpty()) {
                        Text(
                            text = stringResource(R.string.no_recent_videos),
                            modifier = Modifier.padding(32.dp).align(Alignment.CenterHorizontally),
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center
                        )
                    } else {
                        VideoList(
                            videos = videos,
                            channelsById = channelsById,
                            zone = zone,
                            onVideoClick = ::openVideo
                        )
                    }
                }
            }
        }
    }

    if (addDialogOpen) {
        AlertDialog(
            onDismissRequest = { if (!addInFlight) addDialogOpen = false },
            title = { Text(stringResource(R.string.add_channel)) },
            text = {
                OutlinedTextField(
                    value = channelInput,
                    onValueChange = { channelInput = it },
                    label = { Text(stringResource(R.string.channel_url_or_id)) },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    enabled = channelInput.isNotBlank() && !addInFlight,
                    onClick = { viewModel.addChannel(channelInput) }
                ) {
                    Text(stringResource(R.string.add))
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !addInFlight,
                    onClick = { addDialogOpen = false }
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun VideoList(
    videos: List<CachedVideo>,
    channelsById: Map<String, YoutubeChannel>,
    zone: ZoneId,
    onVideoClick: (CachedVideo) -> Unit
) {
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(videos, key = { it.id }) { video ->
            Card(
                onClick = { onVideoClick(video) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Row {
                        Text(
                            text = channelsById[video.channelId]?.title ?: video.channelId,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = Instant.ofEpochMilli(video.publishedAt).atZone(zone).toLocalDate()
                                .format(dateFormat),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}
