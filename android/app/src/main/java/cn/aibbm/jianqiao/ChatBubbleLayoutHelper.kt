package cn.aibbm.jianqiao

/**
 * Pure Kotlin layout margin policy for Android chat bubbles and file cards.
 * Keeps peer messages extending cleanly to the right edge (zero extra opposite margin)
 * while maintaining balanced spacing for self messages.
 */
object ChatBubbleLayoutHelper {

    const val ROW_HORIZONTAL_PADDING_DP = 10
    const val FILE_CARD_TITLE_MAX_WIDTH_DP = 210
    const val SELF_NORMAL_LEFT_MARGIN_DP = 16

    data class BubbleMarginsDp(
        val leftMarginDp: Int,
        val rightMarginDp: Int
    )

    @JvmStatic
    fun resolveTextBubbleMarginsDp(isMine: Boolean, fullWidth: Boolean): BubbleMarginsDp {
        return if (!isMine) {
            BubbleMarginsDp(leftMarginDp = 0, rightMarginDp = 0)
        } else if (fullWidth) {
            BubbleMarginsDp(leftMarginDp = 0, rightMarginDp = 0)
        } else {
            BubbleMarginsDp(leftMarginDp = SELF_NORMAL_LEFT_MARGIN_DP, rightMarginDp = 0)
        }
    }

    @JvmStatic
    fun resolveFileCardMarginsDp(isMine: Boolean): BubbleMarginsDp {
        return if (!isMine) {
            BubbleMarginsDp(leftMarginDp = 0, rightMarginDp = 0)
        } else {
            BubbleMarginsDp(leftMarginDp = SELF_NORMAL_LEFT_MARGIN_DP, rightMarginDp = 0)
        }
    }
}
