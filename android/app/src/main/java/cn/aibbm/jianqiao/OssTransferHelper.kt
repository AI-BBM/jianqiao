package cn.aibbm.jianqiao

import org.json.JSONObject
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Pure JVM-testable helper for OSS presigned direct upload & hardened 302 redirect download.
 * Zero android.* dependencies for deterministic JUnit coverage.
 */
object OssTransferHelper {

    const val BYTES_PER_MB: Long = 1024L * 1024L
    const val DEFAULT_MAX_UPLOAD_MB: Int = 200
    const val DEFAULT_MAX_UPLOAD_BYTES: Long = DEFAULT_MAX_UPLOAD_MB * BYTES_PER_MB

    const val MAX_REDIRECTS: Int = 5
    const val PRESIGN_CONNECT_TIMEOUT_MS: Int = 10_000
    const val PRESIGN_READ_TIMEOUT_MS: Int = 20_000
    const val UPLOAD_CONNECT_TIMEOUT_MS: Int = 15_000
    const val UPLOAD_READ_TIMEOUT_MS: Int = 10 * 60 * 1000
    const val COMMIT_CONNECT_TIMEOUT_MS: Int = 12_000
    const val COMMIT_READ_TIMEOUT_MS: Int = 30_000

    private val SENSITIVE_AUTH_HEADERS: Set<String> = setOf(
        "authorization",
        "proxy-authorization",
        "cookie",
        "set-cookie",
        "x-admin-session",
        "x-user-session",
        "x-webchat-admin-session",
        "x-webchat-user-session",
        "x-jianqiao-client"
    )

    enum class PresignDecision {
        DIRECT_UPLOAD,
        FALLBACK_MULTIPART,
        AUTH_EXPIRED,
        ERROR
    }

    data class PresignResult(
        val decision: PresignDecision,
        val uploadId: String = "",
        val uploadUrl: String = "",
        val method: String = "PUT",
        val headers: Map<String, String> = emptyMap(),
        val errorMessage: String = ""
    )

    data class RedirectDecision(
        val allowed: Boolean,
        val targetUrl: String = "",
        val stripAuth: Boolean = true,
        val reason: String = ""
    )

    @JvmStatic
    fun sanitizeFileName(fileName: String?): String {
        val raw = fileName?.trim().orEmpty()
        if (raw.isEmpty()) return "attachment.bin"
        return raw.replace("\"", "_")
    }

    @JvmStatic
    fun normalizeContentType(mimeType: String?): String {
        val raw = mimeType?.trim().orEmpty()
        if (raw.isEmpty() || raw == "*/*") {
            return "application/octet-stream"
        }
        return raw
    }

    @JvmStatic
    fun encodePathSegment(segment: String?): String {
        val raw = segment ?: ""
        return try {
            URLEncoder.encode(raw, StandardCharsets.UTF_8.name()).replace("+", "%20")
        } catch (_: Exception) {
            raw
        }
    }

