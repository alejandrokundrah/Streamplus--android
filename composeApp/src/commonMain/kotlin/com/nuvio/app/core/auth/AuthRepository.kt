package com.nuvio.app.core.auth

import co.touchlab.kermit.Logger
import com.nuvio.app.core.appwrite.AppwriteClient
import com.nuvio.app.core.appwrite.AppwriteException
import com.nuvio.app.core.appwrite.AppwriteSessionKeys
import com.nuvio.app.core.storage.LocalAccountDataCleaner
import io.ktor.http.HttpMethod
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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString

private const val KEY_HAD_ACCOUNT_SESSION = "had_account_session"
private const val KEY_SIGNED_OUT_NOTICE = "signed_out_notice"

/** Accounts live in Appwrite (email and password). Without an account the app also runs local-only. */
object AuthRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log = Logger.withTag("AuthRepository")

    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private var initialized = false
    private var restoreJob: Job? = null

    fun initialize() {
        if (initialized) return
        initialized = true

        val savedAnonId = AuthStorage.loadAnonymousUserId()
        if (savedAnonId != null) {
            _state.value = AuthState.Authenticated(userId = savedAnonId, email = null, isAnonymous = true)
            return
        }

        // Show the cached account straight away so the app opens offline; the check below confirms it.
        val cachedUserId = AuthStorage.loadString(AppwriteSessionKeys.USER_ID)
        if (AppwriteClient.hasSession() && !cachedUserId.isNullOrBlank()) {
            _state.value = AuthState.Authenticated(
                userId = cachedUserId,
                email = AuthStorage.loadString(AppwriteSessionKeys.EMAIL),
                isAnonymous = false,
            )
        }

        restoreJob = scope.launch {
            if (AuthStorage.loadFlag(KEY_SIGNED_OUT_NOTICE)) {
                _error.value = getString(Res.string.auth_notice_signed_out)
            }
            if (!AppwriteClient.hasSession()) {
                if (AuthStorage.loadFlag(KEY_HAD_ACCOUNT_SESSION)) {
                    resetAfterLostSession()
                } else {
                    _state.value = AuthState.Unauthenticated
                }
                return@launch
            }
            try {
                applyAccount(AppwriteClient.request(HttpMethod.Get, "/account"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (e.isRejectedSession()) {
                    log.w(e) { "Stored Appwrite session was rejected; clearing local auth" }
                    clearLocalSessionAfterRemoteInvalidation()
                } else {
                    log.w(e) { "Unable to verify the stored session; keeping the cached account" }
                    if (_state.value !is AuthState.Authenticated) _state.value = AuthState.Unauthenticated
                }
            }
        }
    }

    private fun applyAccount(account: JsonObject) {
        val userId = account["\$id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val email = account["email"]?.jsonPrimitive?.contentOrNull
        AuthStorage.saveString(AppwriteSessionKeys.USER_ID, userId)
        if (email != null) AuthStorage.saveString(AppwriteSessionKeys.EMAIL, email)
        AuthStorage.saveFlag(KEY_HAD_ACCOUNT_SESSION, true)
        AuthStorage.saveFlag(KEY_SIGNED_OUT_NOTICE, false)
        _state.value = AuthState.Authenticated(userId = userId, email = email, isAnonymous = false)
    }

    @OptIn(ExperimentalUuidApi::class)
    fun signInAnonymously() {
        _error.value = null
        val userId = Uuid.random().toString()
        AuthStorage.saveAnonymousUserId(userId)
        _state.value = AuthState.Authenticated(userId = userId, email = null, isAnonymous = true)
    }

    suspend fun signUpWithEmail(email: String, password: String): Result<Unit> = runCatching {
        _error.value = null
        AppwriteClient.request(
            HttpMethod.Post,
            "/account",
            buildJsonObject {
                put("userId", "unique()")
                put("email", email.trim())
                put("password", password)
            },
        )
        createSession(email, password)
    }.onFailure { e ->
        log.e(e) { "Email sign-up failed" }
        _error.value = e.safeAuthErrorDescription() ?: getString(Res.string.auth_sign_up_failed)
    }

    suspend fun signInWithEmail(email: String, password: String): Result<Unit> = runCatching {
        _error.value = null
        createSession(email, password)
    }.onFailure { e ->
        log.e(e) { "Email sign-in failed" }
        _error.value = e.safeAuthErrorDescription() ?: getString(Res.string.auth_sign_in_failed)
    }

    private suspend fun createSession(email: String, password: String) {
        // A stale session would make Appwrite refuse a new one.
        AppwriteClient.clearSession()
        AppwriteClient.request(
            HttpMethod.Post,
            "/account/sessions/email",
            buildJsonObject {
                put("email", email.trim())
                put("password", password)
            },
            saveSession = true,
        )
        if (!AppwriteClient.hasSession()) {
            throw AppwriteException(0, "session_missing", "Signed in, but the server did not return a session.")
        }
        applyAccount(AppwriteClient.request(HttpMethod.Get, "/account"))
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
            runCatching { AppwriteClient.request(HttpMethod.Delete, "/account/sessions/current") }
        }
        val sessionClear = runCatching { clearStoredAccount() }
        val localCleanup = runCatching { LocalAccountDataCleaner.wipe() }
        _state.value = AuthState.Unauthenticated

        val cancellation = remoteSignOut.exceptionOrNull() as? CancellationException
        if (cancellation != null) throw cancellation
        // The server may already have dropped the session; the local sign-out still counts.
        val failure = anonymousRead.exceptionOrNull()
            ?: anonymousClear.exceptionOrNull()
            ?: sessionClear.exceptionOrNull()
            ?: localCleanup.exceptionOrNull()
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
        val sessionClear = runCatching { clearStoredAccount() }
        _state.value = AuthState.Unauthenticated
        val failure = anonymousClear.exceptionOrNull() ?: sessionClear.exceptionOrNull()
        return if (failure == null) Result.success(Unit) else Result.failure(failure)
    }

    fun reinitialize() {
        restoreJob?.cancel()
        restoreJob = null
        initialized = false
        _state.value = AuthState.Loading
        initialize()
    }

    suspend fun signOutIfSessionInvalid(error: Throwable, source: String): Boolean {
        if (!error.isRejectedSession() && !error.isDeletedAccountError()) return false

        log.w(error) { "$source failed because the current account/session is no longer valid; clearing local auth" }
        clearLocalSessionAfterRemoteInvalidation()
        return true
    }

    private fun Throwable.isRejectedSession(): Boolean = findCause<AppwriteException>()?.code == 401

    private fun clearStoredAccount() {
        AppwriteClient.clearSession()
        AuthStorage.clearString(AppwriteSessionKeys.USER_ID)
        AuthStorage.clearString(AppwriteSessionKeys.EMAIL)
    }

    private suspend fun clearLocalSessionAfterRemoteInvalidation() {
        AuthStorage.saveFlag(KEY_HAD_ACCOUNT_SESSION, false)
        runCatching { clearStoredAccount() }.onFailure { e ->
            log.w(e) { "Failed to clear the stored session after remote invalidation; continuing local reset" }
        }
        resetAfterLostSession()
    }

    private suspend fun resetAfterLostSession() {
        val notice = runCatching { getString(Res.string.auth_notice_signed_out) }.getOrNull()
        AuthStorage.clearAnonymousUserId()
        runCatching { clearStoredAccount() }
        val localCleanup = runCatching { LocalAccountDataCleaner.wipe() }
        AuthStorage.saveFlag(KEY_HAD_ACCOUNT_SESSION, false)
        AuthStorage.saveFlag(KEY_SIGNED_OUT_NOTICE, true)
        _error.value = notice
        _state.value = AuthState.Unauthenticated
        localCleanup.onFailure { error ->
            log.e(error) { "Local account cleanup failed after losing the session" }
        }
    }

    /**
     * Appwrite does not let a signed-in user delete their own account from a client, so this blocks
     * it (it can no longer sign in) and removes the data on this device.
     */
    suspend fun deleteAccount(): Result<Unit> = runCatching {
        _error.value = null
        AppwriteClient.request(HttpMethod.Patch, "/account/status")
        AuthStorage.saveFlag(KEY_HAD_ACCOUNT_SESSION, false)
        clearStoredAccount()
        try {
            LocalAccountDataCleaner.wipe()
        } finally {
            _state.value = AuthState.Unauthenticated
        }
    }.onFailure { e ->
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
}
