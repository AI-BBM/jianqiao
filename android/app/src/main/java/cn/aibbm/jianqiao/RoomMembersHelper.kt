package cn.aibbm.jianqiao

import org.json.JSONObject
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max

/**
 * Pure Kotlin helper for room member parsing, sorting, grouping, title formatting,
 * presence event parsing, and relative last-seen timestamp formatting.
 * Zero android.* dependencies for deterministic JVM JUnit coverage.
 */
object RoomMembersHelper {

    const val CLIENT_TYPE_HEADER = "X-Jianqiao-Client"
    const val CLIENT_TYPE_ANDROID = "android"

    private val CLIENT_TYPE_ORDER = listOf("desktop", "android", "web_pc", "web_mobile")
    private val CLIENT_TYPE_LABELS = mapOf(
        "desktop" to "PC EXE",
        "android" to "安卓端",
        "web_pc" to "PC 网页",
        "web_mobile" to "手机网页"
    )

    data class GroupedMembers(
        val onlineMembers: List<Models.RoomMember>,
        val offlineMembers: List<Models.RoomMember>
    )

    @JvmStatic
    fun normalizeClientType(raw: String?): String {
        val value = raw?.trim()?.lowercase(Locale.ROOT) ?: ""
        return if (CLIENT_TYPE_LABELS.containsKey(value)) value else ""
    }

    @JvmStatic
    fun normalizeClientTypes(rawList: Collection<String>?): List<String> {
        if (rawList.isNullOrEmpty()) return emptyList()
        val present = HashSet<String>()
        for (item in rawList) {
            val norm = normalizeClientType(item)
            if (norm.isNotEmpty()) {
                present.add(norm)
            }
        }
        return CLIENT_TYPE_ORDER.filter { present.contains(it) }
    }

    @JvmStatic
    fun clientTypeLabel(clientType: String?): String {
        val norm = normalizeClientType(clientType)
        return if (norm.isNotEmpty()) CLIENT_TYPE_LABELS[norm] ?: "" else ""
    }

    @JvmStatic
    fun resolveMemberClientTypeLabels(member: Models.RoomMember?, isAdmin: Boolean): List<String> {
        if (!isAdmin || member == null || isAiRole(member.role)) return emptyList()
        val types = if (member.online) {
            val online = normalizeClientTypes(member.onlineClientTypes)
            if (online.isNotEmpty()) {
                online
            } else {
                val fallback = normalizeClientType(member.lastClientType)
                if (fallback.isNotEmpty()) listOf(fallback) else emptyList()
            }
        } else {
            val last = normalizeClientType(member.lastClientType)
            if (last.isNotEmpty()) listOf(last) else emptyList()
        }
        return types.mapNotNull { CLIENT_TYPE_LABELS[it] }
    }

    @JvmStatic
    fun appendClientTypeQuery(url: String?, clientType: String?): String {
        val baseUrl = url?.trim().orEmpty()
        val norm = normalizeClientType(clientType)
        if (baseUrl.isEmpty() || norm.isEmpty()) return baseUrl
        val qIdx = baseUrl.indexOf('?')
        if (qIdx < 0) {
            return "$baseUrl?client=$norm"
        }
        val path = baseUrl.substring(0, qIdx)
        val rawQuery = baseUrl.substring(qIdx + 1)
        val kept = ArrayList<String>()
        if (rawQuery.isNotEmpty()) {
            for (part in rawQuery.split('&')) {
                if (part.isEmpty()) continue
                val key = part.substringBefore('=').lowercase(Locale.ROOT)
                if (key != "client") {
                    kept.add(part)
                }
            }
        }
        kept.add("client=$norm")
        return "$path?${kept.joinToString("&")}"
    }

    @JvmStatic
    fun isAiRole(role: String?): Boolean {
        val r = role?.trim()?.lowercase(Locale.ROOT) ?: ""
        return r == "ai" || r == "assistant" || r == "bot"
    }

    @JvmStatic
    fun isOfficialRole(role: String?): Boolean {
        val r = role?.trim()?.lowercase(Locale.ROOT) ?: ""
        return r == "staff" || r == "admin"
    }

    @JvmStatic
    fun formatRoomTitleWithCount(title: String?, totalCount: Int): String {
        val base = title?.trim().orEmpty().ifEmpty { "会话" }
        return if (totalCount > 0) "$base ($totalCount)" else base
    }

