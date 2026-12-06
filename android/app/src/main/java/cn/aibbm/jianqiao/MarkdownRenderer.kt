package cn.aibbm.jianqiao

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ReplacementSpan
import android.text.style.TypefaceSpan
import android.text.style.URLSpan
import android.text.util.Linkify
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.TextView
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.MarkwonConfiguration
import io.noties.markwon.core.MarkwonTheme
import io.noties.markwon.core.spans.CodeBlockSpan
import io.noties.markwon.core.spans.CodeSpan
import io.noties.markwon.core.spans.LinkSpan
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.ext.tables.TableAwareMovementMethod
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.ext.tables.TableTheme
import io.noties.markwon.linkify.LinkifyPlugin
import io.noties.markwon.movement.MovementMethodPlugin
import java.util.concurrent.ConcurrentHashMap

object MarkdownRenderer {

    private const val STYLE_BUBBLE_MINE = 1
    private const val STYLE_BUBBLE_OTHER = 2
    private const val STYLE_DOC_READER = 3
    private const val STYLE_SYSTEM_NOTICE = 4

    private val cache = ConcurrentHashMap<Int, Markwon>()

    @JvmStatic
    fun renderChatBubble(textView: TextView, raw: String?, theme: UiTheme, isMine: Boolean) {
        renderChatBubble(textView, raw, theme, isMine, null, null)
    }

    @JvmStatic
    fun renderChatBubble(
        textView: TextView,
        raw: String?,
        theme: UiTheme,
        isMine: Boolean,
        knownMentionNames: Collection<String>?,
        selfMentionNames: Collection<String>?
    ) {
        val text = raw?.trim() ?: ""
        if (text.isEmpty()) {
            textView.text = ""
            return
        }
        val style = if (isMine) STYLE_BUBBLE_MINE else STYLE_BUBBLE_OTHER
        val markwon = getOrCreate(textView.context.applicationContext, theme.night, style)
        applyMarkdownTrimmed(markwon, textView, text, theme, isMine, knownMentionNames, selfMentionNames)
    }

    @JvmStatic
    fun renderSystemNotice(textView: TextView, raw: String?, theme: UiTheme) {
        val text = raw?.trim() ?: ""
        if (text.isEmpty()) {
            textView.text = ""
            return
        }
        val markwon = getOrCreate(textView.context.applicationContext, theme.night, STYLE_SYSTEM_NOTICE)
        val normalized = MarkdownPreviewFormatter.normalizeForCommonMark(text)
        val node = markwon.parse(normalized)
        val rendered = markwon.render(node)
        val trimmed = trimTrailingNewlines(rendered)
        markwon.setParsedMarkdown(textView, trimmed)
    }

    @JvmStatic
    fun renderMarkdownDocument(textView: TextView, raw: String?, theme: UiTheme) {
        val text = raw ?: ""
        if (text.isEmpty()) {
            textView.text = ""
            return
        }
        val markwon = getOrCreate(textView.context.applicationContext, theme.night, STYLE_DOC_READER)
        val normalized = MarkdownPreviewFormatter.normalizeForCommonMark(text)
        markwon.setMarkdown(textView, normalized)
    }

    @JvmStatic
    fun renderTableCell(textView: TextView, raw: String?, theme: UiTheme, isMine: Boolean) {
        val text = raw?.trim() ?: ""
        if (text.isEmpty()) {
            textView.text = ""
            return
        }
        val style = if (isMine) STYLE_BUBBLE_MINE else STYLE_BUBBLE_OTHER
        val markwon = getOrCreate(textView.context.applicationContext, theme.night, style)
        val node = markwon.parse(text)
        val rendered = markwon.render(node)
        val trimmed = trimTrailingNewlines(rendered)
        markwon.setParsedMarkdown(textView, trimmed)
    }

    private fun applyMarkdownTrimmed(
        markwon: Markwon,
        textView: TextView,
        raw: String,
        theme: UiTheme,
        isMine: Boolean,
        knownMentionNames: Collection<String>?,
        selfMentionNames: Collection<String>?
    ) {
        val normalized = MarkdownPreviewFormatter.normalizeForCommonMark(raw)
        val node = markwon.parse(normalized)
        val rendered = markwon.render(node)
        val trimmed = trimTrailingNewlines(rendered)
        val highlighted = applyMentionHighlightSpans(
            textView.context,
            trimmed,
            theme,
            isMine,
            knownMentionNames,
            selfMentionNames
        )
        markwon.setParsedMarkdown(textView, highlighted)
    }

