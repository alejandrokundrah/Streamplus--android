package com.nuvio.app.core.network

import com.nuvio.app.core.auth.AuthStorage
import com.nuvio.app.core.build.AppVersionConfig
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.http.Headers
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class AppwriteException(
    val statusCode: Int,
    val type: String?,
    override val message: String,
) : Exception(message)

@Serializable
data class AppwriteUser(
    @SerialName("\$id") val id: String,
    val email: String = "",
    val name: String = "",
)

@Serializable
private data class AppwriteErrorResponse(
    val message: String = "",
    val code: Int = 0,
    val type: String? = null,
)

object AppwriteQuery {
    fun equal(attribute: String, value: String): String =
        buildJsonObject {
            put("method", "equal")
            put("attribute", attribute)
            put("values", buildJsonArray { add(JsonPrimitive(value)) })
        }.toString()

    fun equal(attribute: String, value: Int): String =
        buildJsonObject {
            put("method", "equal")
            put("attribute", attribute)
            put("values", buildJsonArray { add(JsonPrimitive(value)) })
        }.toString()

    fun greaterThan(attribute: String, value: Long): String =
        buildJsonObject {
            put("method", "greaterThan")
            put("attribute", attribute)
            put("values", buildJsonArray { add(JsonPrimitive(value)) })
        }.toString()

    fun orderDesc(attribute: String): String =
        buildJsonObject {
            put("method", "orderDesc")
            put("attribute", attribute)
        }.toString()

    fun limit(value: Int): String =
        buildJsonObject {
            put("method", "limit")
            put("values", buildJsonArray { add(JsonPrimitive(value)) })
        }.toString()

    fun offset(value: Int): String =
        buildJsonObject {
            put("method", "offset")
            put("values", buildJsonArray { add(JsonPrimitive(value)) })
        }.toString()
}

object AppwriteClient {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val clientLock = SynchronizedObject()
    private var cachedClient: HttpClient? = null

    private val http: HttpClient
        get() = synchronized(clientLock) {
            cachedClient ?: createApiHttpClient().also { cachedClient = it }
        }

    private val userAgent: String
        get() = "StreamplusMobile/${AppVersionConfig.VERSION_NAME.ifBlank { "dev" }}"

    private fun baseUrl(): String =
        AppwriteConfig.ENDPOINT.trimEnd('/')

    private fun tablesBaseUrl(tableId: String): String =
        "${baseUrl()}/tablesdb/${AppwriteConfig.DATABASE_ID}/tables/$tableId/rows"

