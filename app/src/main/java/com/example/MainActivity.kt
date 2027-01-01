package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.EncryptionSheetData
import com.example.data.MessengerRepository
import com.example.data.PreferencesRepository
import com.example.data.authStateFlow
import com.example.data.signOutUser
import com.example.ui.components.EmptyStatePanel
import com.example.ui.screens.ActiveCallOverlay
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CallsTab
import com.example.ui.screens.ChatDetailScreen
import com.example.ui.screens.ChatsTab
import com.example.ui.screens.EncryptionInfoSheet
import com.example.ui.screens.NewChatSheet
import com.example.ui.screens.SettingsTab
import com.example.ui.screens.UpdatesTab
import com.example.ui.theme.AyeconetTheme
import com.example.ui.theme.AyeconetThemeTokens
import com.example.viewmodel.MessengerViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.collectLatest

enum class MainTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    CHATS("Chats", Icons.Filled.ChatBubble, Icons.Outlined.ChatBubbleOutline),
    UPDATES("Updates", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    CALLS("Calls", Icons.Filled.Call, Icons.Outlined.Call),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefs = remember { PreferencesRepository(applicationContext) }
            val darkTheme by prefs.darkThemeEnabled.collectAsStateWithLifecycle(initialValue = true)
            AyeconetTheme(darkTheme = darkTheme) {
                AyeconetAppRoot()
            }
        }
    }
}

@Composable
private fun AyeconetAppRoot() {
    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = { /* AuthStateListener drives navigation */ })
    } else {
        key(user.uid) {
            AuthenticatedMessengerApp(user = user)
        }
    }
}

