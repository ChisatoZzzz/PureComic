package com.purecomic.reader.ui.cf

import com.purecomic.core.domain.error.CloudflareChallengeException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class CfChallengeRequest(
    val exception: CloudflareChallengeException,
    val deferred: CompletableDeferred<Boolean>,
)

/**
 * Coordinates global Cloudflare WebView verification requests sequentially and caps automatic
 * retries to at most 1 attempt per action to prevent infinite challenge loops.
 */
class CloudflareChallengeCoordinator {
    private val mutex = Mutex()
    private val _activeRequest = MutableStateFlow<CfChallengeRequest?>(null)
    val activeRequest: StateFlow<CfChallengeRequest?> = _activeRequest.asStateFlow()

    suspend fun requestVerification(exception: CloudflareChallengeException): Boolean = mutex.withLock {
        val deferred = CompletableDeferred<Boolean>()
        _activeRequest.value = CfChallengeRequest(exception, deferred)
        try {
            deferred.await()
        } finally {
            _activeRequest.value = null
        }
    }

    fun completeVerification(success: Boolean) {
        _activeRequest.value?.deferred?.complete(success)
    }

    suspend fun <T> runWithCfRetry(block: suspend () -> T): T {
        return try {
            block()
        } catch (cf: CloudflareChallengeException) {
            val verified = requestVerification(cf)
            if (verified) {
                block()
            } else {
                throw cf
            }
        }
    }
}
