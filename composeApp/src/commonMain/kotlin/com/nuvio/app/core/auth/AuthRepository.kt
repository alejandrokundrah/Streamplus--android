package com.nuvio.app.core.auth

import co.touchlab.kermit.Logger
import com.nuvio.app.core.network.AppwriteClient
import com.nuvio.app.core.network.AppwriteConfig
import com.nuvio.app.core.network.AppwriteException
import com.nuvio.app.core.network.AppwriteQuery
import com.nuvio.app.core.storage.LocalAccountDataCleaner
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString

private const val KEY_HAD_ACCOUNT_SESSION = "had_account_session"
private const val KEY_SIGNED_OUT_NOTICE = "signed_out_notice"

object AuthRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log = Logger.withTag("AuthRepository")

    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private var initialized = false
    private var sessionInitJob: Job? = null

    fun initialize() {
        if (initialized) return
        initialized = true

        val savedAnonId = AuthStorage.loadAnonymousUserId()
        if (savedAnonId != null) {
            _state.value = AuthState.Authenticated(
                userId = savedAnonId,
                email = null,
                isAnonymous = true,
            )
            return
        }

        sessionInitJob = scope.launch {
            if (AuthStorage.loadFlag(KEY_SIGNED_OUT_NOTICE)) {
                _error.value = getString(Res.string.auth_notice_signed_out)
            }
            val storedSession = AuthStorage.loadAppwriteSession()
            if (storedSession.isNullOrBlank()) {
                if (AuthStorage.loadFlag(KEY_HAD_ACCOUNT_SESSION)) {
                    resetAfterLostSession()
                } else {
                    _state.value = AuthState.Unauthenticated
                }
                return@launch
            }

            runCatching { AppwriteClient.getAccount() }
                .onSuccess { user ->
                    AuthStorage.saveFlag(KEY_HAD_ACCOUNT_SESSION, true)
                    AuthStorage.saveFlag(KEY_SIGNED_OUT_NOTICE, false)
                    _state.value = AuthState.Authenticated(
                        userId = user.id,
                        email = user.email.takeIf { it.isNotBlank() },
                        isAnonymous = false,
                    )
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    if (error.isInvalidSessionError()) {
                        log.w(error) { "Stored Appwrite session is no longer valid; clearing local auth" }
                        clearLocalSessionAfterRemoteInvalidation()
                    } else {
                        log.w(error) { "Unable to verify stored Appwrite session" }
                        _state.value = AuthState.Unauthenticated
                    }
                }
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    fun signInAnonymously() {
        _error.value = null
        val userId = Uuid.random().toString()
        AuthStorage.saveAnonymousUserId(userId)
        _state.value = AuthState.Authenticated(
            userId = userId,
            email = null,
            isAnonymous = true,
        )
    }

    suspend fun signUpWithEmail(email: String, password: String): Result<Unit> = runCatching {
        _error.value = null
        AuthStorage.clearAnonymousUserId()
        AppwriteClient.createAccount(email = email, password = password)
        val user = AppwriteClient.createEmailSession(email = email, password = password)
        AuthStorage.saveFlag(KEY_HAD_ACCOUNT_SESSION, true)
        AuthStorage.saveFlag(KEY_SIGNED_OUT_NOTICE, false)
        _state.value = AuthState.Authenticated(
            userId = user.id,
            email = user.email.takeIf { it.isNotBlank() },
            isAnonymous = false,
        )
    }.onFailure { e ->
        if (e is CancellationException) throw e
        log.e(e) { "Email sign-up failed" }
        _error.value = e.safeAuthErrorDescription()
            ?: getString(Res.string.auth_sign_up_failed)
    }

    suspend fun signInWithEmail(email: String, password: String): Result<Unit> = runCatching {
        _error.value = null
        AuthStorage.clearAnonymousUserId()
        val user = AppwriteClient.createEmailSession(email = email, password = password)
        AuthStorage.saveFlag(KEY_HAD_ACCOUNT_SESSION, true)
        AuthStorage.saveFlag(KEY_SIGNED_OUT_NOTICE, false)
        _state.value = AuthState.Authenticated(
            userId = user.id,
            email = user.email.takeIf { it.isNotBlank() },
            isAnonymous = false,
        )
    }.onFailure { e ->
        if (e is CancellationException) throw e
        log.e(e) { "Email sign-in failed" }
        _error.value = e.safeAuthErrorDescription()
            ?: getString(Res.string.auth_sign_in_failed)
    }

    suspend fun signOut(): Result<Unit> {
        _error.value = null
        val anonymousRead = runCatching { AuthStorage.loadAnonymousUserId() }
        val wasAnonymous = anonymousRead.getOrNull() != null
        val anonymousClear = runCatching { AuthStorage.clearAnonymousUserId() }
        AuthStorage.saveFlag(KEY_HAD_ACCOUNT_SESSION, false)
        AuthStorage.saveFlag(KEY_SIGNED_OUT_NOTICE, false)
        val remoteSignOut = if (wasAnonymous) {
            Result.success(Unit)
        } else {
            runCatching { AppwriteClient.deleteCurrentSession() }
        }
        AuthStorage.clearAppwriteSession()
        val localCleanup = runCatching { LocalAccountDataCleaner.wipe() }
        _state.value = AuthState.Unauthenticated

        val failure = anonymousRead.exceptionOrNull()
            ?: anonymousClear.exceptionOrNull()
            ?: remoteSignOut.exceptionOrNull()
            ?: localCleanup.exceptionOrNull()
        val cancellation = remoteSignOut.exceptionOrNull() as? CancellationException
        if (cancellation != null) throw cancellation
        return if (failure == null) {
            Result.success(Unit)
        } else {
            log.e(failure) { "Sign-out did not complete cleanly; all local cleanup steps were attempted" }
            _error.value = failure.message ?: runCatching {
                getString(Res.string.auth_sign_out_failed)
            }.getOrDefault("Sign out failed")
            Result.failure(failure)
        }
    }

    suspend fun prepareForServerSwitch(): Result<Unit> {
        _error.value = null
        val anonymousClear = runCatching { AuthStorage.clearAnonymousUserId() }
        AuthStorage.saveFlag(KEY_HAD_ACCOUNT_SESSION, false)
        val sessionClear = runCatching { AppwriteClient.deleteCurrentSession() }
        _state.value = AuthState.Unauthenticated
        val failure = anonymousClear.exceptionOrNull() ?: sessionClear.exceptionOrNull()
        val cancellation = sessionClear.exceptionOrNull() as? CancellationException
        if (cancellation != null) throw cancellation
        return if (failure == null) Result.success(Unit) else Result.failure(failure)
    }

    fun reinitialize() {
        sessionInitJob?.cancel()
        sessionInitJob = null
        initialized = false
        _state.value = AuthState.Loading
        initialize()
    }

    suspend fun signOutIfSessionInvalid(error: Throwable, source: String): Boolean {
        if (!error.isInvalidSessionError()) return false

        log.w(error) { "$source failed because the current Appwrite session is no longer valid; clearing local auth" }
        clearLocalSessionAfterRemoteInvalidation()
        return true
    }

    private suspend fun clearLocalSessionAfterRemoteInvalidation() {
        AuthStorage.saveFlag(KEY_HAD_ACCOUNT_SESSION, false)
        AuthStorage.clearAppwriteSession()
        resetAfterLostSession()
    }

    private suspend fun resetAfterLostSession() {
        val notice = runCatching { getString(Res.string.auth_notice_signed_out) }.getOrNull()
        AuthStorage.clearAnonymousUserId()
        AuthStorage.clearAppwriteSession()
        val localCleanup = runCatching { LocalAccountDataCleaner.wipe() }
        AuthStorage.saveFlag(KEY_HAD_ACCOUNT_SESSION, false)
        AuthStorage.saveFlag(KEY_SIGNED_OUT_NOTICE, true)
        _error.value = notice
        _state.value = AuthState.Unauthenticated
        localCleanup.onFailure { error ->
            log.e(error) { "Local account cleanup failed after losing the session" }
        }
    }

    suspend fun deleteAccount(): Result<Unit> = runCatching {
        _error.value = null
        val userId = state.value.userId
        if (!userId.isNullOrBlank() && !state.value.isAnonymous) {
            for (tableId in AppwriteConfig.ALL_USER_TABLES) {
                runCatching {
                    AppwriteClient.deleteMatchingRows(
                        tableId = tableId,
                        queries = listOf(AppwriteQuery.equal("userId", userId)),
                    )
                }
            }
        }
        AuthStorage.saveFlag(KEY_HAD_ACCOUNT_SESSION, false)
        AppwriteClient.deleteCurrentSession()
        try {
            LocalAccountDataCleaner.wipe()
        } finally {
            _state.value = AuthState.Unauthenticated
        }
    }.onFailure { e ->
        if (e is CancellationException) throw e
        log.e(e) { "Account deletion failed" }
        _error.value = e.message ?: getString(Res.string.auth_account_deletion_failed)
    }

    fun clearError() {
        _error.value = null
    }

    private fun Throwable.safeAuthErrorDescription(): String? =
        findCause<AppwriteException>()
            ?.message
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: message?.trim()?.takeIf { it.isNotEmpty() }
}
