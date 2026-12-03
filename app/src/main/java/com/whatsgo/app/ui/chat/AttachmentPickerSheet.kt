package com.whatsgo.app.ui.chat

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.text.format.DateUtils
import android.util.LruCache
import android.util.Size
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.whatsgo.app.R
import com.whatsgo.app.ui.components.AppBottomSheet
import com.whatsgo.app.ui.theme.Corner
import com.whatsgo.app.ui.theme.spatialNoBounce
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val GALLERY_SELECTION_LIMIT = 10

@Composable
internal fun GallerySelectionSheet(
    items: List<String>,
    onDismiss: () -> Unit,
    onSend: (List<Uri>) -> Unit
) {
    var previewUri by rememberSaveable(items) { mutableStateOf<String?>(null) }
    var excluded by rememberSaveable(items) { mutableStateOf(arrayListOf<String>()) }
    val included = items.filterNot { it in excluded }
    val count = included.size
    AppBottomSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.72f).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.attachment_review_gallery),
                    Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, stringResource(R.string.ui_close))
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(96.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(items, key = { _, item -> item }) { index, item ->
                    GalleryThumbnail(
                        uri = remember(item) { Uri.parse(item) },
                        index = index,
                        checked = item !in excluded,
                        order = included.indexOf(item).takeIf { it >= 0 }?.plus(1),
                        onPreview = { previewUri = item },
                        onCheckedChange = { checked ->
                            excluded = if (checked) ArrayList(excluded - item) else ArrayList(excluded + item)
                        }
                    )
                }
            }
            Button(
                enabled = count > 0,
                onClick = { onSend(included.map(Uri::parse)) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).heightIn(min = 56.dp)
            ) {
                Text(
                    stringResource(R.string.attachment_review_selection, count)
                )
            }
        }
    }
    previewUri?.let { uri ->
        AttachmentVisualPreview(
            uri = uri,
            selected = uri !in excluded,
            canSelect = true,
            onDismiss = { previewUri = null },
            onSelectionChange = {
                excluded = if (uri in excluded) ArrayList(excluded - uri) else ArrayList(excluded + uri)
                previewUri = null
            }
        )
    }
}

@Composable
internal fun GalleryThumbnail(
    uri: Uri,
    index: Int,
    checked: Boolean,
    /** Position among the selected items, starting at 1; sending follows this order. */
    order: Int?,
    name: String = "",
    knownIsVideo: Boolean? = null,
    durationMillis: Long = 0L,
    enabled: Boolean = true,
    onPreview: () -> Unit,
    onCheckedChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val isVideo by produceState(knownIsVideo, uri, knownIsVideo) {
        value = knownIsVideo ?: withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.getType(uri)?.startsWith("video/") == true }
                .getOrDefault(false)
        }
    }
    val kind = stringResource(if (isVideo == true) R.string.ui_video else R.string.ui_photo)
    val label = if (name.isBlank()) stringResource(R.string.attachment_preview_item, kind, index + 1)
    else stringResource(R.string.attachment_named_preview_item, kind, name)
    val cs = MaterialTheme.colorScheme
    // A selected picture shrinks inside its tile and rounds off.
    val inset by animateDpAsState(if (checked) 8.dp else 0.dp, spatialNoBounce(), label = "gallery inset")
    val corner by animateDpAsState(
        if (checked) Corner.Large else Corner.Tight, spatialNoBounce(), label = "gallery corner"
    )
    Box(
        Modifier.aspectRatio(1f).clip(RoundedCornerShape(Corner.Medium))
            .background(cs.surfaceContainerHighest)
            .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
            .semantics { contentDescription = label }
            .alpha(if (enabled) 1f else 0.4f)
    ) {
        Box(Modifier.matchParentSize().padding(inset).clip(RoundedCornerShape(corner))) {
            MediaThumbnail(uri, isVideo, Modifier.matchParentSize())
        }
        if (isVideo == true) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(6.dp)
                    .background(MediaScrim, CircleShape).padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.PlayArrow, null, Modifier.size(14.dp), tint = Color.White)
                if (durationMillis > 0) Text(
                    DateUtils.formatElapsedTime(durationMillis / 1000),
                    color = Color.White, style = MaterialTheme.typography.labelSmall
                )
            }
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp)
                .background(if (checked) cs.primary else MediaScrim, CircleShape)
                .border(1.5.dp, if (checked) cs.surface else Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                if (order != null) Text("$order", color = cs.onPrimary, style = MaterialTheme.typography.labelMedium)
                else Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = cs.onPrimary)
            }
        }
        // The visible button stays small so it doesn't cover the picture; the touch target is 48 dp.
        val open = stringResource(R.string.attachment_open_preview, label)
        Box(
            Modifier.align(Alignment.BottomEnd).size(48.dp).clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = open, onClick = onPreview)
                .semantics { contentDescription = open },
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.size(28.dp).background(MediaScrim, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.OpenInFull, null, Modifier.size(16.dp), tint = Color.White)
            }
        }
    }
}

/** Behind white controls drawn on a photo or video, in both themes. */
private val MediaScrim = Color.Black.copy(alpha = 0.5f)

private val videoThumbnails = LruCache<Uri, Bitmap>(80)

/** A cropped still of a photo or video; blank until [isVideo] is known and the frame has loaded. */
@Composable
internal fun MediaThumbnail(uri: Uri, isVideo: Boolean?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    when (isVideo) {
        true -> {
            val thumbnail by produceState(videoThumbnails.get(uri), uri) {
                if (value == null) value = withContext(Dispatchers.IO) {
                    loadVideoThumbnail(context, uri)?.also { videoThumbnails.put(uri, it) }
                }
            }
            Box(modifier) {
                thumbnail?.let { bitmap ->
                    Image(
                        remember(bitmap) { bitmap.asImageBitmap() }, null,
                        Modifier.matchParentSize(), contentScale = ContentScale.Crop
                    )
                }
            }
        }
        false -> AsyncImage(model = uri, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
        null -> Box(modifier)
    }
}

private fun loadVideoThumbnail(context: Context, uri: Uri): Bitmap? = runCatching {
    val thumbnail = if (Build.VERSION.SDK_INT >= 29) {
        runCatching { context.contentResolver.loadThumbnail(uri, Size(192, 192), null) }.getOrNull()
    } else null
    thumbnail ?: run {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val frame = retriever.getFrameAtTime(-1) ?: return@runCatching null
            val scale = 192f / maxOf(frame.width, frame.height)
            if (scale >= 1f) frame else Bitmap.createScaledBitmap(
                frame, (frame.width * scale).toInt().coerceAtLeast(1),
                (frame.height * scale).toInt().coerceAtLeast(1), true
            )
        } finally {
            retriever.release()
        }
    }
}.getOrNull()