    @JvmStatic
    fun formatFileSizeMb(bytes: Long): String {
        if (bytes <= 0L) return "0.0"
        val mb = bytes.toDouble() / BYTES_PER_MB.toDouble()
        return if (mb < 0.1) {
            String.format(Locale.US, "%.2f", mb)
        } else {
            String.format(Locale.US, "%.1f", mb)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun formatTooLargeErrorMessage(
        fileSizeBytes: Long,
        serverError: String? = null,
        maxUploadBytes: Long = DEFAULT_MAX_UPLOAD_BYTES
    ): String {
        val cleanServer = serverError?.trim().orEmpty()
        if (cleanServer.isNotEmpty() && isMeaningfulLocalizedError(cleanServer)) {
            return cleanServer
        }
        val effectiveLimit = if (maxUploadBytes > 0L) maxUploadBytes else DEFAULT_MAX_UPLOAD_BYTES
        val maxMbNum = effectiveLimit.toDouble() / BYTES_PER_MB.toDouble()
        val maxMbLabel = if (effectiveLimit % BYTES_PER_MB == 0L) {
            (effectiveLimit / BYTES_PER_MB).toString()
        } else {
            String.format(Locale.US, "%.1f", maxMbNum)
        }
        return if (fileSizeBytes > 0L) {
            val fileMb = formatFileSizeMb(fileSizeBytes)
            "单文件最大支持 $maxMbLabel MB，当前文件（$fileMb MB）超出限制，请压缩或拆分后重试"
        } else {
            "单文件最大支持 $maxMbLabel MB，当前文件超出限制，请压缩或拆分后重试"
        }
    }

    @JvmStatic
    fun buildPresignRequestJson(fileName: String?, mimeType: String?, sizeBytes: Long): String {
        val obj = JSONObject()
        obj.put("file_name", sanitizeFileName(fileName))
        obj.put("content_type", normalizeContentType(mimeType))
        obj.put("size_bytes", sizeBytes.coerceAtLeast(0L))
        return obj.toString()
    }

    @JvmStatic
    fun buildCommitMessageRequestJson(uploadId: String, asStaff: Boolean, visibility: String?): String {
        val obj = JSONObject()
        obj.put("content", "")
        obj.put("as_staff", asStaff)
        obj.put("upload_id", uploadId.trim())
        if (asStaff && visibility != null && Models.ChatMessage.VISIBILITY_ADMIN_ONLY.equals(visibility.trim(), ignoreCase = true)) {
            obj.put("visibility", Models.ChatMessage.VISIBILITY_ADMIN_ONLY)
        }
        return obj.toString()
    }

    @JvmStatic
    @JvmOverloads
    fun isSafePresignedUploadUrl(rawUrl: String?, allowLoopbackHttpForTest: Boolean = false): Boolean {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        if (!uri.rawUserInfo.isNullOrEmpty()) return false

        val rawHost = uri.host?.trim().orEmpty()
        if (rawHost.isEmpty()) return false
        val host = rawHost.trimEnd('.').lowercase(Locale.ROOT)
        if (host.isEmpty()) return false

        if (allowLoopbackHttpForTest && scheme == "http" && isLoopbackHost(host)) {
            return true
        }
        if (scheme != "https") return false

        return isSafePublicHost(host)
    }

    @JvmStatic
    @JvmOverloads
    fun parsePresignResponse(
        httpCode: Int,
        responseBody: String?,
        fileSizeBytes: Long,
        allowLoopbackHttpForTest: Boolean = false,
        maxUploadBytes: Long = DEFAULT_MAX_UPLOAD_BYTES
    ): PresignResult {
        if (httpCode == 401) {
            return PresignResult(
                decision = PresignDecision.AUTH_EXPIRED,
                errorMessage = extractJsonError(responseBody, "登录状态已过期，请重新登录")
            )
        }
        if (httpCode == 404 || httpCode == 501) {
            return PresignResult(decision = PresignDecision.FALLBACK_MULTIPART)
        }
        if (httpCode == 413) {
            val serverErr = extractJsonError(responseBody, "")
            return PresignResult(
                decision = PresignDecision.ERROR,
                errorMessage = formatTooLargeErrorMessage(fileSizeBytes, serverErr, maxUploadBytes)
            )
        }
        if (httpCode < 200 || httpCode >= 300) {
            val fallback = if (httpCode > 0) "申请上传地址失败 (HTTP $httpCode)" else "申请上传地址失败，请检查网络后重试"
            return PresignResult(
                decision = PresignDecision.ERROR,
                errorMessage = extractJsonError(responseBody, fallback)
            )
        }

        val obj = try {
            JSONObject(responseBody ?: "")
        } catch (_: Exception) {
            return PresignResult(
                decision = PresignDecision.ERROR,
                errorMessage = "直传地址响应解析失败，请稍后重试"
            )
        }

        val uploadId = obj.optString("upload_id", "").trim()
        val uploadUrl = obj.optString("upload_url", "").trim()
        val method = obj.optString("method", "").trim().ifEmpty { "PUT" }.uppercase(Locale.ROOT)

        if (uploadId.isEmpty()) {
            return PresignResult(
                decision = PresignDecision.ERROR,
                errorMessage = "直传地址响应缺少 upload_id，请稍后重试"
            )
        }
        if (method != "PUT") {
            return PresignResult(
                decision = PresignDecision.ERROR,
                errorMessage = "不支持的直传方法：$method"
            )
        }
        if (!isSafePresignedUploadUrl(uploadUrl, allowLoopbackHttpForTest)) {
            return PresignResult(
                decision = PresignDecision.ERROR,
                errorMessage = "直传地址安全校验失败，请稍后重试"
            )
        }

        val headers = LinkedHashMap<String, String>()
        val headersObj = obj.optJSONObject("headers")
        if (headersObj != null) {
            val keys = headersObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()?.trim().orEmpty()
                if (k.isEmpty()) continue
                val v = headersObj.opt(k)
                if (v != null && v != JSONObject.NULL) {
                    headers[k] = v.toString()
                }
            }
        }

        return PresignResult(
            decision = PresignDecision.DIRECT_UPLOAD,
            uploadId = uploadId,
            uploadUrl = uploadUrl,
            method = method,
            headers = headers
        )
    }

    @JvmStatic
    fun isSensitiveAuthHeader(headerName: String?): Boolean {
        val lower = headerName?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (lower.isEmpty()) return false
        if (SENSITIVE_AUTH_HEADERS.contains(lower)) return true
        if (lower.startsWith("x-webchat-")) return true
        return false
    }

    @JvmStatic
    fun sanitizePresignedPutHeaders(
        rawHeaders: Map<String, String>?,
        fallbackContentType: String?
    ): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        var hasContentType = false
        if (rawHeaders != null) {
            for ((kRaw, vRaw) in rawHeaders) {
                val k = kRaw.trim()
                if (k.isEmpty() || k.contains('\r') || k.contains('\n')) continue
                if (isSensitiveAuthHeader(k)) continue
                val v = vRaw.trim()
                if (v.contains('\r') || v.contains('\n')) continue
                if (k.equals("Content-Type", ignoreCase = true)) {
                    hasContentType = true
                }
                out[k] = v
            }
        }
        if (!hasContentType) {
            out["Content-Type"] = normalizeContentType(fallbackContentType)
        }
        return out
    }

