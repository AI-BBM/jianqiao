package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalSyncPolicyTest {

    @Test
    fun resolveAccountKey_isolatesAdminAndUsersCleanly() {
        assertEquals("admin:小旭", LocalSyncPolicy.resolveAccountKey(true, " 小旭 ", "", ""))
        assertEquals("admin:default", LocalSyncPolicy.resolveAccountKey(true, "", "u_1", ""))
        assertEquals("user:u_88", LocalSyncPolicy.resolveAccountKey(false, "", " u_88 ", "138****0000"))
        assertEquals("user:138****0000", LocalSyncPolicy.resolveAccountKey(false, "", "", " 138****0000 "))
        assertEquals("user:default", LocalSyncPolicy.resolveAccountKey(false, "", "", ""))
    }

    @Test
    fun resolveAuthBootDecision_neverKicksToLoginOnOfflineNetworkError() {
        // Explicit 401 -> must kick to login
        assertEquals(
            LocalSyncPolicy.AuthBootDecision.EXPIRED_401,
            LocalSyncPolicy.resolveAuthBootDecision(
                hasLocalSession = true,
                httpCode = 401,
                serverAuthenticated = false,
                hasCachedIdentity = true
            )
        )

        // Server explicitly returned 200 authenticated=false -> expired
        assertEquals(
            LocalSyncPolicy.AuthBootDecision.EXPIRED_401,
            LocalSyncPolicy.resolveAuthBootDecision(
                hasLocalSession = true,
                httpCode = 200,
                serverAuthenticated = false,
                hasCachedIdentity = true
            )
        )

        // Offline / timeout (httpCode == 0) with local session & cached identity -> offline cache mode!
        assertEquals(
            LocalSyncPolicy.AuthBootDecision.OFFLINE_CACHE_OK,
            LocalSyncPolicy.resolveAuthBootDecision(
                hasLocalSession = true,
                httpCode = 0,
                serverAuthenticated = false,
                hasCachedIdentity = true
            )
        )

        // Server 503 outage with local session & cached identity -> offline cache mode!
        assertEquals(
            LocalSyncPolicy.AuthBootDecision.OFFLINE_CACHE_OK,
            LocalSyncPolicy.resolveAuthBootDecision(
                hasLocalSession = true,
                httpCode = 503,
                serverAuthenticated = false,
                hasCachedIdentity = true
            )
        )

        // No local session token -> unauthenticated even when offline
        assertEquals(
            LocalSyncPolicy.AuthBootDecision.UNAUTHENTICATED,
            LocalSyncPolicy.resolveAuthBootDecision(
                hasLocalSession = false,
                httpCode = 0,
                serverAuthenticated = false,
                hasCachedIdentity = true
            )
        )

        // Online verified -> online ok
        assertEquals(
            LocalSyncPolicy.AuthBootDecision.ONLINE_OK,
            LocalSyncPolicy.resolveAuthBootDecision(
                hasLocalSession = true,
                httpCode = 200,
                serverAuthenticated = true,
                hasCachedIdentity = false
            )
        )
    }

    @Test
    fun planRoomSync_usesIncrementalAfterIdWhenCacheExists() {
        val emptyPlan = LocalSyncPolicy.planRoomSync(0L)
        assertEquals(LocalSyncPolicy.SyncMode.INITIAL_FULL, emptyPlan.mode)
        assertEquals(0L, emptyPlan.afterId)
        assertEquals(LocalSyncPolicy.PAGE_SIZE_INITIAL, emptyPlan.limit)

        val cachedPlan = LocalSyncPolicy.planRoomSync(982L)
        assertEquals(LocalSyncPolicy.SyncMode.INCREMENTAL_AFTER_ID, cachedPlan.mode)
        assertEquals(982L, cachedPlan.afterId)
        assertEquals(LocalSyncPolicy.PAGE_SIZE_INCREMENTAL, cachedPlan.limit)
        assertEquals(LocalSyncPolicy.MAX_INCREMENTAL_PAGES, cachedPlan.maxPages)
    }

    @Test
    fun nextIncrementalStep_loopsUpToMaxPagesAndFallsBackOnHugeGap() {
        // Fewer than limit -> caught up completely
        assertEquals(
            LocalSyncPolicy.IncrementalStepAction.DONE,
            LocalSyncPolicy.nextIncrementalStep(fetchedCount = 12, pageLimit = 100, pagesFetchedSoFar = 1)
        )
        assertEquals(
            LocalSyncPolicy.IncrementalStepAction.DONE,
            LocalSyncPolicy.nextIncrementalStep(fetchedCount = 0, pageLimit = 100, pagesFetchedSoFar = 1)
        )

        // Full page returned, still under max pages -> continue
        assertEquals(
            LocalSyncPolicy.IncrementalStepAction.CONTINUE_NEXT_PAGE,
            LocalSyncPolicy.nextIncrementalStep(fetchedCount = 100, pageLimit = 100, pagesFetchedSoFar = 1, maxPages = 3)
        )
        assertEquals(
            LocalSyncPolicy.IncrementalStepAction.CONTINUE_NEXT_PAGE,
            LocalSyncPolicy.nextIncrementalStep(fetchedCount = 100, pageLimit = 100, pagesFetchedSoFar = 2, maxPages = 3)
        )

        // Reached max pages and still full -> fallback to latest 50
        assertEquals(
            LocalSyncPolicy.IncrementalStepAction.FALLBACK_FULL_LATEST,
            LocalSyncPolicy.nextIncrementalStep(fetchedCount = 100, pageLimit = 100, pagesFetchedSoFar = 3, maxPages = 3)
        )
    }

    @Test
    fun planOlderHistoryLoad_prefersLocalSqliteBeforeRemoteFetch() {
        // Enough rows in SQLite -> serve locally without hitting network
        assertEquals(
            LocalSyncPolicy.HistoryLoadSource.LOCAL_ONLY,
            LocalSyncPolicy.planOlderHistoryLoad(localOlderCount = 50, requestedLimit = 50, localHasMoreHistory = true)
        )
        // Fewer rows in SQLite, but already reached beginning of room history -> local only
        assertEquals(
            LocalSyncPolicy.HistoryLoadSource.LOCAL_ONLY,
            LocalSyncPolicy.planOlderHistoryLoad(localOlderCount = 12, requestedLimit = 50, localHasMoreHistory = false)
        )
        // Not enough locally and server may have more -> fetch remotely
        assertEquals(
            LocalSyncPolicy.HistoryLoadSource.REMOTE_BEFORE_ID,
            LocalSyncPolicy.planOlderHistoryLoad(localOlderCount = 10, requestedLimit = 50, localHasMoreHistory = true)
        )
        assertEquals(
            LocalSyncPolicy.HistoryLoadSource.REMOTE_BEFORE_ID,
            LocalSyncPolicy.planOlderHistoryLoad(localOlderCount = 0, requestedLimit = 50, localHasMoreHistory = true)
        )
    }

    @Test
    fun isNetworkFailureHttpCode_distinguishesNetworkAndServerErrorsFrom401() {
        assertTrue(LocalSyncPolicy.isOfflineOrTransientFailure(0))
        assertTrue(LocalSyncPolicy.isOfflineOrTransientFailure(502))
        assertTrue(LocalSyncPolicy.isOfflineOrTransientFailure(504))
        assertFalse(LocalSyncPolicy.isOfflineOrTransientFailure(401))
        assertFalse(LocalSyncPolicy.isOfflineOrTransientFailure(403))
        assertFalse(LocalSyncPolicy.isOfflineOrTransientFailure(200))
    }
}
