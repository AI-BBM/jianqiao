package cn.aibbm.jianqiao

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Pure JVM-testable helper implementing the cross-platform `choice` v1 protocol
 * (100% aligned with `web/src/utils/choice.js`):
 * - Fenced block parsing (`choice` / `jianqiao-choice`, graceful fallback on invalid JSON)
 * - Single / multiple selection state machine with default "以上都不选" mutual exclusion
 * - Standardized reply text & composer draft banner formatting (with optional supplementary note)
 * - Historical reply inference & bounded local JSON persistence
 */
object ChatChoiceHelper {

    const val MAX_CHOICE_OPTIONS = 20
    const val DEFAULT_CHOICE_TITLE = "请选择"
    const val DEFAULT_NONE_LABEL = "以上都不选"
    const val MODE_SINGLE = "single"
    const val MODE_MULTIPLE = "multiple"
    const val CHOICE_PREFS_NAME = "jianqiao_choice_answers_v1"
    const val CHOICE_PREFS_KEY = "answers_json"
    const val MAX_STORED_CHOICE_RECORDS = 200

    private val CHOICE_FENCE_REGEX = Regex(
        """(^|\n)([ \t]{0,3}```[ \t]*(?:jianqiao-choice|choice)[ \t]*\n([\s\S]*?)\n[ \t]{0,3}```[ \t]*)(?=\n|$)""",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val QUICK_CHOICE_CHECK_REGEX = Regex(
        """```[ \t]*(?:jianqiao-choice|choice)\b""",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val TITLE_QUOTE_HEADER_REGEX = Regex("""^>\s*\[选择题(?:\s*#(\d+))?\]\s*([^\n]+)""")
    private val SECTION_SPLIT_REGEX = Regex("""(?m)(?=^>\s*\[选择题(?:\s*#\d+)?\])""")
    private val TRAILING_NOTE_BLOCK_REGEX = Regex("""\n+补充说明[：:][\s\S]*$""")
    private val GLOBAL_TRAILING_NOTE_REGEX = Regex("""\n\n补充说明[：:][\s\S]*$""")
    private val MULTI_HEADER_REGEX = Regex("""(?:^|\n)已选择（多选）[：:]\s*(?:\n|$)""")
    private val SINGLE_LINE_REGEX = Regex("""(?:^|\n)已选择[：:]\s*([^\n]+)""")
    private val NOTE_LINE_REGEX = Regex("""^补充说明[：:]""")
    private val OPTION_PREFIX_REGEX = Regex("""^([^\s.、:：]+)\s*[.、:：]\s*(.+)$""")

    data class ChoiceOption(
        val id: String,
        val label: String,
        val desc: String
    )

    data class ChoiceSpec(
        val title: String,
        val rawTitle: String,
        val mode: String,
        val allowNone: Boolean,
        val noneLabel: String,
        val options: List<ChoiceOption>
    ) {
        fun isMultiple(): Boolean = mode == MODE_MULTIPLE
    }

    sealed class MessageSegment {
        data class MarkdownSegment(val content: String) : MessageSegment()
        data class ChoiceSegment(val choice: ChoiceSpec, val blockIndex: Int) : MessageSegment()
    }

    data class ChoiceSelection(
        val selectedIds: List<String>,
        val selectedNone: Boolean,
        val replyMsgId: Long = 0L
    ) {
        fun isActive(): Boolean = selectedNone || selectedIds.isNotEmpty()
    }

    data class ChoiceDraftEntry(
        val blockIndex: Int,
        val choice: ChoiceSpec,
        val selection: ChoiceSelection
    )

    data class ActiveChoiceDraft(
        val roomToken: String,
        val msgId: Long,
        val totalCards: Int,
        val cards: Map<Int, ChoiceDraftEntry>
    ) {
        constructor(
            roomToken: String,
            msgId: Long,
            blockIndex: Int,
            choice: ChoiceSpec,
            selection: ChoiceSelection
        ) : this(
            roomToken = roomToken,
            msgId = msgId,
            totalCards = 1,
            cards = if (selection.isActive()) {
                mapOf(blockIndex to ChoiceDraftEntry(blockIndex, choice, selection))
            } else {
                emptyMap()
            }
        )

        fun orderedEntries(): List<ChoiceDraftEntry> =
            cards.values.filter { it.selection.isActive() }.sortedBy { it.blockIndex }

        fun isActive(): Boolean = orderedEntries().isNotEmpty()
    }

    @JvmStatic
    fun indexToOptionId(index: Int): String {
        if (index < 0) return "1"
        return if (index < 26) {
            ('A'.code + index).toChar().toString()
        } else {
            (index + 1).toString()
        }
    }

    @JvmStatic
    fun parseChoiceJson(jsonText: String?): ChoiceSpec? {
        val trimmed = jsonText?.trim().orEmpty()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) return null
        val obj = try {
            JSONObject(trimmed)
        } catch (_: Throwable) {
            return null
        }

        val rawOptions = obj.optJSONArray("options") ?: return null
        if (rawOptions.length() == 0) return null

        val rawTitle = firstNonEmptyString(obj, "title", "question")
        val title = rawTitle.ifEmpty { DEFAULT_CHOICE_TITLE }

        val rawMode = obj.optString("mode", MODE_SINGLE).trim().lowercase(Locale.ROOT)
        val mode = if (rawMode == "multiple" || rawMode == "multi") MODE_MULTIPLE else MODE_SINGLE

        val allowNone = when {
            obj.has("allow_none") && !obj.isNull("allow_none") -> obj.optBoolean("allow_none", true)
            obj.has("allowNone") && !obj.isNull("allowNone") -> obj.optBoolean("allowNone", true)
            else -> true
        }
        val noneLabel = firstNonEmptyString(obj, "none_label", "noneLabel").ifEmpty { DEFAULT_NONE_LABEL }

        val options = ArrayList<ChoiceOption>(minOf(rawOptions.length(), MAX_CHOICE_OPTIONS))
        val usedIds = HashSet<String>()

        for (i in 0 until rawOptions.length()) {
            if (options.size >= MAX_CHOICE_OPTIONS) break
            val item = rawOptions.opt(i) ?: continue
            var label = ""
            var desc = ""
            var explicitId = ""

            when (item) {
                is String -> {
                    label = item.trim()
                }
                is JSONObject -> {
                    label = firstNonEmptyString(item, "label", "text", "title")
                    desc = firstNonEmptyString(item, "desc", "description")
                    explicitId = if (item.has("id") && !item.isNull("id")) {
                        item.optString("id", "").trim()
                    } else {
                        ""
                    }
                }
            }

            if (label.isEmpty()) continue

            var id = explicitId
            if (id.isEmpty() || usedIds.contains(id)) {
                var autoIdx = options.size
                id = indexToOptionId(autoIdx)
                while (usedIds.contains(id)) {
                    autoIdx++
                    id = indexToOptionId(autoIdx)
                }
            }
            usedIds.add(id)
            options.add(ChoiceOption(id = id, label = label, desc = desc))
        }

        if (options.isEmpty()) return null

        // Custom/other input is intentionally NOT supported (composer text input serves as "other")
        return ChoiceSpec(
            title = title,
            rawTitle = rawTitle,
            mode = mode,
            allowNone = allowNone,
            noneLabel = noneLabel,
            options = options
        )
    }

    private fun firstNonEmptyString(obj: JSONObject, vararg keys: String): String {
        for (k in keys) {
            if (obj.has(k) && !obj.isNull(k)) {
                val s = obj.optString(k, "").trim()
                if (s.isNotEmpty()) return s
            }
        }
        return ""
    }

    @JvmStatic
    fun parseMessageSegments(rawContent: String?): List<MessageSegment> {
        val normalized = (rawContent ?: "").replace("\r\n", "\n").replace('\r', '\n')
        if (normalized.isBlank()) return emptyList()

        val segments = ArrayList<MessageSegment>()
        var cursor = 0
        var blockIndex = 0

        fun pushMarkdown(chunk: String) {
            val cleaned = chunk.trim('\n')
            if (cleaned.isBlank()) return
            val last = segments.lastOrNull()
            if (last is MessageSegment.MarkdownSegment) {
                segments[segments.lastIndex] = MessageSegment.MarkdownSegment(last.content + "\n\n" + cleaned)
            } else {
                segments.add(MessageSegment.MarkdownSegment(cleaned))
            }
        }

        for (match in CHOICE_FENCE_REGEX.findAll(normalized)) {
            val leadingNewline = match.groupValues[1]
            val fullBlock = match.groupValues[2]
            val innerJson = match.groupValues[3]
            val blockStart = match.range.first + leadingNewline.length
            val blockEnd = blockStart + fullBlock.length

            val choice = parseChoiceJson(innerJson) ?: continue
            val before = normalized.substring(cursor, blockStart)
            pushMarkdown(before)
            segments.add(MessageSegment.ChoiceSegment(choice = choice, blockIndex = blockIndex++))
            cursor = blockEnd
        }

        val tail = normalized.substring(cursor)
        pushMarkdown(tail)

        if (segments.isEmpty()) {
            return listOf(MessageSegment.MarkdownSegment(normalized.trim()))
        }
        return segments
    }

    @JvmStatic
    fun hasChoiceBlocks(rawContent: String?): Boolean {
        if (rawContent.isNullOrBlank()) return false
        if (!QUICK_CHOICE_CHECK_REGEX.containsMatchIn(rawContent)) return false
        return parseMessageSegments(rawContent).any { it is MessageSegment.ChoiceSegment }
    }

    @JvmStatic
    fun replaceChoiceBlocksForPreview(rawContent: String?): String {
        if (rawContent.isNullOrEmpty()) return ""
        val normalized = rawContent.replace("\r\n", "\n").replace('\r', '\n')
        return CHOICE_FENCE_REGEX.replace(normalized) { match ->
            val leadingNewline = match.groupValues[1]
            val innerJson = match.groupValues[3]
            val choice = parseChoiceJson(innerJson) ?: return@replace match.value
            val label = if (choice.rawTitle.isNotEmpty()) "[选择题] ${choice.rawTitle}" else "[选择题]"
            "$leadingNewline $label "
        }
    }

    @JvmStatic
    fun createEmptySelection(): ChoiceSelection = ChoiceSelection(emptyList(), false, 0L)

    @JvmStatic
    fun hasActiveSelection(selection: ChoiceSelection?): Boolean {
        return selection != null && selection.isActive()
    }

    @JvmStatic
    fun toggleOption(selection: ChoiceSelection?, optionId: String?, mode: String?): ChoiceSelection {
        val id = optionId?.trim().orEmpty()
        if (id.isEmpty()) return selection ?: createEmptySelection()

        val prevIds = selection?.selectedIds?.toMutableList() ?: mutableListOf()
        val prevNone = selection?.selectedNone == true

        if (mode == MODE_MULTIPLE) {
            val idx = prevIds.indexOf(id)
            if (idx >= 0) {
                prevIds.removeAt(idx)
            } else {
                prevIds.add(id)
            }
            return ChoiceSelection(selectedIds = prevIds, selectedNone = false)
        }

        // Single-select: clicking already-selected option toggles it off; otherwise strictly mutually exclusive
        if (!prevNone && prevIds.size == 1 && prevIds[0] == id) {
            return createEmptySelection()
        }
        return ChoiceSelection(selectedIds = listOf(id), selectedNone = false)
    }

    @JvmStatic
    fun toggleNone(selection: ChoiceSelection?, mode: String?): ChoiceSelection {
        val prevNone = selection?.selectedNone == true
        if (prevNone) {
            return createEmptySelection()
        }
        return ChoiceSelection(selectedIds = emptyList(), selectedNone = true)
    }

    @JvmStatic
    fun getOrderedDraftEntries(draft: ActiveChoiceDraft?): List<ChoiceDraftEntry> {
        return draft?.orderedEntries() ?: emptyList()
    }

    @JvmStatic
    fun hasPendingDraftEntries(draft: ActiveChoiceDraft?): Boolean {
        return draft != null && draft.isActive()
    }

    @JvmStatic
    fun getDraftSelection(draft: ActiveChoiceDraft?, msgId: Long, blockIndex: Int): ChoiceSelection? {
        if (draft == null || draft.msgId != msgId) return null
        val entry = draft.cards[blockIndex] ?: return null
        return if (entry.selection.isActive()) entry.selection else null
    }

    @JvmStatic
    @JvmOverloads
    fun updateChoiceDraft(
        currentDraft: ActiveChoiceDraft?,
        roomToken: String?,
        msgId: Long,
        blockIndex: Int,
        choice: ChoiceSpec,
        selection: ChoiceSelection?,
        totalCards: Int = 0
    ): ActiveChoiceDraft? {
        val isSameMsg = currentDraft != null && currentDraft.msgId == msgId

        if (selection == null || !selection.isActive()) {
            if (!isSameMsg) return currentDraft
            val nextCards = LinkedHashMap<Int, ChoiceDraftEntry>()
            for ((k, v) in currentDraft!!.cards) {
                if (k != blockIndex && v.selection.isActive()) {
                    nextCards[k] = v
                }
            }
            if (nextCards.isEmpty()) return null
            return currentDraft.copy(cards = nextCards)
        }

        val nextCards = LinkedHashMap<Int, ChoiceDraftEntry>()
        if (isSameMsg) {
            for ((k, v) in currentDraft!!.cards) {
                if (v.selection.isActive()) {
                    nextCards[k] = v
                }
            }
        }
        nextCards[blockIndex] = ChoiceDraftEntry(
            blockIndex = blockIndex,
            choice = choice,
            selection = ChoiceSelection(
                selectedIds = ArrayList(selection.selectedIds),
                selectedNone = selection.selectedNone
            )
        )

        val prevTotal = if (isSameMsg) currentDraft!!.totalCards else 0
        val resolvedTotal = maxOf(prevTotal, totalCards, nextCards.size)
        return ActiveChoiceDraft(
            roomToken = roomToken ?: (if (isSameMsg) currentDraft!!.roomToken else ""),
            msgId = msgId,
            totalCards = resolvedTotal,
            cards = nextCards
        )
    }

    @JvmStatic
    fun removeCardFromChoiceDraft(
        currentDraft: ActiveChoiceDraft?,
        msgId: Long,
        blockIndex: Int
    ): ActiveChoiceDraft? {
        if (currentDraft == null || currentDraft.msgId != msgId) return currentDraft
        val nextCards = LinkedHashMap<Int, ChoiceDraftEntry>()
        for ((k, v) in currentDraft.cards) {
            if (k != blockIndex && v.selection.isActive()) {
                nextCards[k] = v
            }
        }
        if (nextCards.isEmpty()) return null
        return currentDraft.copy(cards = nextCards)
    }

    @JvmStatic
    fun messageHasDuplicateChoiceTitles(rawContent: String?): Boolean {
        if (rawContent.isNullOrBlank()) return false
        val seen = HashSet<String>()
        for (seg in parseMessageSegments(rawContent)) {
            if (seg is MessageSegment.ChoiceSegment) {
                val title = seg.choice.title.trim()
                if (!seen.add(title)) return true
            }
        }
        return false
    }

    private fun resolveOrderedSelectedOptions(choice: ChoiceSpec, selectedIds: List<String>): List<ChoiceOption> {
        val idSet = selectedIds.toHashSet()
        return choice.options.filter { idSet.contains(it.id) }
    }

    private fun formatSingleChoiceBody(choice: ChoiceSpec, selection: ChoiceSelection): String {
        if (!selection.isActive()) return ""
        if (selection.selectedNone) {
            val noneLabel = choice.noneLabel.trim().ifEmpty { DEFAULT_NONE_LABEL }
            return "已选择：$noneLabel"
        }
        val ordered = resolveOrderedSelectedOptions(choice, selection.selectedIds)
        if (ordered.isEmpty()) return ""
        if (choice.isMultiple()) {
            val lines = ordered.joinToString("\n") { "- ${it.id}. ${it.label}" }
            return "已选择（多选）：\n$lines"
        }
        val first = ordered[0]
        return "已选择：${first.id}. ${first.label}"
    }

    @JvmStatic
    @JvmOverloads
    fun formatReplyText(
        choice: ChoiceSpec,
        selection: ChoiceSelection,
        extraText: String? = null,
        blockNumber: Int = 0
    ): String {
        if (!selection.isActive()) return ""
        val body = formatSingleChoiceBody(choice, selection)
        if (body.isEmpty()) return ""
        val title = choice.title.trim()
        val tag = if (blockNumber > 0) "[选择题 #$blockNumber]" else "[选择题]"
        val header = if (title.isNotEmpty()) "> $tag $title\n\n" else ""
        val note = extraText?.trim().orEmpty()
        val noteSuffix = if (note.isNotEmpty()) "\n补充说明：$note" else ""
        return "${header}${body}${noteSuffix}"
    }

    @JvmStatic
    @JvmOverloads
    fun formatMultiReplyText(
        draft: ActiveChoiceDraft?,
        extraText: String? = null,
        forceIndexTag: Boolean = false
    ): String {
        return formatMultiReplyText(getOrderedDraftEntries(draft), extraText, forceIndexTag)
    }

    @JvmStatic
    @JvmOverloads
    fun formatMultiReplyText(
        entries: List<ChoiceDraftEntry>?,
        extraText: String? = null,
        forceIndexTag: Boolean = false
    ): String {
        val ordered = entries?.filter { it.selection.isActive() }?.sortedBy { it.blockIndex } ?: emptyList()
        if (ordered.isEmpty()) return ""
        if (ordered.size == 1) {
            val only = ordered[0]
            return formatReplyText(
                only.choice,
                only.selection,
                extraText,
                blockNumber = if (forceIndexTag) only.blockIndex + 1 else 0
            )
        }

        val titleCounts = HashMap<String, Int>()
        for (e in ordered) {
            val t = e.choice.title.trim().ifEmpty { DEFAULT_CHOICE_TITLE }
            titleCounts[t] = (titleCounts[t] ?: 0) + 1
        }
        val hasDuplicateTitles = titleCounts.values.any { it > 1 }
        val useIndexTag = forceIndexTag || hasDuplicateTitles

        val blocks = ArrayList<String>(ordered.size)
        for (e in ordered) {
            val body = formatSingleChoiceBody(e.choice, e.selection)
            if (body.isEmpty()) continue
            val title = e.choice.title.trim().ifEmpty { DEFAULT_CHOICE_TITLE }
            val tag = if (useIndexTag) "[选择题 #${e.blockIndex + 1}]" else "[选择题]"
            blocks.add("> $tag $title\n$body")
        }
        if (blocks.isEmpty()) return ""
        val joined = blocks.joinToString("\n\n")
        val note = extraText?.trim().orEmpty()
        return if (note.isNotEmpty()) "$joined\n\n补充说明：$note" else joined
    }

    @JvmStatic
    fun formatDraftBanner(draft: ActiveChoiceDraft?): String {
        val entries = getOrderedDraftEntries(draft)
        if (entries.isEmpty()) return ""
        if (entries.size == 1) {
            val only = entries[0]
            val choice = only.choice
            val title = choice.title.trim().ifEmpty { DEFAULT_CHOICE_TITLE }
            if (only.selection.selectedNone) {
                val noneLabel = choice.noneLabel.trim().ifEmpty { DEFAULT_NONE_LABEL }
                return "已选 [选择题] $title：$noneLabel"
            }
            val ordered = resolveOrderedSelectedOptions(choice, only.selection.selectedIds)
            if (ordered.isEmpty()) return ""
            if (choice.isMultiple()) {
                val idsText = ordered.joinToString("、") { it.id }
                return "已选 [选择题] $title：$idsText（已选 ${ordered.size} 项）"
            }
            val first = ordered[0]
            return "已选 [选择题] $title：${first.id}. ${first.label}"
        }

        val parts = ArrayList<String>(entries.size)
        for (entry in entries) {
            val picked = if (entry.selection.selectedNone) {
                entry.choice.noneLabel.trim().ifEmpty { DEFAULT_NONE_LABEL }
            } else {
                val ordered = resolveOrderedSelectedOptions(entry.choice, entry.selection.selectedIds)
                if (ordered.isEmpty()) continue
                ordered.joinToString("、") { it.id }
            }
            parts.add("${entry.blockIndex + 1}. $picked")
        }
        if (parts.isEmpty()) return ""
        val totalCards = draft?.totalCards ?: 0
        val countLabel = if (totalCards > parts.size) "${parts.size}/$totalCards" else "${parts.size}"
        return "已选 $countLabel 题：${parts.joinToString(" · ")}"
    }

    private fun matchOptionFromText(rawItem: String, options: List<ChoiceOption>): ChoiceOption? {
        val s = rawItem.trim()
        if (s.isEmpty()) return null
        val dotMatch = OPTION_PREFIX_REGEX.find(s)
        if (dotMatch != null) {
            val idCand = dotMatch.groupValues[1].trim()
            val labelCand = dotMatch.groupValues[2].trim()
            options.firstOrNull { it.id == idCand }?.let { return it }
            options.firstOrNull { it.label == labelCand }?.let { return it }
        }
        options.firstOrNull { it.label == s }?.let { return it }
        options.firstOrNull { it.id == s }?.let { return it }
        return null
    }

    private fun parseSingleReplySection(
        sectionText: String,
        choice: ChoiceSpec,
        requireTitleMatch: Boolean,
        blockIndex: Int
    ): ChoiceSelection? {
        val text = sectionText.trim()
        if (text.isEmpty()) return null

        val titleMatch = TITLE_QUOTE_HEADER_REGEX.find(text)
        val explicitCardNum = titleMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val matchedTitle = titleMatch?.groupValues?.getOrNull(2)?.trim().orEmpty()

        if (explicitCardNum > 0 && blockIndex >= 0 && explicitCardNum != blockIndex + 1) {
            return null
        }

        if (requireTitleMatch) {
            if (titleMatch == null) return null
            if (matchedTitle != choice.title.trim()) return null
        } else if (titleMatch != null && choice.rawTitle.isNotEmpty() && matchedTitle != choice.rawTitle) {
            return null
        }

        val body = text.replace(TRAILING_NOTE_BLOCK_REGEX, "")

        val multiMatch = MULTI_HEADER_REGEX.find(body)
        if (multiMatch != null) {
            val after = body.substring(multiMatch.range.last + 1)
            val matchedIds = ArrayList<String>()
            for (line in after.split('\n')) {
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                if (NOTE_LINE_REGEX.containsMatchIn(trimmed)) break
                if (!trimmed.startsWith("- ")) break
                val opt = matchOptionFromText(trimmed.substring(2), choice.options)
                if (opt != null && !matchedIds.contains(opt.id)) {
                    matchedIds.add(opt.id)
                }
            }
            if (matchedIds.isNotEmpty()) {
                return ChoiceSelection(selectedIds = matchedIds, selectedNone = false)
            }
        }

        val singleMatch = SINGLE_LINE_REGEX.find(body)
        if (singleMatch != null) {
            val picked = singleMatch.groupValues[1].trim()
            val noneLabel = choice.noneLabel.trim()
            if (picked == noneLabel || picked == DEFAULT_NONE_LABEL) {
                return ChoiceSelection(selectedIds = emptyList(), selectedNone = true)
            }
            val opt = matchOptionFromText(picked, choice.options)
            if (opt != null) {
                return ChoiceSelection(selectedIds = listOf(opt.id), selectedNone = false)
            }
        }

        return null
    }

    @JvmStatic
    @JvmOverloads
    fun parseReplyContent(
        content: String?,
        choice: ChoiceSpec,
        requireTitleMatch: Boolean = false,
        blockIndex: Int = -1
    ): ChoiceSelection? {
        val text = (content ?: "").replace("\r\n", "\n").replace('\r', '\n').trim()
        if (text.isEmpty()) return null

        val withoutTrailingNote = text.replace(GLOBAL_TRAILING_NOTE_REGEX, "")
        val sections = withoutTrailingNote
            .split(SECTION_SPLIT_REGEX)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (sections.size <= 1) {
            return parseSingleReplySection(text, choice, requireTitleMatch, blockIndex)
        }

        var matched: ChoiceSelection? = null
        for (section in sections) {
            val parsed = parseSingleReplySection(section, choice, requireTitleMatch = true, blockIndex = blockIndex)
            if (parsed != null) {
                matched = parsed
            }
        }
        return matched
    }

    @JvmStatic
    @JvmOverloads
    fun inferAnswerFromMessages(
        messages: List<Models.ChatMessage>?,
        sourceMsgId: Long,
        choice: ChoiceSpec,
        blockCount: Int = 1,
        blockIndex: Int = -1
    ): ChoiceSelection? {
        if (messages.isNullOrEmpty() || sourceMsgId <= 0L) return null
        var latest: ChoiceSelection? = null
        var seenSource = false

        for (msg in messages) {
            if (msg == null) continue
            if (msg.id == sourceMsgId) {
                seenSource = true
                continue
            }
            val matchesReplyId = msg.replyToId == sourceMsgId
            val matchesTitleFallback = msg.replyToId <= 0L && (msg.id == 0L || msg.id > sourceMsgId || seenSource)
            if (!matchesReplyId && !matchesTitleFallback) continue

            val requireTitle = !matchesReplyId || blockCount > 1
            val parsed = parseReplyContent(
                msg.content,
                choice,
                requireTitleMatch = requireTitle,
                blockIndex = blockIndex
            )
            if (parsed != null) {
                latest = parsed.copy(replyMsgId = msg.id)
            }
        }
        return latest
    }

    @JvmStatic
    @JvmOverloads
    fun buildStorageKey(roomToken: String?, msgId: Long, blockIndex: Int = 0): String {
        val tok = roomToken?.trim().orEmpty()
        if (tok.isEmpty() || msgId <= 0L) return ""
        return "$tok:$msgId:$blockIndex"
    }

    @JvmStatic
    @JvmOverloads
    fun upsertRecordInJson(
        existingJson: String?,
        key: String,
        selection: ChoiceSelection,
        nowMs: Long = System.currentTimeMillis(),
        maxRecords: Int = MAX_STORED_CHOICE_RECORDS
    ): String {
        val root = try {
            if (existingJson.isNullOrBlank()) JSONObject() else JSONObject(existingJson)
        } catch (_: Throwable) {
            JSONObject()
        }
        if (key.isEmpty() || !selection.isActive()) return root.toString()

        val rec = JSONObject()
        val arr = JSONArray()
        for (id in selection.selectedIds) {
            arr.put(id)
        }
        rec.put("selectedIds", arr)
        rec.put("selectedNone", selection.selectedNone)
        rec.put("updatedAt", nowMs)
        root.put(key, rec)

        val safeMax = maxRecords.coerceAtLeast(1)
        if (root.length() > safeMax) {
            val entries = ArrayList<Pair<String, Long>>(root.length())
            val iter = root.keys()
            while (iter.hasNext()) {
                val k = iter.next()
                val ts = root.optJSONObject(k)?.optLong("updatedAt", 0L) ?: 0L
                entries.add(k to ts)
            }
            entries.sortBy { it.second }
            val dropCount = entries.size - safeMax
            for (i in 0 until dropCount) {
                root.remove(entries[i].first)
            }
        }
        return root.toString()
    }

    @JvmStatic
    fun loadRecordFromJson(existingJson: String?, key: String, choice: ChoiceSpec): ChoiceSelection? {
        if (existingJson.isNullOrBlank() || key.isEmpty()) return null
        val root = try {
            JSONObject(existingJson)
        } catch (_: Throwable) {
            return null
        }
        val rec = root.optJSONObject(key) ?: return null
        if (rec.optBoolean("selectedNone", false)) {
            return if (choice.allowNone) ChoiceSelection(emptyList(), true) else null
        }
        val validIds = choice.options.map { it.id }.toHashSet()
        val arr = rec.optJSONArray("selectedIds") ?: return null
        val filtered = ArrayList<String>()
        for (i in 0 until arr.length()) {
            val id = arr.optString(i, "").trim()
            if (id.isNotEmpty() && validIds.contains(id) && !filtered.contains(id)) {
                filtered.add(id)
            }
        }
        if (filtered.isEmpty()) return null
        val effective = if (choice.isMultiple()) filtered else listOf(filtered[0])
        return ChoiceSelection(selectedIds = effective, selectedNone = false)
    }

    @JvmStatic
    fun saveStoredAnswer(ctx: Context?, key: String, selection: ChoiceSelection) {
        if (ctx == null || key.isEmpty() || !selection.isActive()) return
        try {
            val prefs = ctx.applicationContext.getSharedPreferences(CHOICE_PREFS_NAME, Context.MODE_PRIVATE)
            val existing = prefs.getString(CHOICE_PREFS_KEY, "{}")
            val updated = upsertRecordInJson(existing, key, selection)
            prefs.edit().putString(CHOICE_PREFS_KEY, updated).apply()
        } catch (_: Throwable) {}
    }

    @JvmStatic
    fun loadStoredAnswer(ctx: Context?, key: String, choice: ChoiceSpec): ChoiceSelection? {
        if (ctx == null || key.isEmpty()) return null
        return try {
            val prefs = ctx.applicationContext.getSharedPreferences(CHOICE_PREFS_NAME, Context.MODE_PRIVATE)
            val existing = prefs.getString(CHOICE_PREFS_KEY, null)
            loadRecordFromJson(existing, key, choice)
        } catch (_: Throwable) {
            null
        }
    }
}
