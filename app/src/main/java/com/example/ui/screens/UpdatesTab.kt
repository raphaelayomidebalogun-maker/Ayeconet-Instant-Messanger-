package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.StatusUpdateDoc
import com.example.data.UiState
import com.example.ui.components.AyeconetAvatar
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.formatChatListTime
import com.example.ui.theme.AyeconetGold
import com.example.ui.theme.AyeconetGoldDeep
import com.example.ui.theme.AyeconetThemeTokens
import com.google.firebase.Timestamp
import kotlinx.coroutines.delay

private val STATUS_COLOR_SWATCHES = listOf(
    "#1C1709",
    "#0F241A",
    "#191E2B",
    "#2B1618",
    "#24162B",
    "#12262A"
)

@Composable
fun UpdatesTab(
    currentUserId: String,
    myDisplayName: String,
    statusesState: UiState<List<StatusUpdateDoc>>,
    onPostStatus: (caption: String, bgColorHex: String) -> Unit,
    onMarkViewed: (StatusUpdateDoc) -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = AyeconetThemeTokens.colors
    var showComposer by remember { mutableStateOf(false) }
    var viewingStatus by remember { mutableStateOf<StatusUpdateDoc?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Updates",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            IconButton(
                onClick = { showComposer = true },
                modifier = Modifier.testTag("post_status_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = "New status update",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        // My Status Card
        Surface(
            onClick = { showComposer = true },
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("my_status_card")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    AyeconetAvatar(
                        title = myDisplayName,
                        size = 54.dp,
                        showGoldRing = true
                    )
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .border(2.dp, MaterialTheme.colorScheme.background, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Add status",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "My Status",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        text = "Tap to share a 24-hour update with contacts",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        HorizontalDivider(
            color = extended.subtleDivider,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )

        Text(
            text = "Recent Updates",
            style = MaterialTheme.typography.labelMedium.copy(
                color = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )

        when (statusesState) {
            is UiState.Loading -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            is UiState.Error -> EmptyStatePanel(
                icon = Icons.Filled.AutoAwesome,
                title = "Updates unavailable",
                subtitle = statusesState.message,
                modifier = Modifier.weight(1f)
            )
            is UiState.Success -> {
                if (statusesState.data.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Filled.AutoAwesome,
                        title = "No recent updates",
                        subtitle = "Share a note or announcement that disappears after 24 hours.",
                        modifier = Modifier.weight(1f),
                        action = {
                            Button(
                                onClick = { showComposer = true },
                                modifier = Modifier.testTag("empty_post_status_button")
                            ) {
                                Text("Share Status")
                            }
                        }
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 96.dp)
                    ) {
                        items(statusesState.data, key = { it.id }) { status ->
                            val isSeen = currentUserId in status.viewerUids
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewingStatus = status
                                        onMarkViewed(status)
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .border(
                                            width = 2.dp,
                                            brush = if (!isSeen)
                                                Brush.linearGradient(listOf(AyeconetGold, extended.verifiedGreen))
                                            else
                                                Brush.linearGradient(listOf(MaterialTheme.colorScheme.outline, MaterialTheme.colorScheme.outline)),
                                            shape = CircleShape
                                        )
                                        .padding(3.dp)
                                        .clip(CircleShape)
                                        .background(parseHexColor(status.bgColorHex)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = status.authorName.take(1).uppercase(),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            color = AyeconetGold,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (status.authorId == currentUserId) "You" else status.authorName,
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    )
                                    Text(
                                        text = status.caption,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = formatChatListTime(status.createdAt ?: Timestamp.now()),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (status.authorId == currentUserId) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Filled.Visibility,
                                                contentDescription = "Views",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Text(
                                                text = "${status.viewerUids.size}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showComposer) {
        StatusComposerDialog(
            onDismiss = { showComposer = false },
            onPost = { caption, bgHex ->
                onPostStatus(caption, bgHex)
                showComposer = false
            }
        )
    }

    viewingStatus?.let { status ->
        StatusViewerOverlay(
            status = status,
            onDismiss = { viewingStatus = null }
        )
    }
}

@Composable
private fun StatusComposerDialog(
    onDismiss: () -> Unit,
    onPost: (caption: String, bgColorHex: String) -> Unit
) {
    var caption by remember { mutableStateOf("") }
    var selectedHex by remember { mutableStateOf(STATUS_COLOR_SWATCHES.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share Status Update") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(parseHexColor(selectedHex))
                        .border(1.dp, AyeconetGoldDeep, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = caption.ifBlank { "Your status preview appears here…" },
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = Color(0xFFF5F1E6)
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedTextField(
                    value = caption,
                    onValueChange = { if (it.length <= 280) caption = it },
                    placeholder = { Text("What's on your mind?") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("status_caption_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    STATUS_COLOR_SWATCHES.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(parseHexColor(hex))
                                .border(
                                    width = if (selectedHex == hex) 2.5.dp else 1.dp,
                                    color = if (selectedHex == hex) AyeconetGold else Color.Gray,
                                    shape = CircleShape
                                )
                                .clickable { selectedHex = hex }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onPost(caption.trim(), selectedHex) },
                enabled = caption.isNotBlank(),
                modifier = Modifier.testTag("confirm_post_status_button")
            ) {
                Text("Post")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun StatusViewerOverlay(
    status: StatusUpdateDoc,
    onDismiss: () -> Unit
) {
    BackHandler { onDismiss() }
    var started by remember { mutableStateOf(false) }
    val progress by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 5500),
        label = "status_progress"
    )

    LaunchedEffect(status.id) {
        started = true
        delay(5600L)
        onDismiss()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(parseHexColor(status.bgColorHex))
            .clickable { onDismiss() }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            LinearProgressIndicator(
                progress = { progress },
                color = AyeconetGold,
                trackColor = Color.White.copy(alpha = 0.25f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AyeconetAvatar(title = status.authorName, size = 40.dp, showGoldRing = true)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = status.authorName,
                        style = MaterialTheme.typography.titleMedium.copy(color = Color.White)
                    )
                    Text(
                        text = formatChatListTime(status.createdAt ?: Timestamp.now()),
                        style = MaterialTheme.typography.bodySmall.copy(color = Color.White.copy(alpha = 0.75f))
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close status",
                        tint = Color.White
                    )
                }
            }
        }

        Text(
            text = status.caption,
            style = MaterialTheme.typography.headlineMedium.copy(color = Color(0xFFF8F4E8)),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 24.dp)
        )

        Text(
            text = "Tap anywhere to close",
            style = MaterialTheme.typography.labelSmall.copy(color = Color.White.copy(alpha = 0.6f)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp)
        )
    }
}

private fun parseHexColor(hex: String): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        Color(0xFF1C1709)
    }
}