    @JvmStatic
    fun isRedirectStatus(httpCode: Int): Boolean {
        return httpCode == 301 || httpCode == 302 || httpCode == 303 || httpCode == 307 || httpCode == 308
    }

    @JvmStatic
    fun isSameOrigin(urlA: String?, urlB: String?): Boolean {
        val a = parseOrigin(urlA) ?: return false
        val b = parseOrigin(urlB) ?: return false
        return a == b
    }

    @JvmStatic
    fun filterHeadersForTarget(
        headers: Map<String, String>?,
        originUrl: String?,
        targetUrl: String?
    ): Map<String, String> {
        if (headers.isNullOrEmpty()) return emptyMap()
        val sameOrigin = isSameOrigin(originUrl, targetUrl)
        val out = LinkedHashMap<String, String>()
        for ((k, v) in headers) {
            if (k.isBlank()) continue
            if (!sameOrigin && isSensitiveAuthHeader(k)) continue
            out[k] = v
        }
        return out
    }

    @JvmStatic
    @JvmOverloads
    fun resolveRedirectTarget(
        currentUrl: String?,
        locationHeader: String?,
        initialUrl: String?,
        trustedOriginBase: String?,
        allowLoopbackHttpForTest: Boolean = false
    ): RedirectDecision {
        val cur = currentUrl?.trim().orEmpty()
        val loc = locationHeader?.trim().orEmpty()
        if (cur.isEmpty() || loc.isEmpty()) {
            return RedirectDecision(allowed = false, reason = "重定向地址为空")
        }

        val resolved = try {
            URL(URL(cur), loc).toString()
        } catch (_: Exception) {
            return RedirectDecision(allowed = false, reason = "重定向地址格式无效")
        }

        val targetUri = try {
            URI(resolved)
        } catch (_: Exception) {
            return RedirectDecision(allowed = false, reason = "重定向地址解析失败")
        }

        val targetScheme = targetUri.scheme?.lowercase(Locale.ROOT).orEmpty()
        if (targetScheme != "https" && targetScheme != "http") {
            return RedirectDecision(allowed = false, reason = "不支持的重定向协议：$targetScheme")
        }
        if (!targetUri.rawUserInfo.isNullOrEmpty()) {
            return RedirectDecision(allowed = false, reason = "重定向地址不允许包含认证信息")
        }

        val curOrigin = parseOrigin(cur)
        val initOrigin = parseOrigin(initialUrl)
        val targetOrigin = parseOrigin(resolved)
            ?: return RedirectDecision(allowed = false, reason = "重定向目标主机无效")

        val wasHttps = (curOrigin?.scheme == "https") || (initOrigin?.scheme == "https")
        if (wasHttps && targetScheme != "https") {
            if (!(allowLoopbackHttpForTest && isLoopbackHost(targetOrigin.host))) {
                return RedirectDecision(allowed = false, reason = "安全拦截：禁止从 HTTPS 降级重定向至 HTTP")
            }
        }

        val sameAsTrusted = (!trustedOriginBase.isNullOrBlank() && isSameOrigin(resolved, trustedOriginBase))
        val sameAsInitial = (!initialUrl.isNullOrBlank() && isSameOrigin(resolved, initialUrl))
        val retainAuth = sameAsTrusted || sameAsInitial

        if (retainAuth) {
            return RedirectDecision(
                allowed = true,
                targetUrl = resolved,
                stripAuth = false
            )
        }

        // Cross-origin redirect (e.g., 302 to Aliyun OSS presigned URL):
        // Enforce strict HTTPS/public-host SSRF check (with loopback HTTP override only for unit tests)
        if (!isSafePresignedUploadUrl(resolved, allowLoopbackHttpForTest)) {
            return RedirectDecision(
                allowed = false,
                reason = "跨站重定向目标地址安全校验失败"
            )
        }

        return RedirectDecision(
            allowed = true,
            targetUrl = resolved,
            stripAuth = true
        )
    }