    @JvmStatic
    fun parseMembersJson(rawBody: String?): Models.RoomMembersResult {
        val out = Models.RoomMembersResult()
        if (rawBody.isNullOrBlank()) {
            out.ok = false
            return out
        }
        return try {
            val obj = JSONObject(rawBody)
            out.ok = obj.optBoolean("ok", true)
            out.roomToken = obj.optString("room_token", "").trim()

            val seenIds = HashSet<String>()
            val arr = obj.optJSONArray("members")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val member = parseSingleMember(item) ?: continue
                    if (isAiRole(member.role)) continue
                    if (seenIds.add(member.memberId)) {
                        out.members.add(member)
                    }
                }
            }

            val assistantObj = obj.optJSONObject("assistant")
            if (assistantObj != null) {
                val ai = Models.RoomMember()
                ai.memberId = assistantObj.optString("member_id", "ai:assistant").trim().ifEmpty { "ai:assistant" }
                ai.name = assistantObj.optString("name", "项目助手").trim().ifEmpty { "项目助手" }
                ai.role = assistantObj.optString("role", "ai").trim().lowercase(Locale.ROOT).ifEmpty { "ai" }
                ai.online = assistantObj.optBoolean("online", true)
                ai.isSelf = false
                ai.lastReadMsgId = max(0L, assistantObj.optLong("last_read_msg_id", assistantObj.optLong("lastReadMsgId", 0L)))
                ai.readAt = assistantObj.optString("read_at", assistantObj.optString("readAt", "")).trim()
                out.assistant = ai
            }

            val derivedTotal = out.members.size
            val derivedOnline = out.members.count { it.online }

            val total = if (obj.has("total_count")) max(0, obj.optInt("total_count", derivedTotal)) else derivedTotal
            val online = if (obj.has("online_count")) max(0, obj.optInt("online_count", derivedOnline)) else derivedOnline
            val offline = if (obj.has("offline_count")) {
                max(0, obj.optInt("offline_count", max(0, total - online)))
            } else {
                max(0, total - online)
            }

