package com.example.viewmodel

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.crypto.AyeconetCryptoManager
import com.example.crypto.IdentityKeyInfo
import com.example.data.ActiveCallSession
import com.example.data.CallLogDoc
import com.example.data.ChatDoc
import com.example.data.ChatSummary
import com.example.data.DecryptedMessage
import com.example.data.EncryptionSheetData
import com.example.data.MessengerRepository
import com.example.data.PreferencesRepository
import com.example.data.PrivateUserProfile
import com.example.data.PublicProfile
import com.example.data.StatusUpdateDoc
import com.example.data.UiState
import com.example.data.VerifiedContactDoc
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.crypto.SecretKey

enum class ChatFilter(val label: String) {
    ALL("All"),
    GROUPS("Groups"),
    VERIFIED("Verified")
}

class MessengerViewModel(
    private val repository: MessengerRepository,
    private val preferences: PreferencesRepository,
    val currentUserId: String,
    private val initialDisplayName: String,
    private val initialEmail: String?,
    private val initialPhotoUrl: String?
) : ViewModel() {

    private val sessionKeyCache = mutableMapOf<String, SecretKey>()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _chatFilter = MutableStateFlow(ChatFilter.ALL)
    val chatFilter: StateFlow<ChatFilter> = _chatFilter.asStateFlow()

    private val _selectedChatId = MutableStateFlow<String?>(null)
    val selectedChatId: StateFlow<String?> = _selectedChatId.asStateFlow()

    private val _activeCall = MutableStateFlow<ActiveCallSession?>(null)
    val activeCall: StateFlow<ActiveCallSession?> = _activeCall.asStateFlow()

    private val _encryptionSheetData = MutableStateFlow<EncryptionSheetData?>(null)
    val encryptionSheetData: StateFlow<EncryptionSheetData?> = _encryptionSheetData.asStateFlow()

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    val identityKeyInfo: IdentityKeyInfo = repository.cryptoManager.getIdentityKeyInfo()

    val darkThemeEnabled: StateFlow<Boolean> = preferences.darkThemeEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    val readReceiptsEnabled: StateFlow<Boolean> = preferences.readReceiptsEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), true)

    val myPrivateProfile: StateFlow<PrivateUserProfile?> =
        repository.observeMyPrivateProfile(currentUserId)
            .catch { error -> unwrapOrRethrow(error, "observeMyPrivateProfile") }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val publicDirectory: StateFlow<List<PublicProfile>> =
        repository.observePublicDirectory(currentUserId)
            .catch { error -> unwrapOrRethrow(error, "observePublicDirectory") }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val verifiedContacts: StateFlow<Map<String, VerifiedContactDoc>> =
        repository.observeVerifiedContacts(currentUserId)
            .map { list -> list.associateBy { it.peerUid } }
            .catch { error -> unwrapOrRethrow(error, "observeVerifiedContacts") }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyMap())

    val rawChats: StateFlow<UiState<List<ChatDoc>>> =
        repository.observeChats(currentUserId)
            .map<List<ChatDoc>, UiState<List<ChatDoc>>> { UiState.Success(it) }
            .catch { error ->
                val root = extractFirestoreErrorOrRethrow(error)
                Log.w(TAG, "observeChats error", root)
                emit(UiState.Error(root.message ?: "Unable to load chats"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val chatSummaries: StateFlow<UiState<List<ChatSummary>>> = combine(
        rawChats,
        publicDirectory,
        verifiedContacts,
        _searchQuery,
        _chatFilter
    ) { chatsState, directory, verified, query, filter ->
        when (chatsState) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> chatsState
            is UiState.Success -> {
                val dirMap = directory.associateBy { it.userId }
                val summaries = chatsState.data.map { chat ->
                    buildChatSummary(chat, dirMap, verified)
                }.filter { summary ->
                    val matchesFilter = when (filter) {
                        ChatFilter.ALL -> true
                        ChatFilter.GROUPS -> summary.chatType == "group"
                        ChatFilter.VERIFIED -> summary.isVerified || summary.chatType == "self"
                    }
                    val q = query.trim().lowercase()
                    val matchesSearch = q.isEmpty() ||
                        summary.displayTitle.lowercase().contains(q) ||
                        summary.lastMessagePreview.lowercase().contains(q)
                    matchesFilter && matchesSearch
                }
                UiState.Success(summaries)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val activeChatDoc: StateFlow<ChatDoc?> = combine(rawChats, _selectedChatId) { state, id ->
        if (state is UiState.Success && id != null) {
            state.data.firstOrNull { it.id == id }
        } else null
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val activeChatSummary: StateFlow<ChatSummary?> = combine(
        activeChatDoc,
        publicDirectory,
        verifiedContacts
    ) { chat, dir, verified ->
        chat?.let { buildChatSummary(it, dir.associateBy { p -> p.userId }, verified) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    @Suppress("OPT_IN_USAGE")
    val activeMessages: StateFlow<UiState<List<DecryptedMessage>>> = combine(
        activeChatDoc,
        publicDirectory
    ) { chat, directory -> chat to directory }
        .flatMapLatest { (chat, directory) ->
            if (chat == null) {
                flowOf(UiState.Success(emptyList()))
            } else {
                val dirMap = directory.associateBy { it.userId }
                repository.observeMessages(currentUserId, chat.id)
                    .map<List<com.example.data.EncryptedMessageDoc>, UiState<List<DecryptedMessage>>> { docs ->
                        val key = getOrResolveSessionKey(chat, dirMap)
                        val decryptedList = docs.map { doc ->
                            decryptMessageDoc(doc, chat, key, dirMap)
                        }
                        // Mark incoming unread messages as read automatically if enabled
                        if (readReceiptsEnabled.value) {
                            val unreadIds = docs
                                .filter { it.senderId != currentUserId && currentUserId !in it.readBy }
                                .map { it.id }
                            if (unreadIds.isNotEmpty()) {
                                viewModelScope.launch {
                                    repository.markMessagesAsRead(chat.id, unreadIds)
                                }
                            }
                        }
                        UiState.Success(decryptedList)
                    }
                    .catch { error ->
                        val root = extractFirestoreErrorOrRethrow(error)
                        Log.w(TAG, "observeMessages error", root)
                        emit(UiState.Error(root.message ?: "Failed to load messages"))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val statuses: StateFlow<UiState<List<StatusUpdateDoc>>> =
        repository.observeStatuses(currentUserId)
            .map<List<StatusUpdateDoc>, UiState<List<StatusUpdateDoc>>> { UiState.Success(it) }
            .catch { error ->
                val root = extractFirestoreErrorOrRethrow(error)
                emit(UiState.Error(root.message ?: "Failed to load status updates"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val callLogs: StateFlow<UiState<List<CallLogDoc>>> =
        repository.observeCallLogs(currentUserId)
            .map<List<CallLogDoc>, UiState<List<CallLogDoc>>> { UiState.Success(it) }
            .catch { error ->
                val root = extractFirestoreErrorOrRethrow(error)
                emit(UiState.Error(root.message ?: "Failed to load call logs"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    init {
        viewModelScope.launch {
            val result = repository.bootstrapCurrentUser(
                uid = currentUserId,
                displayName = initialDisplayName,
                email = initialEmail,
                photoUrl = initialPhotoUrl
            )
            result.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Failed to initialize secure profile")
            }
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setChatFilter(filter: ChatFilter) {
        _chatFilter.value = filter
    }

    fun selectChat(chatId: String?) {
        _selectedChatId.value = chatId
    }

    fun openDirectChat(peer: PublicProfile) {
        viewModelScope.launch {
            repository.getOrCreateDirectChat(currentUserId, peer)
                .onSuccess { chatId -> _selectedChatId.value = chatId }
                .onFailure { e -> _snackbarEvents.tryEmit(e.localizedMessage ?: "Could not open chat") }
        }
    }

    fun createGroupChat(title: String, description: String, members: List<PublicProfile>) {
        viewModelScope.launch {
            repository.createGroupChat(currentUserId, title, description, members)
                .onSuccess { chatId ->
                    _selectedChatId.value = chatId
                    _snackbarEvents.tryEmit("Encrypted group \"$title\" created")
                }
                .onFailure { e -> _snackbarEvents.tryEmit(e.localizedMessage ?: "Could not create group") }
        }
    }

    fun sendMessage(text: String, replyToId: String? = null) {
        val chat = activeChatDoc.value ?: return
        val dirMap = publicDirectory.value.associateBy { it.userId }
        viewModelScope.launch {
            _isSending.value = true
            try {
                val key = getOrResolveSessionKey(chat, dirMap)
                if (key == null) {
                    _snackbarEvents.tryEmit("Encryption key unavailable for this chat.")
                    return@launch
                }
                repository.sendTextMessage(chat, key, text, replyToId)
                    .onFailure { e ->
                        _snackbarEvents.tryEmit(e.localizedMessage ?: "Failed to send message")
                    }
            } finally {
                _isSending.value = false
            }
        }
    }

    fun sendImage(uri: Uri, caption: String = "") {
        val chat = activeChatDoc.value ?: return
        val dirMap = publicDirectory.value.associateBy { it.userId }
        viewModelScope.launch {
            _isSending.value = true
            try {
                val key = getOrResolveSessionKey(chat, dirMap)
                if (key == null) {
                    _snackbarEvents.tryEmit("Encryption key unavailable for this chat.")
                    return@launch
                }
                repository.sendEncryptedImageMessage(chat, key, uri, caption)
                    .onSuccess { _snackbarEvents.tryEmit("Encrypted photo sent") }
                    .onFailure { e ->
                        _snackbarEvents.tryEmit(e.localizedMessage ?: "Failed to send photo")
                    }
            } finally {
                _isSending.value = false
            }
        }
    }

    fun editMessage(messageId: String, newText: String) {
        val chat = activeChatDoc.value ?: return
        val dirMap = publicDirectory.value.associateBy { it.userId }
        viewModelScope.launch {
            val key = getOrResolveSessionKey(chat, dirMap) ?: return@launch
            repository.editMessage(chat, messageId, key, newText)
                .onFailure { e -> _snackbarEvents.tryEmit(e.localizedMessage ?: "Edit failed") }
        }
    }

    fun deleteMessage(messageId: String) {
        val chat = activeChatDoc.value ?: return
        val dirMap = publicDirectory.value.associateBy { it.userId }
        viewModelScope.launch {
            val key = getOrResolveSessionKey(chat, dirMap) ?: return@launch
            repository.deleteMessageForEveryone(chat, messageId, key)
                .onFailure { e -> _snackbarEvents.tryEmit(e.localizedMessage ?: "Delete failed") }
        }
    }

    fun toggleReaction(message: DecryptedMessage, emoji: String) {
        viewModelScope.launch {
            repository.toggleReaction(message.chatId, message.id, message.reactions, emoji)
                .onFailure { e -> _snackbarEvents.tryEmit(e.localizedMessage ?: "Reaction failed") }
        }
    }

    fun showEncryptionInfoForChat(summary: ChatSummary) {
        val dirMap = publicDirectory.value.associateBy { it.userId }
        val peer = summary.peerUid?.let { dirMap[it] }
        val safetyNumber = when {
            summary.chatType == "self" -> identityKeyInfo.safetyNumber
            peer != null -> repository.cryptoManager.computePairSafetyNumber(peer.publicKey)
            else -> {
                val cachedGroupKey = repository.cryptoManager.getCachedGroupKey(summary.chatId)
                if (cachedGroupKey != null) {
                    val b64 = android.util.Base64.encodeToString(
                        cachedGroupKey.encoded,
                        android.util.Base64.NO_WRAP
                    )
                    repository.cryptoManager.computePairSafetyNumber(b64)
                } else identityKeyInfo.safetyNumber
            }
        }
        val fingerprint = peer?.keyFingerprint ?: identityKeyInfo.fingerprint
        _encryptionSheetData.value = EncryptionSheetData(
            title = summary.displayTitle,
            subtitle = when (summary.chatType) {
                "self" -> "Personal Device Key Vault"
                "group" -> "${summary.memberUids.size} members · Wrapped AES-256 group key"
                else -> "Pairwise ECDH session verified on device"
            },
            safetyNumber = safetyNumber,
            fingerprint = fingerprint,
            peerUid = summary.peerUid,
            isVerified = summary.isVerified || summary.chatType == "self"
        )
    }

    fun dismissEncryptionSheet() {
        _encryptionSheetData.value = null
    }

    fun toggleContactVerification(peerUid: String, fingerprint: String, currentlyVerified: Boolean) {
        viewModelScope.launch {
            repository.toggleContactVerification(peerUid, fingerprint, currentlyVerified)
                .onSuccess {
                    _encryptionSheetData.value = _encryptionSheetData.value?.copy(
                        isVerified = !currentlyVerified
                    )
                    _snackbarEvents.tryEmit(
                        if (!currentlyVerified) "Contact safety number marked verified"
                        else "Verification removed"
                    )
                }
                .onFailure { e -> _snackbarEvents.tryEmit(e.localizedMessage ?: "Verification update failed") }
        }
    }

    fun postStatus(caption: String, bgColorHex: String) {
        val myName = myPrivateProfile.value?.displayName ?: initialDisplayName
        val visibleUids = publicDirectory.value.map { it.userId } + currentUserId
        viewModelScope.launch {
            repository.postStatusUpdate(myName, caption, bgColorHex, visibleUids)
                .onSuccess { _snackbarEvents.tryEmit("Status posted") }
                .onFailure { e -> _snackbarEvents.tryEmit(e.localizedMessage ?: "Failed to post status") }
        }
    }

    fun markStatusViewed(status: StatusUpdateDoc) {
        if (currentUserId in status.viewerUids) return
        viewModelScope.launch {
            repository.markStatusViewed(status.id)
        }
    }

    fun startCall(peerUid: String, peerName: String, callType: String) {
        _activeCall.value = ActiveCallSession(
            peerUid = peerUid,
            peerName = peerName,
            callType = callType,
            startedAtMillis = System.currentTimeMillis()
        )
    }

    fun endActiveCall() {
        val call = _activeCall.value ?: return
        val durationSec = ((System.currentTimeMillis() - call.startedAtMillis) / 1000L).coerceAtLeast(1L)
        _activeCall.value = null
        viewModelScope.launch {
            repository.logCall(call.peerUid, call.peerName, call.callType, durationSec)
                .onFailure { e -> _snackbarEvents.tryEmit(e.localizedMessage ?: "Could not save call log") }
        }
    }

    fun updateProfile(displayName: String, about: String, discoverable: Boolean) {
        viewModelScope.launch {
            repository.updateProfile(currentUserId, displayName, about, discoverable)
                .onSuccess { _snackbarEvents.tryEmit("Profile updated") }
                .onFailure { e -> _snackbarEvents.tryEmit(e.localizedMessage ?: "Update failed") }
        }
    }

    fun setDarkThemeEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setDarkThemeEnabled(enabled) }
    }

    fun setReadReceiptsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setReadReceiptsEnabled(enabled) }
    }

    fun updatePresence(online: Boolean) {
        viewModelScope.launch { repository.updatePresence(currentUserId, online) }
    }

    fun showMessage(msg: String) {
        _snackbarEvents.tryEmit(msg)
    }

    private suspend fun getOrResolveSessionKey(
        chat: ChatDoc,
        dirMap: Map<String, PublicProfile>
    ): SecretKey? {
        sessionKeyCache[chat.id]?.let { return it }
        val resolved = repository.resolveSessionKey(chat, currentUserId, dirMap)
        if (resolved != null) {
            sessionKeyCache[chat.id] = resolved
        }
        return resolved
    }

    private suspend fun buildChatSummary(
        chat: ChatDoc,
        dirMap: Map<String, PublicProfile>,
        verified: Map<String, VerifiedContactDoc>
    ): ChatSummary {
        val peerUid = if (chat.chatType == "direct") {
            chat.memberUids.firstOrNull { it != currentUserId }
        } else null
        val peer = peerUid?.let { dirMap[it] }

        val title = when (chat.chatType) {
            "self" -> "Saved Messages"
            "group" -> chat.title ?: "Encrypted Group"
            else -> peer?.displayName ?: "Ayeconet Contact"
        }
        val subtitle = when (chat.chatType) {
            "self" -> "End-to-end encrypted notes"
            "group" -> "${chat.memberUids.size} members · AES-256-GCM"
            else -> if (peer?.onlineStatus == "online") "online" else (peer?.about ?: "Encrypted contact")
        }

        val lastPreview = if (chat.lastMessageCiphertext != null && chat.lastMessageIv != null) {
            val key = getOrResolveSessionKey(chat, dirMap)
            if (key != null) {
                val plain = repository.cryptoManager.decryptText(
                    chat.lastMessageCiphertext,
                    chat.lastMessageIv,
                    key
                )
                when {
                    plain == "[deleted]" -> "Message deleted"
                    chat.lastMessageType == "image" -> "Photo · ${plain ?: "Encrypted image"}"
                    plain != null -> plain
                    else -> "Encrypted message"
                }
            } else {
                "Encrypted message"
            }
        } else {
            "End-to-end encrypted chat ready"
        }

        return ChatSummary(
            chatId = chat.id,
            chatType = chat.chatType,
            displayTitle = title,
            subtitle = subtitle,
            avatarUrl = peer?.avatarUrl,
            peerUid = peerUid,
            memberUids = chat.memberUids,
            isOnline = peer?.onlineStatus == "online" || chat.chatType == "self",
            isVerified = peerUid != null && verified.containsKey(peerUid),
            lastMessagePreview = lastPreview,
            lastMessageSenderId = chat.lastMessageSenderId,
            lastMessageAt = chat.lastMessageAt ?: chat.createdAt ?: Timestamp(0, 0),
            encVersion = chat.encVersion,
            description = chat.description ?: ""
        )
    }

    private fun decryptMessageDoc(
        doc: com.example.data.EncryptedMessageDoc,
        chat: ChatDoc,
        sessionKey: SecretKey?,
        dirMap: Map<String, PublicProfile>
    ): DecryptedMessage {
        val isOutgoing = doc.senderId == currentUserId
        val senderName = when {
            isOutgoing -> "You"
            else -> dirMap[doc.senderId]?.displayName ?: "Member"
        }
        val plainText = if (sessionKey != null) {
            repository.cryptoManager.decryptText(doc.ciphertext, doc.iv, sessionKey)
        } else null

        val decryptedBytes = if (
            !doc.deleted &&
            doc.messageType == "image" &&
            doc.mediaBase64 != null &&
            doc.mediaIv != null &&
            sessionKey != null
        ) {
            repository.cryptoManager.decryptBytes(doc.mediaBase64, doc.mediaIv, sessionKey)
        } else null

        val decryptionFailed = !doc.deleted && plainText == null
        val displayText = when {
            doc.deleted -> "This message was deleted"
            plainText != null -> plainText
            else -> "Unable to decrypt — sent with a different device key"
        }

        return DecryptedMessage(
            id = doc.id,
            chatId = chat.id,
            senderId = doc.senderId,
            senderName = senderName,
            isOutgoing = isOutgoing,
            text = displayText,
            rawCiphertext = doc.ciphertext,
            rawIv = doc.iv,
            encVersion = doc.encVersion,
            messageType = doc.messageType,
            decryptedMediaBytes = decryptedBytes,
            replyToId = doc.replyToId,
            reactions = doc.reactions,
            readBy = doc.readBy,
            edited = doc.edited,
            deleted = doc.deleted,
            decryptionFailed = decryptionFailed,
            createdAt = doc.createdAt ?: Timestamp.now()
        )
    }

    private fun extractFirestoreErrorOrRethrow(error: Throwable): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        return firestoreError ?: error
    }

    private fun unwrapOrRethrow(error: Throwable, tag: String) {
        val root = extractFirestoreErrorOrRethrow(error)
        Log.w(TAG, "$tag error", root)
    }

    companion object {
        private const val TAG = "MessengerVM"
        private const val STOP_TIMEOUT_MS = 5000L
    }
}
