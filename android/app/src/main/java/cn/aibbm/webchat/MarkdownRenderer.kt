package cn.aibbm.webchat

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.TextView
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.MarkwonConfiguration
import io.noties.markwon.core.MarkwonTheme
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

    private val cache = ConcurrentHashMap<Int, Markwon>()

    @JvmStatic
    fun renderChatBubble(textView: TextView, raw: String?, theme: UiTheme, isMine: Boolean) {
        val text = raw?.trim() ?: ""
        if (text.isEmpty()) {
            textView.text = ""
            return
        }
        val style = if (isMine) STYLE_BUBBLE_MINE else STYLE_BUBBLE_OTHER
        val markwon = getOrCreate(textView.context.applicationContext, theme.night, style)
        applyMarkdownTrimmed(markwon, textView, text)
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

    private fun applyMarkdownTrimmed(markwon: Markwon, textView: TextView, raw: String) {
        val normalized = MarkdownPreviewFormatter.normalizeForCommonMark(raw)
        val node = markwon.parse(normalized)
        val rendered = markwon.render(node)
        val trimmed = trimTrailingNewlines(rendered)
        markwon.setParsedMarkdown(textView, trimmed)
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
            if (isMine) {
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
            if (isMine) {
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

        val headingSizes = if (isDoc) {
            floatArrayOf(1.45f, 1.30f, 1.18f, 1.08f, 1.0f, 0.92f)
        } else {
            floatArrayOf(1.24f, 1.16f, 1.10f, 1.04f, 1.0f, 0.95f)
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
