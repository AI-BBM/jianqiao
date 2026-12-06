package cn.aibbm.jianqiao

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import kotlin.math.abs

object MarkdownTableViewBuilder {

    /**
     * HorizontalScrollView that claims horizontal touch drags cleanly inside a vertical ListView / ScrollView
     * so users can slide wide tables left/right smoothly without fighting vertical chat scrolling.
     */
    private class TableHorizontalScrollView(ctx: Context) : HorizontalScrollView(ctx) {
        private val touchSlop = ViewConfiguration.get(ctx).scaledTouchSlop
        private var startX = 0f
        private var startY = 0f

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = ev.x
                    startY = ev.y
                    if (canScrollHorizontally(1) || canScrollHorizontally(-1)) {
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = abs(ev.x - startX)
                    val dy = abs(ev.y - startY)
                    if (dx > touchSlop && dx >= dy) {
                        parent?.requestDisallowInterceptTouchEvent(true)
                    } else if (dy > touchSlop && dy > dx * 1.4f) {
                        parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            return super.onInterceptTouchEvent(ev)
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    val dx = abs(ev.x - startX)
                    val dy = abs(ev.y - startY)
                    if (dx >= dy) {
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            return super.onTouchEvent(ev)
        }
    }

    private data class TablePalette(
        val cardBg: Int,
        val toolbarBg: Int,
        val borderColor: Int,
        val headerBg: Int,
        val evenRowBg: Int,
        val oddRowBg: Int,
        val textColor: Int,
        val mutedTextColor: Int,
        val actionBg: Int,
        val actionText: Int
    )

    private fun resolvePalette(theme: UiTheme, isMine: Boolean, isDocMode: Boolean): TablePalette {
        if (theme.night) {
            return if (isMine && !isDocMode) {
                TablePalette(
                    cardBg = Color.parseColor("#215D2E"),
                    toolbarBg = Color.parseColor("#1B4E26"),
                    borderColor = Color.parseColor("#4B945B"),
                    headerBg = Color.parseColor("#1D5229"),
                    evenRowBg = Color.parseColor("#256A34"),
                    oddRowBg = Color.parseColor("#215E2E"),
                    textColor = Color.parseColor("#F1F5F9"),
                    mutedTextColor = Color.parseColor("#A7F3D0"),
                    actionBg = Color.parseColor("#14532D"),
                    actionText = Color.parseColor("#86EFAC")
                )
            } else {
                TablePalette(
                    cardBg = Color.parseColor("#1E222A"),
                    toolbarBg = Color.parseColor("#252A34"),
                    borderColor = Color.parseColor("#3A414E"),
                    headerBg = Color.parseColor("#2A303C"),
                    evenRowBg = Color.parseColor("#1C2027"),
                    oddRowBg = Color.parseColor("#222731"),
                    textColor = Color.parseColor("#F1F5F9"),
                    mutedTextColor = Color.parseColor("#94A3B8"),
                    actionBg = Color.parseColor("#123721"),
                    actionText = Color.parseColor("#4ADE80")
                )
            }
        }
        return if (isMine && !isDocMode) {
            TablePalette(
                cardBg = Color.parseColor("#8AE361"),
                toolbarBg = Color.parseColor("#7ED957"),
                borderColor = Color.parseColor("#57B837"),
                headerBg = Color.parseColor("#7CD655"),
                evenRowBg = Color.parseColor("#95EC69"),
                oddRowBg = Color.parseColor("#89E360"),
                textColor = Color.parseColor("#0F172A"),
                mutedTextColor = Color.parseColor("#14532D"),
                actionBg = Color.parseColor("#F0FDF4"),
                actionText = Color.parseColor("#15803D")
            )
        } else {
            TablePalette(
                cardBg = Color.parseColor("#FFFFFF"),
                toolbarBg = Color.parseColor("#F8FAFC"),
                borderColor = Color.parseColor("#CBD5E1"),
                headerBg = Color.parseColor("#F1F5F9"),
                evenRowBg = Color.parseColor("#FFFFFF"),
                oddRowBg = Color.parseColor("#F8FAFC"),
                textColor = Color.parseColor("#0F172A"),
                mutedTextColor = Color.parseColor("#64748B"),
                actionBg = Color.parseColor("#DCFCE7"),
                actionText = Color.parseColor("#15803D")
            )
        }
    }

    @JvmStatic
    fun buildInlineTableCard(
        ctx: Context,
        table: MarkdownTableParser.TableBlock,
        theme: UiTheme,
        isMine: Boolean,
        isDocMode: Boolean,
        onFullscreenClick: View.OnClickListener?,
        onLongClick: View.OnLongClickListener?
    ): View {
        val palette = resolvePalette(theme, isMine, isDocMode)
        val radius = UiTheme.dp(ctx, 8)
        val borderPx = Math.max(1, UiTheme.dp(ctx, 1))

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.roundedBordered(palette.cardBg, palette.borderColor, borderPx, radius)
            clipChildren = true
            clipToPadding = true
        }

        // Compact header toolbar: "<cols>列 · 左右滑动" + "全屏查看" button
        val toolbar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(palette.toolbarBg)
            setPadding(UiTheme.dp(ctx, 10), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 8), UiTheme.dp(ctx, 6))
            if (onLongClick != null) {
                setOnLongClickListener(onLongClick)
            }
        }

