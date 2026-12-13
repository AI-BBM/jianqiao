package cn.aibbm.jianqiao

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class OssTransferHelperTest {

    @Test
    fun isSafePresignedUploadUrl_acceptsPublicHttpsOssUrls() {
        assertTrue(
            OssTransferHelper.isSafePresignedUploadUrl(
                "https://zhihuicaochang.oss-cn-hangzhou.aliyuncs.com/attachments/room1/abc.mp4" +
                    "?Expires=1765612800&OSSAccessKeyId=LTAI5tTest&Signature=a%2Bb%2Fc%3D"
            )
        )
        assertTrue(OssTransferHelper.isSafePresignedUploadUrl("https://chat.aibbm.cn/upload/test"))
        assertTrue(OssTransferHelper.isSafePresignedUploadUrl("https://47.98.12.34/object"))
        assertTrue(OssTransferHelper.isSafePresignedUploadUrl("https://172.32.0.1/object"))
        assertTrue(OssTransferHelper.isSafePresignedUploadUrl("https://172.15.255.255/object"))
    }

    @Test
    fun isSafePresignedUploadUrl_rejectsInsecureSchemesPrivateIpsAndSsrfTargets() {
        val rejected = listOf(
            null,
            "",
            "   ",
            "http://zhihuicaochang.oss-cn-hangzhou.aliyuncs.com/a.png",
            "file:///etc/passwd",
            "ftp://example.com/a.png",
            "javascript:alert(1)",
            "https://user:pass@zhihuicaochang.oss-cn-hangzhou.aliyuncs.com/a.png",
            "https://localhost/upload",
            "https://sub.localhost/upload",
            "https://oss.local/upload",
            "https://metadata.internal/upload",
            "https://127.0.0.1/upload",
            "https://127.0.0.2:8443/upload",
            "https://10.0.0.1/upload",
            "https://172.16.0.1/upload",
            "https://172.31.255.255/upload",
            "https://192.168.1.10/upload",
            "https://169.254.169.254/latest/meta-data/",
            "https://100.64.0.1/upload",
            "https://0.0.0.0/upload",
            "https://224.0.0.1/upload",
            "https://240.0.0.1/upload",
            "https://[::1]/upload",
            "https://[::]/upload",
            "https://[fe80::1]/upload",
            "https://[fc00::1]/upload",
            "https://[fd12:3456::1]/upload",
            "https://[::ffff:127.0.0.1]/upload",
            "https://[::ffff:169.254.169.254]/upload",
            "https://[::ffff:10.0.0.8]/upload",
            "https://2130706433/upload",
            "https://0x7f000001/upload",
            "https://0177.0.0.1/upload"
        )
        for (url in rejected) {
            assertFalse("Expected unsafe URL to be rejected: $url", OssTransferHelper.isSafePresignedUploadUrl(url))
        }
    }

    @Test
    fun buildPresignAndCommitPayloads_matchBackendContract() {
        val presignJson = JSONObject(
            OssTransferHelper.buildPresignRequestJson("report \"2026\".pdf", "*/*", 123456L)
        )
        assertEquals("report _2026_.pdf", presignJson.getString("file_name"))
        assertEquals("application/octet-stream", presignJson.getString("content_type"))
        assertEquals(123456L, presignJson.getLong("size_bytes"))

        val customerCommit = JSONObject(
            OssTransferHelper.buildCommitMessageRequestJson("up_001", false, "admin_only")
        )
        assertEquals("", customerCommit.getString("content"))
        assertFalse(customerCommit.getBoolean("as_staff"))
        assertEquals("up_001", customerCommit.getString("upload_id"))
        assertFalse(customerCommit.has("visibility"))

        val adminPublicCommit = JSONObject(
            OssTransferHelper.buildCommitMessageRequestJson("up_002", true, "public")
        )
        assertTrue(adminPublicCommit.getBoolean("as_staff"))
        assertEquals("up_002", adminPublicCommit.getString("upload_id"))
        assertFalse(adminPublicCommit.has("visibility"))

        val adminOnlyCommit = JSONObject(
            OssTransferHelper.buildCommitMessageRequestJson("up_003", true, "admin_only")
        )
        assertTrue(adminOnlyCommit.getBoolean("as_staff"))
        assertEquals("up_003", adminOnlyCommit.getString("upload_id"))
        assertEquals("admin_only", adminOnlyCommit.getString("visibility"))
    }

    @Test
    fun parsePresignResponse_handlesSuccessFallbackAuthExpired413AndUnsafeUrl() {
        val okBody = """
            {
              "upload_id": "up_123",
              "upload_url": "https://zhihuicaochang.oss-cn-hangzhou.aliyuncs.com/att/up_123?Signature=abc%2B1%3D",
              "method": "put",
              "headers": {
                "Content-Type": "video/mp4",
                "x-oss-meta-source": "android"
              }
            }
        """.trimIndent()
        val ok = OssTransferHelper.parsePresignResponse(200, okBody, 1024L)
        assertEquals(OssTransferHelper.PresignDecision.DIRECT_UPLOAD, ok.decision)
        assertEquals("up_123", ok.uploadId)
        assertEquals("PUT", ok.method)
        assertEquals("video/mp4", ok.headers["Content-Type"])
        assertEquals("android", ok.headers["x-oss-meta-source"])

        // Missing method defaults to PUT
        val defaultMethodBody = """
            {
              "upload_id": "up_456",
              "upload_url": "https://zhihuicaochang.oss-cn-hangzhou.aliyuncs.com/att/up_456"
            }
        """.trimIndent()
        val defaultMethod = OssTransferHelper.parsePresignResponse(200, defaultMethodBody, 512L)
        assertEquals(OssTransferHelper.PresignDecision.DIRECT_UPLOAD, defaultMethod.decision)
        assertEquals("PUT", defaultMethod.method)

        // 404 / 501 -> fallback to multipart
        assertEquals(
            OssTransferHelper.PresignDecision.FALLBACK_MULTIPART,
            OssTransferHelper.parsePresignResponse(404, """{"error":"not found"}""", 1024L).decision
        )
        assertEquals(
            OssTransferHelper.PresignDecision.FALLBACK_MULTIPART,
            OssTransferHelper.parsePresignResponse(501, """{"error":"direct upload disabled"}""", 1024L).decision
        )

        // 401 -> auth expired
        val authExpired = OssTransferHelper.parsePresignResponse(401, """{"error":"session expired"}""", 1024L)
        assertEquals(OssTransferHelper.PresignDecision.AUTH_EXPIRED, authExpired.decision)
        assertEquals("session expired", authExpired.errorMessage)

        // 413 -> explicit size error, NO fallback
        val tooLarge = OssTransferHelper.parsePresignResponse(413, """{"error":"Payload Too Large"}""", 250L * 1024L * 1024L)
        assertEquals(OssTransferHelper.PresignDecision.ERROR, tooLarge.decision)
        assertTrue(tooLarge.errorMessage.contains("200 MB"))
        assertTrue(tooLarge.errorMessage.contains("250.0 MB"))

        // 413 with Chinese server error preserves server limit text
        val serverChinese413 = OssTransferHelper.parsePresignResponse(413, """{"error":"单文件不能超过 100 MB"}""", 120L * 1024L * 1024L)
        assertEquals(OssTransferHelper.PresignDecision.ERROR, serverChinese413.decision)
        assertEquals("单文件不能超过 100 MB", serverChinese413.errorMessage)

        // Unsafe upload_url -> ERROR, NO fallback
        val unsafeHttp = OssTransferHelper.parsePresignResponse(
            200,
            """{"upload_id":"up_bad","upload_url":"http://zhihuicaochang.oss-cn-hangzhou.aliyuncs.com/a","method":"PUT"}""",
            1024L
        )
        assertEquals(OssTransferHelper.PresignDecision.ERROR, unsafeHttp.decision)
        assertTrue(unsafeHttp.errorMessage.contains("安全校验"))

        val unsafeSsrf = OssTransferHelper.parsePresignResponse(
            200,
            """{"upload_id":"up_bad2","upload_url":"https://169.254.169.254/latest/meta-data","method":"PUT"}""",
            1024L
        )
        assertEquals(OssTransferHelper.PresignDecision.ERROR, unsafeSsrf.decision)

        // Non-PUT method -> ERROR
        val wrongMethod = OssTransferHelper.parsePresignResponse(
            200,
            """{"upload_id":"up_bad3","upload_url":"https://zhihuicaochang.oss-cn-hangzhou.aliyuncs.com/a","method":"POST"}""",
            1024L
        )
        assertEquals(OssTransferHelper.PresignDecision.ERROR, wrongMethod.decision)
    }

    @Test
    fun sanitizePresignedPutHeaders_stripsAuthHeadersAndEnsuresContentType() {
        val raw = linkedMapOf(
            "Content-Type" to "image/png",
            "Authorization" to "Bearer leak-token",
            "Cookie" to "webchat_admin_session=secret",
            "X-Admin-Session" to "secret-admin",
            "X-User-Session" to "secret-user",
            "X-Webchat-Admin-Session" to "secret-wa",
            "X-Webchat-User-Session" to "secret-wu",
            "X-Jianqiao-Client" to "android",
            "x-oss-meta-k" to "v"
        )
        val sanitized = OssTransferHelper.sanitizePresignedPutHeaders(raw, "application/octet-stream")
        assertEquals("image/png", sanitized["Content-Type"])
        assertEquals("v", sanitized["x-oss-meta-k"])
        assertEquals(2, sanitized.size)

        val withFallbackCt = OssTransferHelper.sanitizePresignedPutHeaders(emptyMap(), "video/mp4")
        assertEquals("video/mp4", withFallbackCt["Content-Type"])
    }

    @Test
    fun redirectPolicy_stripsAuthHeadersCrossHostAndBlocksDowngradeOrSsrf() {
        assertTrue(OssTransferHelper.isRedirectStatus(301))
        assertTrue(OssTransferHelper.isRedirectStatus(302))
        assertTrue(OssTransferHelper.isRedirectStatus(303))
        assertTrue(OssTransferHelper.isRedirectStatus(307))
        assertTrue(OssTransferHelper.isRedirectStatus(308))
        assertFalse(OssTransferHelper.isRedirectStatus(200))
        assertFalse(OssTransferHelper.isRedirectStatus(304))

        val origin = "https://chat.aibbm.cn/api/rooms/r1/attachments/a1/demo.mp4"
        val ossLocation = "https://zhihuicaochang.oss-cn-hangzhou.aliyuncs.com/attachments/a1.mp4" +
            "?Expires=1765612800&OSSAccessKeyId=LTAI5tKey&Signature=abc%2Bdef%2F123%3D" +
            "&response-content-disposition=attachment%3B%20filename%3D%22demo.mp4%22"

        val crossHost = OssTransferHelper.resolveRedirectTarget(origin, ossLocation, origin, "https://chat.aibbm.cn")
        assertTrue(crossHost.allowed)
        assertEquals(ossLocation, crossHost.targetUrl)
        assertTrue(crossHost.stripAuth)

        // Same-origin relative redirect retains auth
        val sameHost = OssTransferHelper.resolveRedirectTarget(origin, "/api/rooms/r1/attachments/a1/v2", origin, "https://chat.aibbm.cn")
        assertTrue(sameHost.allowed)
        assertEquals("https://chat.aibbm.cn/api/rooms/r1/attachments/a1/v2", sameHost.targetUrl)
        assertFalse(sameHost.stripAuth)

        // Protocol downgrade blocked
        val downgrade = OssTransferHelper.resolveRedirectTarget(
            origin,
            "http://zhihuicaochang.oss-cn-hangzhou.aliyuncs.com/a1.mp4",
            origin,
            "https://chat.aibbm.cn"
        )
        assertFalse(downgrade.allowed)

        // Private/metadata SSRF redirect blocked
        val ssrf = OssTransferHelper.resolveRedirectTarget(
            origin,
            "https://169.254.169.254/latest/meta-data",
            origin,
            "https://chat.aibbm.cn"
        )
        assertFalse(ssrf.allowed)

        // Filter headers helper explicitly strips all sensitive auth headers cross-origin
        val reqHeaders = linkedMapOf(
            "User-Agent" to "WebChatAndroid/2.0",
            "Authorization" to "Bearer u_tok",
            "Cookie" to "webchat_user_session=u_tok",
            "X-Admin-Session" to "a_tok",
            "X-User-Session" to "u_tok",
            "X-Webchat-Admin-Session" to "wa_tok",
            "X-Webchat-User-Session" to "wu_tok",
            "X-Jianqiao-Client" to "android"
        )
        val sameFiltered = OssTransferHelper.filterHeadersForTarget(reqHeaders, origin, "https://chat.aibbm.cn/next")
        assertEquals(reqHeaders.size, sameFiltered.size)

        val crossFiltered = OssTransferHelper.filterHeadersForTarget(reqHeaders, origin, ossLocation)
        assertEquals(mapOf("User-Agent" to "WebChatAndroid/2.0"), crossFiltered)
    }

    @Test
    fun endToEndDirectUpload_fileAndBytes_streamsToOssWithoutAuthHeadersAndCommits() {
        val ossReceivedHeaders = ConcurrentHashMap<String, String>()
        var ossReceivedBody = ByteArray(0)
        val ossPutCalls = AtomicInteger(0)
        val presignCalls = AtomicInteger(0)
        val commitCalls = AtomicInteger(0)

        val ossServer = TinyHttpServer()
        val apiServer = TinyHttpServer()
        try {
            ossServer.createContext("/oss-put") { ex ->
                ossPutCalls.incrementAndGet()
                ossReceivedHeaders.clear()
                for ((k, v) in ex.requestHeaders) {
                    if (v.isNotEmpty()) {
                        ossReceivedHeaders[k.lowercase(Locale.ROOT)] = v.joinToString(", ")
                    }
                }
                ossReceivedBody = ex.requestBody
                ex.sendResponse(200, ByteArray(0))
            }
            ossServer.start()

            val ossPutUrl = "http://127.0.0.1:${ossServer.port}/oss-put?Signature=sig%2B1%3D"

            apiServer.createContext("/api/rooms/room_demo/uploads/presign") { ex ->
                presignCalls.incrementAndGet()
                val reqBody = String(ex.requestBody, StandardCharsets.UTF_8)
                val reqJson = JSONObject(reqBody)
                assertEquals("video/mp4", reqJson.getString("content_type"))
                assertTrue(reqJson.getLong("size_bytes") > 0L)
                // API server MUST receive auth headers
                assertEquals("admin_secret", ex.getRequestHeader("X-Admin-Session"))

                val resp = JSONObject().apply {
                    put("upload_id", "up_oss_999")
                    put("upload_url", ossPutUrl)
                    put("method", "PUT")
                    put("headers", JSONObject().put("Content-Type", "video/mp4"))
                }.toString().toByteArray(StandardCharsets.UTF_8)
                ex.sendResponse(200, resp, mapOf("Content-Type" to "application/json"))
            }

            apiServer.createContext("/api/rooms/room_demo/messages") { ex ->
                commitCalls.incrementAndGet()
                val ct = ex.getRequestHeader("Content-Type").orEmpty()
                assertTrue("Expected JSON commit, got $ct", ct.contains("application/json"))
                assertEquals("admin_secret", ex.getRequestHeader("X-Admin-Session"))
                val commitBody = String(ex.requestBody, StandardCharsets.UTF_8)
                val commitJson = JSONObject(commitBody)
                assertEquals("up_oss_999", commitJson.getString("upload_id"))
                assertTrue(commitJson.getBoolean("as_staff"))
                assertEquals("admin_only", commitJson.getString("visibility"))

                val resp = """
                    {"message":{"id":701,"room_token":"room_demo","msg_type":"file","attachment_id":"att_701","attachment_name":"clip.mp4","attachment_mime":"video/mp4","attachment_size":1024}}
                """.trimIndent().toByteArray(StandardCharsets.UTF_8)
                ex.sendResponse(200, resp, mapOf("Content-Type" to "application/json"))
            }
            apiServer.start()

            val apiBase = "http://127.0.0.1:${apiServer.port}"
            val authHeaders = mapOf(
                "Authorization" to "Bearer leaked_bearer",
                "Cookie" to "webchat_admin_session=admin_secret",
                "X-Admin-Session" to "admin_secret",
                "X-User-Session" to "user_secret",
                "X-Webchat-Admin-Session" to "wa_secret",
                "X-Webchat-User-Session" to "wu_secret",
                "X-Jianqiao-Client" to "android"
            )

            // 1. Test File streaming direct upload
            val tempFile = File.createTempFile("jq_oss_test_", ".mp4")
            try {
                val payloadBytes = ByteArray(100 * 1024) { idx -> (idx % 251).toByte() }
                tempFile.writeBytes(payloadBytes)

                val sent = ApiClient.sendFileMessageForTest(
                    apiBase,
                    authHeaders,
                    "room_demo",
                    "clip.mp4",
                    "video/mp4",
                    tempFile,
                    true,
                    Models.ChatMessage.VISIBILITY_ADMIN_ONLY,
                    true
                )
                assertNotNull(sent)
                assertEquals(701L, sent.id)
                assertEquals(1, presignCalls.get())
                assertEquals(1, ossPutCalls.get())
                assertEquals(1, commitCalls.get())
                assertArrayEquals(payloadBytes, ossReceivedBody)
                assertEquals("video/mp4", ossReceivedHeaders["content-type"])
                // Verify ZERO auth headers leaked to OSS PUT
                assertNull(ossReceivedHeaders["authorization"])
                assertNull(ossReceivedHeaders["cookie"])
                assertNull(ossReceivedHeaders["x-admin-session"])
                assertNull(ossReceivedHeaders["x-user-session"])
                assertNull(ossReceivedHeaders["x-webchat-admin-session"])
                assertNull(ossReceivedHeaders["x-webchat-user-session"])
                assertNull(ossReceivedHeaders["x-jianqiao-client"])
            } finally {
                tempFile.delete()
            }

            // 2. Test byte[] direct upload
            val smallBytes = "hello-oss-bytes".toByteArray(StandardCharsets.UTF_8)
            val sentBytes = ApiClient.sendBytesMessageForTest(
                apiBase,
                authHeaders,
                "room_demo",
                "clip.mp4",
                "video/mp4",
                smallBytes,
                true,
                Models.ChatMessage.VISIBILITY_ADMIN_ONLY,
                true
            )
            assertNotNull(sentBytes)
            assertEquals(701L, sentBytes.id)
            assertEquals(2, presignCalls.get())
            assertEquals(2, ossPutCalls.get())
            assertEquals(2, commitCalls.get())
            assertArrayEquals(smallBytes, ossReceivedBody)
            assertNull(ossReceivedHeaders["authorization"])
            assertNull(ossReceivedHeaders["cookie"])
        } finally {
            ossServer.stop()
            apiServer.stop()
        }
    }

    @Test
    fun endToEndDirectUpload_404And501FallbackToMultipart_while401And413DoNotFallback() {
        val presignStatus = AtomicInteger(501)
        val multipartCalls = AtomicInteger(0)
        val apiServer = TinyHttpServer()
        try {
            apiServer.createContext("/api/rooms/room_fb/uploads/presign") { ex ->
                val code = presignStatus.get()
                val body = when (code) {
                    401 -> """{"error":"登录状态已过期"}"""
                    413 -> """{"error":"Payload Too Large"}"""
                    else -> """{"error":"direct upload unsupported"}"""
                }.toByteArray(StandardCharsets.UTF_8)
                ex.sendResponse(code, body, mapOf("Content-Type" to "application/json"))
            }
            apiServer.createContext("/api/rooms/room_fb/messages") { ex ->
                multipartCalls.incrementAndGet()
                val ct = ex.getRequestHeader("Content-Type").orEmpty()
                assertTrue("Expected multipart fallback, got $ct", ct.startsWith("multipart/form-data;"))
                val bodyStr = String(ex.requestBody, StandardCharsets.UTF_8)
                assertTrue(bodyStr.contains("fallback-payload"))
                val resp = """{"message":{"id":801,"room_token":"room_fb","msg_type":"file","attachment_name":"doc.txt"}}"""
                    .toByteArray(StandardCharsets.UTF_8)
                ex.sendResponse(200, resp, mapOf("Content-Type" to "application/json"))
            }
            apiServer.start()

            val apiBase = "http://127.0.0.1:${apiServer.port}"
            val authHeaders = mapOf("X-Admin-Session" to "admin_ok")
            val payload = "fallback-payload".toByteArray(StandardCharsets.UTF_8)

            // 501 -> falls back to multipart
            presignStatus.set(501)
            val m1 = ApiClient.sendBytesMessageForTest(
                apiBase, authHeaders, "room_fb", "doc.txt", "text/plain", payload, true, Models.ChatMessage.VISIBILITY_PUBLIC, true
            )
            assertEquals(801L, m1.id)
            assertEquals(1, multipartCalls.get())

            // 404 -> falls back to multipart
            presignStatus.set(404)
            val m2 = ApiClient.sendBytesMessageForTest(
                apiBase, authHeaders, "room_fb", "doc.txt", "text/plain", payload, true, Models.ChatMessage.VISIBILITY_PUBLIC, true
            )
            assertEquals(801L, m2.id)
            assertEquals(2, multipartCalls.get())

            // 401 -> throws AuthExpiredException, does NOT fall back
            presignStatus.set(401)
            try {
                ApiClient.sendBytesMessageForTest(
                    apiBase, authHeaders, "room_fb", "doc.txt", "text/plain", payload, true, Models.ChatMessage.VISIBILITY_PUBLIC, true
                )
                fail("Expected AuthExpiredException")
            } catch (_: ApiClient.AuthExpiredException) {
                // expected
            }
            assertEquals(2, multipartCalls.get())

            // 413 -> throws IOException with clear limit error, does NOT fall back
            presignStatus.set(413)
            try {
                ApiClient.sendBytesMessageForTest(
                    apiBase, authHeaders, "room_fb", "doc.txt", "text/plain", payload, true, Models.ChatMessage.VISIBILITY_PUBLIC, true
                )
                fail("Expected IOException for 413")
            } catch (e: IOException) {
                assertTrue("Unexpected 413 message: ${e.message}", e.message.orEmpty().contains("200 MB"))
            }
            assertEquals(2, multipartCalls.get())
        } finally {
            apiServer.stop()
        }
    }

    @Test
    fun endToEndDownload302Redirect_stripsAuthHeadersCrossOriginAndPreservesBodyAndHeaders() {
        val apiReceivedHeaders = ConcurrentHashMap<String, String>()
        val ossReceivedHeaders = ConcurrentHashMap<String, String>()

        val ossServer = TinyHttpServer()
        val apiServer = TinyHttpServer()
        try {
            val fileBytes = "binary-oss-file-content-2026".toByteArray(StandardCharsets.UTF_8)
            ossServer.createContext("/oss-file/att_1") { ex ->
                ossReceivedHeaders.clear()
                for ((k, v) in ex.requestHeaders) {
                    if (v.isNotEmpty()) {
                        ossReceivedHeaders[k.lowercase(Locale.ROOT)] = v.joinToString(", ")
                    }
                }
                ex.sendResponse(
                    200,
                    fileBytes,
                    mapOf(
                        "Content-Type" to "application/pdf",
                        "Content-Disposition" to "attachment; filename*=UTF-8''%E6%B5%8B%E8%AF%95.pdf"
                    )
                )
            }
            ossServer.start()

            val ossUrl = "http://127.0.0.1:${ossServer.port}/oss-file/att_1?Signature=xyz%2B1%3D"
            apiServer.createContext("/api/rooms/r1/attachments/att_1/doc.pdf") { ex ->
                apiReceivedHeaders.clear()
                for ((k, v) in ex.requestHeaders) {
                    if (v.isNotEmpty()) {
                        apiReceivedHeaders[k.lowercase(Locale.ROOT)] = v.joinToString(", ")
                    }
                }
                ex.sendResponse(302, ByteArray(0), mapOf("Location" to ossUrl))
            }
            apiServer.createContext("/loop") { ex ->
                ex.sendResponse(302, ByteArray(0), mapOf("Location" to "/loop"))
            }
            apiServer.start()

            val apiOrigin = "http://127.0.0.1:${apiServer.port}"
            val authHeaders = mapOf(
                "Authorization" to "Bearer user_token_123",
                "Cookie" to "webchat_user_session=user_token_123",
                "X-Admin-Session" to "admin_token_123",
                "X-User-Session" to "user_token_123",
                "X-Webchat-Admin-Session" to "wa_123",
                "X-Webchat-User-Session" to "wu_123",
                "X-Jianqiao-Client" to "android"
            )

            val conn = ApiClient.openGetWithSafeRedirectsForTest(
                "$apiOrigin/api/rooms/r1/attachments/att_1/doc.pdf",
                apiOrigin,
                authHeaders,
                5000,
                5000,
                true
            )
            try {
                assertEquals(200, conn.responseCode)
                assertEquals("application/pdf", conn.contentType)
                assertTrue(conn.getHeaderField("Content-Disposition").orEmpty().contains("filename*=UTF-8''"))
                val baos = ByteArrayOutputStream()
                conn.inputStream.use { inp -> inp.copyTo(baos) }
                assertArrayEquals(fileBytes, baos.toByteArray())
            } finally {
                conn.disconnect()
            }

            // Origin API server MUST have received auth headers
            assertEquals("Bearer user_token_123", apiReceivedHeaders["authorization"])
            assertEquals("webchat_user_session=user_token_123", apiReceivedHeaders["cookie"])
            assertEquals("admin_token_123", apiReceivedHeaders["x-admin-session"])

            // Cross-origin OSS server MUST NOT receive any auth headers
            assertNull(ossReceivedHeaders["authorization"])
            assertNull(ossReceivedHeaders["cookie"])
            assertNull(ossReceivedHeaders["x-admin-session"])
            assertNull(ossReceivedHeaders["x-user-session"])
            assertNull(ossReceivedHeaders["x-webchat-admin-session"])
            assertNull(ossReceivedHeaders["x-webchat-user-session"])
            assertNull(ossReceivedHeaders["x-jianqiao-client"])

            // Redirect loop (>5 hops) fails cleanly
            try {
                val loopConn = ApiClient.openGetWithSafeRedirectsForTest(
                    "$apiOrigin/loop",
                    apiOrigin,
                    authHeaders,
                    5000,
                    5000,
                    true
                )
                loopConn.disconnect()
                fail("Expected redirect loop IOException")
            } catch (e: IOException) {
                assertTrue(e.message.orEmpty().contains("重定向次数过多"))
            }
        } finally {
            ossServer.stop()
            apiServer.stop()
        }
    }

    /**
     * Minimal zero-dependency HTTP/1.1 test server built on java.net.ServerSocket
     * (compatible with Android's android.jar unit test classpath where com.sun.net.httpserver is absent).
     */
    private class TinyHttpServer {
        private val serverSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(false)
        private val handlers = LinkedHashMap<String, (TinyExchange) -> Unit>()
        private var acceptThread: Thread? = null

        val port: Int
            get() = serverSocket.localPort

        fun createContext(path: String, handler: (TinyExchange) -> Unit) {
            synchronized(handlers) {
                handlers[path] = handler
            }
        }

        fun start() {
            if (!running.compareAndSet(false, true)) return
            acceptThread = Thread {
                while (running.get()) {
                    val socket = try {
                        serverSocket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    Thread {
                        handleConnection(socket)
                    }.apply {
                        isDaemon = true
                        start()
                    }
                }
            }.apply {
                isDaemon = true
                start()
            }
        }

        fun stop() {
            running.set(false)
            try {
                serverSocket.close()
            } catch (_: Exception) {
            }
        }

        private fun handleConnection(socket: Socket) {
            socket.use { sock ->
                sock.soTimeout = 10_000
                val inp = BufferedInputStream(sock.getInputStream())
                val requestLine = readAsciiLine(inp) ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) return
                val method = parts[0]
                val rawTarget = parts[1]
                val path = rawTarget.substringBefore('?')

                val headers = LinkedHashMap<String, MutableList<String>>()
                while (true) {
                    val line = readAsciiLine(inp) ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) {
                        val k = line.substring(0, colon).trim().lowercase(Locale.ROOT)
                        val v = line.substring(colon + 1).trim()
                        headers.getOrPut(k) { ArrayList() }.add(v)
                    }
                }

                val te = headers["transfer-encoding"]?.firstOrNull()?.lowercase(Locale.ROOT).orEmpty()
                val cl = headers["content-length"]?.firstOrNull()?.toLongOrNull() ?: 0L
                val bodyBytes = when {
                    te.contains("chunked") -> readChunkedBody(inp)
                    cl > 0L -> readExactBytes(inp, cl.toInt())
                    else -> ByteArray(0)
                }

                val handler = synchronized(handlers) {
                    handlers[path] ?: handlers.entries
                        .filter { path.startsWith(it.key) }
                        .maxByOrNull { it.key.length }
                        ?.value
                }

                val exchange = TinyExchange(method, path, headers, bodyBytes, sock.getOutputStream())
                if (handler != null) {
                    try {
                        handler(exchange)
                    } catch (t: Throwable) {
                        if (!exchange.responded) {
                            exchange.sendResponse(500, (t.message ?: t.toString()).toByteArray(StandardCharsets.UTF_8))
                        }
                    }
                } else {
                    exchange.sendResponse(404, "Not Found".toByteArray(StandardCharsets.UTF_8))
                }
            }
        }

        private fun readAsciiLine(inp: InputStream): String? {
            val buf = ByteArrayOutputStream()
            var prev = -1
            while (true) {
                val b = inp.read()
                if (b == -1) {
                    return if (buf.size() == 0) null else String(buf.toByteArray(), StandardCharsets.ISO_8859_1)
                }
                if (b == '\n'.code) {
                    val bytes = buf.toByteArray()
                    val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                    return String(bytes, 0, len, StandardCharsets.ISO_8859_1)
                }
                buf.write(b)
                prev = b
            }
        }

        private fun readExactBytes(inp: InputStream, count: Int): ByteArray {
            val out = ByteArray(count)
            var offset = 0
            while (offset < count) {
                val n = inp.read(out, offset, count - offset)
                if (n <= 0) break
                offset += n
            }
            return if (offset == count) out else out.copyOf(offset)
        }

        private fun readChunkedBody(inp: InputStream): ByteArray {
            val out = ByteArrayOutputStream()
            while (true) {
                val sizeLine = readAsciiLine(inp)?.trim() ?: break
                val sizeHex = sizeLine.substringBefore(';').trim()
                val chunkSize = sizeHex.toIntOrNull(16) ?: break
                if (chunkSize <= 0) {
                    // consume trailing CRLF/headers
                    while (true) {
                        val trailer = readAsciiLine(inp)
                        if (trailer.isNullOrEmpty()) break
                    }
                    break
                }
                out.write(readExactBytes(inp, chunkSize))
                readAsciiLine(inp) // trailing CRLF after chunk
            }
            return out.toByteArray()
        }
    }

    private class TinyExchange(
        val method: String,
        val path: String,
        val requestHeaders: Map<String, List<String>>,
        val requestBody: ByteArray,
        private val out: java.io.OutputStream
    ) {
        var responded: Boolean = false
            private set

        fun getRequestHeader(name: String): String? {
            return requestHeaders[name.lowercase(Locale.ROOT)]?.firstOrNull()
        }

        fun sendResponse(
            statusCode: Int,
            body: ByteArray,
            headers: Map<String, String> = emptyMap()
        ) {
            if (responded) return
            responded = true
            val reason = when (statusCode) {
                200 -> "OK"
                302 -> "Found"
                401 -> "Unauthorized"
                404 -> "Not Found"
                413 -> "Payload Too Large"
                501 -> "Not Implemented"
                else -> "Status"
            }
            val sb = StringBuilder()
            sb.append("HTTP/1.1 ").append(statusCode).append(' ').append(reason).append("\r\n")
            for ((k, v) in headers) {
                sb.append(k).append(": ").append(v).append("\r\n")
            }
            sb.append("Content-Length: ").append(body.size).append("\r\n")
            sb.append("Connection: close\r\n\r\n")
            out.write(sb.toString().toByteArray(StandardCharsets.ISO_8859_1))
            if (body.isNotEmpty()) {
                out.write(body)
            }
            out.flush()
        }
    }
}
