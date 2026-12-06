package cn.aibbm.jianqiao

/**
 * Pure Kotlin scroll-state policy for Android [ChatView], decoupled from Android Views
 * so all edge cases (tall Markwon bubbles, SSE race updates, viewport shrink, history browsing)
 * are deterministically verified by JVM JUnit tests.
 */
object ChatAutoScrollPolicy {

    /**
     * Determines whether the chat list is currently at or within [tolerancePx] of the true bottom.
     *
     * Unlike a naive `lastVisiblePosition == count - 1` check, this verifies the actual pixel
     * bottom of the last child against the viewport bottom so a tall last bubble (e.g. a multi-page
     * Markwon reply whose top is visible while its bottom is still clipped below the screen) is
     * accurately detected as NOT at the bottom.
     */
    @JvmStatic
    fun isNearBottom(
        totalItemCount: Int,
        lastVisiblePosition: Int,
        visibleChildCount: Int,
        lastChildBottomPx: Int,
        listHeightPx: Int,
        listPaddingBottomPx: Int,
        tolerancePx: Int
    ): Boolean {
        if (totalItemCount <= 0) return true
        if (listHeightPx <= 0 || visibleChildCount <= 0) return true
        if (lastVisiblePosition < totalItemCount - 1) return false

        val viewportBottom = listHeightPx - listPaddingBottomPx
        val safeTolerance = if (tolerancePx < 0) 0 else tolerancePx
        return lastChildBottomPx <= viewportBottom + safeTolerance
    }

    /**
     * Decides whether `AbsListView.OnScrollListener.onScroll` may overwrite `pinnedToBottom`.
     *
     * During viewport resize (e.g. soft keyboard opening), Android calls `layoutChildren()` ->
     * `onScroll()` BEFORE `OnLayoutChangeListener`. Updating `pinnedToBottom` inside that
     * resize-induced `onScroll` would falsely unpin the list right before `OnLayoutChangeListener`
     * checks `shouldAutoScrollOnViewportChange`. We therefore only allow passive (non-touch)
     * `onScroll` updates when the viewport height is unchanged and no auto-scroll is in flight.
     */
    @JvmStatic
    fun shouldSyncPinnedOnScroll(
        userScrollActive: Boolean,
        autoScrollInFlight: Boolean,
        currentListHeightPx: Int,
        lastKnownListHeightPx: Int
    ): Boolean {
        if (currentListHeightPx <= 0) return false
        if (userScrollActive) return true
        if (autoScrollInFlight) return false
        return lastKnownListHeightPx > 0 && currentListHeightPx == lastKnownListHeightPx
    }

    /**
     * Resolves the effective "at bottom" state before appending/updating a message:
     * - While a programmatic auto-scroll pass is still settling (e.g. rapid burst of SSE messages),
     *   preserve [pinnedToBottom] so intermediate layout frames do not falsely unpin the list.
     * - Otherwise trust the live pixel geometry [isCurrentlyNearBottom], which remains accurate
     *   even for non-touch scroll inputs (e.g. mouse wheel or accessibility scroll).
     */
    @JvmStatic
    fun resolveEffectiveAtBottom(
        pinnedToBottom: Boolean,
        isCurrentlyNearBottom: Boolean,
        isAutoScrollInFlight: Boolean
    ): Boolean {
        return if (isAutoScrollInFlight) pinnedToBottom else isCurrentlyNearBottom
    }

    /**
     * Decides whether appending or updating a message should scroll the list to the true bottom.
     * - Own sends (text or attachment, even if SSE raced ahead and triggered the update branch)
     *   ALWAYS force-scroll to the true bottom.
     * - Incoming messages only auto-scroll if the user was already at/near the bottom.
     */
    @JvmStatic
    fun shouldAutoScrollOnIncoming(wasAtBottom: Boolean, isFromSelfSend: Boolean): Boolean {
        return isFromSelfSend || wasAtBottom
    }

    /**
     * Decides whether async content expansion (e.g. thumbnail bitmap decoded or Markdown layout
     * settling taller) should keep the list pinned to the true bottom.
     */
    @JvmStatic
    fun shouldAutoScrollOnLayoutGrow(wasPinnedToBottom: Boolean): Boolean {
        return wasPinnedToBottom
    }

    /**
     * Decides whether a viewport geometry change (e.g. soft keyboard opening, '+' panel expanding,
     * quote bar appearing) should re-pin the list to the true bottom.
     */
    @JvmStatic
    fun shouldAutoScrollOnViewportChange(
        wasPinnedToBottom: Boolean,
        oldTop: Int,
        oldBottom: Int,
        newTop: Int,
        newBottom: Int
    ): Boolean {
        if (!wasPinnedToBottom) return false
        val oldHeight = oldBottom - oldTop
        val newHeight = newBottom - newTop
        if (oldHeight <= 0 || newHeight <= 0) return false
        return newHeight < oldHeight || newBottom < oldBottom
    }

    /**
     * Computes how many pixels the last item's bottom edge still extends below the viewport bottom.
     * Returns 0 when already at or above the viewport bottom.
     */
    @JvmStatic
    fun computeRemainingBottomDeltaPx(
        lastChildBottomPx: Int,
        listHeightPx: Int,
        listPaddingBottomPx: Int
    ): Int {
        val viewportBottom = listHeightPx - listPaddingBottomPx
        val delta = lastChildBottomPx - viewportBottom
        return if (delta > 0) delta else 0
    }

    /**
     * Computes a safe single-step pixel scroll distance for `ListView.scrollListBy(int)`.
     *
     * AOSP `AbsListView.trackMotionScroll` clamps each call to strictly less than
     * `viewportHeight - 1`; splitting large deltas (e.g. multi-screen Markwon bubbles) into
     * bounded steps guarantees exact convergence to the true pixel bottom.
     */
    @JvmStatic
    fun computeScrollStepPx(remainingDeltaPx: Int, viewportContentHeightPx: Int): Int {
        if (remainingDeltaPx <= 0) return 0
        if (viewportContentHeightPx <= 2) return remainingDeltaPx
        val maxSafeStep = viewportContentHeightPx - 2
        return if (remainingDeltaPx > maxSafeStep) maxSafeStep else remainingDeltaPx
    }
}
