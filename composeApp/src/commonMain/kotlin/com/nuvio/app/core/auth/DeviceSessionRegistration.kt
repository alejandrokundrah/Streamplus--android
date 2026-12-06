package com.nuvio.app.core.auth

import co.touchlab.kermit.Logger
import com.nuvio.app.core.build.AppVersionConfig
import com.nuvio.app.core.network.AppwriteClient
import com.nuvio.app.core.network.AppwriteConfig
import com.nuvio.app.core.network.AppwriteQuery
import com.nuvio.app.core.sync.SyncClientIdentity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val CLIENT_NAME = "Streamplus Mobile"
private val REGISTRATION_INTERVAL = 15.minutes

internal data class DeviceClientMetadata(
    val deviceName: String,
    val platform: String,
)

internal expect fun currentDeviceClientMetadata(): DeviceClientMetadata

object DeviceSessionRegistration {
    private val log = Logger.withTag("DeviceSessionRegistration")
    private val registrationMutex = Mutex()
    private var lastRegistration: TimeMark? = null

    @OptIn(ExperimentalTime::class)
    suspend fun registerIfAuthenticated(force: Boolean = false): Boolean {
        val authState = AuthRepository.state.value as? AuthState.Authenticated ?: return false
        if (authState.isAnonymous) return false

        return registrationMutex.withLock {
            if (!force && lastRegistration?.elapsedNow()?.let { it < REGISTRATION_INTERVAL } == true) {
                return@withLock true
            }

            val installationId = SyncClientIdentity.currentClientId()
            val metadata = currentDeviceClientMetadata()
            val data = buildJsonObject {
                put("userId", authState.userId)
                put("installationId", installationId)
                put("clientName", CLIENT_NAME)
                put("clientVersion", AppVersionConfig.VERSION_NAME)
                put("platform", metadata.platform)
                put("deviceName", metadata.deviceName)
                put("lastSeenAt", Clock.System.now().toString())
            }

            try {
                val existing = AppwriteClient.listRows(
                    tableId = AppwriteConfig.TABLE_DEVICES,
                    queries = listOf(
                        AppwriteQuery.equal("userId", authState.userId),
                        AppwriteQuery.equal("installationId", installationId),
                        AppwriteQuery.limit(1),
                    ),
                ).firstOrNull()
                val existingId = existing?.get("\$id")?.jsonPrimitive?.content
                if (!existingId.isNullOrBlank()) {
                    AppwriteClient.updateRow(AppwriteConfig.TABLE_DEVICES, existingId, data)
                } else {
                    AppwriteClient.createRow(AppwriteConfig.TABLE_DEVICES, data, authState.userId)
                }
                lastRegistration = TimeSource.Monotonic.markNow()
                true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                log.w(error) { "Device session registration failed" }
                false
            }
        }
    }
}

internal fun buildDeviceRegistrationParams(
    installationId: String,
    clientVersion: String,
    metadata: DeviceClientMetadata,
): JsonObject = buildJsonObject {
    put("p_installation_id", installationId)
    put("p_client_name", CLIENT_NAME)
    put("p_client_version", clientVersion)
    put("p_platform", metadata.platform)
    put("p_device_name", metadata.deviceName)
}

internal fun formatDeviceName(
    manufacturer: String,
    model: String,
    fallback: String,
): String {
    val normalizedManufacturer = manufacturer.trim()
    val normalizedModel = model.trim()

    return when {
        normalizedModel.isBlank() -> fallback
        normalizedManufacturer.isBlank() -> normalizedModel
        normalizedModel.startsWith(normalizedManufacturer, ignoreCase = true) -> normalizedModel
        else -> "$normalizedManufacturer $normalizedModel"
    }
}