    private data class Origin(val scheme: String, val host: String, val port: Int)

    private fun parseOrigin(rawUrl: String?): Origin? {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return null
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.trim()?.trimEnd('.')?.lowercase(Locale.ROOT).orEmpty()
        if (host.isEmpty()) return null
        val port = when {
            uri.port > 0 -> uri.port
            scheme == "https" -> 443
            else -> 80
        }
        return Origin(scheme, host, port)
    }

    private fun isMeaningfulLocalizedError(msg: String): Boolean {
        for (ch in msg) {
            if (ch.code > 127) return true
        }
        return false
    }

    private fun extractJsonError(body: String?, fallback: String): String {
        val trimmed = body?.trim().orEmpty()
        if (trimmed.isNotEmpty()) {
            try {
                val obj = JSONObject(trimmed)
                val err = obj.optString("error", obj.optString("message", "")).trim()
                if (err.isNotEmpty()) return err
            } catch (_: Exception) {
            }
        }
        return fallback
    }

    private fun isLoopbackHost(host: String): Boolean {
        val clean = stripIpv6Brackets(host).lowercase(Locale.ROOT)
        return clean == "127.0.0.1" || clean == "localhost" || clean == "::1"
    }

    private fun stripIpv6Brackets(host: String): String {
        return if (host.startsWith("[") && host.endsWith("]") && host.length >= 2) {
            host.substring(1, host.length - 1)
        } else {
            host
        }
    }

