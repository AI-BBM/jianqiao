package cn.aibbm.jianqiao

/**
 * Pure JVM-testable policies for SQLite local cache account isolation,
 * offline cold-start authentication fallback, and after_id incremental sync.
 */
object LocalSyncPolicy {

    const val PAGE_SIZE_INITIAL = 50
    const val PAGE_SIZE_INCREMENTAL = 100
    const val MAX_INCREMENTAL_PAGES = 3

    enum class AuthBootDecision {
        ONLINE_OK,
        OFFLINE_CACHE_OK,
        EXPIRED_401,
        UNAUTHENTICATED
    }

    enum class SyncMode {
        INITIAL_FULL,
        INCREMENTAL_AFTER_ID
    }

    data class SyncPlan(
        val mode: SyncMode,
        val afterId: Long,
        val limit: Int,
        val maxPages: Int
    )

    enum class IncrementalStepAction {
        DONE,
        CONTINUE_NEXT_PAGE,
        FALLBACK_FULL_LATEST
    }

    enum class HistoryLoadSource {
        LOCAL_ONLY,
        REMOTE_BEFORE_ID
    }

    @JvmStatic
    fun resolveAccountKey(
        isAdmin: Boolean,
        staffName: String?,
        userId: String?,
        phoneMasked: String?
    ): String {
        return if (isAdmin) {
            val staff = staffName?.trim().orEmpty().ifEmpty { "default" }
            "admin:$staff"
        } else {
            val uid = userId?.trim().orEmpty()
            val phone = phoneMasked?.trim().orEmpty()
            val idPart = when {
                uid.isNotEmpty() -> uid
                phone.isNotEmpty() -> phone
                else -> "default"
            }
            "user:$idPart"
        }
    }

    @JvmStatic
    fun isOfflineOrTransientFailure(httpCode: Int): Boolean {
        return httpCode == 0 || httpCode >= 500
    }

    @JvmStatic
    fun resolveAuthBootDecision(
        hasLocalSession: Boolean,
        httpCode: Int,
        serverAuthenticated: Boolean,
        hasCachedIdentity: Boolean
    ): AuthBootDecision {
        if (!hasLocalSession) {
            return AuthBootDecision.UNAUTHENTICATED
        }
        if (httpCode in 200..299) {
            return if (serverAuthenticated) AuthBootDecision.ONLINE_OK else AuthBootDecision.EXPIRED_401
        }
        if (httpCode == 401 || httpCode == 403) {
            return AuthBootDecision.EXPIRED_401
        }
        if (isOfflineOrTransientFailure(httpCode) && hasCachedIdentity) {
            return AuthBootDecision.OFFLINE_CACHE_OK
        }
        return AuthBootDecision.UNAUTHENTICATED
    }

    @JvmStatic
    fun planRoomSync(cachedMaxServerId: Long): SyncPlan {
        return if (cachedMaxServerId > 0L) {
            SyncPlan(
                mode = SyncMode.INCREMENTAL_AFTER_ID,
                afterId = cachedMaxServerId,
                limit = PAGE_SIZE_INCREMENTAL,
                maxPages = MAX_INCREMENTAL_PAGES
            )
        } else {
            SyncPlan(
                mode = SyncMode.INITIAL_FULL,
                afterId = 0L,
                limit = PAGE_SIZE_INITIAL,
                maxPages = 1
            )
        }
    }

    @JvmStatic
    @JvmOverloads
    fun nextIncrementalStep(
        fetchedCount: Int,
        pageLimit: Int,
        pagesFetchedSoFar: Int,
        maxPages: Int = MAX_INCREMENTAL_PAGES
    ): IncrementalStepAction {
        if (fetchedCount < pageLimit) {
            return IncrementalStepAction.DONE
        }
        return if (pagesFetchedSoFar < maxPages) {
            IncrementalStepAction.CONTINUE_NEXT_PAGE
        } else {
            IncrementalStepAction.FALLBACK_FULL_LATEST
        }
    }

    @JvmStatic
    fun planOlderHistoryLoad(
        localOlderCount: Int,
        requestedLimit: Int,
        localHasMoreHistory: Boolean
    ): HistoryLoadSource {
        if (localOlderCount >= requestedLimit) {
            return HistoryLoadSource.LOCAL_ONLY
        }
        if (localOlderCount > 0 && !localHasMoreHistory) {
            return HistoryLoadSource.LOCAL_ONLY
        }
        return HistoryLoadSource.REMOTE_BEFORE_ID
    }
}
