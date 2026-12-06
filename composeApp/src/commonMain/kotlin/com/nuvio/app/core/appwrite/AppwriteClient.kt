package com.nuvio.app.core.appwrite

import com.nuvio.app.core.auth.AuthStorage
import com.nuvio.app.core.network.createApiHttpClient
import com.nuvio.app.isIos
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.content.TextContent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class AppwriteException(
    val code: Int,
    val type: String,
    message: String,
) : Exception(message)

internal object AppwriteSessionKeys {
    const val FALLBACK_COOKIES = "appwrite_fallback_cookies"
    const val USER_ID = "appwrite_user_id"
    const val EMAIL = "appwrite_email"
}

/** Minimal Appwrite REST client. The session travels in the `X-Fallback-Cookies` header, as in Appwrite's web SDK. */
internal object AppwriteClient {
    private val http by lazy { createApiHttpClient() }
    private val json = Json { ignoreUnknownKeys = true }

    fun hasSession(): Boolean = !AuthStorage.loadString(AppwriteSessionKeys.FALLBACK_COOKIES).isNullOrBlank()

    fun clearSession() {
        AuthStorage.clearString(AppwriteSessionKeys.FALLBACK_COOKIES)
    }

    /** Returns the response body as an object (empty for 204). Throws [AppwriteException] on any error status. */
    suspend fun request(
        method: HttpMethod,
        path: String,
        body: JsonObject? = null,
        saveSession: Boolean = false,
    ): JsonObject {
        val response: HttpResponse = http.request {
            this.method = method
            url(AppwriteConfig.ENDPOINT + path)
            header("X-Appwrite-Project", AppwriteConfig.PROJECT_ID)
            header("Origin", originHeader())
            AuthStorage.loadString(AppwriteSessionKeys.FALLBACK_COOKIES)?.takeIf { it.isNotBlank() }?.let {
                header("X-Fallback-Cookies", it)
            }
            if (body != null) setBody(TextContent(body.toString(), ContentType.Application.Json))
        }
        val text = response.bodyAsText()
        val status = response.status.value
        if (status !in 200..299) throw parseError(status, text)

        if (saveSession) {
            val cookies = response.headers["X-Fallback-Cookies"]
                ?: json.parseToJsonElementOrNull(text)?.let(::secretFallback)
            if (!cookies.isNullOrBlank()) AuthStorage.saveString(AppwriteSessionKeys.FALLBACK_COOKIES, cookies)
        }
        if (text.isBlank()) return JsonObject(emptyMap())
        return runCatching { json.parseToJsonElement(text).jsonObject }.getOrDefault(JsonObject(emptyMap()))
    }

    /** Uploads a public-readable file to [bucketId] and returns its new file id. */
    suspend fun uploadPublicFile(
        bucketId: String,
        ownerUserId: String,
        bytes: ByteArray,
        fileName: String,
        mimeType: String,
    ): String {
        val fileId = "unique()"
        val response: HttpResponse = http.request {
            method = HttpMethod.Post
            url("${AppwriteConfig.ENDPOINT}/storage/buckets/$bucketId/files")
            header("X-Appwrite-Project", AppwriteConfig.PROJECT_ID)
            header("Origin", originHeader())
            AuthStorage.loadString(AppwriteSessionKeys.FALLBACK_COOKIES)?.takeIf { it.isNotBlank() }?.let {
                header("X-Fallback-Cookies", it)
            }
            setBody(
                MultiPartFormDataContent(
                    formData {
                        append("fileId", fileId)
                        append("permissions[]", "read(\"any\")")
                        append("permissions[]", "update(\"user:$ownerUserId\")")
                        append("permissions[]", "delete(\"user:$ownerUserId\")")
                        append(
                            "file",
                            bytes,
                            Headers.build {
                                append(HttpHeaders.ContentType, mimeType)
                                append(HttpHeaders.ContentDisposition, "filename=\"$fileName\"")
                            },
                        )
                    },
                ),
            )
        }
        val text = response.bodyAsText()
        if (response.status.value !in 200..299) throw parseError(response.status.value, text)
        return json.parseToJsonElement(text).jsonObject["\$id"]?.jsonPrimitive?.contentOrNull
            ?: throw AppwriteException(500, "", "Upload returned no file id")
    }

    private fun originHeader(): String =
        (if (isIos) "appwrite-ios://" else "appwrite-android://") + AppwriteConfig.PLATFORM_ID

    private fun secretFallback(element: kotlinx.serialization.json.JsonElement): String? {
        val secret = (element as? JsonObject)?.get("secret")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            ?: return null
        return JsonObject(mapOf("a_session_${AppwriteConfig.PROJECT_ID}" to JsonPrimitive(secret))).toString()
    }

    private fun Json.parseToJsonElementOrNull(text: String) =
        runCatching { parseToJsonElement(text) }.getOrNull()
}

internal fun parseError(status: Int, text: String): AppwriteException {
    val obj = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
    val message = obj?.get("message")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        ?: "Request failed ($status)"
    val type = obj?.get("type")?.jsonPrimitive?.contentOrNull.orEmpty()
    val code = obj?.get("code")?.jsonPrimitive?.intOrNull ?: status
    return AppwriteException(code = code, type = type, message = message)
}
