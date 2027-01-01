package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

// ---- Firestore Documents (all properties have defaults + @Keep + @IgnoreExtraProperties + @DocumentId) ----

@Keep
@IgnoreExtraProperties
data class PublicProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val handle: String = "",
    val about: String = "",
    val avatarUrl: String? = null,
    val publicKey: String = "",
    val keyFingerprint: String = "",
    val onlineStatus: String = "online",
    val discoverable: Boolean = true,
    @ServerTimestamp val lastSeenAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PrivateUserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String? = null,
    val displayName: String = "",
    val about: String = "",
    val readReceiptsEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatDoc(
    @DocumentId val id: String = "",
    val chatType: String = "direct", // "direct" | "group" | "self"
    val title: String? = null,
    val description: String? = null,
    val creatorId: String = "",
    val memberUids: List<String> = emptyList(),
    val encVersion: String = "ECDH-P256-AES256GCM-v1",
    val lastMessageCiphertext: String? = null,
    val lastMessageIv: String? = null,
    val lastMessageSenderId: String? = null,
    val lastMessageType: String? = null,
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class KeyEnvelope(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val recipientUid: String = "",
    val senderUid: String = "",
    val memberUids: List<String> = emptyList(),
    val wrappedKey: String = "",
    val iv: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EncryptedMessageDoc(
    @DocumentId val id: String = "",
    val chatId: String = "",
    val senderId: String = "",
    val memberUids: List<String> = emptyList(),
    val ciphertext: String = "",
    val iv: String = "",
    val encVersion: String = "ECDH-P256-AES256GCM-v1",
    val messageType: String = "text", // "text" | "image" | "system"
    val mediaBase64: String? = null,
    val mediaIv: String? = null,
    val replyToId: String? = null,
    val reactions: Map<String, String> = emptyMap(),
    val readBy: List<String> = emptyList(),
    val edited: Boolean = false,
    val deleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class StatusUpdateDoc(
    @DocumentId val id: String = "",
    val authorId: String = "",
    val authorName: String = "",
    val caption: String = "",
    val bgColorHex: String = "#1D1910",
    val visibleToUids: List<String> = emptyList(),
    val viewerUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallLogDoc(
    @DocumentId val id: String = "",
    val peerUid: String = "",
    val peerName: String = "",
    val callType: String = "voice", // "voice" | "video"
    val direction: String = "outgoing", // "outgoing" | "incoming" | "missed"
    val durationSeconds: Long = 0L,
    val encrypted: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class VerifiedContactDoc(
    @DocumentId val id: String = "",
    val peerUid: String = "",
    val fingerprint: String = "",
    @ServerTimestamp val verifiedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

// ---- Decrypted UI Domain Models ----

data class ChatSummary(
    val chatId: String,
    val chatType: String,
    val displayTitle: String,
    val subtitle: String,
    val avatarUrl: String?,
    val peerUid: String?,
    val memberUids: List<String>,
    val isOnline: Boolean,
    val isVerified: Boolean,
    val lastMessagePreview: String,
    val lastMessageSenderId: String?,
    val lastMessageAt: Timestamp,
    val encVersion: String,
    val description: String = ""
)

data class DecryptedMessage(
    val id: String,
    val chatId: String,
    val senderId: String,
    val senderName: String,
    val isOutgoing: Boolean,
    val text: String,
    val rawCiphertext: String,
    val rawIv: String,
    val encVersion: String,
    val messageType: String,
    val decryptedMediaBytes: ByteArray?,
    val replyToId: String?,
    val reactions: Map<String, String>,
    val readBy: List<String>,
    val edited: Boolean,
    val deleted: Boolean,
    val decryptionFailed: Boolean,
    val createdAt: Timestamp
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DecryptedMessage) return false
        return id == other.id &&
            text == other.text &&
            edited == other.edited &&
            deleted == other.deleted &&
            reactions == other.reactions &&
            readBy == other.readBy &&
            decryptionFailed == other.decryptionFailed &&
            (decryptedMediaBytes?.contentEquals(other.decryptedMediaBytes) ?: (other.decryptedMediaBytes == null))
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + text.hashCode()
        result = 31 * result + edited.hashCode()
        result = 31 * result + deleted.hashCode()
        result = 31 * result + reactions.hashCode()
        result = 31 * result + readBy.hashCode()
        result = 31 * result + decryptionFailed.hashCode()
        result = 31 * result + (decryptedMediaBytes?.contentHashCode() ?: 0)
        return result
    }
}

data class ActiveCallSession(
    val peerUid: String,
    val peerName: String,
    val callType: String, // "voice" | "video"
    val startedAtMillis: Long
)

data class EncryptionSheetData(
    val title: String,
    val subtitle: String,
    val safetyNumber: String,
    val fingerprint: String,
    val peerUid: String?,
    val isVerified: Boolean,
    val cipherSuite: String = "ECDH P-256 · HKDF-SHA256 · AES-256-GCM"
)