    suspend fun uploadProfileAvatar(
        fileName: String,
        contentType: String,
        bytes: ByteArray,
    ): String {
        require(bytes.isNotEmpty()) { "Avatar image is empty" }
        val response = http.post(
            "${baseUrl()}/storage/buckets/${AppwriteConfig.BUCKET_PROFILE_AVATARS}/files",
        ) {
            applyAppwriteHeaders(includeSession = true)
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append("fileId", "unique()")
                        append("permissions[]", "read(\"any\")")
                        append("file", bytes, Headers.build {
                            append(HttpHeaders.ContentDisposition, "form-data; name=\"file\"; filename=\"$fileName\"")
                            append(HttpHeaders.ContentType, contentType)
                        })
                    },
                ),
            )
        }
        val body = response.requireSuccess()
        val fileId = json.parseToJsonElement(body).jsonObject["\$id"]?.jsonPrimitive?.content
            ?: throw AppwriteException(500, "missing_file_id", "Appwrite did not return an avatar file id")
        return "${baseUrl()}/storage/buckets/${AppwriteConfig.BUCKET_PROFILE_AVATARS}/files/$fileId/view?project=${AppwriteConfig.PROJECT_ID}"
    }

    private fun io.ktor.client.request.HttpRequestBuilder.applyAppwriteHeaders(includeSession: Boolean = true) {
        header("X-Appwrite-Project", AppwriteConfig.PROJECT_ID)
        header(HttpHeaders.UserAgent, userAgent)
        if (includeSession) {
            AuthStorage.loadAppwriteSession()?.takeIf { it.isNotBlank() }?.let { session ->
                header("X-Fallback-Cookies", session)
            }
        }
    }

    private suspend fun HttpResponse.requireSuccess(): String {
        val body = bodyAsText()
        if (status.isSuccess()) return body
        val parsed = runCatching { json.decodeFromString<AppwriteErrorResponse>(body) }.getOrNull()
        val msg = parsed?.message?.takeIf { it.isNotBlank() }
            ?: "Appwrite request failed with status ${status.value}"
        throw AppwriteException(
            statusCode = status.value,
            type = parsed?.type,
            message = msg,
        )
    }

    suspend fun createAccount(email: String, password: String, name: String? = null): AppwriteUser {
        val payload = buildJsonObject {
            put("userId", "unique()")
            put("email", email.trim())
            put("password", password)
            if (!name.isNullOrBlank()) {
                put("name", name.trim())
            }
        }
        val response = http.post("${baseUrl()}/account") {
            applyAppwriteHeaders(includeSession = false)
            contentType(ContentType.Application.Json)
            setBody(payload.toString())
        }
        val body = response.requireSuccess()
        return json.decodeFromString(body)
    }

    suspend fun createEmailSession(email: String, password: String): AppwriteUser {
        val payload = buildJsonObject {
            put("email", email.trim())
            put("password", password)
        }
        val response = http.post("${baseUrl()}/account/sessions/email") {
            applyAppwriteHeaders(includeSession = false)
            contentType(ContentType.Application.Json)
            setBody(payload.toString())
        }
        response.requireSuccess()
        val fallbackCookie = extractSessionCookieJson(response)
            ?: throw AppwriteException(
                statusCode = 500,
                type = "missing_session_cookie",
                message = "Appwrite did not return a session token",
            )
        AuthStorage.saveAppwriteSession(fallbackCookie)
        return getAccount()
    }

    suspend fun getAccount(): AppwriteUser {
        val response = http.get("${baseUrl()}/account") {
            applyAppwriteHeaders(includeSession = true)
        }
        val body = response.requireSuccess()
        return json.decodeFromString(body)
    }

    suspend fun deleteCurrentSession() {
        runCatching {
            val response = http.delete("${baseUrl()}/account/sessions/current") {
                applyAppwriteHeaders(includeSession = true)
            }
            response.requireSuccess()
        }
        AuthStorage.clearAppwriteSession()
    }

    suspend fun listRows(tableId: String, queries: List<String> = emptyList()): List<JsonObject> {
        val response = http.get(tablesBaseUrl(tableId)) {
            applyAppwriteHeaders(includeSession = true)
            queries.forEach { query ->
                parameter("queries[]", query)
            }
        }
        val body = response.requireSuccess()
        val root = json.parseToJsonElement(body).jsonObject
        val rowsArray: JsonArray = root["rows"]?.jsonArray ?: return emptyList()
        return rowsArray.map { it.jsonObject }
    }

    suspend fun createRow(
        tableId: String,
        data: JsonObject,
        userId: String,
        rowId: String = "unique()",
    ): JsonObject {
        val payload = buildJsonObject {
            put("rowId", rowId)
            put("data", data)
            put(
                "permissions",
                buildJsonArray {
                    add(JsonPrimitive("read(\"user:$userId\")"))
                    add(JsonPrimitive("update(\"user:$userId\")"))
                    add(JsonPrimitive("delete(\"user:$userId\")"))
                },
            )
        }
        val response = http.post(tablesBaseUrl(tableId)) {
            applyAppwriteHeaders(includeSession = true)
            contentType(ContentType.Application.Json)
            setBody(payload.toString())
        }
        val body = response.requireSuccess()
        return json.parseToJsonElement(body).jsonObject
    }

    suspend fun updateRow(
        tableId: String,
        rowId: String,
        data: JsonObject,
    ): JsonObject {
        val payload = buildJsonObject {
            put("data", data)
        }
        val response = http.patch("${tablesBaseUrl(tableId)}/$rowId") {
            applyAppwriteHeaders(includeSession = true)
            contentType(ContentType.Application.Json)
            setBody(payload.toString())
        }
        val body = response.requireSuccess()
        return json.parseToJsonElement(body).jsonObject
    }

    suspend fun upsertProfileRow(
        tableId: String,
        userId: String,
        profileId: Int,
        data: JsonObject,
    ): JsonObject {
        val existing = listRows(
            tableId = tableId,
            queries = listOf(
                AppwriteQuery.equal("userId", userId),
                AppwriteQuery.equal("profileId", profileId),
                AppwriteQuery.limit(1),
            ),
        ).firstOrNull()
        val existingId = existing?.get("\$id")?.jsonPrimitive?.content
        return if (!existingId.isNullOrBlank()) {
            updateRow(tableId, existingId, data)
        } else {
            createRow(tableId, data, userId)
        }
    }

    suspend fun deleteRow(tableId: String, rowId: String) {
        val response = http.delete("${tablesBaseUrl(tableId)}/$rowId") {
            applyAppwriteHeaders(includeSession = true)
        }
        response.requireSuccess()
    }

    suspend fun deleteMatchingRows(
        tableId: String,
        queries: List<String>,
    ) {
        while (true) {
            val rows = listRows(tableId, queries + AppwriteQuery.limit(100))
            if (rows.isEmpty()) break
            for (row in rows) {
                val id = row["\$id"]?.jsonPrimitive?.content ?: continue
                deleteRow(tableId, id)
            }
            if (rows.size < 100) break
        }
    }

    private fun extractSessionCookieJson(response: HttpResponse): String? {
        val fallback = response.headers["X-Fallback-Cookies"]?.trim()
        if (!fallback.isNullOrBlank()) return fallback

        val cookieName = "a_session_${AppwriteConfig.PROJECT_ID}"
        val setCookies = response.headers.getAll(HttpHeaders.SetCookie).orEmpty()
        for (header in setCookies) {
            val prefix = "$cookieName="
            val start = header.indexOf(prefix)
            if (start >= 0) {
                val valueStart = start + prefix.length
                val end = header.indexOf(';', valueStart).let { if (it >= 0) it else header.length }
                val token = header.substring(valueStart, end).trim()
                if (token.isNotEmpty()) {
                    return buildJsonObject { put(cookieName, token) }.toString()
                }
            }
        }
        return null
    }
}
