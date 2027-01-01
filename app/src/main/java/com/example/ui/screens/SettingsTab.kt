package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.crypto.IdentityKeyInfo
import com.example.data.PrivateUserProfile
import com.example.ui.components.AyeconetAvatar
import com.example.ui.theme.AyeconetGold
import com.example.ui.theme.AyeconetGoldDeep
import com.example.ui.theme.AyeconetThemeTokens
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun SettingsTab(
    profile: PrivateUserProfile?,
    fallbackName: String,
    fallbackEmail: String?,
    avatarUrl: String?,
    identityKeyInfo: IdentityKeyInfo,
    darkThemeEnabled: Boolean,
    readReceiptsEnabled: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit,
    onToggleReadReceipts: (Boolean) -> Unit,
    onUpdateProfile: (displayName: String, about: String, discoverable: Boolean) -> Unit,
    onOpenIdentityKeySheet: () -> Unit,
    onCopiedFingerprint: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extended = AyeconetThemeTokens.colors
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    var showEditDialog by remember { mutableStateOf(false) }
    var discoverable by remember { mutableStateOf(true) }

    val displayName = profile?.displayName?.ifBlank { fallbackName } ?: fallbackName
    val about = profile?.about?.ifBlank { "Encrypted on Ayeconet Instant Messenger" }
        ?: "Encrypted on Ayeconet Instant Messenger"
    val email = profile?.email ?: fallbackEmail

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 96.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        )

        // Profile Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant,
                    RoundedCornerShape(20.dp)
                )
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AyeconetAvatar(
                    title = displayName,
                    avatarUrl = avatarUrl,
                    size = 62.dp,
                    showGoldRing = true
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = about,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                    if (!email.isNullOrBlank()) {
                        Text(
                            text = email,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
                IconButton(
                    onClick = { showEditDialog = true },
                    modifier = Modifier.testTag("edit_profile_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Edit profile",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Device Encryption Key Card
        Surface(
            onClick = onOpenIdentityKeySheet,
            shape = RoundedCornerShape(20.dp),
            color = extended.verifiedGreenContainer.copy(alpha = 0.65f),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .border(1.dp, extended.verifiedGreen.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                .testTag("settings_encryption_key_card")
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = extended.verifiedGreen,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Your Encryption Identity Key",
                        style = MaterialTheme.typography.titleSmall.copy(
                            color = extended.verifiedGreen,
                            fontWeight = FontWeight.Bold
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(identityKeyInfo.fingerprint))
                            onCopiedFingerprint()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copy fingerprint",
                            tint = extended.verifiedGreen,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Text(
                    text = identityKeyInfo.fingerprint,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Protected by Android Keystore · Tap to view 60-digit safety number",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Preferences Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        ) {
            Column {
                SettingsToggleRow(
                    icon = if (darkThemeEnabled) Icons.Filled.DarkMode else Icons.Filled.LightMode,
                    title = "Obsidian Dark Theme",
                    subtitle = if (darkThemeEnabled) "Luxury black & metallic gold" else "Warm ivory & bronze",
                    checked = darkThemeEnabled,
                    testTag = "dark_theme_switch",
                    onCheckedChange = onToggleDarkTheme
                )
                HorizontalDivider(
                    color = extended.subtleDivider,
                    modifier = Modifier.padding(start = 56.dp)
                )
                SettingsToggleRow(
                    icon = Icons.Filled.DoneAll,
                    title = "Read Receipts",
                    subtitle = "Send emerald double-checks when you read messages",
                    checked = readReceiptsEnabled,
                    testTag = "read_receipts_switch",
                    onCheckedChange = onToggleReadReceipts
                )
                HorizontalDivider(
                    color = extended.subtleDivider,
                    modifier = Modifier.padding(start = 56.dp)
                )
                SettingsToggleRow(
                    icon = Icons.Filled.Public,
                    title = "Discoverable Directory",
                    subtitle = "Allow signed-in Ayeconet users to message you",
                    checked = discoverable,
                    testTag = "discoverable_switch",
                    onCheckedChange = {
                        discoverable = it
                        onUpdateProfile(displayName, about, it)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Brand Identity Card with the user's logo
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.Black,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .border(
                    1.dp,
                    Brush.linearGradient(listOf(AyeconetGold, AyeconetGoldDeep)),
                    RoundedCornerShape(20.dp)
                )
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ayeconet_logo),
                    contentDescription = "Ayeconet logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(62.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleSmall.copy(
                            color = AyeconetGold,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text(
                        text = stringResource(R.string.brand_company),
                        style = MaterialTheme.typography.bodySmall.copy(color = Color.White)
                    )
                    Text(
                        text = "${stringResource(R.string.brand_reg)} · ECDH P-256 / AES-256-GCM",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = Color(0xFFB3B6C0)
                        ),
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Sign Out Button
        Button(
            onClick = onSignOut,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.error
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(52.dp)
                .testTag("sign_out_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Logout,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.action_sign_out),
                fontWeight = FontWeight.SemiBold
            )
        }
    }

    if (showEditDialog) {
        EditProfileDialog(
            currentName = displayName,
            currentAbout = about,
            onDismiss = { showEditDialog = false },
            onSave = { newName, newAbout ->
                onUpdateProfile(newName, newAbout, discoverable)
                showEditDialog = false
            }
        )
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun EditProfileDialog(
    currentName: String,
    currentAbout: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var name by remember { mutableStateOf(currentName) }
    var about by remember { mutableStateOf(currentAbout) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 60) name = it },
                    label = { Text("Display name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = about,
                    onValueChange = { if (it.length <= 140) about = it },
                    label = { Text("About") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name.trim(), about.trim()) },
                enabled = name.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
