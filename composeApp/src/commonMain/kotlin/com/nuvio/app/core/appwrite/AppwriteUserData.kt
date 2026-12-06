package com.nuvio.app.core.appwrite

import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.userId
import io.ktor.http.HttpMethod
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * One document per user and kind of data, e.g. "profiles". The payload is a JSON string owned by
 * the feature that writes it; the document is readable and writable only by that user.
 */
internal object AppwriteUserData {
    private val jsonCodec = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    suspend fun readJson(kind: String): kotlinx.serialization.json.JsonElement? =
        read(kind)?.let { runCatching { jsonCodec.parseToJsonElement(it.payload) }.getOrNull() }

    suspend fun writeJson(kind: String, element: kotlinx.serialization.json.JsonElement) =
        write(kind, element.toString())

    data class Entry(val payload: String, val updatedAt: String)

    private fun documentId(userId: String, kind: String) = "${userId}_$kind"

    private fun documentPath(userId: String, kind: String) =
        "/databases/${AppwriteConfig.DATABASE_ID}/collections/${AppwriteConfig.USER_DATA_COLLECTION_ID}" +
            "/documents/${documentId(userId, kind)}"

    private fun requireUserId(): String =
        AuthRepository.state.value.userId ?: throw IllegalStateException("Not signed in")

    suspend fun read(kind: String): Entry? {
        val userId = requireUserId()
        return try {
            val doc = AppwriteClient.request(HttpMethod.Get, documentPath(userId, kind))
            val payload = doc["payload"]?.jsonPrimitive?.contentOrNull ?: return null
            Entry(payload, doc["\$updatedAt"]?.jsonPrimitive?.contentOrNull.orEmpty())
        } catch (e: AppwriteException) {
            if (e.code == 404) null else throw e
        }
    }

    /** Creates the document on first write, otherwise replaces its payload. */
    suspend fun write(kind: String, payload: String) {
        val userId = requireUserId()
        val data = buildJsonObject {
            put("userId", userId)
            put("kind", kind)
            put("payload", payload)
        }
        try {
            AppwriteClient.request(
                HttpMethod.Patch,
                documentPath(userId, kind),
                buildJsonObject { put("data", data) },
            )
        } catch (e: AppwriteException) {
            if (e.code != 404) throw e
            val own = "user:$userId"
            AppwriteClient.request(
                HttpMethod.Post,
                "/databases/${AppwriteConfig.DATABASE_ID}/collections/${AppwriteConfig.USER_DATA_COLLECTION_ID}/documents",
                buildJsonObject {
                    put("documentId", documentId(userId, kind))
                    put("data", data)
                    put(
                        "permissions",
                        JsonArray(
                            listOf("read", "update", "delete").map { JsonPrimitive("""$it("$own")""") },
                        ),
                    )
                },
            )
        }
    }

    suspend fun delete(kind: String) {
        val userId = requireUserId()
        try {
            AppwriteClient.request(HttpMethod.Delete, documentPath(userId, kind))
        } catch (e: AppwriteException) {
            if (e.code != 404) throw e
        }
    }
}
