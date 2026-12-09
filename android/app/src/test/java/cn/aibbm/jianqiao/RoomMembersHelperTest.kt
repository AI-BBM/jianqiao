package cn.aibbm.jianqiao

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class RoomMembersHelperTest {

    @Test
    fun formatRoomTitleWithCount_appendsCountOnlyWhenPositive() {
        assertEquals("舰桥 (3)", RoomMembersHelper.formatRoomTitleWithCount("舰桥", 3))
        assertEquals("项目群 (12)", RoomMembersHelper.formatRoomTitleWithCount("  项目群  ", 12))
        assertEquals("舰桥", RoomMembersHelper.formatRoomTitleWithCount("舰桥", 0))
        assertEquals("舰桥", RoomMembersHelper.formatRoomTitleWithCount("舰桥", -1))
        assertEquals("会话 (2)", RoomMembersHelper.formatRoomTitleWithCount("", 2))
    }

    @Test
    fun parseMembersJson_parsesFullContractAndExcludesAiFromRealCounts() {
        val raw = """
            {
              "ok": true,
              "room_token": "tok_demo",
              "total_count": 3,
              "online_count": 2,
              "offline_count": 1,
              "members": [
                {
                  "member_id": "u_2",
                  "name": "李四",
                  "role": "customer",
                  "online": true,
                  "is_self": false,
                  "joined_at": "2026-12-01T10:00:00Z",
                  "last_seen_at": "2026-12-06T07:45:00Z"
                },
                {
                  "member_id": "staff:小旭",
                  "name": "小旭",
                  "role": "staff",
                  "online": true,
                  "is_self": true,
                  "joined_at": "2026-12-01T08:00:00Z",
                  "last_seen_at": "2026-12-06T07:50:00Z"
                },
                {
                  "member_id": "u_3",
                  "name": "张三",
                  "role": "customer",
                  "online": false,
                  "is_self": false,
                  "joined_at": "2026-12-02T12:00:00Z",
                  "last_seen_at": "2026-12-06T05:12:00Z"
                }
              ],
              "assistant": {
                "member_id": "ai:assistant",
                "name": "项目助手",
                "role": "ai",
                "online": true
              }
            }
        """.trimIndent()

        val result = RoomMembersHelper.parseMembersJson(raw)
        assertTrue(result.ok)
        assertEquals("tok_demo", result.roomToken)
        assertEquals(3, result.totalCount)
        assertEquals(2, result.onlineCount)
        assertEquals(1, result.offlineCount)
        assertEquals(3, result.members.size)
        assertNotNull(result.assistant)
        assertEquals("项目助手", result.assistant!!.name)
        assertEquals("ai", result.assistant!!.role)
        assertTrue(result.assistant!!.online)
    }

    @Test
    fun parseMembersJson_handlesMalformedAndMissingFieldsGracefully() {
        val malformed = RoomMembersHelper.parseMembersJson("not json at all")
        assertFalse(malformed.ok)
        assertEquals(0, malformed.totalCount)
        assertTrue(malformed.members.isEmpty())
        assertNull(malformed.assistant)

        val partial = RoomMembersHelper.parseMembersJson(
            """{"members":[{"member_id":"u1","name":"客户A","role":"customer","online":true},{"member_id":"u2","name":"客户B","role":"customer","online":false},{"member_id":"ai:1","name":"项目助手","role":"ai","online":true}]}"""
        )
        assertTrue(partial.ok)
        assertEquals(2, partial.totalCount)
        assertEquals(1, partial.onlineCount)
        assertEquals(1, partial.offlineCount)
        assertEquals(2, partial.members.size)
    }

    @Test
    fun groupAndSortMembers_ordersOnlineByStaffThenSelfThenNameAndOfflineByLastSeenDesc() {
        val mOffOld = Models.RoomMember().apply {
            memberId = "u_old"; name = "王五"; role = "customer"; online = false; isSelf = false
            lastSeenAt = "2026-12-05T09:00:00Z"
        }
        val mOnOther = Models.RoomMember().apply {
            memberId = "u_other"; name = "赵六"; role = "customer"; online = true; isSelf = false
            lastSeenAt = "2026-12-06T07:00:00Z"
        }
        val mOnSelf = Models.RoomMember().apply {
            memberId = "u_self"; name = "陈七"; role = "customer"; online = true; isSelf = true
            lastSeenAt = "2026-12-06T07:05:00Z"
        }
        val mOnStaff = Models.RoomMember().apply {
            memberId = "staff:小旭"; name = "小旭"; role = "staff"; online = true; isSelf = false
            lastSeenAt = "2026-12-06T07:10:00Z"
        }
        val mOffRecent = Models.RoomMember().apply {
            memberId = "u_recent"; name = "张三"; role = "customer"; online = false; isSelf = false
            lastSeenAt = "2026-12-06T06:30:00Z"
        }
        val mAi = Models.RoomMember().apply {
            memberId = "ai:assistant"; name = "项目助手"; role = "ai"; online = true; isSelf = false
        }

        val grouped = RoomMembersHelper.groupAndSortMembers(
            listOf(mOffOld, mOnOther, mOnSelf, mOnStaff, mOffRecent, mAi)
        )
        assertEquals(listOf("小旭", "陈七", "赵六"), grouped.onlineMembers.map { it.name })
        assertEquals(listOf("张三", "王五"), grouped.offlineMembers.map { it.name })
    }

    @Test
    fun parsePresenceEventJson_supportsTotalCountAndMemberCountFallback() {
        val ev1 = RoomMembersHelper.parsePresenceEventJson(
            """{"room_token":"room_abc","total_count":4,"online_count":3,"offline_count":1}"""
        )
        assertNotNull(ev1)
        assertEquals("room_abc", ev1!!.roomToken)
        assertEquals(4, ev1.totalCount)
        assertEquals(3, ev1.onlineCount)
        assertEquals(1, ev1.offlineCount)

        val ev2 = RoomMembersHelper.parsePresenceEventJson(
            """{"room_token":"room_xyz","member_count":5,"online_count":2}"""
        )
        assertNotNull(ev2)
        assertEquals("room_xyz", ev2!!.roomToken)
        assertEquals(5, ev2.totalCount)
        assertEquals(2, ev2.onlineCount)
        assertEquals(3, ev2.offlineCount)

        assertNull(RoomMembersHelper.parsePresenceEventJson("""{"total_count":1}"""))
    }

    @Test
    fun formatLastSeen_formatsJustNowMinutesTodayYesterdayAndDate() {
        val tz = TimeZone.getDefault()
        val nowCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 6, 15, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = nowCal.timeInMillis

        fun toLocalIso(cal: Calendar): String {
            return String.format(
                java.util.Locale.US,
                "%04d-%02d-%02d %02d:%02d:%02d",
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH),
                cal.get(Calendar.HOUR_OF_DAY),
                cal.get(Calendar.MINUTE),
                cal.get(Calendar.SECOND)
            )
        }

        val cJustNow = (nowCal.clone() as Calendar).apply { add(Calendar.SECOND, -25) }
        assertEquals("刚刚", RoomMembersHelper.formatLastSeen(toLocalIso(cJustNow), nowMs))

        val cFutureSkew = (nowCal.clone() as Calendar).apply { add(Calendar.SECOND, 10) }
        assertEquals("刚刚", RoomMembersHelper.formatLastSeen(toLocalIso(cFutureSkew), nowMs))

        val cFiveMin = (nowCal.clone() as Calendar).apply { add(Calendar.MINUTE, -5) }
        assertEquals("5分钟前", RoomMembersHelper.formatLastSeen(toLocalIso(cFiveMin), nowMs))

        val cToday = (nowCal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 10)
            set(Calendar.MINUTE, 5)
        }
        assertEquals("今天 10:05", RoomMembersHelper.formatLastSeen(toLocalIso(cToday), nowMs))

        val cYesterday = (nowCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, -1)
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 10)
        }
        assertEquals("昨天 09:10", RoomMembersHelper.formatLastSeen(toLocalIso(cYesterday), nowMs))

        val cOlder = (nowCal.clone() as Calendar).apply {
            set(Calendar.DAY_OF_MONTH, 2)
            set(Calendar.HOUR_OF_DAY, 18)
            set(Calendar.MINUTE, 4)
        }
        assertEquals("12-02 18:04", RoomMembersHelper.formatLastSeen(toLocalIso(cOlder), nowMs))

        assertEquals("", RoomMembersHelper.formatLastSeen("", nowMs))
        assertEquals("", RoomMembersHelper.formatLastSeen("not-a-date", nowMs))
    }

    @Test
    fun parseRoomJson_readsMemberCountAndOnlineCount() {
        val obj = JSONObject(
            """{"token":"t_1","name":"舰桥","member_count":6,"online_count":4}"""
        )
        val room = Models.parseRoomJson(obj)
        assertEquals("t_1", room.token)
        assertEquals(6, room.memberCount)
        assertEquals(4, room.onlineCount)
    }

    @Test
    fun parseMembersJson_parsesOnlineClientTypesAndLastClientTypeWithOrderAndDedup() {
        val raw = """
            {
              "ok": true,
              "room_token": "tok_ct",
              "total_count": 3,
              "online_count": 2,
              "offline_count": 1,
              "members": [
                {
                  "member_id": "staff:小旭",
                  "name": "小旭",
                  "role": "staff",
                  "online": true,
                  "online_client_types": ["web_pc", "desktop", "android", "desktop", "unknown"],
                  "last_client_type": "desktop"
                },
                {
                  "member_id": "u_2",
                  "name": "客户甲",
                  "role": "customer",
                  "online": true,
                  "online_client_types": [],
                  "last_client_type": "android"
                },
                {
                  "member_id": "u_3",
                  "name": "客户乙",
                  "role": "customer",
                  "online": false,
                  "online_client_types": ["desktop"],
                  "last_client_type": "web_mobile"
                }
              ]
            }
        """.trimIndent()

        val result = RoomMembersHelper.parseMembersJson(raw)
        assertTrue(result.ok)
        assertEquals(3, result.members.size)

        val staff = result.members[0]
        assertEquals(listOf("desktop", "android", "web_pc"), staff.onlineClientTypes)
        assertEquals("desktop", staff.lastClientType)

        val onlineFallback = result.members[1]
        assertTrue(onlineFallback.onlineClientTypes.isEmpty())
        assertEquals("android", onlineFallback.lastClientType)

        val offline = result.members[2]
        assertEquals(listOf("desktop"), offline.onlineClientTypes)
        assertEquals("web_mobile", offline.lastClientType)
    }

    @Test
    fun resolveMemberClientTypeLabels_enforcesAdminOnlyGateAndOnlineOfflineRules() {
        val multiOnline = Models.RoomMember().apply {
            memberId = "u_1"
            name = "客户A"
            role = "customer"
            online = true
            onlineClientTypes.addAll(listOf("web_mobile", "desktop", "android", "desktop", "bad"))
            lastClientType = "web_pc"
        }
        val fallbackOnline = Models.RoomMember().apply {
            memberId = "u_2"
            name = "客户B"
            role = "customer"
            online = true
            lastClientType = "android"
        }
        val offlineWithLast = Models.RoomMember().apply {
            memberId = "u_3"
            name = "客户C"
            role = "customer"
            online = false
            onlineClientTypes.add("desktop")
            lastClientType = "web_mobile"
        }
        val offlineEmpty = Models.RoomMember().apply {
            memberId = "u_4"
            name = "客户D"
            role = "customer"
            online = false
            lastClientType = ""
        }
        val ai = Models.RoomMember().apply {
            memberId = "ai:assistant"
            name = "项目助手"
            role = "ai"
            online = true
            onlineClientTypes.add("desktop")
            lastClientType = "desktop"
        }

        // Strict non-admin zero rendering
        assertTrue(RoomMembersHelper.resolveMemberClientTypeLabels(multiOnline, false).isEmpty())
        assertTrue(RoomMembersHelper.resolveMemberClientTypeLabels(offlineWithLast, false).isEmpty())

        // Admin view
        assertEquals(
            listOf("PC EXE", "安卓端", "手机网页"),
            RoomMembersHelper.resolveMemberClientTypeLabels(multiOnline, true)
        )
        assertEquals(
            listOf("安卓端"),
            RoomMembersHelper.resolveMemberClientTypeLabels(fallbackOnline, true)
        )
        assertEquals(
            listOf("手机网页"),
            RoomMembersHelper.resolveMemberClientTypeLabels(offlineWithLast, true)
        )
        assertTrue(RoomMembersHelper.resolveMemberClientTypeLabels(offlineEmpty, true).isEmpty())
        assertTrue(RoomMembersHelper.resolveMemberClientTypeLabels(ai, true).isEmpty())
    }

    @Test
    fun appendClientTypeQuery_appendsAndroidParamCleanly() {
        assertEquals("X-Jianqiao-Client", RoomMembersHelper.CLIENT_TYPE_HEADER)
        assertEquals("android", RoomMembersHelper.CLIENT_TYPE_ANDROID)
        assertEquals(
            "https://chat.aibbm.cn/api/admin/events?client=android",
            RoomMembersHelper.appendClientTypeQuery("https://chat.aibbm.cn/api/admin/events", RoomMembersHelper.CLIENT_TYPE_ANDROID)
        )
        assertEquals(
            "https://chat.aibbm.cn/api/rooms/r1/events?after_id=9&client=android",
            RoomMembersHelper.appendClientTypeQuery("https://chat.aibbm.cn/api/rooms/r1/events?after_id=9", RoomMembersHelper.CLIENT_TYPE_ANDROID)
        )
        assertEquals(
            "https://chat.aibbm.cn/api/users/events?client=android",
            RoomMembersHelper.appendClientTypeQuery("https://chat.aibbm.cn/api/users/events?client=old", RoomMembersHelper.CLIENT_TYPE_ANDROID)
        )
    }
}
