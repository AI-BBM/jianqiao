package cn.aibbm.jianqiao;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Native Android SQLite local cache (zero third-party dependencies) storing:
 * 1. cached_rooms: offline-ready room list snapshots
 * 2. cached_messages: server messages + local optimistic (STATE_SENDING / STATE_FAILED) messages
 * 3. room_sync_meta: per-room incremental after_id / before_id cursors
 *
 * Strictly partitioned by account_key and wiped cleanly on logout / auth expiry.
 */
public final class LocalCacheDb extends SQLiteOpenHelper {
    private static final String DB_NAME = "jianqiao_local_cache.db";
    private static final int DB_VERSION = 2;

    private static final String TABLE_ROOMS = "cached_rooms";
    private static final String TABLE_MESSAGES = "cached_messages";
    private static final String TABLE_SYNC_META = "room_sync_meta";

    private static volatile LocalCacheDb instance;

    public static final class SyncMeta {
        public long maxServerId = 0L;
        public long minServerId = 0L;
        public boolean hasMoreHistory = true;
        public long lastSyncAt = 0L;
    }

    public static LocalCacheDb getInstance(Context ctx) {
        if (instance == null) {
            synchronized (LocalCacheDb.class) {
                if (instance == null) {
                    instance = new LocalCacheDb(ctx.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private LocalCacheDb(Context appContext) {
        super(appContext, DB_NAME, null, DB_VERSION);
        try {
            setWriteAheadLoggingEnabled(true);
        } catch (Throwable ignored) {}
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE IF NOT EXISTS " + TABLE_ROOMS + " ("
                        + "account_key TEXT NOT NULL,"
                        + "token TEXT NOT NULL,"
                        + "name TEXT,"
                        + "bot_name TEXT,"
                        + "customer_name TEXT,"
                        + "customer_phone TEXT,"
                        + "last_preview TEXT,"
                        + "last_message_at TEXT,"
                        + "last_sender_name TEXT,"
                        + "last_sender_role TEXT,"
                        + "last_sender_id TEXT,"
                        + "last_message_id INTEGER NOT NULL DEFAULT 0,"
                        + "last_read_msg_id INTEGER NOT NULL DEFAULT 0,"
                        + "message_count INTEGER NOT NULL DEFAULT 0,"
                        + "unread_count INTEGER NOT NULL DEFAULT 0,"
                        + "member_count INTEGER NOT NULL DEFAULT 0,"
                        + "online_count INTEGER NOT NULL DEFAULT 0,"
                        + "has_is_frequent INTEGER NOT NULL DEFAULT 0,"
                        + "is_frequent INTEGER NOT NULL DEFAULT 0,"
                        + "archived INTEGER NOT NULL DEFAULT 0,"
                        + "sort_order INTEGER NOT NULL DEFAULT 0,"
                        + "updated_at_ms INTEGER NOT NULL DEFAULT 0,"
                        + "PRIMARY KEY (account_key, token)"
                        + ")"
        );

        db.execSQL(
                "CREATE TABLE IF NOT EXISTS " + TABLE_MESSAGES + " ("
                        + "account_key TEXT NOT NULL,"
                        + "room_token TEXT NOT NULL,"
                        + "row_key TEXT NOT NULL,"
                        + "server_id INTEGER NOT NULL DEFAULT 0,"
                        + "local_id TEXT NOT NULL DEFAULT '',"
                        + "send_state INTEGER NOT NULL DEFAULT 0,"
                        + "sender_role TEXT,"
                        + "msg_type TEXT,"
                        + "visibility TEXT NOT NULL DEFAULT 'public',"
                        + "sender_name TEXT,"
                        + "sender_id TEXT,"
                        + "content TEXT,"
                        + "attachment_id TEXT,"
                        + "attachment_name TEXT,"
                        + "attachment_mime TEXT,"
                        + "attachment_size INTEGER NOT NULL DEFAULT 0,"
                        + "attachment_url TEXT,"
                        + "local_attachment_path TEXT,"
                        + "fail_reason TEXT,"
                        + "created_at TEXT,"
                        + "created_ts_ms INTEGER NOT NULL DEFAULT 0,"
                        + "PRIMARY KEY (account_key, room_token, row_key)"
                        + ")"
        );

        db.execSQL(
                "CREATE INDEX IF NOT EXISTS idx_cached_messages_room_server ON " + TABLE_MESSAGES
                        + " (account_key, room_token, send_state, server_id)"
        );
        db.execSQL(
                "CREATE INDEX IF NOT EXISTS idx_cached_messages_local ON " + TABLE_MESSAGES
                        + " (account_key, local_id)"
        );

        db.execSQL(
                "CREATE TABLE IF NOT EXISTS " + TABLE_SYNC_META + " ("
                        + "account_key TEXT NOT NULL,"
                        + "room_token TEXT NOT NULL,"
                        + "max_server_id INTEGER NOT NULL DEFAULT 0,"
                        + "min_server_id INTEGER NOT NULL DEFAULT 0,"
                        + "has_more_history INTEGER NOT NULL DEFAULT 1,"
                        + "last_sync_at INTEGER NOT NULL DEFAULT 0,"
                        + "PRIMARY KEY (account_key, room_token)"
                        + ")"
        );
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            try {
                db.execSQL("ALTER TABLE " + TABLE_MESSAGES + " ADD COLUMN visibility TEXT NOT NULL DEFAULT 'public'");
                return;
            } catch (Throwable ignored) {
                // Fallback to clean recreate only if schema migration fails unexpectedly
            }
        }
        db.execSQL("DROP TABLE IF EXISTS " + TABLE_ROOMS);
        db.execSQL("DROP TABLE IF EXISTS " + TABLE_MESSAGES);
        db.execSQL("DROP TABLE IF EXISTS " + TABLE_SYNC_META);
        onCreate(db);
    }

    public synchronized void replaceRooms(String accountKey, List<Models.RoomInfo> rooms) {
        if (accountKey == null || accountKey.isEmpty() || rooms == null) return;
        SQLiteDatabase db = null;
        try {
            db = getWritableDatabase();
            db.beginTransaction();
            db.delete(TABLE_ROOMS, "account_key = ?", new String[]{accountKey});
            long now = System.currentTimeMillis();
            for (int i = 0; i < rooms.size(); i++) {
                Models.RoomInfo r = rooms.get(i);
                if (r == null || r.token == null || r.token.isEmpty()) continue;
                db.insertWithOnConflict(TABLE_ROOMS, null, toRoomValues(accountKey, r, i, now), SQLiteDatabase.CONFLICT_REPLACE);
            }
            db.setTransactionSuccessful();
        } catch (Throwable ignored) {
        } finally {
            if (db != null && db.inTransaction()) {
                try { db.endTransaction(); } catch (Throwable ignored) {}
            }
        }
    }

    public synchronized void upsertRoom(String accountKey, Models.RoomInfo room) {
        if (accountKey == null || accountKey.isEmpty() || room == null || room.token == null || room.token.isEmpty()) {
            return;
        }
        try {
            SQLiteDatabase db = getWritableDatabase();
            db.insertWithOnConflict(
                    TABLE_ROOMS,
                    null,
                    toRoomValues(accountKey, room, 0, System.currentTimeMillis()),
                    SQLiteDatabase.CONFLICT_REPLACE
            );
        } catch (Throwable ignored) {}
    }

    public synchronized List<Models.RoomInfo> loadRooms(String accountKey) {
        List<Models.RoomInfo> out = new ArrayList<>();
        if (accountKey == null || accountKey.isEmpty()) return out;
        try (Cursor c = getReadableDatabase().query(
                TABLE_ROOMS,
                null,
                "account_key = ?",
                new String[]{accountKey},
                null,
                null,
                "sort_order ASC, last_message_id DESC"
        )) {
            while (c.moveToNext()) {
                Models.RoomInfo r = new Models.RoomInfo();
                r.token = optStr(c, "token");
                r.name = optStr(c, "name");
                r.botName = optStr(c, "bot_name");
                r.customerName = optStr(c, "customer_name");
                r.customerPhone = optStr(c, "customer_phone");
                r.lastPreview = optStr(c, "last_preview");
                r.lastMessageAt = optStr(c, "last_message_at");
                r.lastSenderName = optStr(c, "last_sender_name");
                r.lastSenderRole = optStr(c, "last_sender_role");
                r.lastSenderId = optStr(c, "last_sender_id");
                r.lastMessageId = optLong(c, "last_message_id");
                r.lastReadMsgId = optLong(c, "last_read_msg_id");
                r.messageCount = optInt(c, "message_count");
                r.unreadCount = optInt(c, "unread_count");
                r.memberCount = optInt(c, "member_count");
                r.onlineCount = optInt(c, "online_count");
                r.hasIsFrequentField = optInt(c, "has_is_frequent") != 0;
                r.isFrequent = optInt(c, "is_frequent") != 0;
                r.archived = optInt(c, "archived") != 0;
                out.add(r);
            }
        } catch (Throwable ignored) {}
        return out;
    }

    public synchronized void upsertServerMessages(String accountKey, String roomToken, List<Models.ChatMessage> messages) {
        if (accountKey == null || accountKey.isEmpty() || roomToken == null || roomToken.isEmpty() || messages == null || messages.isEmpty()) {
            return;
        }
        SQLiteDatabase db = null;
        try {
            db = getWritableDatabase();
            db.beginTransaction();
            long batchMax = 0L;
            long batchMin = Long.MAX_VALUE;
            for (Models.ChatMessage m : messages) {
                if (m == null || m.id <= 0L) continue;
                m.roomToken = roomToken;
                m.sendState = Models.ChatMessage.STATE_SENT;
                m.failReason = "";
                db.insertWithOnConflict(
                        TABLE_MESSAGES,
                        null,
                        toMessageValues(accountKey, roomToken, serverRowKey(m.id), m),
                        SQLiteDatabase.CONFLICT_REPLACE
                );
                if (m.id > batchMax) batchMax = m.id;
                if (m.id < batchMin) batchMin = m.id;
            }
            if (batchMax > 0L) {
                updateSyncMetaLocked(db, accountKey, roomToken, batchMax, batchMin == Long.MAX_VALUE ? 0L : batchMin, null);
            }
            db.setTransactionSuccessful();
        } catch (Throwable ignored) {
        } finally {
            if (db != null && db.inTransaction()) {
                try { db.endTransaction(); } catch (Throwable ignored) {}
            }
        }
    }

    public synchronized void upsertServerMessage(String accountKey, String roomToken, Models.ChatMessage msg) {
        if (msg == null || msg.id <= 0L) return;
        upsertServerMessages(accountKey, roomToken, Collections.singletonList(msg));
    }

    public synchronized void upsertLocalMessage(String accountKey, Models.ChatMessage msg) {
        if (accountKey == null || accountKey.isEmpty() || msg == null || msg.roomToken == null || msg.roomToken.isEmpty()
                || msg.localId == null || msg.localId.isEmpty()) {
            return;
        }
        try {
            SQLiteDatabase db = getWritableDatabase();
            db.insertWithOnConflict(
                    TABLE_MESSAGES,
                    null,
                    toMessageValues(accountKey, msg.roomToken, localRowKey(msg.localId), msg),
                    SQLiteDatabase.CONFLICT_REPLACE
            );
        } catch (Throwable ignored) {}
    }

    public synchronized void replaceLocalWithServerMessage(
            String accountKey,
            String roomToken,
            String localId,
            Models.ChatMessage serverMsg
    ) {
        if (accountKey == null || accountKey.isEmpty() || roomToken == null || roomToken.isEmpty()) return;
        SQLiteDatabase db = null;
        try {
            db = getWritableDatabase();
            db.beginTransaction();
            if (localId != null && !localId.isEmpty()) {
                db.delete(
                        TABLE_MESSAGES,
                        "account_key = ? AND room_token = ? AND row_key = ?",
                        new String[]{accountKey, roomToken, localRowKey(localId)}
                );
            }
            if (serverMsg != null && serverMsg.id > 0L) {
                serverMsg.roomToken = roomToken;
                serverMsg.sendState = Models.ChatMessage.STATE_SENT;
                serverMsg.failReason = "";
                db.insertWithOnConflict(
                        TABLE_MESSAGES,
                        null,
                        toMessageValues(accountKey, roomToken, serverRowKey(serverMsg.id), serverMsg),
                        SQLiteDatabase.CONFLICT_REPLACE
                );
                updateSyncMetaLocked(db, accountKey, roomToken, serverMsg.id, serverMsg.id, null);
            }
            db.setTransactionSuccessful();
        } catch (Throwable ignored) {
        } finally {
            if (db != null && db.inTransaction()) {
                try { db.endTransaction(); } catch (Throwable ignored) {}
            }
        }
    }

    public synchronized void markLocalMessageFailed(String accountKey, String roomToken, String localId, String failReason) {
        if (accountKey == null || accountKey.isEmpty() || roomToken == null || roomToken.isEmpty()
                || localId == null || localId.isEmpty()) {
            return;
        }
        try {
            ContentValues cv = new ContentValues();
            cv.put("send_state", Models.ChatMessage.STATE_FAILED);
            cv.put("fail_reason", failReason != null ? failReason : "");
            getWritableDatabase().update(
                    TABLE_MESSAGES,
                    cv,
                    "account_key = ? AND room_token = ? AND row_key = ?",
                    new String[]{accountKey, roomToken, localRowKey(localId)}
            );
        } catch (Throwable ignored) {}
    }

    public synchronized void markLocalMessageSending(String accountKey, String roomToken, String localId) {
        if (accountKey == null || accountKey.isEmpty() || roomToken == null || roomToken.isEmpty()
                || localId == null || localId.isEmpty()) {
            return;
        }
        try {
            ContentValues cv = new ContentValues();
            cv.put("send_state", Models.ChatMessage.STATE_SENDING);
            cv.put("fail_reason", "");
            getWritableDatabase().update(
                    TABLE_MESSAGES,
                    cv,
                    "account_key = ? AND room_token = ? AND row_key = ?",
                    new String[]{accountKey, roomToken, localRowKey(localId)}
            );
        } catch (Throwable ignored) {}
    }

    public synchronized void deleteMessage(String accountKey, String roomToken, long messageId) {
        if (accountKey == null || accountKey.isEmpty() || roomToken == null || roomToken.isEmpty()
                || messageId <= 0L) {
            return;
        }
        try {
            getWritableDatabase().delete(
                    TABLE_MESSAGES,
                    "account_key = ? AND room_token = ? AND server_id = ?",
                    new String[]{accountKey, roomToken, String.valueOf(messageId)}
            );
        } catch (Throwable ignored) {}
    }

    public synchronized void deleteLocalMessage(String accountKey, String roomToken, String localId) {
        if (accountKey == null || accountKey.isEmpty() || roomToken == null || roomToken.isEmpty()
                || localId == null || localId.isEmpty()) {
            return;
        }
        try {
            getWritableDatabase().delete(
                    TABLE_MESSAGES,
                    "account_key = ? AND room_token = ? AND row_key = ?",
                    new String[]{accountKey, roomToken, localRowKey(localId)}
            );
        } catch (Throwable ignored) {}
    }

    public synchronized void downgradeAllSendingToFailed(String accountKey, String reason) {
        if (accountKey == null || accountKey.isEmpty()) return;
        try {
            ContentValues cv = new ContentValues();
            cv.put("send_state", Models.ChatMessage.STATE_FAILED);
            cv.put("fail_reason", reason != null && !reason.isEmpty() ? reason : "发送中断，请点击重试");
            getWritableDatabase().update(
                    TABLE_MESSAGES,
                    cv,
                    "account_key = ? AND send_state = ?",
                    new String[]{accountKey, String.valueOf(Models.ChatMessage.STATE_SENDING)}
            );
        } catch (Throwable ignored) {}
    }

    public synchronized List<Models.ChatMessage> loadLatestMessages(String accountKey, String roomToken, int serverLimit) {
        List<Models.ChatMessage> serverList = new ArrayList<>();
        List<Models.ChatMessage> localList = new ArrayList<>();
        if (accountKey == null || accountKey.isEmpty() || roomToken == null || roomToken.isEmpty()) {
            return serverList;
        }
        int limit = Math.max(1, serverLimit);
        SQLiteDatabase db = getReadableDatabase();

        try (Cursor c = db.query(
                TABLE_MESSAGES,
                null,
                "account_key = ? AND room_token = ? AND send_state = ? AND server_id > 0",
                new String[]{accountKey, roomToken, String.valueOf(Models.ChatMessage.STATE_SENT)},
                null,
                null,
                "server_id DESC",
                String.valueOf(limit)
        )) {
            while (c.moveToNext()) {
                serverList.add(fromMessageCursor(c));
            }
        } catch (Throwable ignored) {}
        Collections.reverse(serverList);

        try (Cursor c = db.query(
                TABLE_MESSAGES,
                null,
                "account_key = ? AND room_token = ? AND send_state != ?",
                new String[]{accountKey, roomToken, String.valueOf(Models.ChatMessage.STATE_SENT)},
                null,
                null,
                "created_ts_ms ASC, row_key ASC"
        )) {
            while (c.moveToNext()) {
                localList.add(fromMessageCursor(c));
            }
        } catch (Throwable ignored) {}

        List<Models.ChatMessage> merged = new ArrayList<>(serverList.size() + localList.size());
        merged.addAll(serverList);
        merged.addAll(localList);
        return merged;
    }

    public synchronized List<Models.ChatMessage> loadOlderServerMessages(
            String accountKey,
            String roomToken,
            long beforeServerId,
            int limit
    ) {
        List<Models.ChatMessage> out = new ArrayList<>();
        if (accountKey == null || accountKey.isEmpty() || roomToken == null || roomToken.isEmpty() || beforeServerId <= 0L) {
            return out;
        }
        try (Cursor c = getReadableDatabase().query(
                TABLE_MESSAGES,
                null,
                "account_key = ? AND room_token = ? AND send_state = ? AND server_id > 0 AND server_id < ?",
                new String[]{
                        accountKey,
                        roomToken,
                        String.valueOf(Models.ChatMessage.STATE_SENT),
                        String.valueOf(beforeServerId)
                },
                null,
                null,
                "server_id DESC",
                String.valueOf(Math.max(1, limit))
        )) {
            while (c.moveToNext()) {
                out.add(fromMessageCursor(c));
            }
        } catch (Throwable ignored) {}
        Collections.reverse(out);
        return out;
    }

    public synchronized SyncMeta getSyncMeta(String accountKey, String roomToken) {
        SyncMeta meta = new SyncMeta();
        if (accountKey == null || accountKey.isEmpty() || roomToken == null || roomToken.isEmpty()) {
            return meta;
        }
        try (Cursor c = getReadableDatabase().query(
                TABLE_SYNC_META,
                null,
                "account_key = ? AND room_token = ?",
                new String[]{accountKey, roomToken},
                null,
                null,
                null,
                "1"
        )) {
            if (c.moveToFirst()) {
                meta.maxServerId = optLong(c, "max_server_id");
                meta.minServerId = optLong(c, "min_server_id");
                meta.hasMoreHistory = optInt(c, "has_more_history") != 0;
                meta.lastSyncAt = optLong(c, "last_sync_at");
            }
        } catch (Throwable ignored) {}
        return meta;
    }

    public synchronized void updateHasMoreHistory(String accountKey, String roomToken, boolean hasMore) {
        if (accountKey == null || accountKey.isEmpty() || roomToken == null || roomToken.isEmpty()) return;
        try {
            SQLiteDatabase db = getWritableDatabase();
            updateSyncMetaLocked(db, accountKey, roomToken, 0L, 0L, hasMore);
        } catch (Throwable ignored) {}
    }

    public synchronized void clearAll() {
        SQLiteDatabase db = null;
        try {
            db = getWritableDatabase();
            db.beginTransaction();
            db.delete(TABLE_ROOMS, null, null);
            db.delete(TABLE_MESSAGES, null, null);
            db.delete(TABLE_SYNC_META, null, null);
            db.setTransactionSuccessful();
        } catch (Throwable ignored) {
        } finally {
            if (db != null && db.inTransaction()) {
                try { db.endTransaction(); } catch (Throwable ignored) {}
            }
        }
    }

    // --- Outbox Attachment Cache Staging Helpers ---

    public static File getOutboxDir(Context ctx) {
        File dir = new File(ctx.getApplicationContext().getCacheDir(), "outbox");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static File stageOutboxAttachment(Context ctx, String localId, String fileName, InputStream in) throws IOException {
        if (in == null) throw new IOException("无法读取所选文件");
        File dir = getOutboxDir(ctx);
        String safeName = sanitizeFilename(fileName);
        String prefix = (localId != null && !localId.isEmpty()) ? localId : ChatSendStateHelper.generateLocalId();
        File target = new File(dir, prefix + "_" + safeName);
        try (FileOutputStream fos = new FileOutputStream(target)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                fos.write(buf, 0, n);
            }
            fos.flush();
        }
        return target;
    }

    public static void deleteOutboxFileQuietly(String localPath) {
        if (localPath == null || localPath.trim().isEmpty()) return;
        try {
            File f = new File(localPath);
            if (f.isFile()) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        } catch (Throwable ignored) {}
    }

    public static void clearOutboxDir(Context ctx) {
        if (ctx == null) return;
        try {
            File dir = new File(ctx.getApplicationContext().getCacheDir(), "outbox");
            if (dir.isDirectory()) {
                File[] files = dir.listFiles();
                if (files != null) {
                    for (File f : files) {
                        if (f != null && f.isFile()) {
                            //noinspection ResultOfMethodCallIgnored
                            f.delete();
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
    }

    private static String sanitizeFilename(String raw) {
        String s = (raw != null && !raw.trim().isEmpty()) ? raw.trim() : "attachment.bin";
        s = s.replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
        if (s.length() > 80) {
            s = s.substring(s.length() - 80);
        }
        return s.isEmpty() ? "attachment.bin" : s;
    }

    private void updateSyncMetaLocked(
            SQLiteDatabase db,
            String accountKey,
            String roomToken,
            long candidateMaxId,
            long candidateMinId,
            Boolean hasMoreOverride
    ) {
        long curMax = 0L;
        long curMin = 0L;
        boolean curHasMore = true;
        try (Cursor c = db.query(
                TABLE_SYNC_META,
                null,
                "account_key = ? AND room_token = ?",
                new String[]{accountKey, roomToken},
                null,
                null,
                null,
                "1"
        )) {
            if (c.moveToFirst()) {
                curMax = optLong(c, "max_server_id");
                curMin = optLong(c, "min_server_id");
                curHasMore = optInt(c, "has_more_history") != 0;
            }
        }
        long nextMax = Math.max(curMax, candidateMaxId);
        long nextMin = curMin;
        if (candidateMinId > 0L) {
            nextMin = (curMin <= 0L) ? candidateMinId : Math.min(curMin, candidateMinId);
        }
        boolean nextHasMore = hasMoreOverride != null ? hasMoreOverride : curHasMore;

        ContentValues cv = new ContentValues();
        cv.put("account_key", accountKey);
        cv.put("room_token", roomToken);
        cv.put("max_server_id", nextMax);
        cv.put("min_server_id", nextMin);
        cv.put("has_more_history", nextHasMore ? 1 : 0);
        cv.put("last_sync_at", System.currentTimeMillis());
        db.insertWithOnConflict(TABLE_SYNC_META, null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    private static String serverRowKey(long serverId) {
        return "s:" + serverId;
    }

    private static String localRowKey(String localId) {
        return "l:" + localId;
    }

    private static ContentValues toRoomValues(String accountKey, Models.RoomInfo r, int sortOrder, long nowMs) {
        ContentValues cv = new ContentValues();
        cv.put("account_key", accountKey);
        cv.put("token", nonNull(r.token));
        cv.put("name", nonNull(r.name));
        cv.put("bot_name", nonNull(r.botName));
        cv.put("customer_name", nonNull(r.customerName));
        cv.put("customer_phone", nonNull(r.customerPhone));
        cv.put("last_preview", nonNull(r.lastPreview));
        cv.put("last_message_at", nonNull(r.lastMessageAt));
        cv.put("last_sender_name", nonNull(r.lastSenderName));
        cv.put("last_sender_role", nonNull(r.lastSenderRole));
        cv.put("last_sender_id", nonNull(r.lastSenderId));
        cv.put("last_message_id", r.lastMessageId);
        cv.put("last_read_msg_id", r.lastReadMsgId);
        cv.put("message_count", r.messageCount);
        cv.put("unread_count", Math.max(0, r.unreadCount));
        cv.put("member_count", Math.max(0, r.memberCount));
        cv.put("online_count", Math.max(0, r.onlineCount));
        cv.put("has_is_frequent", r.hasIsFrequentField ? 1 : 0);
        cv.put("is_frequent", r.isFrequent ? 1 : 0);
        cv.put("archived", r.archived ? 1 : 0);
        cv.put("sort_order", sortOrder);
        cv.put("updated_at_ms", nowMs);
        return cv;
    }

    private static ContentValues toMessageValues(String accountKey, String roomToken, String rowKey, Models.ChatMessage m) {
        ContentValues cv = new ContentValues();
        cv.put("account_key", accountKey);
        cv.put("room_token", roomToken);
        cv.put("row_key", rowKey);
        cv.put("server_id", Math.max(0L, m.id));
        cv.put("local_id", nonNull(m.localId));
        cv.put("send_state", m.sendState);
        cv.put("sender_role", nonNull(m.senderRole));
        cv.put("msg_type", nonNull(m.msgType));
        cv.put("visibility", m.isAdminOnly() ? Models.ChatMessage.VISIBILITY_ADMIN_ONLY : Models.ChatMessage.VISIBILITY_PUBLIC);
        cv.put("sender_name", nonNull(m.senderName));
        cv.put("sender_id", nonNull(m.senderId));
        cv.put("content", nonNull(m.content));
        cv.put("attachment_id", nonNull(m.attachmentId));
        cv.put("attachment_name", nonNull(m.attachmentName));
        cv.put("attachment_mime", nonNull(m.attachmentMime));
        cv.put("attachment_size", Math.max(0L, m.attachmentSize));
        cv.put("attachment_url", nonNull(m.attachmentUrl));
        cv.put("local_attachment_path", nonNull(m.localAttachmentPath));
        cv.put("fail_reason", nonNull(m.failReason));
        cv.put("created_at", nonNull(m.createdAt));
        long tsMs = Models.parseIsoTimestampMillis(m.createdAt);
        cv.put("created_ts_ms", tsMs > 0L ? tsMs : System.currentTimeMillis());
        return cv;
    }

    private static Models.ChatMessage fromMessageCursor(Cursor c) {
        Models.ChatMessage m = new Models.ChatMessage();
        m.id = optLong(c, "server_id");
        m.localId = optStr(c, "local_id");
        m.sendState = optInt(c, "send_state");
        m.roomToken = optStr(c, "room_token");
        m.senderRole = optStr(c, "sender_role");
        m.msgType = optStr(c, "msg_type");
        String vis = optStr(c, "visibility").trim();
        m.visibility = vis.isEmpty() ? Models.ChatMessage.VISIBILITY_PUBLIC : vis;
        m.senderName = optStr(c, "sender_name");
        m.senderId = optStr(c, "sender_id");
        m.content = optStr(c, "content");
        m.attachmentId = optStr(c, "attachment_id");
        m.attachmentName = optStr(c, "attachment_name");
        m.attachmentMime = optStr(c, "attachment_mime");
        m.attachmentSize = optLong(c, "attachment_size");
        m.attachmentUrl = optStr(c, "attachment_url");
        m.localAttachmentPath = optStr(c, "local_attachment_path");
        m.failReason = optStr(c, "fail_reason");
        m.createdAt = optStr(c, "created_at");
        return m;
    }

    private static String nonNull(String s) {
        return s != null ? s : "";
    }

    private static String optStr(Cursor c, String col) {
        int idx = c.getColumnIndex(col);
        if (idx < 0 || c.isNull(idx)) return "";
        String v = c.getString(idx);
        return v != null ? v : "";
    }

    private static long optLong(Cursor c, String col) {
        int idx = c.getColumnIndex(col);
        return (idx >= 0 && !c.isNull(idx)) ? c.getLong(idx) : 0L;
    }

    private static int optInt(Cursor c, String col) {
        int idx = c.getColumnIndex(col);
        return (idx >= 0 && !c.isNull(idx)) ? c.getInt(idx) : 0;
    }
}
