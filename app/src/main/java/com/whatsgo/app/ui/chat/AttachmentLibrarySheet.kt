package com.whatsgo.app.ui.chat

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.whatsgo.app.R
import com.whatsgo.app.ui.components.AppBottomSheet
import com.whatsgo.app.ui.theme.GroupedItem
import kotlinx.coroutines.CancellationException

@Composable
internal fun AttachmentLibrarySheet(
    library: AttachmentLibrary,
    onDismiss: () -> Unit,
    onOpenSystemPicker: () -> Unit,
    onConfirm: (List<Uri>) -> Unit,
    kinds: Set<LibraryMediaKind>? = null,
    selectionLimit: Int = GALLERY_SELECTION_LIMIT
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val audioPlayer = if (library == AttachmentLibrary.AUDIO) rememberAttachmentPlayer() else null
    var playingUri by remember { mutableStateOf<Uri?>(null) }
    val playing = if (audioPlayer == null) false else attachmentPlaying(audioPlayer)
    val permissions = remember(library) { library.permissions() }
    var access by remember(library) { mutableStateOf(library.access(context)) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var result by remember(library) { mutableStateOf<Result<List<LibraryMedia>>?>(null) }
    var requested by rememberSaveable(library) { mutableStateOf(false) }
    var requesting by rememberSaveable(library) { mutableStateOf(false) }
    var previewUri by rememberSaveable(library) { mutableStateOf<String?>(null) }
    var selected by rememberSaveable(library) { mutableStateOf<List<String>>(emptyList()) }
    var query by rememberSaveable(library) { mutableStateOf("") }

    fun refresh() {
        access = library.access(context)
        result = null
        refreshKey++
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        requesting = false
        refresh()
    }
    fun requestAccess() {
        requested = true
        requesting = true
        launcher.launch(permissions)
    }
    fun openSettings() {
        val appUri = Uri.fromParts("package", context.packageName, null)
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri))
    }

    LaunchedEffect(library) {
        if (!access.granted && !requested) requestAccess()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh() }
    LaunchedEffect(access, refreshKey) {
        if (!access.granted) {
            selected = emptyList()
            return@LaunchedEffect
        }
        try {
            val entries = readAttachmentLibrary(context, access)
            if (selected.isNotEmpty()) {
                val available = entries.mapTo(HashSet()) { it.uri.toString() }
                selected = selected.filter { it in available }
            }
            result = Result.success(entries)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RuntimeException) {
            val currentAccess = library.access(context)
            if (access != currentAccess) refresh() else result = Result.failure(e)
        }
    }

    val entries = result?.getOrNull().orEmpty().filter { kinds == null || it.kind in kinds }
    val shown = if (library != AttachmentLibrary.AUDIO || query.isBlank()) entries
    else entries.filter { it.name.contains(query.trim(), ignoreCase = true) }
    AppBottomSheet(onDismiss = onDismiss) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.85f).imePadding().padding(horizontal = 16.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(library.title),
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLarge
                    )
                    if (selected.isNotEmpty()) Text(
                        stringResource(R.string.attachment_selected_count, selected.size, selectionLimit),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                IconButton(onClick = onOpenSystemPicker, enabled = !requesting) {
                    Icon(Icons.Filled.FolderOpen, stringResource(library.systemPickerLabel))
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, stringResource(R.string.ui_close))
                }
            }

            if (access.limited) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Row(
                        Modifier.padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            stringResource(R.string.attachment_limited_access),
                            Modifier.weight(1f).padding(vertical = 12.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        val manage = stringResource(R.string.attachment_manage_access)
                        TextButton(
                            onClick = { if (access.canReselect) requestAccess() else openSettings() },
                            enabled = !requesting,
                            modifier = Modifier.semantics { contentDescription = manage }
                        ) { Text(stringResource(R.string.attachment_manage)) }
                    }
                }
            }

            if (library == AttachmentLibrary.AUDIO && access.granted && entries.isNotEmpty()) {
                AudioSearchField(query, { query = it }, Modifier.fillMaxWidth().padding(vertical = 8.dp))
            } else {
                Spacer(Modifier.height(8.dp))
            }

            val body = Modifier.weight(1f).fillMaxWidth()
            when {
                requesting || (!access.granted && !requested) || (access.granted && result == null) -> {
                    Box(body, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
                !access.granted -> {
                    val canRequestAgain = activity != null && permissions.any {
                        ActivityCompat.shouldShowRequestPermissionRationale(activity, it)
                    }
                    LibraryMessage(
                        library.permissionMessage, body,
                        actionLabel = if (canRequestAgain) R.string.attachment_allow_access else R.string.attachment_open_settings,
                        onAction = { if (canRequestAgain) requestAccess() else openSettings() },
                        pickerLabel = library.systemPickerLabel, onPicker = onOpenSystemPicker
                    )
                }
                result?.isFailure == true -> LibraryMessage(
                    R.string.attachment_library_error, body,
                    actionLabel = R.string.ui_retry, onAction = ::refresh,
                    pickerLabel = library.systemPickerLabel, onPicker = onOpenSystemPicker
                )
                entries.isEmpty() -> LibraryMessage(
                    library.emptyMessage, body,
                    pickerLabel = library.systemPickerLabel, onPicker = onOpenSystemPicker
                )
                shown.isEmpty() -> LibraryMessage(R.string.attachment_no_audio_match, body)
                library == AttachmentLibrary.GALLERY -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(104.dp),
                    modifier = body,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(shown, key = { _, item -> item.uri.toString() }) { index, item ->
                        val id = item.uri.toString()
                        val checked = id in selected
                        GalleryThumbnail(
                            uri = item.uri,
                            index = index,
                            checked = checked,
                            order = selected.indexOf(id).takeIf { it >= 0 }?.plus(1),
                            name = item.name,
                            knownIsVideo = item.kind == LibraryMediaKind.VIDEO,
                            durationMillis = item.durationMillis,
                            enabled = checked || selected.size < selectionLimit,
                            onPreview = { previewUri = id },
                            onCheckedChange = { select ->
                                if (select && selected.size < selectionLimit && id !in selected) {
                                    selected = selected + id
                                } else if (!select) {
                                    selected = selected - id
                                }
                            }
                        )
                    }
                }
                else -> LazyColumn(body, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    itemsIndexed(shown, key = { _, item -> item.uri.toString() }) { index, audio ->
                        val current = playingUri == audio.uri
                        GroupedItem(
                            index = index, count = shown.size,
                            color = if (current) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer,
                            onClick = { onConfirm(listOf(audio.uri)) }
                        ) {
                            AudioLibraryRow(audio, playing && current) {
                                val player = checkNotNull(audioPlayer)
                                if (current) player.togglePreview()
                                else {
                                    playingUri = audio.uri
                                    player.preview(audio.uri, true)
                                }
                            }
                        }
                    }
                }
            }

            if (library == AttachmentLibrary.GALLERY && selected.isNotEmpty() && !requesting) {
                if (selected.size == selectionLimit) {
                    Text(
                        stringResource(R.string.attachment_gallery_limit, selectionLimit),
                        Modifier.padding(top = 8.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Button(
                    onClick = { onConfirm(selected.map(Uri::parse)) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 56.dp)
                ) {
                    Text(
                        stringResource(R.string.attachment_review_selection, selected.size)
                    )
                }
            }
            if (audioPlayer != null && playingUri != null && access.granted && !requesting) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        val name = entries.firstOrNull { it.uri == playingUri }?.name.orEmpty()
                        Text(
                            name.ifBlank { stringResource(R.string.ui_audio_file) },
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        AttachmentPlaybackControls(audioPlayer, Modifier.fillMaxWidth())
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    previewUri?.let { uri ->
        AttachmentVisualPreview(
            uri = uri,
            selected = uri in selected,
            canSelect = selected.size < selectionLimit,
            onDismiss = { previewUri = null },
            onSelectionChange = {
                selected = if (uri in selected) selected - uri else selected + uri
                previewUri = null
            }
        )
    }
}

@Composable
private fun AudioSearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.attachment_search_audio)
    TextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier,
        singleLine = true,
        placeholder = { Text(label) },
        leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = if (query.isEmpty()) null else {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Filled.Close, stringResource(R.string.ui_clear_search))
                }
            }
        },
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
        )
    )
}

/** A centred explanation with the next steps: the main action, and the system picker as a way around it. */
@Composable
private fun LibraryMessage(
    message: Int,
    modifier: Modifier,
    actionLabel: Int? = null,
    onAction: () -> Unit = {},
    pickerLabel: Int? = null,
    onPicker: () -> Unit = {}
) {
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(stringResource(message), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        if (actionLabel != null) {
            Button(onClick = onAction) { Text(stringResource(actionLabel)) }
        }
        if (pickerLabel != null) {
            TextButton(onClick = onPicker) { Text(stringResource(pickerLabel)) }
        }
    }
}

@Composable
private fun AudioLibraryRow(audio: LibraryMedia, playing: Boolean, onPlay: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AttachmentPlayButton(playing, audio.name, onPlay)
        Column(Modifier.weight(1f)) {
            Text(
                audio.name.ifBlank { stringResource(R.string.ui_audio_file) },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val details = listOfNotNull(
                (audio.durationMillis / 1000).takeIf { it > 0 }?.let(DateUtils::formatElapsedTime),
                audioFormatLabel(audio.name, null)
            ).joinToString(" · ")
            if (details.isNotEmpty()) {
                Text(
                    details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        // The row itself picks the file; the arrow says so.
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
