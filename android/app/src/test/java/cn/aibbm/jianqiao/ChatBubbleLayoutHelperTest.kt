package cn.aibbm.jianqiao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatBubbleLayoutHelperTest {

    @Test
    fun peerTextAndTableBubbles_haveZeroRightMarginToExtendNearScreenEdge() {
        val normalPeer = ChatBubbleLayoutHelper.resolveTextBubbleMarginsDp(isMine = false, fullWidth = false)
        assertEquals(0, normalPeer.leftMarginDp)
        assertEquals(0, normalPeer.rightMarginDp)

        val widePeer = ChatBubbleLayoutHelper.resolveTextBubbleMarginsDp(isMine = false, fullWidth = true)
        assertEquals(0, widePeer.leftMarginDp)
        assertEquals(0, widePeer.rightMarginDp)
    }

    @Test
    fun selfTextBubbles_useZeroLeftMarginForFullWidthAndCompact16dpForNormal() {
        val fullSelf = ChatBubbleLayoutHelper.resolveTextBubbleMarginsDp(isMine = true, fullWidth = true)
        assertEquals(0, fullSelf.leftMarginDp)
        assertEquals(0, fullSelf.rightMarginDp)

        val normalSelf = ChatBubbleLayoutHelper.resolveTextBubbleMarginsDp(isMine = true, fullWidth = false)
        assertEquals(16, normalSelf.leftMarginDp)
        assertEquals(0, normalSelf.rightMarginDp)
    }

    @Test
    fun fileCardsAndOuterRowPadding_matchEdgeExpansionSpec() {
        val peerFile = ChatBubbleLayoutHelper.resolveFileCardMarginsDp(isMine = false)
        assertEquals(0, peerFile.leftMarginDp)
        assertEquals(0, peerFile.rightMarginDp)

        val selfFile = ChatBubbleLayoutHelper.resolveFileCardMarginsDp(isMine = true)
        assertEquals(16, selfFile.leftMarginDp)
        assertEquals(0, selfFile.rightMarginDp)

        assertEquals(10, ChatBubbleLayoutHelper.ROW_HORIZONTAL_PADDING_DP)
        assertTrue(ChatBubbleLayoutHelper.FILE_CARD_TITLE_MAX_WIDTH_DP >= 210)
    }
}
