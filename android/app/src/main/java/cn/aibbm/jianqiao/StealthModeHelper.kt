package cn.aibbm.jianqiao

import android.content.Context
import org.json.JSONObject
import java.util.Collections

object StealthModeHelper {

    const val PREFS_NAME = "jianqiao_stealth_prefs"
    const val KEY_ENABLED_ROOMS = "stealth_rooms_v1"

    @JvmStatic
    fun normalizeRoomToken(roomToken: String?): String {
        return roomToken?.trim() ?: ""
    }

    @JvmStatic
    fun parseEnabledRoomsJson(rawJson: String?): Set<String> {
        if (rawJson.isNullOrBlank()) return emptySet()
        return try {
            val obj = JSONObject(rawJson)
            val result = LinkedHashSet<String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val rawKey = keys.next()
                val token = normalizeRoomToken(rawKey)
                if (token.isNotEmpty() && (obj.opt(rawKey) as? Boolean) == true) {
                    result.add(token)
                }
            }
            Collections.unmodifiableSet(result)
        } catch (_: Throwable) {
            emptySet()
        }
    }

    @JvmStatic
    fun serializeEnabledRoomsJson(enabledRooms: Collection<String>?): String {
        val obj = JSONObject()
        if (enabledRooms != null) {
            for (raw in enabledRooms) {
                val token = normalizeRoomToken(raw)
                if (token.isNotEmpty()) {
                    obj.put(token, true)
                }
            }
        }
        return obj.toString()
    }

    @JvmStatic
    fun isEnabledInSet(enabledRooms: Set<String>?, roomToken: String?, isAdmin: Boolean): Boolean {
        if (!isAdmin) return false
        val token = normalizeRoomToken(roomToken)
        if (token.isEmpty() || enabledRooms == null) return false
        return enabledRooms.contains(token)
    }

    @JvmStatic
    fun setEnabledInSet(
        enabledRooms: Set<String>?,
        roomToken: String?,
        enabled: Boolean,
        isAdmin: Boolean
    ): Set<String> {
        val next = LinkedHashSet<String>()
        if (enabledRooms != null) {
            for (raw in enabledRooms) {
                val t = normalizeRoomToken(raw)
                if (t.isNotEmpty()) next.add(t)
            }
        }
        if (!isAdmin) {
            return Collections.unmodifiableSet(next)
        }
        val token = normalizeRoomToken(roomToken)
        if (token.isEmpty()) {
            return Collections.unmodifiableSet(next)
        }
        if (enabled) {
            next.add(token)
        } else {
            next.remove(token)
        }
        return Collections.unmodifiableSet(next)
    }

    @JvmStatic
    fun clearSet(): Set<String> = emptySet()

    @JvmStatic
    @JvmOverloads
    fun isEnabled(ctx: Context?, roomToken: String?, isAdmin: Boolean = true): Boolean {
        if (ctx == null || !isAdmin) return false
        val token = normalizeRoomToken(roomToken)
        if (token.isEmpty()) return false
        return try {
            val appCtx = ctx.applicationContext ?: ctx
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return false
            val raw = prefs.getString(KEY_ENABLED_ROOMS, null)
            isEnabledInSet(parseEnabledRoomsJson(raw), token, true)
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    @JvmOverloads
    fun setEnabled(ctx: Context?, roomToken: String?, enabled: Boolean, isAdmin: Boolean = true) {
        if (ctx == null || !isAdmin) return
        val token = normalizeRoomToken(roomToken)
        if (token.isEmpty()) return
        try {
            val appCtx = ctx.applicationContext ?: ctx
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return
            val current = parseEnabledRoomsJson(prefs.getString(KEY_ENABLED_ROOMS, null))
            val updated = setEnabledInSet(current, token, enabled, true)
            if (updated.isEmpty()) {
                prefs.edit().remove(KEY_ENABLED_ROOMS).apply()
            } else {
                prefs.edit().putString(KEY_ENABLED_ROOMS, serializeEnabledRoomsJson(updated)).apply()
            }
        } catch (_: Throwable) {}
    }

    @JvmStatic
    fun clearAll(ctx: Context?) {
        if (ctx == null) return
        try {
            val appCtx = ctx.applicationContext ?: ctx
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) ?: return
            prefs.edit().remove(KEY_ENABLED_ROOMS).apply()
        } catch (_: Throwable) {}
    }
}
