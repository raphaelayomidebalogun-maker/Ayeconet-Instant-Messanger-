package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.AyeconetGold
import com.example.ui.theme.AyeconetGoldDeep
import com.example.ui.theme.AyeconetThemeTokens
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

@Composable
fun AyeconetAvatar(
    title: String,
    avatarUrl: String? = null,
    chatType: String = "direct",
    isOnline: Boolean = false,
    size: Dp = 50.dp,
    showGoldRing: Boolean = false,
    modifier: Modifier = Modifier
) {
    val extended = AyeconetThemeTokens.colors
    val ringModifier = if (showGoldRing) {
        Modifier
            .border(
                width = 1.5.dp,
                brush = Brush.linearGradient(listOf(AyeconetGold, AyeconetGoldDeep)),
                shape = CircleShape
            )
            .padding(2.dp)
    } else Modifier

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(ringModifier)
                .clip(CircleShape)
                .background(
                    when (chatType) {
                        "self" -> Brush.linearGradient(listOf(Color(0xFF2B220B), Color(0xFF14110A)))
                        "group" -> Brush.linearGradient(listOf(Color(0xFF1B242B), Color(0xFF12161B)))
                        else -> avatarGradientForName(title)
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            when {
                chatType == "self" -> Icon(
                    imageVector = Icons.Filled.Bookmark,
                    contentDescription = "Saved Messages",
                    tint = AyeconetGold,
                    modifier = Modifier.size(size * 0.46f)
                )
                !avatarUrl.isNullOrBlank() -> AsyncImage(
                    model = avatarUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                chatType == "group" -> Icon(
                    imageVector = Icons.Filled.Group,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(size * 0.48f)
                )
                else -> Text(
                    text = initialsOf(title),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = AyeconetGold
                    ),
                    maxLines = 1
                )
            }
        }
        if (isOnline && chatType == "direct") {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = (-1).dp, y = (-1).dp)
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(extended.verifiedGreen)
            )
        }
    }
}

@Composable
fun AyeconetBrandEmblem(
    size: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(size * 0.24f),
        color = Color.Black,
        modifier = modifier
            .size(size)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(listOf(AyeconetGold, AyeconetGoldDeep)),
                shape = RoundedCornerShape(size * 0.24f)
            )
    ) {
        Image(
            painter = painterResource(id = R.drawable.ayeconet_logo),
            contentDescription = "Ayeconet Instant Messenger logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
fun E2eePillBadge(
    label: String = "End-to-end encrypted",
    verified: Boolean = true,
    modifier: Modifier = Modifier
) {
    val extended = AyeconetThemeTokens.colors
    val tint = if (verified) extended.verifiedGreen else MaterialTheme.colorScheme.primary
    val bg = if (verified) extended.verifiedGreenContainer else MaterialTheme.colorScheme.primaryContainer

    Surface(
        shape = RoundedCornerShape(50),
        color = bg,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = if (verified) Icons.Filled.VerifiedUser else Icons.Filled.Lock,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(color = tint),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun EmptyStatePanel(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(68.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (action != null) {
            Spacer(modifier = Modifier.height(20.dp))
            action()
        }
    }
}

fun initialsOf(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> "A"
        parts.size == 1 -> parts[0].take(2).uppercase()
        else -> "${parts[0].first()}${parts[1].first()}".uppercase()
    }
}

private fun avatarGradientForName(name: String): Brush {
    val palette = listOf(
        listOf(Color(0xFF282012), Color(0xFF17140D)),
        listOf(Color(0xFF182622), Color(0xFF0F1815)),
        listOf(Color(0xFF231D2E), Color(0xFF14111B)),
        listOf(Color(0xFF2B1C19), Color(0xFF18110F)),
        listOf(Color(0xFF16212C), Color(0xFF0E141B))
    )
    val idx = (name.hashCode() and 0x7FFFFFFF) % palette.size
    return Brush.linearGradient(palette[idx])
}

fun formatChatListTime(timestamp: Timestamp): String {
    val date = timestamp.toDate()
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { time = date }
    return when {
        now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR) ->
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
        now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR) == 1 ->
            "Yesterday"
        else -> SimpleDateFormat("dd/MM/yy", Locale.getDefault()).format(date)
    }
}

fun formatMessageTime(timestamp: Timestamp): String {
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(timestamp.toDate())
}

fun formatCallDuration(seconds: Long): String {
    if (seconds <= 0L) return "Just connected"
    val mins = seconds / 60
    val secs = seconds % 60
    return if (mins > 0) "${mins}m ${secs}s" else "${secs}s"
}
