package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.R
import com.example.crypto.AyeconetCryptoManager
import com.example.crypto.EncryptedPayload
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.crypto.SecretKey

class MessengerRepository(
    private val context: Context,
    private val db: FirebaseFirestore,
    val cryptoManager: AyeconetCryptoManager,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context, userId: String) : this(
        context = context.applicationContext,
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        cryptoManager = AyeconetCryptoManager(context.applicationContext, userId)
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    // ---- Profile Initialization & Presence ----

    suspend fun bootstrapCurrentUser(
        uid: String,
        displayName: String,
        email: String?,
        photoUrl: String?
    ): Result<Unit> {
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid) { "Signed-in user mismatch." }

            val safeName = displayName.trim().ifBlank { "Ayeconet User" }.take(60)
            val handle = buildHandle(safeName, uid)
            val pubKey = cryptoManager.publicKeyBase64
            val fingerprint = cryptoManager.identityFingerprint

            // 1. Private User Profile (/users/{uid})
            val privateRef = db.collection("users").document(uid)
            val existingPrivate = privateRef.get().await()
            if (!existingPrivate.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "email" to email?.take(160),
                    "displayName" to safeName,
                    "about" to "Encrypted on Ayeconet Instant Messenger",
                    "readReceiptsEnabled" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                privateRef.set(payload).await()
            } else {
                val updates = mapOf(
                    "email" to email?.take(160),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                privateRef.update(updates).await()
            }

            // 2. Public Directory Profile (/public_directory/{uid}) — NO PII
            val publicRef = db.collection("public_directory").document(uid)
            val existingPublic = publicRef.get().await()
            if (!existingPublic.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "handle" to handle,
                    "about" to "Encrypted on Ayeconet Instant Messenger",
                    "avatarUrl" to photoUrl?.take(500),
                    "publicKey" to pubKey,
                    "keyFingerprint" to fingerprint,
                    "onlineStatus" to "online",
                    "discoverable" to true,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                publicRef.set(payload).await()
            } else {
                val updates = mapOf(
                    "publicKey" to pubKey,
                    "keyFingerprint" to fingerprint,
                    "avatarUrl" to photoUrl?.take(500),
                    "onlineStatus" to "online",
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                publicRef.update(updates).await()
            }

            // 3. Ensure Saved Messages self-chat exists with a real encrypted welcome message
            ensureSelfChatExists(uid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun updatePresence(uid: String, online: Boolean): Result<Unit> {
        return try {
            if (auth.currentUser?.uid != uid) return Result.success(Unit)
            db.collection("public_directory").document(uid)
                .update(
                    mapOf(
                        "onlineStatus" to if (online) "online" else "offline",
                        "lastSeenAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "public_directory/$uid")
            Result.failure(e)
        }
    }

    suspend fun updateProfile(
        uid: String,
        displayName: String,
        about: String,
        discoverable: Boolean
    ): Result<Unit> {
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val safeName = displayName.trim().take(60)
            val safeAbout = about.trim().take(140)
            require(safeName.isNotEmpty()) { "Display name cannot be empty." }

            db.collection("users").document(uid).update(
                mapOf(
                    "displayName" to safeName,
                    "about" to safeAbout,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            db.collection("public_directory").document(uid).update(
                mapOf(
                    "displayName" to safeName,
                    "handle" to buildHandle(safeName, uid),
                    "about" to safeAbout,
                    "discoverable" to discoverable,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    // ---- Realtime Streams (all scoped + query-aligned with firestore.rules) ----

    fun observeMyPrivateProfile(uid: String): Flow<PrivateUserProfile?> = flow {
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        PrivateUserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error -> logFlowError(uid, error, OperationType.GET, path) }
        )
    }

    fun observePublicDirectory(uid: String): Flow<List<PublicProfile>> = flow {
        val path = "public_directory"
        emitAll(
            db.collection(path)
                .whereEqualTo("discoverable", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        PublicProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.displayName.lowercase() }
                }
                .catch { error -> logFlowError(uid, error, OperationType.LIST, path) }
        )
    }

    fun observeChats(uid: String): Flow<List<ChatDoc>> = flow {
        val path = "chats"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        ChatDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.lastMessageAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowError(uid, error, OperationType.LIST, path) }
        )
    }

    fun observeMessages(uid: String, chatId: String): Flow<List<EncryptedMessageDoc>> = flow {
        val path = "chats/$chatId/messages"
        emitAll(
            db.collection("chats").document(chatId).collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        EncryptedMessageDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowError(uid, error, OperationType.LIST, path) }
        )
    }

    fun observeStatuses(uid: String): Flow<List<StatusUpdateDoc>> = flow {
        val path = "statuses"
        emitAll(
            db.collection(path)
                .whereArrayContains("visibleToUids", uid)
                .snapshots()
                .map { snap ->
                    val cutoffMillis = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
                    snap.toObjects(
                        StatusUpdateDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).filter {
                        val ts = (it.createdAt ?: Timestamp.now()).toDate().time
                        ts >= cutoffMillis
                    }.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowError(uid, error, OperationType.LIST, path) }
        )
    }

    fun observeCallLogs(uid: String): Flow<List<CallLogDoc>> = flow {
        val path = "users/$uid/call_logs"
        emitAll(
            db.collection("users").document(uid).collection("call_logs")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        CallLogDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error -> logFlowError(uid, error, OperationType.LIST, path) }
        )
    }

    fun observeVerifiedContacts(uid: String): Flow<List<VerifiedContactDoc>> = flow {
        val path = "users/$uid/verified_contacts"
        emitAll(
            db.collection("users").document(uid).collection("verified_contacts")
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        VerifiedContactDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error -> logFlowError(uid, error, OperationType.LIST, path) }
        )
    }

    // ---- Chat Creation & Session Key Resolution ----

    private suspend fun ensureSelfChatExists(uid: String) {
        val chatId = "self_$uid"
        val chatRef = db.collection("chats").document(chatId)
        val snap = chatRef.get().await()
        if (snap.exists()) return

        val selfSessionKey = cryptoManager.derivePairwiseKey(
            cryptoManager.publicKeyBase64,
            "direct:$chatId"
        )
        val welcomeText = "Welcome to Ayeconet Instant Messenger. This encrypted vault belongs strictly to your device key (ECDH P-256 + AES-256-GCM)."
        val encrypted = cryptoManager.encryptText(
            welcomeText,
            selfSessionKey,
            AyeconetCryptoManager.ENC_VERSION_DIRECT
        )

        val chatPayload = mapOf(
            "chatType" to "self",
            "title" to "Saved Messages",
            "description" to "Personal end-to-end encrypted vault",
            "creatorId" to uid,
            "memberUids" to listOf(uid),
            "encVersion" to AyeconetCryptoManager.ENC_VERSION_DIRECT,
            "lastMessageCiphertext" to encrypted.ciphertext.take(4096),
            "lastMessageIv" to encrypted.iv,
            "lastMessageSenderId" to uid,
            "lastMessageType" to "system",
            "lastMessageAt" to FieldValue.serverTimestamp(),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        chatRef.set(chatPayload).await()

        val msgPayload = mapOf(
            "chatId" to chatId,
            "senderId" to uid,
            "memberUids" to listOf(uid),
            "ciphertext" to encrypted.ciphertext,
            "iv" to encrypted.iv,
            "encVersion" to encrypted.encVersion,
            "messageType" to "system",
            "readBy" to listOf(uid),
            "edited" to false,
            "deleted" to false,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        chatRef.collection("messages").document().set(msgPayload).await()
    }

    suspend fun getOrCreateDirectChat(uid: String, peer: PublicProfile): Result<String> {
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            if (peer.userId == uid) return Result.success("self_$uid")

            val pair = listOf(uid, peer.userId).sorted()
            val chatId = "dm_${pair[0]}_${pair[1]}".take(128)
            val chatRef = db.collection("chats").document(chatId)
            val existing = chatRef.get().await()
            if (!existing.exists()) {
                val payload = mapOf(
                    "chatType" to "direct",
                    "creatorId" to uid,
                    "memberUids" to pair,
                    "encVersion" to AyeconetCryptoManager.ENC_VERSION_DIRECT,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                chatRef.set(payload).await()
            }
            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "chats")
            Result.failure(e)
        }
    }

    suspend fun createGroupChat(
        uid: String,
        title: String,
        description: String,
        members: List<PublicProfile>
    ): Result<String> {
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid)
            val safeTitle = title.trim().take(60)
            require(safeTitle.isNotEmpty()) { "Group name is required." }

            val memberUids = (members.map { it.userId } + uid).distinct().take(50)
            val chatRef = db.collection("chats").document()
            val chatId = chatRef.id

            val groupKey = cryptoManager.generateGroupKey()
            cryptoManager.cacheGroupKey(chatId, groupKey)

            val createdNotice = "Group \"$safeTitle\" created with AES-256-GCM encryption."
            val encryptedNotice = cryptoManager.encryptText(
                createdNotice,
                groupKey,
                AyeconetCryptoManager.ENC_VERSION_GROUP
            )

            val chatPayload = mapOf(
                "chatType" to "group",
                "title" to safeTitle,
                "description" to description.trim().take(200),
                "creatorId" to uid,
                "memberUids" to memberUids,
                "encVersion" to AyeconetCryptoManager.ENC_VERSION_GROUP,
                "lastMessageCiphertext" to encryptedNotice.ciphertext.take(4096),
                "lastMessageIv" to encryptedNotice.iv,
                "lastMessageSenderId" to uid,
                "lastMessageType" to "system",
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            chatRef.set(chatPayload).await()

            // Wrap group key for creator (self) and every selected member
            val pubKeyMap = members.associate { it.userId to it.publicKey }.toMutableMap()
            pubKeyMap[uid] = cryptoManager.publicKeyBase64

            for (recipientUid in memberUids) {
                val recipientPubKey = pubKeyMap[recipientUid] ?: continue
                val wrapped = cryptoManager.wrapGroupKey(groupKey, recipientPubKey, chatId)
                val envelopePayload = mapOf(
                    "chatId" to chatId,
                    "recipientUid" to recipientUid,
                    "senderUid" to uid,
                    "memberUids" to memberUids,
                    "wrappedKey" to wrapped.ciphertext,
                    "iv" to wrapped.iv,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                chatRef.collection("key_envelopes").document(recipientUid)
                    .set(envelopePayload).await()
            }

            // Send initial encrypted system message
            val msgPayload = mapOf(
                "chatId" to chatId,
                "senderId" to uid,
                "memberUids" to memberUids,
                "ciphertext" to encryptedNotice.ciphertext,
                "iv" to encryptedNotice.iv,
                "encVersion" to AyeconetCryptoManager.ENC_VERSION_GROUP,
                "messageType" to "system",
                "readBy" to listOf(uid),
                "edited" to false,
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            chatRef.collection("messages").document().set(msgPayload).await()

            Result.success(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "chats")
            Result.failure(e)
        }
    }

    suspend fun resolveSessionKey(
        chat: ChatDoc,
        currentUid: String,
        directory: Map<String, PublicProfile>
    ): SecretKey? {
        return try {
            when (chat.chatType) {
                "self" -> {
                    cryptoManager.derivePairwiseKey(
                        cryptoManager.publicKeyBase64,
                        "direct:${chat.id}"
                    )
                }
                "direct" -> {
                    val peerUid = chat.memberUids.firstOrNull { it != currentUid } ?: return null
                    val peerPubKey = directory[peerUid]?.publicKey
                        ?: db.collection("public_directory").document(peerUid)
                            .get().await().getString("publicKey")
                        ?: return null
                    cryptoManager.derivePairwiseKey(peerPubKey, "direct:${chat.id}")
                }
                "group" -> {
                    cryptoManager.getCachedGroupKey(chat.id)?.let { return it }
                    val envSnap = db.collection("chats").document(chat.id)
                        .collection("key_envelopes").document(currentUid)
                        .get().await()
                    val envelope = envSnap.toObject(KeyEnvelope::class.java) ?: return null
                    val senderPubKey = if (envelope.senderUid == currentUid) {
                        cryptoManager.publicKeyBase64
                    } else {
                        directory[envelope.senderUid]?.publicKey
                            ?: db.collection("public_directory").document(envelope.senderUid)
                                .get().await().getString("publicKey")
                            ?: return null
                    }
                    val unwrapped = cryptoManager.unwrapGroupKey(
                        envelope.wrappedKey,
                        envelope.iv,
                        senderPubKey,
                        chat.id
                    )
                    if (unwrapped != null) {
                        cryptoManager.cacheGroupKey(chat.id, unwrapped)
                    }
                    unwrapped
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    // ---- Messages ----

    suspend fun sendTextMessage(
        chat: ChatDoc,
        sessionKey: SecretKey,
        plaintext: String,
        replyToId: String? = null
    ): Result<Unit> {
        val docPath = "chats/${chat.id}/messages"
        return try {
            val uid = requireUserId()
            val trimmed = plaintext.trim()
            require(trimmed.isNotEmpty()) { "Message cannot be empty." }

            val encrypted = cryptoManager.encryptText(
                plaintext = trimmed,
                sessionKey = sessionKey,
                encVersion = chat.encVersion
            )

            val msgRef = db.collection("chats").document(chat.id)
                .collection("messages").document()
            val payload = mapOf(
                "chatId" to chat.id,
                "senderId" to uid,
                "memberUids" to chat.memberUids,
                "ciphertext" to encrypted.ciphertext.take(16384),
                "iv" to encrypted.iv,
                "encVersion" to encrypted.encVersion,
                "messageType" to "text",
                "replyToId" to replyToId?.take(128),
                "readBy" to listOf(uid),
                "edited" to false,
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            msgRef.set(payload).await()
            updateChatLastMessage(chat.id, uid, encrypted, "text")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun sendEncryptedImageMessage(
        chat: ChatDoc,
        sessionKey: SecretKey,
        imageUri: Uri,
        caption: String
    ): Result<Unit> {
        val docPath = "chats/${chat.id}/messages"
        return try {
            val uid = requireUserId()
            val jpegBytes = withContext(Dispatchers.IO) {
                compressUriToThumbnailBytes(imageUri)
            } ?: return Result.failure(IllegalArgumentException("Unable to read selected image."))

            val encryptedMedia = cryptoManager.encryptBytes(
                plainBytes = jpegBytes,
                sessionKey = sessionKey,
                encVersion = chat.encVersion
            )
            val safeCaption = caption.trim().ifBlank { "Photo" }
            val encryptedCaption = cryptoManager.encryptText(
                plaintext = safeCaption,
                sessionKey = sessionKey,
                encVersion = chat.encVersion
            )

            val msgRef = db.collection("chats").document(chat.id)
                .collection("messages").document()
            val payload = mapOf(
                "chatId" to chat.id,
                "senderId" to uid,
                "memberUids" to chat.memberUids,
                "ciphertext" to encryptedCaption.ciphertext.take(16384),
                "iv" to encryptedCaption.iv,
                "encVersion" to encryptedCaption.encVersion,
                "messageType" to "image",
                "mediaBase64" to encryptedMedia.ciphertext.take(250000),
                "mediaIv" to encryptedMedia.iv,
                "readBy" to listOf(uid),
                "edited" to false,
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            msgRef.set(payload).await()
            updateChatLastMessage(chat.id, uid, encryptedCaption, "image")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    private suspend fun updateChatLastMessage(
        chatId: String,
        senderId: String,
        encrypted: EncryptedPayload,
        messageType: String
    ) {
        val previewCipher = encrypted.ciphertext.take(4096)
        db.collection("chats").document(chatId).update(
            mapOf(
                "lastMessageCiphertext" to previewCipher,
                "lastMessageIv" to encrypted.iv,
                "lastMessageSenderId" to senderId,
                "lastMessageType" to messageType,
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    suspend fun editMessage(
        chat: ChatDoc,
        messageId: String,
        sessionKey: SecretKey,
        newText: String
    ): Result<Unit> {
        val docPath = "chats/${chat.id}/messages/$messageId"
        return try {
            requireUserId()
            val encrypted = cryptoManager.encryptText(
                plaintext = newText.trim(),
                sessionKey = sessionKey,
                encVersion = chat.encVersion
            )
            db.document(docPath).update(
                mapOf(
                    "ciphertext" to encrypted.ciphertext,
                    "iv" to encrypted.iv,
                    "edited" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteMessageForEveryone(
        chat: ChatDoc,
        messageId: String,
        sessionKey: SecretKey
    ): Result<Unit> {
        val docPath = "chats/${chat.id}/messages/$messageId"
        return try {
            requireUserId()
            val tombstone = cryptoManager.encryptText(
                plaintext = "[deleted]",
                sessionKey = sessionKey,
                encVersion = chat.encVersion
            )
            db.document(docPath).update(
                mapOf(
                    "ciphertext" to tombstone.ciphertext,
                    "iv" to tombstone.iv,
                    "deleted" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleReaction(
        chatId: String,
        messageId: String,
        existingReactions: Map<String, String>,
        emoji: String
    ): Result<Unit> {
        val docPath = "chats/$chatId/messages/$messageId"
        return try {
            val uid = requireUserId()
            val updated = existingReactions.toMutableMap()
            if (updated[uid] == emoji) {
                updated.remove(uid)
            } else {
                updated[uid] = emoji
            }
            db.document(docPath).update(
                mapOf(
                    "reactions" to updated,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markMessagesAsRead(
        chatId: String,
        unreadMessageIds: List<String>
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            if (unreadMessageIds.isEmpty()) return Result.success(Unit)
            val batch = db.batch()
            unreadMessageIds.take(25).forEach { msgId ->
                val ref = db.collection("chats").document(chatId)
                    .collection("messages").document(msgId)
                batch.update(
                    ref,
                    mapOf(
                        "readBy" to FieldValue.arrayUnion(uid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId/messages")
            Result.failure(e)
        }
    }

    // ---- Status Updates ----

    suspend fun postStatusUpdate(
        authorName: String,
        caption: String,
        bgColorHex: String,
        visibleToUids: List<String>
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val safeCaption = caption.trim().take(280)
            require(safeCaption.isNotEmpty()) { "Status caption cannot be empty." }
            val allowed = (visibleToUids + uid).distinct().take(50)

            val docRef = db.collection("statuses").document()
            val payload = mapOf(
                "authorId" to uid,
                "authorName" to authorName.trim().ifBlank { "Ayeconet User" }.take(60),
                "caption" to safeCaption,
                "bgColorHex" to bgColorHex.take(9),
                "visibleToUids" to allowed,
                "viewerUids" to listOf(uid),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "statuses")
            Result.failure(e)
        }
    }

    suspend fun markStatusViewed(statusId: String): Result<Unit> {
        val docPath = "statuses/$statusId"
        return try {
            val uid = requireUserId()
            db.document(docPath).update(
                mapOf(
                    "viewerUids" to FieldValue.arrayUnion(uid),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // ---- Call Logs ----

    suspend fun logCall(
        peerUid: String,
        peerName: String,
        callType: String,
        durationSeconds: Long
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("call_logs").document()
            val payload = mapOf(
                "peerUid" to peerUid.take(128),
                "peerName" to peerName.trim().ifBlank { "Ayeconet Contact" }.take(60),
                "callType" to if (callType == "video") "video" else "voice",
                "direction" to "outgoing",
                "durationSeconds" to durationSeconds.coerceIn(0L, 86400L),
                "encrypted" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/call_logs")
            Result.failure(e)
        }
    }

    // ---- Verified Contacts ----

    suspend fun toggleContactVerification(
        peerUid: String,
        fingerprint: String,
        currentlyVerified: Boolean
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
                .collection("verified_contacts").document(peerUid)
            if (currentlyVerified) {
                ref.delete().await()
            } else {
                val payload = mapOf(
                    "peerUid" to peerUid,
                    "fingerprint" to fingerprint.take(120),
                    "verifiedAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/verified_contacts/$peerUid")
            Result.failure(e)
        }
    }

    // ---- Helpers ----

    private fun logFlowError(uid: String, error: Throwable, op: OperationType, path: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val ex = firestoreError ?: (error as? Exception)
        if (ex != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(ex, op, path)
        }
        throw error
    }

    private fun compressUriToThumbnailBytes(uri: Uri): ByteArray? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: return null

        val maxDim = 384
        var sampleSize = 1
        while (boundsOpts.outWidth / sampleSize > maxDim * 2 ||
            boundsOpts.outHeight / sampleSize > maxDim * 2
        ) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val rawBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val ratio = minOf(
            maxDim.toFloat() / rawBitmap.width.toFloat(),
            maxDim.toFloat() / rawBitmap.height.toFloat(),
            1f
        )
        val targetW = (rawBitmap.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (rawBitmap.height * ratio).toInt().coerceAtLeast(1)
        val scaled = if (targetW != rawBitmap.width || targetH != rawBitmap.height) {
            Bitmap.createScaledBitmap(rawBitmap, targetW, targetH, true)
        } else rawBitmap

        var quality = 74
        var bytes: ByteArray
        do {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            bytes = out.toByteArray()
            quality -= 12
        } while (bytes.size > 140_000 && quality >= 28)

        if (scaled !== rawBitmap) scaled.recycle()
        rawBitmap.recycle()
        return bytes
    }

    private fun buildHandle(name: String, uid: String): String {
        val base = name.lowercase().replace(Regex("[^a-z0-9]"), "").take(20).ifBlank { "user" }
        val suffix = uid.takeLast(4).lowercase()
        return "${base}_$suffix".take(32)
    }
}