@Composable
private fun AuthenticatedMessengerApp(user: FirebaseUser) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: MessengerViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val repo = MessengerRepository(app.applicationContext, user.uid)
                val prefs = PreferencesRepository(app.applicationContext)
                MessengerViewModel(
                    repository = repo,
                    preferences = prefs,
                    currentUserId = user.uid,
                    initialDisplayName = user.displayName ?: "Ayeconet User",
                    initialEmail = user.email,
                    initialPhotoUrl = user.photoUrl?.toString()
                )
            }
        }
    )

    DisposableEffect(user.uid) {
        viewModel.updatePresence(true)
        onDispose {
            viewModel.updatePresence(false)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collectLatest { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    var currentTab by remember { mutableStateOf(MainTab.CHATS) }
    var showNewChatSheet by remember { mutableStateOf(false) }
    var openNewChatInGroupMode by remember { mutableStateOf(false) }

    val chatsState by viewModel.chatSummaries.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.chatFilter.collectAsStateWithLifecycle()
    val selectedChatId by viewModel.selectedChatId.collectAsStateWithLifecycle()
    val activeChatSummary by viewModel.activeChatSummary.collectAsStateWithLifecycle()
    val activeMessages by viewModel.activeMessages.collectAsStateWithLifecycle()
    val isSending by viewModel.isSending.collectAsStateWithLifecycle()
    val directory by viewModel.publicDirectory.collectAsStateWithLifecycle()
    val statuses by viewModel.statuses.collectAsStateWithLifecycle()
    val callLogs by viewModel.callLogs.collectAsStateWithLifecycle()
    val myProfile by viewModel.myPrivateProfile.collectAsStateWithLifecycle()
    val darkTheme by viewModel.darkThemeEnabled.collectAsStateWithLifecycle()
    val readReceipts by viewModel.readReceiptsEnabled.collectAsStateWithLifecycle()
    val encryptionSheetData by viewModel.encryptionSheetData.collectAsStateWithLifecycle()
    val activeCall by viewModel.activeCall.collectAsStateWithLifecycle()
    var showIdentitySheet by remember { mutableStateOf(false) }

    val extended = AyeconetThemeTokens.colors

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val isExpanded = maxWidth >= 840.dp

        // Full-screen chat overlay on compact/medium devices
        if (!isExpanded && activeChatSummary != null) {
            val chat = activeChatSummary!!
            ChatDetailScreen(
                chat = chat,
                messagesState = activeMessages,
                isSending = isSending,
                showBackButton = true,
                onBack = { viewModel.selectChat(null) },
                onSendMessage = viewModel::sendMessage,
                onSendImage = viewModel::sendImage,
                onEditMessage = viewModel::editMessage,
                onDeleteMessage = viewModel::deleteMessage,
                onToggleReaction = viewModel::toggleReaction,
                onOpenEncryptionInfo = { viewModel.showEncryptionInfoForChat(chat) },
                onStartVoiceCall = {
                    val peer = chat.peerUid ?: chat.chatId
                    viewModel.startCall(peer, chat.displayTitle, "voice")
                },
                onStartVideoCall = {
                    val peer = chat.peerUid ?: chat.chatId
                    viewModel.startCall(peer, chat.displayTitle, "video")
                }
            )
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing,
                floatingActionButton = {
                    if (currentTab == MainTab.CHATS) {
                        FloatingActionButton(
                            onClick = {
                                openNewChatInGroupMode = false
                                showNewChatSheet = true
                            },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.testTag("new_chat_fab")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AddComment,
                                contentDescription = "Start new encrypted chat"
                            )
                        }
                    }
                },
                bottomBar = {
                    if (!isExpanded) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 4.dp
                        ) {
                            MainTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                    ),
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (isExpanded) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            MainTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                        VerticalDivider(color = extended.subtleDivider)
                    }

                    val primaryPaneModifier = if (isExpanded && currentTab == MainTab.CHATS) {
                        Modifier
                            .width(380.dp)
                            .fillMaxHeight()
                    } else {
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    }

                    Box(modifier = primaryPaneModifier) {
                        Crossfade(targetState = currentTab, label = "tab_crossfade") { tab ->
                            when (tab) {
                                MainTab.CHATS -> ChatsTab(
                                    currentUserId = user.uid,
                                    chatsState = chatsState,
                                    searchQuery = searchQuery,
                                    selectedFilter = selectedFilter,
                                    selectedChatId = selectedChatId,
                                    onSearchChange = viewModel::setSearchQuery,
                                    onFilterChange = viewModel::setChatFilter,
                                    onChatClick = { viewModel.selectChat(it.chatId) },
                                    onNewChatClick = {
                                        openNewChatInGroupMode = false
                                        showNewChatSheet = true
                                    },
                                    onNewGroupClick = {
                                        openNewChatInGroupMode = true
                                        showNewChatSheet = true
                                    },
                                    onShowEncryptionBannerClick = { showIdentitySheet = true }
                                )

                                MainTab.UPDATES -> UpdatesTab(
                                    currentUserId = user.uid,
                                    myDisplayName = myProfile?.displayName ?: user.displayName ?: "You",
                                    statusesState = statuses,
                                    onPostStatus = viewModel::postStatus,
                                    onMarkViewed = viewModel::markStatusViewed
                                )

                                MainTab.CALLS -> CallsTab(
                                    currentUserId = user.uid,
                                    callLogsState = callLogs,
                                    directory = directory,
                                    onStartCall = viewModel::startCall
                                )

                                MainTab.SETTINGS -> SettingsTab(
                                    profile = myProfile,
                                    fallbackName = user.displayName ?: "Ayeconet User",
                                    fallbackEmail = user.email,
                                    avatarUrl = user.photoUrl?.toString(),
                                    identityKeyInfo = viewModel.identityKeyInfo,
                                    darkThemeEnabled = darkTheme,
                                    readReceiptsEnabled = readReceipts,
                                    onToggleDarkTheme = viewModel::setDarkThemeEnabled,
                                    onToggleReadReceipts = viewModel::setReadReceiptsEnabled,
                                    onUpdateProfile = viewModel::updateProfile,
                                    onOpenIdentityKeySheet = { showIdentitySheet = true },
                                    onCopiedFingerprint = {
                                        viewModel.showMessage("Key fingerprint copied")
                                    },
                                    onSignOut = {
                                        viewModel.updatePresence(false)
                                        signOutUser(credentialManager, scope)
                                    }
                                )
                            }
                        }
                    }

                    // Tablet / Expanded Detail Pane for Chats
                    if (isExpanded && currentTab == MainTab.CHATS) {
                        VerticalDivider(color = extended.subtleDivider)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            val chat = activeChatSummary
                            if (chat != null) {
                                ChatDetailScreen(
                                    chat = chat,
                                    messagesState = activeMessages,
                                    isSending = isSending,
                                    showBackButton = false,
                                    onBack = {},
                                    onSendMessage = viewModel::sendMessage,
                                    onSendImage = viewModel::sendImage,
                                    onEditMessage = viewModel::editMessage,
                                    onDeleteMessage = viewModel::deleteMessage,
                                    onToggleReaction = viewModel::toggleReaction,
                                    onOpenEncryptionInfo = { viewModel.showEncryptionInfoForChat(chat) },
                                    onStartVoiceCall = {
                                        val peer = chat.peerUid ?: chat.chatId
                                        viewModel.startCall(peer, chat.displayTitle, "voice")
                                    },
                                    onStartVideoCall = {
                                        val peer = chat.peerUid ?: chat.chatId
                                        viewModel.startCall(peer, chat.displayTitle, "video")
                                    }
                                )
                            } else {
                                EmptyStatePanel(
                                    icon = Icons.Filled.Lock,
                                    title = "Ayeconet Instant Messenger",
                                    subtitle = "Select a conversation to start sending end-to-end encrypted messages.",
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Active Call Overlay
        activeCall?.let { call ->
            ActiveCallOverlay(
                session = call,
                onEndCall = viewModel::endActiveCall
            )
        }
    }

    // New Chat / Group Sheet
    if (showNewChatSheet) {
        NewChatSheet(
            currentUserId = user.uid,
            directory = directory,
            initialGroupMode = openNewChatInGroupMode,
            onDismiss = { showNewChatSheet = false },
            onStartDirectChat = viewModel::openDirectChat,
            onOpenSavedMessages = { viewModel.selectChat("self_${user.uid}") },
            onCreateGroup = viewModel::createGroupChat
        )
    }

    // Chat Encryption Info Sheet
    encryptionSheetData?.let { sheetData ->
        EncryptionInfoSheet(
            data = sheetData,
            onDismiss = viewModel::dismissEncryptionSheet,
            onToggleVerify = viewModel::toggleContactVerification,
            onCopied = { viewModel.showMessage("Safety number copied") }
        )
    }

    // Own Identity Key Sheet
    if (showIdentitySheet) {
        EncryptionInfoSheet(
            data = EncryptionSheetData(
                title = myProfile?.displayName ?: user.displayName ?: "Your Device",
                subtitle = "Device Identity Key · Android Keystore Protected",
                safetyNumber = viewModel.identityKeyInfo.safetyNumber,
                fingerprint = viewModel.identityKeyInfo.fingerprint,
                peerUid = null,
                isVerified = true
            ),
            onDismiss = { showIdentitySheet = false },
            onToggleVerify = null,
            onCopied = { viewModel.showMessage("Identity safety number copied") }
        )
    }
}