    private fun isSafePublicHost(host: String): Boolean {
        if (host.isEmpty()) return false
        if (host == "localhost" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.endsWith(".internal") ||
            host.endsWith(".home.arpa")
        ) {
            return false
        }

        // IPv6 literal in URI.host is wrapped in [...] or contains ':'
        if (host.startsWith("[") || host.contains(':')) {
            val bare = stripIpv6Brackets(host)
            val bytes = parseIpv6Address(bare) ?: return false
            return isPublicIpv6(bytes)
        }

        // Check if host looks like an IPv4 literal (including obfuscated single-int, hex, octal, shorthand forms)
        val parts = host.split('.')
        if (parts.all { isNumericIpPart(it) }) {
            // Only standard 4-octet decimal IPv4 without leading zeros is permitted as an IPv4 literal
            if (parts.size != 4) return false
            val octets = IntArray(4)
            for (i in 0 until 4) {
                val p = parts[i]
                if (p.isEmpty() || p.length > 3) return false
                if (p.length > 1 && p.startsWith("0")) return false
                if (!p.all { it in '0'..'9' }) return false
                val v = p.toIntOrNull() ?: return false
                if (v < 0 || v > 255) return false
                octets[i] = v
            }
            return isPublicIpv4(octets[0], octets[1], octets[2], octets[3])
        }

        // Reject single-label hostnames (no dot) — not public internet domains
        if (!host.contains('.')) return false

        // Basic RFC hostname character check
        for (label in parts) {
            if (label.isEmpty() || label.startsWith('-') || label.endsWith('-')) return false
            for (c in label) {
                val ok = (c in 'a'..'z') || (c in '0'..'9') || c == '-'
                if (!ok) return false
            }
        }
        return true
    }

    private fun isNumericIpPart(part: String): Boolean {
        if (part.isEmpty()) return false
        if (part.startsWith("0x") && part.length > 2) {
            return part.substring(2).all { it in '0'..'9' || it in 'a'..'f' }
        }
        return part.all { it in '0'..'9' }
    }

    private fun isPublicIpv4(a: Int, b: Int, c: Int, d: Int): Boolean {
        if (a == 0) return false                                // 0.0.0.0/8
        if (a == 10) return false                               // 10.0.0.0/8 private
        if (a == 100 && b in 64..127) return false              // 100.64.0.0/10 CGNAT
        if (a == 127) return false                              // 127.0.0.0/8 loopback
        if (a == 169 && b == 254) return false                  // 169.254.0.0/16 link-local / metadata
        if (a == 172 && b in 16..31) return false               // 172.16.0.0/12 private
        if (a == 192 && b == 0 && c == 0) return false          // 192.0.0.0/24 IETF protocol
        if (a == 192 && b == 0 && c == 2) return false          // 192.0.2.0/24 TEST-NET-1
        if (a == 192 && b == 168) return false                  // 192.168.0.0/16 private
        if (a == 198 && (b == 18 || b == 19)) return false      // 198.18.0.0/15 benchmark
        if (a == 198 && b == 51 && c == 100) return false       // 198.51.100.0/24 TEST-NET-2
        if (a == 203 && b == 0 && c == 113) return false        // 203.0.113.0/24 TEST-NET-3
        if (a >= 224) return false                              // 224.0.0.0/4 multicast & 240.0.0.0/4 reserved
        return d in 0..255
    }

