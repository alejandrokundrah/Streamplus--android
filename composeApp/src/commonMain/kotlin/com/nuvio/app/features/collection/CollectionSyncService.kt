package com.nuvio.app.features.collection

import co.touchlab.kermit.Logger
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.auth.userId
import com.nuvio.app.core.network.AppwriteClient
import com.nuvio.app.core.network.AppwriteConfig
import com.nuvio.app.core.network.AppwriteQuery
import com.nuvio.app.features.profiles.ProfileRepository
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

object CollectionSyncService {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log = Logger.withTag("CollectionSyncService")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private const val PUSH_DEBOUNCE_MS = 1500L

    @Volatile
    var isSyncingFromRemote: Boolean = false

    private var pushJob: Job? = null
    private var observeJob: Job? = null

    fun startObserving() {
        if (observeJob?.isActive == true) return
        observeLocalChangesAndPush()
    }

    suspend fun pullFromServer(profileId: Int) {
        if (ProfileRepository.activeProfileId != profileId) return
        runCatching {
            val userId = AuthRepository.state.value.userId ?: return@runCatching
            val row = AppwriteClient.listRows(
                tableId = AppwriteConfig.TABLE_COLLECTIONS,
                queries = listOf(
                    AppwriteQuery.equal("userId", userId),
                    AppwriteQuery.equal("profileId", profileId),
                    AppwriteQuery.limit(1),
                ),
            ).firstOrNull()
            if (ProfileRepository.activeProfileId != profileId) return@runCatching
            val remoteJson = row?.get("collectionsJson")?.jsonPrimitive?.content

            if (remoteJson.isNullOrBlank()) {
                log.i { "pullFromServer — no remote collections found" }
                return
            }

            val remoteCollectionsJson = runCatching {
                json.parseToJsonElement(remoteJson)
            }.getOrDefault(JsonArray(emptyList()))
            val localJson = CollectionRepository.exportToJson()
            if (ProfileRepository.activeProfileId != profileId) return@runCatching

            if (remoteJson == localJson) {
                log.d { "pullFromServer — remote matches local, no update needed" }
                return
            }

            val remoteCollections = runCatching {
                json.decodeFromString<List<Collection>>(remoteJson)
            }.getOrNull()

            if (remoteCollections != null) {
                if (ProfileRepository.activeProfileId != profileId) return@runCatching
                isSyncingFromRemote = true
                CollectionRepository.applyFromRemote(remoteCollections, remoteCollectionsJson)
                isSyncingFromRemote = false
                log.i { "pullFromServer — applied ${remoteCollections.size} collections from remote" }
            } else {
                log.w { "pullFromServer — failed to parse remote collections JSON" }
            }
        }.onFailure { e ->
            isSyncingFromRemote = false
            log.e(e) { "pullFromServer — FAILED" }
        }
    }

    fun triggerPush() {
        pushJob?.cancel()
        pushJob = scope.launch {
            val profileId = ProfileRepository.activeProfileId
            delay(500)
            if (ProfileRepository.activeProfileId != profileId) return@launch
            if (isSyncingFromRemote) return@launch
            val authState = AuthRepository.state.value
            if (authState !is AuthState.Authenticated || authState.isAnonymous) return@launch
            pushToRemote(profileId)
        }
    }

    @OptIn(ExperimentalTime::class)
    private suspend fun pushToRemote(profileId: Int) {
        runCatching {
            val userId = AuthRepository.state.value.userId ?: return@runCatching
            if (ProfileRepository.activeProfileId != profileId) return@runCatching
            val collectionsJson = CollectionRepository.exportToJson()
            if (ProfileRepository.activeProfileId != profileId) return@runCatching

            val data = buildJsonObject {
                put("userId", userId)
                put("profileId", profileId)
                put("collectionsJson", collectionsJson)
                put("updatedAt", Clock.System.now().toString())
            }
            AppwriteClient.upsertProfileRow(
                tableId = AppwriteConfig.TABLE_COLLECTIONS,
                userId = userId,
                profileId = profileId,
                data = data,
            )
            log.d { "pushToRemote — success" }
        }.onFailure { e ->
            log.e(e) { "pushToRemote — FAILED" }
        }
    }

    @OptIn(FlowPreview::class)
    private fun observeLocalChangesAndPush() {
        observeJob = scope.launch {
            CollectionRepository.localChangeEvents
                .debounce(PUSH_DEBOUNCE_MS)
                .collect {
                    val profileId = ProfileRepository.activeProfileId
                    if (isSyncingFromRemote) return@collect
                    val authState = AuthRepository.state.value
                    if (authState !is AuthState.Authenticated || authState.isAnonymous) return@collect
                    pushToRemote(profileId)
                }
        }
    }
}