            out.totalCount = total
            out.onlineCount = online
            out.offlineCount = offline
            out
        } catch (_: Exception) {
            out.ok = false
            out
        }
    }

    private fun parseSingleMember(obj: JSONObject): Models.RoomMember? {
        val id = obj.optString("member_id", obj.optString("id", "")).trim()
        val name = obj.optString("name", obj.optString("nickname", "")).trim()
        val role = obj.optString("role", "customer").trim().lowercase(Locale.ROOT).ifEmpty { "customer" }
        if (id.isEmpty() && name.isEmpty()) return null
        return Models.RoomMember().apply {
            memberId = if (id.isNotEmpty()) id else "$role:$name"
            this.name = if (name.isNotEmpty()) name else "成员"
            this.role = role
            online = obj.optBoolean("online", false)
            isSelf = obj.optBoolean("is_self", false)
            joinedAt = obj.optString("joined_at", "").trim()
            lastSeenAt = obj.optString("last_seen_at", "").trim()
            lastReadMsgId = max(0L, obj.optLong("last_read_msg_id", obj.optLong("lastReadMsgId", 0L)))
            readAt = obj.optString("read_at", obj.optString("readAt", "")).trim()
            val rawTypes = ArrayList<String>()
            val typesArr = obj.optJSONArray("online_client_types") ?: obj.optJSONArray("onlineClientTypes")
            if (typesArr != null) {
                for (i in 0 until typesArr.length()) {
                    rawTypes.add(typesArr.optString(i, ""))
                }
            }
            onlineClientTypes.clear()
            onlineClientTypes.addAll(normalizeClientTypes(rawTypes))
            lastClientType = normalizeClientType(
                obj.optString("last_client_type", obj.optString("lastClientType", ""))
            )
        }
    }

    @JvmStatic
    fun parsePresenceEventJson(rawBody: String?): Models.PresenceEvent? {
        if (rawBody.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(rawBody)
            val roomToken = obj.optString("room_token", "").trim()
            if (roomToken.isEmpty()) return null
            val hasTotal = obj.has("total_count") || obj.has("member_count")
            val hasOnline = obj.has("online_count")
            if (!hasTotal && !hasOnline) return null

            val total = max(
                0,
                if (obj.has("total_count")) obj.optInt("total_count", 0) else obj.optInt("member_count", 0)
            )
            val online = max(0, obj.optInt("online_count", 0))
            val offline = if (obj.has("offline_count")) {
                max(0, obj.optInt("offline_count", max(0, total - online)))
            } else {
                max(0, total - online)
            }
            Models.PresenceEvent().apply {
                this.roomToken = roomToken
                this.totalCount = total
                this.onlineCount = online
                this.offlineCount = offline
            }
        } catch (_: Exception) {
            null
        }
    }

    @JvmStatic
    fun groupAndSortMembers(members: List<Models.RoomMember>?): GroupedMembers {
        if (members.isNullOrEmpty()) {
            return GroupedMembers(emptyList(), emptyList())
        }
        val online = ArrayList<Models.RoomMember>()
        val offline = ArrayList<Models.RoomMember>()
        for (m in members) {
            if (isAiRole(m.role)) continue
            if (m.online) {
                online.add(m)
            } else {
                offline.add(m)
            }
        }

        val collator = Collator.getInstance(Locale.CHINA)

        online.sortWith { a, b ->
            val staffDiff = (if (isOfficialRole(b.role)) 1 else 0) - (if (isOfficialRole(a.role)) 1 else 0)
            if (staffDiff != 0) return@sortWith staffDiff
            val selfDiff = (if (b.isSelf) 1 else 0) - (if (a.isSelf) 1 else 0)
            if (selfDiff != 0) return@sortWith selfDiff
            collator.compare(a.name ?: "", b.name ?: "")
        }

        offline.sortWith { a, b ->
            val tsA = parseIsoTimestampMs(a.lastSeenAt)
            val tsB = parseIsoTimestampMs(b.lastSeenAt)
            if (tsB != tsA) return@sortWith tsB.compareTo(tsA)
            val staffDiff = (if (isOfficialRole(b.role)) 1 else 0) - (if (isOfficialRole(a.role)) 1 else 0)
            if (staffDiff != 0) return@sortWith staffDiff
            collator.compare(a.name ?: "", b.name ?: "")
        }

        return GroupedMembers(online, offline)
    }

    @JvmStatic
    fun parseIsoTimestampMs(raw: String?): Long {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return 0L
        var normalized = s.replace('T', ' ')
        var tz = TimeZone.getDefault()
        if (normalized.endsWith("Z", ignoreCase = true)) {
            normalized = normalized.substring(0, normalized.length - 1).trim()
            tz = TimeZone.getTimeZone("UTC")
        } else {
            val plusIdx = normalized.lastIndexOf('+')
            val minusIdx = normalized.lastIndexOf('-')
            val tzIdx = max(plusIdx, minusIdx)
            if (tzIdx >= 16) {
                val offset = normalized.substring(tzIdx).trim()
                if (offset.length == 6 && offset[3] == ':') {
                    tz = TimeZone.getTimeZone("GMT$offset")
                    normalized = normalized.substring(0, tzIdx).trim()
                } else if (offset.length == 5) {
                    tz = TimeZone.getTimeZone("GMT${offset.substring(0, 3)}:${offset.substring(3)}")
                    normalized = normalized.substring(0, tzIdx).trim()
                }
            }
        }
        val dot = normalized.indexOf('.')
        if (dot > 0) {
            normalized = normalized.substring(0, dot)
        }
        val pattern = when {
            normalized.length >= 19 -> "yyyy-MM-dd HH:mm:ss"
            normalized.length >= 16 -> "yyyy-MM-dd HH:mm"
            else -> return 0L
        }
        return try {
            val sdf = SimpleDateFormat(pattern, Locale.ROOT)
            sdf.isLenient = false
            sdf.timeZone = tz
            val d: Date = sdf.parse(normalized) ?: return 0L
            d.time
        } catch (_: Exception) {
            0L
        }
    }

    @JvmStatic
    @JvmOverloads
    fun formatLastSeen(raw: String?, nowMs: Long = System.currentTimeMillis()): String {
        val ts = parseIsoTimestampMs(raw)
        if (ts <= 0L) return ""

        val diffMs = max(0L, nowMs - ts)
        val diffSec = diffMs / 1000L
        if (diffSec < 60L) return "刚刚"
        val diffMin = diffSec / 60L
        if (diffMin < 60L) return "${diffMin}分钟前"

        val target = Calendar.getInstance().apply { timeInMillis = ts }
        val now = Calendar.getInstance().apply { timeInMillis = nowMs }
        val hm = String.format(
            Locale.ROOT,
            "%02d:%02d",
            target.get(Calendar.HOUR_OF_DAY),
            target.get(Calendar.MINUTE)
        )

        if (target.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
            target.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
        ) {
            return "今天 $hm"
        }

        val yesterday = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        if (target.get(Calendar.YEAR) == yesterday.get(Calendar.YEAR) &&
            target.get(Calendar.DAY_OF_YEAR) == yesterday.get(Calendar.DAY_OF_YEAR)
        ) {
            return "昨天 $hm"
        }

        return String.format(
            Locale.ROOT,
            "%02d-%02d %s",
            target.get(Calendar.MONTH) + 1,
            target.get(Calendar.DAY_OF_MONTH),
            hm
        )
    }
}