    private fun applyMentionHighlightSpans(
        ctx: Context,
        spanned: Spanned,
        theme: UiTheme,
        isMine: Boolean,
        knownMentionNames: Collection<String>?,
        selfMentionNames: Collection<String>?
    ): Spanned {
        if (spanned.isEmpty() || (spanned.indexOf('@') < 0 && spanned.indexOf('\uFF20') < 0)) {
            return spanned
        }
        val excluded = collectExcludedSpanRanges(spanned)
        val ranges = ChatMentionHelper.findMentionRanges(
            text = spanned,
            knownNames = knownMentionNames,
            selfNames = selfMentionNames,
            excludedRanges = excluded
        )
        if (ranges.isEmpty()) {
            return spanned
        }
        val ssb = if (spanned is SpannableStringBuilder) spanned else SpannableStringBuilder(spanned)
        val density = ctx.resources.displayMetrics.density
        for (r in ranges) {
            val colors = resolveMentionPillColors(theme.night, isMine, r.isSelf)
            ssb.setSpan(
                MentionPillSpan(
                    bgColor = colors[0],
                    borderColor = colors[1],
                    textColor = colors[2],
                    density = density
                ),
                r.start,
                r.end,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return ssb
    }

    private fun collectExcludedSpanRanges(spanned: Spanned): List<IntRange> {
        val out = ArrayList<IntRange>()
        val allSpans = spanned.getSpans(0, spanned.length, Any::class.java) ?: return out
        for (span in allSpans) {
            val skip = span is CodeSpan ||
                span is CodeBlockSpan ||
                span is LinkSpan ||
                span is URLSpan ||
                (span is TypefaceSpan && "monospace".equals(span.family, ignoreCase = true))
            if (skip) {
                val st = spanned.getSpanStart(span)
                val en = spanned.getSpanEnd(span)
                if (st >= 0 && en > st) {
                    out.add(st until en)
                }
            }
        }
        return out
    }

    /**
     * Returns [bgColor, borderColor, textColor] with high contrast across all 4 theme/bubble combinations.
     */
    private fun resolveMentionPillColors(isDark: Boolean, isMine: Boolean, isSelf: Boolean): IntArray {
        if (isSelf) {
            return if (isDark) {
                if (isMine) {
                    intArrayOf(0xFF78350F.toInt(), 0xFFFBBF24.toInt(), 0xFFFEF3C7.toInt())
                } else {
                    intArrayOf(0xFF451A03.toInt(), 0xFFF59E0B.toInt(), 0xFFFCD34D.toInt())
                }
            } else {
                intArrayOf(0xFFFEF3C7.toInt(), 0xFFD97706.toInt(), 0xFF92400E.toInt())
            }
        }
        return if (isDark) {
            if (isMine) {
                // Dark green self bubble -> crisp deep forest pill with bright mint border & light text
                intArrayOf(0xFF14532D.toInt(), 0xFF86EFAC.toInt(), 0xFFECFDF5.toInt())
            } else {
                // Dark gray peer bubble -> rich slate-blue pill with bright sky accent
                intArrayOf(0xFF1E3A5F.toInt(), 0xFF60A5FA.toInt(), 0xFF93C5FD.toInt())
            }
        } else {
            if (isMine) {
                // Light green self bubble (#95EC69) -> crisp frosted-mint pill with deep emerald border & text
                intArrayOf(0xFFF0FDF4.toInt(), 0xFF15803D.toInt(), 0xFF14532D.toInt())
            } else {
                // White peer bubble (#FFFFFF) -> soft sky-blue pill with bold royal blue text
                intArrayOf(0xFFDBEAFE.toInt(), 0xFF93C5FD.toInt(), 0xFF1D4ED8.toInt())
            }
        }
    }

    private class MentionPillSpan(
        private val bgColor: Int,
        private val borderColor: Int,
        private val textColor: Int,
        density: Float
    ) : ReplacementSpan() {
        private val padH = 5f * density
        private val padV = 1.5f * density
        private val marginH = 1.5f * density
        private val radius = 5f * density
        private val strokeW = Math.max(1f, 1f * density)

        override fun getSize(
            paint: Paint,
            text: CharSequence,
            start: Int,
            end: Int,
            fm: Paint.FontMetricsInt?
        ): Int {
            val prevTypeface = paint.typeface
            paint.typeface = Typeface.create(prevTypeface, Typeface.BOLD)
            val textW = paint.measureText(text, start, end)
            paint.typeface = prevTypeface
            return Math.round(textW + padH * 2f + marginH * 2f)
        }

        override fun draw(
            canvas: Canvas,
            text: CharSequence,
            start: Int,
            end: Int,
            x: Float,
            top: Int,
            y: Int,
            bottom: Int,
            paint: Paint
        ) {
            val prevColor = paint.color
            val prevStyle = paint.style
            val prevStroke = paint.strokeWidth
            val prevTypeface = paint.typeface
            val prevAntiAlias = paint.isAntiAlias

            paint.isAntiAlias = true
            paint.typeface = Typeface.create(prevTypeface, Typeface.BOLD)
            val textW = paint.measureText(text, start, end)
            val fm = paint.fontMetrics

            val rectTop = y + fm.ascent - padV
            val rectBottom = y + fm.descent + padV
            val rect = RectF(x + marginH, rectTop, x + marginH + textW + padH * 2f, rectBottom)

            paint.style = Paint.Style.FILL
            paint.color = bgColor
            canvas.drawRoundRect(rect, radius, radius, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = strokeW
            paint.color = borderColor
            canvas.drawRoundRect(rect, radius, radius, paint)

            paint.style = Paint.Style.FILL
            paint.color = textColor
            canvas.drawText(text, start, end, x + marginH + padH, y.toFloat(), paint)

            paint.color = prevColor
            paint.style = prevStyle
            paint.strokeWidth = prevStroke
            paint.typeface = prevTypeface
            paint.isAntiAlias = prevAntiAlias
        }
    }

    private fun trimTrailingNewlines(spanned: android.text.Spanned): android.text.Spanned {
        var end = spanned.length
        while (end > 0 && (spanned[end - 1] == '\n' || spanned[end - 1] == '\r')) {
            end--
        }
        if (end == spanned.length) return spanned
        val ssb = SpannableStringBuilder(spanned)
        ssb.delete(end, ssb.length)
        return ssb
    }

    private fun getOrCreate(appCtx: Context, isDark: Boolean, style: Int): Markwon {
        val key = (if (isDark) 100 else 0) + style
        return cache.getOrPut(key) { buildMarkwon(appCtx, isDark, style) }
    }

    private fun buildMarkwon(appCtx: Context, isDark: Boolean, style: Int): Markwon {
        val density = appCtx.resources.displayMetrics.density
        fun dp(v: Int): Int = Math.round(v * density)

        val isMine = style == STYLE_BUBBLE_MINE
        val isDoc = style == STYLE_DOC_READER
        val isSystem = style == STYLE_SYSTEM_NOTICE

        val codeBg: Int
        val codeBlockBg: Int
        val codeTextColor: Int
        val quoteBarColor: Int
        val linkColor: Int
        val tableBorderColor: Int
        val tableHeaderBg: Int
        val tableOddBg: Int
        val hrColor: Int

        if (isDark) {
            if (isSystem) {
                codeBg = Color.parseColor("#2E343D")
                codeBlockBg = Color.parseColor("#1D2127")
                codeTextColor = Color.parseColor("#CBD5E1")
                quoteBarColor = Color.parseColor("#64748B")
                linkColor = Color.parseColor("#60A5FA")
                tableBorderColor = Color.parseColor("#3F444E")
                tableHeaderBg = Color.parseColor("#2B303A")
                tableOddBg = Color.parseColor("#1F232A")
                hrColor = Color.parseColor("#3F444E")
            } else if (isMine) {
                codeBg = Color.parseColor("#1E572A")
                codeBlockBg = Color.parseColor("#184823")
                codeTextColor = Color.parseColor("#ECFDF5")
                quoteBarColor = Color.parseColor("#A7F3D0")
                linkColor = Color.parseColor("#BAE6FD")
                tableBorderColor = Color.parseColor("#4B945B")
                tableHeaderBg = Color.parseColor("#215D2E")
                tableOddBg = Color.parseColor("#256A34")
                hrColor = Color.parseColor("#4B945B")
            } else {
                codeBg = Color.parseColor("#333842")
                codeBlockBg = Color.parseColor("#16191F")
                codeTextColor = Color.parseColor("#E2E8F0")
                quoteBarColor = Color.parseColor("#07C160")
                linkColor = Color.parseColor("#60A5FA")
                tableBorderColor = Color.parseColor("#3F444E")
                tableHeaderBg = Color.parseColor("#2B303A")
                tableOddBg = Color.parseColor("#1F232A")
                hrColor = Color.parseColor("#3F444E")
            }
        } else {
            if (isSystem) {
                codeBg = Color.parseColor("#D5DAE2")
                codeBlockBg = Color.parseColor("#DCE1E8")
                codeTextColor = Color.parseColor("#334155")
                quoteBarColor = Color.parseColor("#94A3B8")
                linkColor = Color.parseColor("#2563EB")
                tableBorderColor = Color.parseColor("#CBD5E1")
                tableHeaderBg = Color.parseColor("#E2E8F0")
                tableOddBg = Color.parseColor("#EEF2F6")
                hrColor = Color.parseColor("#CBD5E1")
            } else if (isMine) {
                codeBg = Color.parseColor("#7DD854")
                codeBlockBg = Color.parseColor("#83DE5B")
                codeTextColor = Color.parseColor("#0F172A")
                quoteBarColor = Color.parseColor("#15803D")
                linkColor = Color.parseColor("#0B57D0")
                tableBorderColor = Color.parseColor("#57B837")
                tableHeaderBg = Color.parseColor("#7ED957")
                tableOddBg = Color.parseColor("#8AE361")
                hrColor = Color.parseColor("#57B837")
            } else {
                codeBg = Color.parseColor("#F1F5F9")
                codeBlockBg = Color.parseColor("#F8FAFC")
                codeTextColor = Color.parseColor("#0F172A")
                quoteBarColor = Color.parseColor("#07C160")
                linkColor = Color.parseColor("#1D4ED8")
                tableBorderColor = Color.parseColor("#CBD5E1")
                tableHeaderBg = Color.parseColor("#F1F5F9")
                tableOddBg = Color.parseColor("#F8FAFC")
                hrColor = Color.parseColor("#E2E8F0")
            }
        }

        val tableTheme = TableTheme.Builder()
            .tableCellPadding(dp(if (isDoc) 8 else 6))
            .tableBorderColor(tableBorderColor)
            .tableBorderWidth(Math.max(1, dp(1)))
            .tableHeaderRowBackgroundColor(tableHeaderBg)
            .tableOddRowBackgroundColor(tableOddBg)
            .tableEvenRowBackgroundColor(Color.TRANSPARENT)
            .build()

        val headingSizes = when {
            isDoc -> floatArrayOf(1.45f, 1.30f, 1.18f, 1.08f, 1.0f, 0.92f)
            isSystem -> floatArrayOf(1.08f, 1.05f, 1.02f, 1.0f, 1.0f, 0.96f)
            else -> floatArrayOf(1.24f, 1.16f, 1.10f, 1.04f, 1.0f, 0.95f)
        }

        val stylingPlugin = object : AbstractMarkwonPlugin() {
            override fun configureTheme(builder: MarkwonTheme.Builder) {
                builder
                    .codeBackgroundColor(codeBg)
                    .codeBlockBackgroundColor(codeBlockBg)
                    .codeTextColor(codeTextColor)
                    .codeBlockTextColor(codeTextColor)
                    .codeTypeface(Typeface.MONOSPACE)
                    .codeBlockTypeface(Typeface.MONOSPACE)
                    .codeBlockMargin(dp(8))
                    .blockQuoteColor(quoteBarColor)
                    .blockQuoteWidth(dp(3))
                    .blockMargin(dp(14))
                    .bulletWidth(dp(5))
                    .listItemColor(quoteBarColor)
                    .linkColor(linkColor)
                    .isLinkUnderlined(true)
                    .headingTextSizeMultipliers(headingSizes)
                    .headingBreakHeight(if (isDoc) dp(1) else 0)
                    .headingBreakColor(hrColor)
                    .thematicBreakColor(hrColor)
                    .thematicBreakHeight(Math.max(1, dp(1)))
            }

            override fun configureConfiguration(builder: MarkwonConfiguration.Builder) {
                builder.linkResolver { view, link ->
                    openLinkSafely(view.context, link)
                }
            }
        }

        return Markwon.builder(appCtx)
            .usePlugin(stylingPlugin)
            .usePlugin(MovementMethodPlugin.create(TableAwareMovementMethod.wrap(SafeLinkMovementMethod())))
            .usePlugin(StrikethroughPlugin.create())
            .usePlugin(TablePlugin.create(tableTheme))
            .usePlugin(LinkifyPlugin.create(Linkify.WEB_URLS))
            .build()
    }

    /**
     * LinkMovementMethod that ignores link activation on ACTION_UP when the gesture
     * lasted at least the system long-press timeout, preventing accidental browser opens
     * right after long-pressing a chat bubble to copy text.
     */
    private class SafeLinkMovementMethod : LinkMovementMethod() {
        private var lastDownTime = 0L

        override fun onTouchEvent(widget: TextView, buffer: Spannable, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastDownTime = event.eventTime
                }
                MotionEvent.ACTION_UP -> {
                    if (event.eventTime - lastDownTime >= ViewConfiguration.getLongPressTimeout()) {
                        return false
                    }
                }
            }
            return super.onTouchEvent(widget, buffer, event)
        }
    }

    private fun openLinkSafely(ctx: Context, rawLink: String) {
        val target = rawLink.trim()
        if (target.isEmpty()) return
        try {
            val uri = Uri.parse(target)
            val scheme = uri.scheme?.lowercase() ?: ""
            if (scheme != "http" && scheme != "https" && scheme != "mailto" && scheme != "tel") {
                return
            }
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
        } catch (_: Throwable) {
            // Never crash on malformed link or missing handler
        }
    }
}
