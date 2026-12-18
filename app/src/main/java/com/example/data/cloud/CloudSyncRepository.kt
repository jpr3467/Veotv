package com.example.data.cloud

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class CloudSyncRepository(
    private val db: FirebaseFirestore,
    private val providedAuth: FirebaseAuth? = null
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth: FirebaseAuth
        get() = providedAuth ?: Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Debes iniciar sesión con Google para sincronizar en la nube.")
    }

    fun observeCloudPlaylists(userId: String): Flow<List<CloudPlaylist>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "La sesión cambió; consulta cancelada." }
        val path = "users/$uid/playlists"
        emitAll(
            db.collection("users").document(uid).collection("playlists")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudPlaylist::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeCloudAddons(userId: String): Flow<List<CloudAddon>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "La sesión cambió; consulta cancelada." }
        val path = "users/$uid/addons"
        emitAll(
            db.collection("users").document(uid).collection("addons")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CloudAddon::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun fetchCloudPlaylists(userId: String): Result<List<CloudPlaylist>> {
        val path = "users/$userId/playlists"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "La sesión cambió; lectura cancelada." }
            val snap = db.collection("users").document(uid).collection("playlists").get().await()
            val items = snap.toObjects(
                CloudPlaylist::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun fetchCloudAddons(userId: String): Result<List<CloudAddon>> {
        val path = "users/$userId/addons"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "La sesión cambió; lectura cancelada." }
            val snap = db.collection("users").document(uid).collection("addons").get().await()
            val items = snap.toObjects(
                CloudAddon::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun upsertPlaylist(
        name: String,
        sourceUrl: String,
        epgUrl: String?,
        userAgent: String?,
        active: Boolean
    ): Result<Unit> {
        val cleanUrl = sourceUrl.trim()
        if (cleanUrl.length !in 8..2048 ||
            (!cleanUrl.startsWith("http://", true) && !cleanUrl.startsWith("https://", true))
        ) {
            return Result.failure(IllegalArgumentException("URL de lista no válida para sincronización."))
        }
        val docId = CloudDocIds.forPlaylistUrl(cleanUrl)
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/playlists/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("playlists").document(docId)
            path = docRef.path

            val cleanName = name.trim().ifBlank { "Lista IPTV" }.take(120)
            val cleanEpg = epgUrl?.trim()?.takeIf { it.isNotBlank() }?.take(2048)
            val cleanUa = userAgent?.trim()?.takeIf { it.isNotBlank() }?.take(512)

            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                val updates = buildMap<String, Any> {
                    put("name", cleanName)
                    put("sourceUrl", cleanUrl)
                    put("active", active)
                    put("updatedAt", FieldValue.serverTimestamp())
                    if (cleanEpg != null) put("epgUrl", cleanEpg)
                    if (cleanUa != null) put("userAgent", cleanUa)
                }
                docRef.update(updates).await()
            } else {
                val payload = linkedMapOf<String, Any?>(
                    "userId" to uid,
                    "name" to cleanName,
                    "sourceUrl" to cleanUrl,
                    "epgUrl" to cleanEpg,
                    "userAgent" to cleanUa,
                    "active" to active,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePlaylistActive(sourceUrl: String, active: Boolean): Result<Unit> {
        val cleanUrl = sourceUrl.trim()
        if (cleanUrl.length !in 8..2048) return Result.success(Unit)
        val docId = CloudDocIds.forPlaylistUrl(cleanUrl)
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/playlists/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("playlists").document(docId)
            path = docRef.path
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf(
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePlaylist(sourceUrl: String): Result<Unit> {
        val cleanUrl = sourceUrl.trim()
        if (cleanUrl.length !in 8..2048) return Result.success(Unit)
        val docId = CloudDocIds.forPlaylistUrl(cleanUrl)
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/playlists/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("playlists").document(docId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertAddon(
        addonId: String,
        name: String,
        platform: String,
        manifestUrl: String,
        enabled: Boolean
    ): Result<Unit> {
        val cleanUrl = manifestUrl.trim()
        if (cleanUrl.length !in 8..2048 ||
            (!cleanUrl.startsWith("http://", true) && !cleanUrl.startsWith("https://", true))
        ) {
            return Result.failure(IllegalArgumentException("URL del addon no válida para sincronización."))
        }
        val docId = CloudDocIds.forAddonManifest(cleanUrl)
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/addons/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("addons").document(docId)
            path = docRef.path

            val safePlatform = if (platform.equals("NUVIO", ignoreCase = true)) "NUVIO" else "STREMIO"
            val safeAddonId = addonId.trim().ifBlank { docId }.take(200)
            val safeName = name.trim().ifBlank { "Addon" }.take(120)

            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(
                    mapOf(
                        "addonId" to safeAddonId,
                        "name" to safeName,
                        "platform" to safePlatform,
                        "manifestUrl" to cleanUrl,
                        "enabled" to enabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "addonId" to safeAddonId,
                        "name" to safeName,
                        "platform" to safePlatform,
                        "manifestUrl" to cleanUrl,
                        "enabled" to enabled,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateAddonEnabled(manifestUrl: String, enabled: Boolean): Result<Unit> {
        val cleanUrl = manifestUrl.trim()
        if (cleanUrl.length !in 8..2048) return Result.success(Unit)
        val docId = CloudDocIds.forAddonManifest(cleanUrl)
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/addons/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("addons").document(docId)
            path = docRef.path
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf(
                        "enabled" to enabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAddon(manifestUrl: String): Result<Unit> {
        val cleanUrl = manifestUrl.trim()
        if (cleanUrl.length !in 8..2048) return Result.success(Unit)
        val docId = CloudDocIds.forAddonManifest(cleanUrl)
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/addons/$docId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("addons").document(docId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