        val infoTv = TextView(ctx).apply {
            text = "${table.columnCount}列 · ${table.rowCount}行 · 左右滑动"
            textSize = 11f
            setTextColor(palette.mutedTextColor)
            maxLines = 1
        }
        toolbar.addView(infoTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (onFullscreenClick != null) {
            val fsBtn = TextView(ctx).apply {
                text = "全屏查看"
                textSize = 11.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(palette.actionText)
                background = UiTheme.rounded(palette.actionBg, UiTheme.dp(ctx, 6))
                setPadding(UiTheme.dp(ctx, 9), UiTheme.dp(ctx, 3), UiTheme.dp(ctx, 9), UiTheme.dp(ctx, 3))
                setOnClickListener(onFullscreenClick)
            }
            toolbar.addView(
                fsBtn,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
        card.addView(toolbar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val topDiv = View(ctx).apply { setBackgroundColor(palette.borderColor) }
        card.addView(topDiv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, borderPx))

        val hsv = TableHorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = true
            isScrollbarFadingEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            isFillViewport = false
        }
        val tableLayout = buildTableLayout(ctx, table, theme, palette, isMine, isFullscreen = false)
        hsv.addView(tableLayout, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        card.addView(hsv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        return card
    }

    @JvmStatic
    fun buildFullscreenTableView(
        ctx: Context,
        table: MarkdownTableParser.TableBlock,
        theme: UiTheme
    ): View {
        val cfg = MarkdownTableParser.resolveFullscreenConfig(table.rawMarkdown)
        return buildFullscreenTableView(ctx, table, theme, cfg.contentTopClearanceDp, cfg.contentSidePaddingDp)
    }

    @JvmStatic
    fun buildFullscreenTableView(
        ctx: Context,
        table: MarkdownTableParser.TableBlock,
        theme: UiTheme,
        topClearanceDp: Int,
        sidePaddingDp: Int
    ): View {
        val palette = resolvePalette(theme, isMine = false, isDocMode = true)
        val vScroll = ScrollView(ctx).apply {
            setBackgroundColor(theme.bgPrimary)
            isVerticalScrollBarEnabled = true
            clipToPadding = false
        }
        val hScroll = TableHorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = true
            isScrollbarFadingEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            clipToPadding = false
        }
        val sidePad = UiTheme.dp(ctx, sidePaddingDp)
        val topPad = UiTheme.dp(ctx, topClearanceDp)
        val bottomPad = UiTheme.dp(ctx, 24)
        val tableWrap = FrameLayout(ctx).apply {
            setPadding(sidePad, topPad, sidePad, bottomPad)
        }
        val tableLayout = buildTableLayout(ctx, table, theme, palette, isMine = false, isFullscreen = true)
        tableWrap.addView(tableLayout, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        hScroll.addView(tableWrap, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        vScroll.addView(hScroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        vScroll.tag = tableWrap
        return vScroll
    }

    /**
     * Dynamically updates table content padding to clear display cutouts, gesture insets,
     * and the top-left floating back pill (so row 1 col 1 is never obscured when scrolled to origin).
     */
    @JvmStatic
    fun applyFullscreenTableInsets(
        fullscreenView: View?,
        safeLeftPx: Int,
        safeTopPx: Int,
        safeRightPx: Int,
        safeBottomPx: Int,
        config: MarkdownTableParser.TableFullscreenConfig
    ) {
        val wrap = fullscreenView?.tag as? View ?: return
        val ctx = wrap.context
        val sidePad = UiTheme.dp(ctx, config.contentSidePaddingDp)
        val topClearance = UiTheme.dp(ctx, config.contentTopClearanceDp)
        val bottomPad = UiTheme.dp(ctx, 20)
        wrap.setPadding(
            safeLeftPx + sidePad,
            safeTopPx + topClearance,
            safeRightPx + sidePad,
            safeBottomPx + bottomPad
        )
    }

    /**
     * Minimal translucent pill back button overlaid in the top-left safe area of fullscreen table mode.
     */
    @JvmStatic
    fun buildFloatingBackButton(
        ctx: Context,
        theme: UiTheme,
        config: MarkdownTableParser.TableFullscreenConfig,
        onClick: View.OnClickListener
    ): TextView {
        val bgColor = if (theme.night) {
            Color.argb(210, 30, 34, 42)
        } else {
            Color.argb(220, 255, 255, 255)
        }
        val strokeColor = if (theme.night) {
            Color.argb(145, 148, 163, 184)
        } else {
            Color.argb(130, 100, 116, 139)
        }
        val textColor = if (theme.night) {
            Color.parseColor("#F8FAFC")
        } else {
            Color.parseColor("#111827")
        }
        val radius = UiTheme.dp(ctx, 18)
        val strokePx = Math.max(1, UiTheme.dp(ctx, 1))

        return TextView(ctx).apply {
            text = config.floatingBackLabel
            contentDescription = config.floatingBackContentDesc
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
            gravity = Gravity.CENTER
            background = UiTheme.roundedBordered(bgColor, strokeColor, strokePx, radius)
            setPadding(UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 6), UiTheme.dp(ctx, 14), UiTheme.dp(ctx, 6))
            minHeight = UiTheme.dp(ctx, 34)
            elevation = UiTheme.dpf(ctx, 4f)
            isClickable = true
            isFocusable = true
            setOnClickListener(onClick)
        }
    }

    private fun buildTableLayout(
        ctx: Context,
        table: MarkdownTableParser.TableBlock,
        theme: UiTheme,
        palette: TablePalette,
        isMine: Boolean,
        isFullscreen: Boolean
    ): TableLayout {
        val colWidthsDp = MarkdownTableParser.computeColumnWidthsDp(table, isFullscreen)
        val borderPx = Math.max(1, UiTheme.dp(ctx, 1))
        val cellPadH = UiTheme.dp(ctx, if (isFullscreen) 12 else 10)
        val cellPadV = UiTheme.dp(ctx, if (isFullscreen) 9 else 7)
        val textSizeSp = if (isFullscreen) 14f else 13f

        val layout = TableLayout(ctx).apply {
            isShrinkAllColumns = false
            isStretchAllColumns = false
            setBackgroundColor(palette.borderColor)
        }

        // Header row
        val headerRow = TableRow(ctx)
        for (c in 0 until table.columnCount) {
            val cellWidthPx = UiTheme.dp(ctx, colWidthsDp[c])
            val align = table.alignments.getOrElse(c) { MarkdownTableParser.ColumnAlign.LEFT }
            val cellTv = buildCellTextView(
                ctx = ctx,
                rawText = table.headers[c],
                theme = theme,
                isMine = isMine,
                isHeader = true,
                textColor = palette.textColor,
                cellBg = palette.headerBg,
                borderColor = palette.borderColor,
                borderPx = borderPx,
                align = align,
                widthPx = cellWidthPx,
                padH = cellPadH,
                padV = cellPadV,
                textSizeSp = textSizeSp
            )
            headerRow.addView(cellTv, TableRow.LayoutParams(cellWidthPx, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        layout.addView(headerRow, TableLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Body rows with zebra striping
        for (r in table.rows.indices) {
            val rowData = table.rows[r]
            val rowBg = if (r % 2 == 1) palette.oddRowBg else palette.evenRowBg
            val tr = TableRow(ctx)
            for (c in 0 until table.columnCount) {
                val cellWidthPx = UiTheme.dp(ctx, colWidthsDp[c])
                val align = table.alignments.getOrElse(c) { MarkdownTableParser.ColumnAlign.LEFT }
                val rawCell = if (c < rowData.size) rowData[c] else ""
                val cellTv = buildCellTextView(
                    ctx = ctx,
                    rawText = rawCell,
                    theme = theme,
                    isMine = isMine,
                    isHeader = false,
                    textColor = palette.textColor,
                    cellBg = rowBg,
                    borderColor = palette.borderColor,
                    borderPx = borderPx,
                    align = align,
                    widthPx = cellWidthPx,
                    padH = cellPadH,
                    padV = cellPadV,
                    textSizeSp = textSizeSp
                )
                tr.addView(cellTv, TableRow.LayoutParams(cellWidthPx, ViewGroup.LayoutParams.MATCH_PARENT))
            }
            layout.addView(tr, TableLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        return layout
    }

    private fun buildCellTextView(
        ctx: Context,
        rawText: String,
        theme: UiTheme,
        isMine: Boolean,
        isHeader: Boolean,
        textColor: Int,
        cellBg: Int,
        borderColor: Int,
        borderPx: Int,
        align: MarkdownTableParser.ColumnAlign,
        widthPx: Int,
        padH: Int,
        padV: Int,
        textSizeSp: Float
    ): TextView {
        val tv = TextView(ctx).apply {
            textSize = textSizeSp
            setTextColor(textColor)
            setLineSpacing(UiTheme.dpf(ctx, 2f), 1.08f)
            if (isHeader) {
                typeface = Typeface.DEFAULT_BOLD
            }
            gravity = when (align) {
                MarkdownTableParser.ColumnAlign.CENTER -> Gravity.CENTER_HORIZONTAL or Gravity.CENTER_VERTICAL
                MarkdownTableParser.ColumnAlign.RIGHT -> Gravity.END or Gravity.CENTER_VERTICAL
                MarkdownTableParser.ColumnAlign.LEFT -> Gravity.START or Gravity.CENTER_VERTICAL
            }
            minWidth = widthPx
            maxWidth = widthPx
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                setColor(cellBg)
                setStroke(borderPx, borderColor)
            }
        }
        MarkdownRenderer.renderTableCell(tv, rawText, theme, isMine)
        return tv
    }
}
