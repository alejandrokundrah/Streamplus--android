package com.nuvio.app.features.profiles

import co.touchlab.kermit.Logger
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.auth.isAnonymous
import com.nuvio.app.core.auth.userId
import com.nuvio.app.core.network.AppwriteClient
import com.nuvio.app.core.network.AppwriteConfig
import com.nuvio.app.core.network.AppwriteQuery
import com.nuvio.app.core.poster.CustomPosterUrlRepository
import com.nuvio.app.core.sync.ProfileSettingsSync
import com.nuvio.app.core.tracking.ensureTrackingProvidersRegistered
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.collection.CollectionMobileSettingsRepository
import com.nuvio.app.features.collection.CollectionRepository
import com.nuvio.app.features.downloads.DownloadsRepository
import com.nuvio.app.features.details.MetaScreenSettingsRepository
import com.nuvio.app.features.home.HomeCatalogSettingsRepository
import com.nuvio.app.features.home.HomeRepository
import com.nuvio.app.core.ui.CardDepthStyleRepository
import com.nuvio.app.core.ui.PosterCardStyleRepository
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.library.LibraryDisplaySettingsRepository
import com.nuvio.app.features.mdblist.MdbListSettingsRepository
import com.nuvio.app.features.notifications.EpisodeReleaseNotificationsRepository
import com.nuvio.app.features.p2p.P2pSettingsRepository
import com.nuvio.app.features.player.PlayerSettingsRepository
import com.nuvio.app.features.plugins.PluginRepository
import com.nuvio.app.features.search.SearchHistoryRepository
import com.nuvio.app.features.search.SearchRepository
import com.nuvio.app.features.servers.ServerRepository
import com.nuvio.app.features.settings.ThemeSettingsRepository
import com.nuvio.app.features.streams.StreamBadgeSettingsRepository
import com.nuvio.app.features.tracking.TrackingProviderRegistry
import com.nuvio.app.features.tracking.TrackingSettingsRepository
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import com.nuvio.app.features.usenet.UsenetRepository
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watchprogress.ContinueWatchingPreferencesRepository
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

@Serializable
private data class StoredProfilePayload(
    val userId: String,
    val activeProfileIndex: Int = 1,
    val hasEverSelectedProfile: Boolean = false,
    val rememberLastProfileEnabled: Boolean = false,
    val profiles: List<NuvioProfile> = emptyList(),
)

object ProfileRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log = Logger.withTag("ProfileRepository")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private fun localizedString(resource: StringResource): String = runBlocking { getString(resource) }

    private val _state = MutableStateFlow(ProfileState())
    val state: StateFlow<ProfileState> = _state.asStateFlow()

    private var activeProfileIndex: Int = 1
    private var loadedCacheForUserId: String? = null

    val activeProfileId: Int get() = activeProfileIndex

    fun setRememberLastProfileEnabled(enabled: Boolean) {
        if (_state.value.rememberLastProfileEnabled == enabled) return

        _state.value = _state.value.copy(rememberLastProfileEnabled = enabled)
        persist()
    }

    fun loadCachedProfiles(): Boolean {
        val stored = decodeStoredPayload() ?: return false
        loadedCacheForUserId = stored.userId
        applyStoredPayload(stored)
        ThemeSettingsRepository.onProfileChanged()
        return _state.value.profiles.isNotEmpty()
    }

    fun ensureLoaded(userId: String) {
        if (loadedCacheForUserId == userId && _state.value.isLoaded) return

        val stored = decodeStoredPayload()
        loadedCacheForUserId = userId
        if (stored == null) {
            _state.value = ProfileState()
            activeProfileIndex = 1
            return
        }

        if (stored.userId != userId) {
            _state.value = ProfileState()
            activeProfileIndex = 1
            return
        }

        applyStoredPayload(stored)
    }

    fun clearInMemory() {
        loadedCacheForUserId = null
        activeProfileIndex = 1
        _state.value = ProfileState()
    }

    suspend fun pullProfiles() {
        if (AuthRepository.state.value.isAnonymous) {
            if (!_state.value.isLoaded) {
                _state.value = _state.value.copy(isLoaded = true)
            }
            return
        }
        try {
            val userId = AuthRepository.state.value.userId ?: return
            val rows = AppwriteClient.listRows(
                tableId = AppwriteConfig.TABLE_PROFILES,
                queries = listOf(
                    AppwriteQuery.equal("userId", userId),
                    AppwriteQuery.limit(20),
                ),
            )
            val profiles = rows.mapNotNull { row ->
                val payloadStr = row["payloadJson"]?.jsonPrimitive?.content
                if (!payloadStr.isNullOrBlank()) {
                    // The pinHash column is the source of truth; the saved payload can hold a stale pinEnabled flag.
                    val hasPin = isRealPinHash(row["pinHash"]?.jsonPrimitive?.content)
                    runCatching { json.decodeFromString<NuvioProfile>(payloadStr) }.getOrNull()
                        ?.copy(pinEnabled = hasPin)
                } else {
                    val profileIdx = row["profileId"]?.jsonPrimitive?.content?.toIntOrNull() ?: return@mapNotNull null
                    val name = row["name"]?.jsonPrimitive?.content ?: "Profile $profileIdx"
                    NuvioProfile(
                        id = row["\$id"]?.jsonPrimitive?.content.orEmpty(),
                        userId = userId,
                        profileIndex = profileIdx,
                        name = name,
                        avatarId = row["avatarId"]?.jsonPrimitive?.content,
                        avatarUrl = row["avatarUrl"]?.jsonPrimitive?.content,
                        profileBackgroundId = row["backgroundId"]?.jsonPrimitive?.content,
                        pinEnabled = isRealPinHash(row["pinHash"]?.jsonPrimitive?.content),
                        updatedAt = row["updatedAt"]?.jsonPrimitive?.content.orEmpty(),
                    )
                }
            }
            _state.value = _state.value.copy(
                profiles = profiles.sortedBy { it.profileIndex },
                isLoaded = true,
                activeProfile = profiles.find { it.profileIndex == activeProfileIndex }
                    ?: profiles.firstOrNull(),
            )
            if (_state.value.activeProfile != null) {
                activeProfileIndex = _state.value.activeProfile!!.profileIndex
            }
            persist()
        } catch (e: Throwable) {
            if (AuthRepository.signOutIfSessionInvalid(e, "Profile pull")) return
            log.e(e) { "Failed to pull profiles" }
            if (!_state.value.isLoaded) {
                _state.value = _state.value.copy(isLoaded = true)
            }
        }
    }

    suspend fun preload(profileIndex: Int) {
        coroutineScope {
            launch { runCatching { WatchedRepository.preload(profileIndex) } }
            launch { runCatching { WatchProgressRepository.preload(profileIndex) } }
            if (com.nuvio.app.core.build.AppFeaturePolicy.pluginsEnabled) {
                launch { runCatching { PluginRepository.preload(profileIndex) } }
            }
        }
    }

    fun selectProfile(profileIndex: Int) {
        activeProfileIndex = profileIndex
        CustomPosterUrlRepository.onProfileChanged()
        val selectedProfile = _state.value.profiles.find { it.profileIndex == profileIndex }
        _state.value = _state.value.copy(
            activeProfile = selectedProfile,
            hasEverSelectedProfile = selectedProfile != null || _state.value.hasEverSelectedProfile,
        )
        persist()
        WatchedRepository.onProfileChanged(profileIndex)
        TrackingSettingsRepository.onProfileChanged()
        ensureTrackingProvidersRegistered()
        TrackingProviderRegistry.onProfileChanged()
        LibraryRepository.onProfileChanged(profileIndex)
        LibraryDisplaySettingsRepository.onProfileChanged()
        WatchProgressRepository.onProfileChanged(profileIndex)
        AddonRepository.onProfileChanged(profileIndex)
        if (com.nuvio.app.core.build.AppFeaturePolicy.pluginsEnabled) {
            PluginRepository.onProfileChanged(profileIndex)
        }
        ThemeSettingsRepository.onProfileChanged()
        PosterCardStyleRepository.onProfileChanged()
        CardDepthStyleRepository.onProfileChanged()
        PlayerSettingsRepository.onProfileChanged()
        StreamBadgeSettingsRepository.onProfileChanged()
        P2pSettingsRepository.onProfileChanged()
        UsenetRepository.onProfileChanged()
        HomeCatalogSettingsRepository.onProfileChanged()
        HomeRepository.clear()
        MetaScreenSettingsRepository.onProfileChanged()
        com.nuvio.app.features.shuffle.EpisodeShuffleRepository.onProfileChanged()
        ContinueWatchingPreferencesRepository.onProfileChanged()
        com.nuvio.app.features.watchprogress.ContinueWatchingEnrichmentCache.onProfileChanged()
        EpisodeReleaseNotificationsRepository.onProfileChanged()
        TmdbSettingsRepository.onProfileChanged()
        MdbListSettingsRepository.onProfileChanged()
        SearchHistoryRepository.onProfileChanged()
        SearchRepository.reset()
        CollectionRepository.onProfileChanged()
        CollectionMobileSettingsRepository.onProfileChanged()
        DownloadsRepository.onProfileChanged()
        ServerRepository.onProfileChanged()
        ProfileSettingsSync.onProfileChanged()
    }

    @OptIn(ExperimentalTime::class)
    suspend fun pushProfiles(profiles: List<ProfilePushPayload>) {
        if (AuthRepository.state.value.isAnonymous) {
            applyPayloadsLocally(profiles)
            return
        }
        try {
            val userId = AuthRepository.state.value.userId ?: return
            val existingRows = AppwriteClient.listRows(
                tableId = AppwriteConfig.TABLE_PROFILES,
                queries = listOf(
                    AppwriteQuery.equal("userId", userId),
                    AppwriteQuery.limit(20),
                ),
            ).associateBy { row -> row["profileId"]?.jsonPrimitive?.content?.toIntOrNull() }

            val existingLocalByIndex = _state.value.profiles.associateBy { it.profileIndex }
            val now = Clock.System.now().toString()
            val targetIndices = profiles.map { it.profileIndex }.toSet()

            for ((idx, row) in existingRows) {
                if (idx != null && idx !in targetIndices) {
                    val rowId = row["\$id"]?.jsonPrimitive?.content
                    if (!rowId.isNullOrBlank()) {
                        AppwriteClient.deleteRow(AppwriteConfig.TABLE_PROFILES, rowId)
                    }
                }
            }

            for (payload in profiles) {
                val existingRow = existingRows[payload.profileIndex]
                val existingPinHash = existingRow?.get("pinHash")?.jsonPrimitive?.content
                val existingLocal = existingLocalByIndex[payload.profileIndex]
                val profile = NuvioProfile(
                    id = existingRow?.get("\$id")?.jsonPrimitive?.content.orEmpty(),
                    userId = userId,
                    profileIndex = payload.profileIndex,
                    name = payload.name,
                    avatarColorHex = payload.avatarColorHex,
                    avatarId = payload.avatarId,
                    avatarUrl = payload.avatarUrl,
                    profileBackgroundId = payload.profileBackgroundId,
                    profileBackgroundUrl = payload.profileBackgroundUrl,
                    usesPrimaryAddons = payload.usesPrimaryAddons,
                    usesPrimaryPlugins = payload.usesPrimaryPlugins,
                    pinEnabled = isRealPinHash(existingPinHash),
                    updatedAt = now,
                )
                val data = buildJsonObject {
                    put("userId", userId)
                    put("profileId", payload.profileIndex)
                    put("name", payload.name)
                    payload.avatarId?.let { put("avatarId", it) }
                    payload.avatarUrl?.let { put("avatarUrl", it) }
                    payload.profileBackgroundId?.let { put("backgroundId", it) }
                    put("isKids", false)
                    if (isRealPinHash(existingPinHash)) put("pinHash", existingPinHash!!)
                    put("updatedAt", now)
                    put("payloadJson", json.encodeToString(profile))
                }
                val rowId = existingRow?.get("\$id")?.jsonPrimitive?.content
                if (!rowId.isNullOrBlank()) {
                    AppwriteClient.updateRow(AppwriteConfig.TABLE_PROFILES, rowId, data)
                } else {
                    AppwriteClient.createRow(AppwriteConfig.TABLE_PROFILES, data, userId)
                }
            }
            pullProfiles()
        } catch (e: Throwable) {
            if (AuthRepository.signOutIfSessionInvalid(e, "Profile push")) return
            log.e(e) { "Failed to push profiles" }
        }
    }

    suspend fun createProfile(
        name: String,
        avatarColorHex: String,
        avatarId: String? = null,
        avatarUrl: String? = null,
        usesPrimaryAddons: Boolean = false,
    ) {
        val existing = _state.value.profiles
        val nextIndex = ((1..MAX_PROFILES).toSet() - existing.map { it.profileIndex }.toSet()).minOrNull() ?: return

        val allPayloads = existing.map { profile ->
            ProfilePushPayload(
                profileIndex = profile.profileIndex,
                name = profile.name,
                avatarColorHex = profile.avatarColorHex,
                usesPrimaryAddons = profile.usesPrimaryAddons,
                usesPrimaryPlugins = profile.usesPrimaryPlugins,
                avatarId = profile.avatarId,
                avatarUrl = profile.avatarUrl,
                profileBackgroundId = profile.profileBackgroundId,
                profileBackgroundUrl = profile.profileBackgroundUrl,
            )
        } + ProfilePushPayload(
            profileIndex = nextIndex,
            name = name,
            avatarColorHex = avatarColorHex,
            usesPrimaryAddons = usesPrimaryAddons,
            avatarId = avatarId,
            avatarUrl = avatarUrl,
        )

        pushProfiles(allPayloads)
    }

    suspend fun updateProfile(
        profileIndex: Int,
        name: String,
        avatarColorHex: String,
        avatarId: String? = null,
        avatarUrl: String? = null,
        profileBackgroundId: String? = null,
        profileBackgroundUrl: String? = null,
        usesPrimaryAddons: Boolean = false,
    ) {
        val allPayloads = _state.value.profiles.map { profile ->
            if (profile.profileIndex == profileIndex) {
                ProfilePushPayload(
                    profileIndex = profileIndex,
                    name = name,
                    avatarColorHex = avatarColorHex,
                    usesPrimaryAddons = usesPrimaryAddons,
                    avatarId = avatarId,
                    avatarUrl = avatarUrl,
                    profileBackgroundId = profileBackgroundId,
                    profileBackgroundUrl = profileBackgroundUrl,
                )
            } else {
                ProfilePushPayload(
                    profileIndex = profile.profileIndex,
                    name = profile.name,
                    avatarColorHex = profile.avatarColorHex,
                    usesPrimaryAddons = profile.usesPrimaryAddons,
                    usesPrimaryPlugins = profile.usesPrimaryPlugins,
                    avatarId = profile.avatarId,
                    avatarUrl = profile.avatarUrl,
                    profileBackgroundId = profile.profileBackgroundId,
                    profileBackgroundUrl = profile.profileBackgroundUrl,
                )
            }
        }

        pushProfiles(allPayloads)
    }

    suspend fun deleteProfile(profileIndex: Int) {
        if (AuthRepository.state.value.isAnonymous) {
            val remaining = _state.value.profiles.filter { it.profileIndex != profileIndex }
            ProfilePinCacheStorage.removePayload(profileIndex)
            ServerRepository.removeProfile(profileIndex)
            UsenetRepository.removeProfile(profileIndex)
            _state.value = _state.value.copy(
                profiles = remaining,
                activeProfile = if (_state.value.activeProfile?.profileIndex == profileIndex) remaining.firstOrNull() else _state.value.activeProfile,
            )
            if (_state.value.activeProfile != null) {
                activeProfileIndex = _state.value.activeProfile!!.profileIndex
            }
            persist()
            return
        }
        try {
            val userId = AuthRepository.state.value.userId ?: return
            val profileScopedTables = listOf(
                AppwriteConfig.TABLE_PROFILES,
                AppwriteConfig.TABLE_PROFILE_SETTINGS,
                AppwriteConfig.TABLE_PROVIDER_CREDENTIALS,
                AppwriteConfig.TABLE_MEDIA_SERVERS,
                AppwriteConfig.TABLE_ADDONS,
                AppwriteConfig.TABLE_PLUGINS,
                AppwriteConfig.TABLE_LIBRARY_ITEMS,
                AppwriteConfig.TABLE_WATCH_PROGRESS,
                AppwriteConfig.TABLE_WATCHED_ITEMS,
                AppwriteConfig.TABLE_COLLECTIONS,
                AppwriteConfig.TABLE_HOME_CATALOG_SETTINGS,
                AppwriteConfig.TABLE_CALENDAR_SERIES,
            )
            for (tableId in profileScopedTables) {
                runCatching {
                    AppwriteClient.deleteMatchingRows(
                        tableId = tableId,
                        queries = listOf(
                            AppwriteQuery.equal("userId", userId),
                            AppwriteQuery.equal("profileId", profileIndex),
                        ),
                    )
                }
            }
            ServerRepository.removeProfile(profileIndex)
            UsenetRepository.removeProfile(profileIndex)
            pullProfiles()
        } catch (e: Throwable) {
            if (AuthRepository.signOutIfSessionInvalid(e, "Profile delete")) return
            log.e(e) { "Failed to delete profile $profileIndex" }
        }
    }

    suspend fun verifyPin(profileIndex: Int, pin: String): PinVerifyResult {
        val userId = AuthRepository.state.value.userId
        if (AuthRepository.state.value !is AuthState.Authenticated || userId.isNullOrBlank()) {
            return verifyPinLocally(profileIndex, pin)
        }

        return runCatching {
            val row = AppwriteClient.listRows(
                tableId = AppwriteConfig.TABLE_PROFILES,
                queries = listOf(
                    AppwriteQuery.equal("userId", userId),
                    AppwriteQuery.equal("profileId", profileIndex),
                    AppwriteQuery.limit(1),
                ),
            ).firstOrNull()
            val pinHash = row?.get("pinHash")?.jsonPrimitive?.content
            if (pinHash.isNullOrBlank()) {
                return@runCatching PinVerifyResult(unlocked = true)
            }
            val parts = pinHash.split(':', limit = 2)
            if (parts.size != 2) {
                return@runCatching verifyPinLocally(profileIndex, pin)
            }
            val digest = hashProfilePin(profileIndex = profileIndex, salt = parts[0], pin = pin)
            if (digest == parts[1]) {
                rememberVerifiedPin(profileIndex = profileIndex, pin = pin)
                PinVerifyResult(unlocked = true)
            } else {
                PinVerifyResult(unlocked = false, message = localizedString(Res.string.pin_incorrect))
            }
        }.getOrElse { e ->
            log.e(e) { "Failed to verify pin" }
            verifyPinLocally(profileIndex, pin)
        }
    }

    @OptIn(ExperimentalTime::class)
    suspend fun setPin(profileIndex: Int, pin: String, currentPin: String? = null): PinVerifyResult {
        val userId = AuthRepository.state.value.userId
        if (AuthRepository.state.value !is AuthState.Authenticated || userId.isNullOrBlank()) {
            return PinVerifyResult(unlocked = false, message = getString(Res.string.profile_pin_set_requires_internet))
        }

        return runCatching {
            if (!currentPin.isNullOrBlank()) {
                val check = verifyPin(profileIndex, currentPin)
                if (!check.unlocked) return@runCatching check
            }
            val row = AppwriteClient.listRows(
                tableId = AppwriteConfig.TABLE_PROFILES,
                queries = listOf(
                    AppwriteQuery.equal("userId", userId),
                    AppwriteQuery.equal("profileId", profileIndex),
                    AppwriteQuery.limit(1),
                ),
            ).firstOrNull() ?: return@runCatching PinVerifyResult(
                unlocked = false,
                message = getString(Res.string.profile_pin_set_failed),
            )
            val rowId = row["\$id"]?.jsonPrimitive?.content
                ?: return@runCatching PinVerifyResult(unlocked = false, message = getString(Res.string.profile_pin_set_failed))

            val salt = generateProfilePinSalt()
            val digest = hashProfilePin(profileIndex = profileIndex, salt = salt, pin = pin)
            val now = Clock.System.now().toString()
            val existingProfile = row["payloadJson"]?.jsonPrimitive?.content
                ?.let { runCatching { json.decodeFromString<NuvioProfile>(it) }.getOrNull() }
            val updatedPayload = existingProfile?.copy(pinEnabled = true, updatedAt = now)

            val data = buildJsonObject {
                put("pinHash", "$salt:$digest")
                put("updatedAt", now)
                if (updatedPayload != null) put("payloadJson", json.encodeToString(updatedPayload))
            }
            AppwriteClient.updateRow(AppwriteConfig.TABLE_PROFILES, rowId, data)
            pullProfiles()
            rememberVerifiedPin(profileIndex = profileIndex, pin = pin)
            PinVerifyResult(unlocked = true)
        }.onFailure { e ->
            log.e(e) { "Failed to set pin" }
        }.getOrElse {
            PinVerifyResult(unlocked = false, message = getString(Res.string.profile_pin_set_failed))
        }
    }

    @OptIn(ExperimentalTime::class)
    suspend fun clearPin(profileIndex: Int, currentPin: String? = null): PinVerifyResult {
        val userId = AuthRepository.state.value.userId
        if (AuthRepository.state.value !is AuthState.Authenticated || userId.isNullOrBlank()) {
            return PinVerifyResult(unlocked = false, message = getString(Res.string.profile_pin_clear_requires_internet))
        }

        return runCatching {
            if (!currentPin.isNullOrBlank()) {
                val check = verifyPin(profileIndex, currentPin)
                if (!check.unlocked) return@runCatching check
            }
            val row = AppwriteClient.listRows(
                tableId = AppwriteConfig.TABLE_PROFILES,
                queries = listOf(
                    AppwriteQuery.equal("userId", userId),
                    AppwriteQuery.equal("profileId", profileIndex),
                    AppwriteQuery.limit(1),
                ),
            ).firstOrNull()
            val rowId = row?.get("\$id")?.jsonPrimitive?.content
            if (!rowId.isNullOrBlank()) {
                val now = Clock.System.now().toString()
                val existingProfile = row["payloadJson"]?.jsonPrimitive?.content
                    ?.let { runCatching { json.decodeFromString<NuvioProfile>(it) }.getOrNull() }
                val updatedPayload = existingProfile?.copy(pinEnabled = false, updatedAt = now)
                val data = buildJsonObject {
                    put("pinHash", "")
                    put("updatedAt", now)
                    if (updatedPayload != null) put("payloadJson", json.encodeToString(updatedPayload))
                }
                AppwriteClient.updateRow(AppwriteConfig.TABLE_PROFILES, rowId, data)
            }
            pullProfiles()
            ProfilePinCacheStorage.removePayload(profileIndex)
            PinVerifyResult(unlocked = true)
        }.onFailure { e ->
            log.e(e) { "Failed to clear pin" }
        }.getOrElse {
            PinVerifyResult(unlocked = false, message = getString(Res.string.profile_pin_clear_failed))
        }
    }

    suspend fun clearPinWithPassword(profileIndex: Int, accountPassword: String) {
        runCatching {
            val authState = AuthRepository.state.value as? AuthState.Authenticated ?: return
            val email = authState.email ?: return
            AppwriteClient.createEmailSession(email = email, password = accountPassword)
            clearPin(profileIndex = profileIndex, currentPin = null)
        }.onFailure { e ->
            log.e(e) { "Failed to clear pin with password" }
        }
    }

    suspend fun pullProfileLocks(): List<ProfileLockState> {
        return _state.value.profiles.map { profile ->
            ProfileLockState(
                profileIndex = profile.profileIndex,
                pinEnabled = profile.pinEnabled,
                pinLockedUntil = null,
            )
        }
    }

    private fun applyPayloadsLocally(payloads: List<ProfilePushPayload>) {
        val authState = AuthRepository.state.value as? AuthState.Authenticated ?: return
        val profiles = payloads.map { p ->
            NuvioProfile(
                id = "",
                userId = authState.userId,
                profileIndex = p.profileIndex,
                name = p.name,
                avatarColorHex = p.avatarColorHex,
                avatarId = p.avatarId,
                avatarUrl = p.avatarUrl,
                profileBackgroundId = p.profileBackgroundId,
                profileBackgroundUrl = p.profileBackgroundUrl,
                usesPrimaryAddons = p.usesPrimaryAddons,
                usesPrimaryPlugins = p.usesPrimaryPlugins,
            )
        }.sortedBy { it.profileIndex }
        _state.value = _state.value.copy(
            profiles = profiles,
            isLoaded = true,
            activeProfile = profiles.find { it.profileIndex == activeProfileIndex } ?: profiles.firstOrNull(),
        )
        if (_state.value.activeProfile != null) {
            activeProfileIndex = _state.value.activeProfile!!.profileIndex
        }
        syncPinCache(profiles)
        persist()
    }

    private fun decodeStoredPayload(): StoredProfilePayload? {
        val payload = ProfileStorage.loadPayload().orEmpty().trim()
        if (payload.isEmpty()) return null

        return runCatching {
            json.decodeFromString<StoredProfilePayload>(payload)
        }.getOrNull()
    }

    private fun applyStoredPayload(stored: StoredProfilePayload) {
        val profiles = stored.profiles.sortedBy { it.profileIndex }
        activeProfileIndex = stored.activeProfileIndex
        _state.value = ProfileState(
            profiles = profiles,
            activeProfile = profiles.find { it.profileIndex == activeProfileIndex } ?: profiles.firstOrNull(),
            isLoaded = profiles.isNotEmpty(),
            hasEverSelectedProfile = stored.hasEverSelectedProfile,
            rememberLastProfileEnabled = stored.rememberLastProfileEnabled,
        )
        _state.value.activeProfile?.let { activeProfileIndex = it.profileIndex }
        syncPinCache(profiles)
    }

    private fun rememberVerifiedPin(profileIndex: Int, pin: String) {
        val profile = _state.value.profiles.find { it.profileIndex == profileIndex }
        val salt = generateProfilePinSalt()
        val payload = CachedProfilePinPayload(
            salt = salt,
            digest = hashProfilePin(profileIndex = profileIndex, salt = salt, pin = pin),
            profileUpdatedAt = profile?.updatedAt.orEmpty(),
        )
        ProfilePinCacheStorage.savePayload(profileIndex, json.encodeToString(payload))
    }

    private fun verifyPinLocally(profileIndex: Int, pin: String): PinVerifyResult {
        val profile = _state.value.profiles.find { it.profileIndex == profileIndex }
        if (profile?.pinEnabled != true) {
            return PinVerifyResult(unlocked = true)
        }

        val payload = ProfilePinCacheStorage.loadPayload(profileIndex).orEmpty().trim()
        if (payload.isEmpty()) {
            return PinVerifyResult(
                unlocked = false,
                message = localizedString(Res.string.profile_pin_offline_verification_requires_online),
            )
        }

        val cached = runCatching {
            json.decodeFromString<CachedProfilePinPayload>(payload)
        }.getOrNull() ?: return PinVerifyResult(
            unlocked = false,
            message = localizedString(Res.string.profile_pin_offline_verification_requires_online),
        )

        if (
            cached.profileUpdatedAt.isNotBlank() &&
            profile.updatedAt.isNotBlank() &&
            cached.profileUpdatedAt != profile.updatedAt
        ) {
            ProfilePinCacheStorage.removePayload(profileIndex)
            return PinVerifyResult(
                unlocked = false,
                message = localizedString(Res.string.profile_pin_changed_requires_refresh),
            )
        }

        val digest = hashProfilePin(profileIndex = profileIndex, salt = cached.salt, pin = pin)
        return if (digest == cached.digest) {
            PinVerifyResult(unlocked = true)
        } else {
            PinVerifyResult(unlocked = false, message = localizedString(Res.string.pin_incorrect))
        }
    }

    private fun syncPinCache(profiles: List<NuvioProfile>) {
        val profilesByIndex = profiles.associateBy { it.profileIndex }
        for (profileIndex in 1..MAX_PROFILES) {
            val profile = profilesByIndex[profileIndex]
            if (profile == null || !profile.pinEnabled) {
                ProfilePinCacheStorage.removePayload(profileIndex)
                continue
            }

            val raw = ProfilePinCacheStorage.loadPayload(profileIndex).orEmpty().trim()
            if (raw.isEmpty()) continue

            val cached = runCatching {
                json.decodeFromString<CachedProfilePinPayload>(raw)
            }.getOrNull() ?: run {
                ProfilePinCacheStorage.removePayload(profileIndex)
                continue
            }

            if (
                cached.profileUpdatedAt.isNotBlank() &&
                profile.updatedAt.isNotBlank() &&
                cached.profileUpdatedAt != profile.updatedAt
            ) {
                ProfilePinCacheStorage.removePayload(profileIndex)
            }
        }
    }

    private fun persist() {
        val authState = AuthRepository.state.value as? AuthState.Authenticated ?: return
        val state = _state.value
        ProfileStorage.savePayload(
            json.encodeToString(
                StoredProfilePayload(
                    userId = authState.userId,
                    activeProfileIndex = activeProfileIndex,
                    hasEverSelectedProfile = state.hasEverSelectedProfile,
                    rememberLastProfileEnabled = state.rememberLastProfileEnabled,
                    profiles = state.profiles,
                ),
            ),
        )
    }
}

@kotlinx.serialization.Serializable
data class ProfileLockState(
    @kotlinx.serialization.SerialName("profile_index") val profileIndex: Int,
    @kotlinx.serialization.SerialName("pin_enabled") val pinEnabled: Boolean = false,
    @kotlinx.serialization.SerialName("pin_locked_until") val pinLockedUntil: String? = null,
)

/** A stored PIN looks like "salt:digest". Anything else (empty, "null", a column default) means no PIN. */
internal fun isRealPinHash(value: String?): Boolean {
    val parts = value?.trim()?.split(':', limit = 2) ?: return false
    return parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()
}
