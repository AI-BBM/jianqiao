package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatAutoScrollPolicyTest {

    @Test
    fun isNearBottomHandlesEmptyAndUnlaidOutLists() {
        assertTrue(
            ChatAutoScrollPolicy.isNearBottom(
                totalItemCount = 0,
                lastVisiblePosition = -1,
                visibleChildCount = 0,
                lastChildBottomPx = 0,
                listHeightPx = 1200,
                listPaddingBottomPx = 0,
                tolerancePx = 48
            )
        )
        assertTrue(
            ChatAutoScrollPolicy.isNearBottom(
                totalItemCount = 10,
                lastVisiblePosition = 0,
                visibleChildCount = 0,
                lastChildBottomPx = 0,
                listHeightPx = 0,
                listPaddingBottomPx = 0,
                tolerancePx = 48
            )
        )
    }

    @Test
    fun isNearBottomDetectsTrueBottomAndTallLastBubbleClipping() {
        // Short conversation fitting within viewport
        assertTrue(
            ChatAutoScrollPolicy.isNearBottom(
                totalItemCount = 4,
                lastVisiblePosition = 3,
                visibleChildCount = 4,
                lastChildBottomPx = 520,
                listHeightPx = 1200,
                listPaddingBottomPx = 16,
                tolerancePx = 48
            )
        )

        // Exactly at viewport bottom (1200 - 16 = 1184) and within 48px tolerance
        assertTrue(
            ChatAutoScrollPolicy.isNearBottom(
                totalItemCount = 25,
                lastVisiblePosition = 24,
                visibleChildCount = 6,
                lastChildBottomPx = 1184,
                listHeightPx = 1200,
                listPaddingBottomPx = 16,
                tolerancePx = 48
            )
        )
        assertTrue(
            ChatAutoScrollPolicy.isNearBottom(
                totalItemCount = 25,
                lastVisiblePosition = 24,
                visibleChildCount = 6,
                lastChildBottomPx = 1232,
                listHeightPx = 1200,
                listPaddingBottomPx = 16,
                tolerancePx = 48
            )
        )

        // Tall Markwon last bubble: last item IS visible, but its bottom is far below viewport
        assertFalse(
            ChatAutoScrollPolicy.isNearBottom(
                totalItemCount = 25,
                lastVisiblePosition = 24,
                visibleChildCount = 1,
                lastChildBottomPx = 2400,
                listHeightPx = 1200,
                listPaddingBottomPx = 16,
                tolerancePx = 48
            )
        )

        // Scrolled up reading earlier history: last item not even visible
        assertFalse(
            ChatAutoScrollPolicy.isNearBottom(
                totalItemCount = 25,
                lastVisiblePosition = 18,
                visibleChildCount = 6,
                lastChildBottomPx = 1180,
                listHeightPx = 1200,
                listPaddingBottomPx = 16,
                tolerancePx = 48
            )
        )
    }

    @Test
    fun shouldAutoScrollOnIncomingDistinguishesSelfSendFromHistoryReading() {
        // Own send (text or attachment, including SSE race update branch) ALWAYS scrolls to bottom
        assertTrue(ChatAutoScrollPolicy.shouldAutoScrollOnIncoming(wasAtBottom = true, isFromSelfSend = true))
        assertTrue(ChatAutoScrollPolicy.shouldAutoScrollOnIncoming(wasAtBottom = false, isFromSelfSend = true))

        // Incoming SSE message scrolls ONLY when user was already at/near bottom
        assertTrue(ChatAutoScrollPolicy.shouldAutoScrollOnIncoming(wasAtBottom = true, isFromSelfSend = false))
        assertFalse(ChatAutoScrollPolicy.shouldAutoScrollOnIncoming(wasAtBottom = false, isFromSelfSend = false))

        // Effective at-bottom resolution:
        // - In-flight auto-scroll burst keeps pinnedToBottom even before layout finishes
        assertTrue(
            ChatAutoScrollPolicy.resolveEffectiveAtBottom(
                pinnedToBottom = true,
                isCurrentlyNearBottom = false,
                isAutoScrollInFlight = true
            )
        )
        // - Idle list trusts real pixel geometry (handles mouse wheel / non-touch scroll up)
        assertFalse(
            ChatAutoScrollPolicy.resolveEffectiveAtBottom(
                pinnedToBottom = true,
                isCurrentlyNearBottom = false,
                isAutoScrollInFlight = false
            )
        )
        assertTrue(
            ChatAutoScrollPolicy.resolveEffectiveAtBottom(
                pinnedToBottom = false,
                isCurrentlyNearBottom = true,
                isAutoScrollInFlight = false
            )
        )
    }

    @Test
    fun shouldAutoScrollOnLayoutGrowAndViewportShrinkRespectsPinnedState() {
        // Async image decode or Markwon re-layout growth while pinned keeps bottom visible
        assertTrue(ChatAutoScrollPolicy.shouldAutoScrollOnLayoutGrow(wasPinnedToBottom = true))
        assertFalse(ChatAutoScrollPolicy.shouldAutoScrollOnLayoutGrow(wasPinnedToBottom = false))

        // Soft keyboard / '+' panel opens (viewport height shrinks from 1200 to 700)
        assertTrue(
            ChatAutoScrollPolicy.shouldAutoScrollOnViewportChange(
                wasPinnedToBottom = true,
                oldTop = 100,
                oldBottom = 1300,
                newTop = 100,
                newBottom = 800
            )
        )

        // Same height -> no redundant scroll
        assertFalse(
            ChatAutoScrollPolicy.shouldAutoScrollOnViewportChange(
                wasPinnedToBottom = true,
                oldTop = 100,
                oldBottom = 1300,
                newTop = 100,
                newBottom = 1300
            )
        )

        // User scrolled up reading history -> keyboard opening must NOT yank them to bottom
        assertFalse(
            ChatAutoScrollPolicy.shouldAutoScrollOnViewportChange(
                wasPinnedToBottom = false,
                oldTop = 100,
                oldBottom = 1300,
                newTop = 100,
                newBottom = 800
            )
        )

        // AOSP lifecycle guard: resize-induced onScroll (height shrunk from 1200 -> 700) must NOT
        // overwrite pinnedToBottom before OnLayoutChangeListener fires
        assertFalse(
            ChatAutoScrollPolicy.shouldSyncPinnedOnScroll(
                userScrollActive = false,
                autoScrollInFlight = false,
                currentListHeightPx = 700,
                lastKnownListHeightPx = 1200
            )
        )
        // Passive scroll (e.g. mouse wheel) with stable viewport height DOES sync pinnedToBottom
        assertTrue(
            ChatAutoScrollPolicy.shouldSyncPinnedOnScroll(
                userScrollActive = false,
                autoScrollInFlight = false,
                currentListHeightPx = 1200,
                lastKnownListHeightPx = 1200
            )
        )
        // Active user drag always syncs pinnedToBottom
        assertTrue(
            ChatAutoScrollPolicy.shouldSyncPinnedOnScroll(
                userScrollActive = true,
                autoScrollInFlight = false,
                currentListHeightPx = 700,
                lastKnownListHeightPx = 1200
            )
        )
    }

    @Test
    fun remainingBottomDeltaAndStepConvergeForMultiScreenTallBubble() {
        val viewportHeight = 1200
        val paddingBottom = 16
        var childBottom = 3800 // > 3x viewport height

        var steps = 0
        while (steps < 20) {
            val delta = ChatAutoScrollPolicy.computeRemainingBottomDeltaPx(
                lastChildBottomPx = childBottom,
                listHeightPx = viewportHeight,
                listPaddingBottomPx = paddingBottom
            )
            if (delta <= 0) break
            val step = ChatAutoScrollPolicy.computeScrollStepPx(delta, viewportHeight - paddingBottom)
            assertTrue("each step must be positive", step > 0)
            assertTrue("each step must stay strictly below viewport height (AOSP ListView limit)", step < viewportHeight - paddingBottom)
            childBottom -= step
            steps++
        }

        assertEquals(viewportHeight - paddingBottom, childBottom)
        assertTrue("should converge in a handful of steps, took $steps", steps in 2..6)
        assertEquals(
            0,
            ChatAutoScrollPolicy.computeRemainingBottomDeltaPx(
                lastChildBottomPx = 900,
                listHeightPx = 1200,
                listPaddingBottomPx = 16
            )
        )
    }
}