    private fun isPublicIpv6(bytes: ByteArray): Boolean {
        if (bytes.size != 16) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF

        // All zeros (::) or loopback (::1)
        var allZeroPrefix = true
        for (i in 0 until 15) {
            if (bytes[i].toInt() != 0) {
                allZeroPrefix = false
                break
            }
        }
        if (allZeroPrefix && ((bytes[15].toInt() and 0xFF) == 0 || (bytes[15].toInt() and 0xFF) == 1)) {
            return false
        }

        // IPv4-mapped ::ffff:a.b.c.d
        var isV4Mapped = true
        for (i in 0 until 10) {
            if (bytes[i].toInt() != 0) {
                isV4Mapped = false
                break
            }
        }
        if (isV4Mapped && (bytes[10].toInt() and 0xFF) == 0xFF && (bytes[11].toInt() and 0xFF) == 0xFF) {
            return isPublicIpv4(
                bytes[12].toInt() and 0xFF,
                bytes[13].toInt() and 0xFF,
                bytes[14].toInt() and 0xFF,
                bytes[15].toInt() and 0xFF
            )
        }

        // Unique local fc00::/7 (fc00..fdff)
        if ((b0 and 0xFE) == 0xFC) return false
        // Link-local fe80::/10 (fe80..febf)
        if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return false
        // Site-local deprecated fec0::/10
        if (b0 == 0xFE && (b1 and 0xC0) == 0xC0) return false
        // Multicast ff00::/8
        if (b0 == 0xFF) return false
        // Documentation 2001:db8::/32
        if (b0 == 0x20 && b1 == 0x01 && (bytes[2].toInt() and 0xFF) == 0x0D && (bytes[3].toInt() and 0xFF) == 0xB8) {
            return false
        }
        return true
    }

    private fun parseIpv6Address(raw: String): ByteArray? {
        val zoneIdx = raw.indexOf('%')
        val addr = if (zoneIdx >= 0) raw.substring(0, zoneIdx) else raw
        if (addr.isEmpty()) return null

        val doubleColonIdx = addr.indexOf("::")
        if (doubleColonIdx >= 0 && addr.indexOf("::", doubleColonIdx + 2) >= 0) {
            return null
        }

        val leftPart: String
        val rightPart: String
        if (doubleColonIdx >= 0) {
            leftPart = addr.substring(0, doubleColonIdx)
            rightPart = addr.substring(doubleColonIdx + 2)
        } else {
            leftPart = addr
            rightPart = ""
        }

        val leftGroups = parseIpv6Half(leftPart) ?: return null
        val rightGroups = parseIpv6Half(rightPart) ?: return null

        val totalGroups = leftGroups.size + rightGroups.size
        if (doubleColonIdx >= 0) {
            if (totalGroups > 8) return null
        } else {
            if (totalGroups != 8) return null
        }

        val full = IntArray(8)
        for (i in leftGroups.indices) {
            full[i] = leftGroups[i]
        }
        val rightStart = 8 - rightGroups.size
        for (i in rightGroups.indices) {
            full[rightStart + i] = rightGroups[i]
        }

        val out = ByteArray(16)
        for (i in 0 until 8) {
            out[i * 2] = ((full[i] ushr 8) and 0xFF).toByte()
            out[i * 2 + 1] = (full[i] and 0xFF).toByte()
        }
        return out
    }

    private fun parseIpv6Half(part: String): List<Int>? {
        if (part.isEmpty()) return emptyList()
        val tokens = part.split(':')
        val groups = ArrayList<Int>(tokens.size + 1)
        for (i in tokens.indices) {
            val tok = tokens[i]
            if (tok.isEmpty()) return null
            if (tok.contains('.')) {
                // Embedded IPv4 must be the last token
                if (i != tokens.lastIndex) return null
                val v4 = tok.split('.')
                if (v4.size != 4) return null
                val oct = IntArray(4)
                for (j in 0 until 4) {
                    val p = v4[j]
                    if (p.isEmpty() || p.length > 3 || (p.length > 1 && p.startsWith("0"))) return null
                    val n = p.toIntOrNull() ?: return null
                    if (n < 0 || n > 255) return null
                    oct[j] = n
                }
                groups.add((oct[0] shl 8) or oct[1])
                groups.add((oct[2] shl 8) or oct[3])
            } else {
                if (tok.length > 4) return null
                val n = tok.toIntOrNull(16) ?: return null
                if (n < 0 || n > 0xFFFF) return null
                groups.add(n)
            }
        }
        return groups
    }
}
