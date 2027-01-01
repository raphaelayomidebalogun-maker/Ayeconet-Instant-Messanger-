package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.unit.dp
import com.example.data.ActiveCallSession
import com.example.data.CallLogDoc
import com.example.data.PublicProfile
import com.example.data.UiState
import com.example.ui.components.AyeconetAvatar
import com.example.ui.components.E2eePillBadge
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.formatCallDuration
import com.example.ui.components.formatChatListTime
import com.example.ui.theme.AyeconetThemeTokens
import com.example.ui.theme.DangerRed
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.VerifiedEmerald
import com.google.firebase.Timestamp
import kotlinx.coroutines.delay

@Composable
fun CallsTab(
    currentUserId: String,
    callLogsState: UiState<List<CallLogDoc>>,
    directory: List<PublicProfile>,
    onStartCall: (peerUid: String, peerName: String, callType: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = AyeconetThemeTokens.colors
    val contacts = remember(directory, currentUserId) {
        directory.filter { it.userId != currentUserId }
    }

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
                text = "Calls",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            E2eePillBadge(label = "Encrypted log", verified = true)
        }

        when (callLogsState) {
            is UiState.Loading -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            is UiState.Error -> EmptyStatePanel(
                icon = Icons.Filled.Call,
                title = "Call logs unavailable",
                subtitle = callLogsState.message,
                modifier = Modifier.weight(1f)
            )
            is UiState.Success -> {
                if (callLogsState.data.isEmpty() && contacts.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Filled.Call,
                        title = "No calls yet",
                        subtitle = "Start a voice or video call from any Ayeconet contact chat to log your encrypted session.",
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 96.dp)
                    ) {
                        if (callLogsState.data.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Recent",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                            items(callLogsState.data, key = { it.id }) { log ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onStartCall(log.peerUid, log.peerName, log.callType)
                                        }
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AyeconetAvatar(title = log.peerName, size = 48.dp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = log.peerName,
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.CallMade,
                                                contentDescription = log.direction,
                                                tint = extended.verifiedGreen,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = "${formatChatListTime(log.createdAt ?: Timestamp.now())} · ${formatCallDuration(log.durationSeconds)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onStartCall(log.peerUid, log.peerName, log.callType) }
                                    ) {
                                        Icon(
                                            imageVector = if (log.callType == "video")
                                                Icons.Filled.Videocam else Icons.Filled.Call,
                                            contentDescription = "Call again",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                HorizontalDivider(
                                    color = extended.subtleDivider,
                                    modifier = Modifier.padding(start = 76.dp, end = 16.dp)
                                )
                            }
                        }

                        if (contacts.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Contacts on Ayeconet",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.padding(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = 18.dp,
                                        bottom = 6.dp
                                    )
                                )
                            }
                            items(contacts, key = { it.userId }) { contact ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AyeconetAvatar(
                                        title = contact.displayName,
                                        avatarUrl = contact.avatarUrl,
                                        isOnline = contact.onlineStatus == "online",
                                        size = 44.dp
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = contact.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onStartCall(contact.userId, contact.displayName, "voice") }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Call,
                                            contentDescription = "Voice call",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(
                                        onClick = { onStartCall(contact.userId, contact.displayName, "video") }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Videocam,
                                            contentDescription = "Video call",
                                            tint = MaterialTheme.colorScheme.primary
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

@Composable
fun ActiveCallOverlay(
    session: ActiveCallSession,
    onEndCall: () -> Unit
) {
    BackHandler { onEndCall() }
    var elapsedSec by remember { mutableLongStateOf(0L) }
    var muted by remember { mutableStateOf(false) }
    var speaker by remember { mutableStateOf(false) }

    LaunchedEffect(session.startedAtMillis) {
        while (true) {
            elapsedSec = (System.currentTimeMillis() - session.startedAtMillis) / 1000L
            delay(500L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF19150A), ObsidianBackground, ObsidianBackground)
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(28.dp)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = VerifiedEmerald,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Ayeconet End-to-End Encrypted",
                    style = MaterialTheme.typography.labelMedium.copy(color = VerifiedEmerald)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF282210)
            ) {
                Text(
                    text = "Call UI Demo · Live VoIP requires WebRTC media server",
                    style = MaterialTheme.typography.bodySmall.copy(color = Color(0xFFE5B842)),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AyeconetAvatar(
                title = session.peerName,
                size = 112.dp,
                showGoldRing = true
            )
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = session.peerName,
                style = MaterialTheme.typography.headlineMedium.copy(color = Color.White)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "${if (session.callType == "video") "Video call" else "Voice call"} · ${formatCallDuration(elapsedSec)}",
                style = MaterialTheme.typography.bodyLarge.copy(color = Color.White.copy(alpha = 0.72f))
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = { muted = !muted },
                shape = CircleShape,
                color = if (muted) Color.White else Color(0xFF262932),
                modifier = Modifier.size(58.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        contentDescription = if (muted) "Unmute" else "Mute",
                        tint = if (muted) Color.Black else Color.White
                    )
                }
            }

            Surface(
                onClick = onEndCall,
                shape = CircleShape,
                color = DangerRed,
                modifier = Modifier
                    .size(68.dp)
                    .testTag("end_call_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.CallEnd,
                        contentDescription = "End call",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }

            Surface(
                onClick = { speaker = !speaker },
                shape = CircleShape,
                color = if (speaker) Color.White else Color(0xFF262932),
                modifier = Modifier.size(58.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.VolumeUp,
                        contentDescription = "Speaker",
                        tint = if (speaker) Color.Black else Color.White
                    )
                }
            }
        }
    }
}
