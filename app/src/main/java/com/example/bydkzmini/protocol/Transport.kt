package com.example.bydkzmini.protocol

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/** Bydkz-Linux/src/byd/transport.js 的 Kotlin 移植：HTTPS 请求 + Cookie + 信封解壳。 */
class Transport(private val cfg: BydConfig) {
    private val cookies = LinkedHashMap<String, String>()

    fun exportCookies(): Map<String, String> = cookies.toMap()

    fun importCookies(list: Map<String, String>) {
        cookies.clear()
        cookies.putAll(list)
    }

    private fun cookieHeader(): String =
        cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

    private fun updateCookies(headers: Map<String, List<String>>) {
        headers.forEach { (key, values) ->
            if (key?.equals("set-cookie", ignoreCase = true) == true) {
                values.forEach { raw ->
                    val first = raw.split(";", limit = 2)[0]
                    val idx = first.indexOf('=')
                    if (idx > 0) cookies[first.substring(0, idx)] = first.substring(idx + 1)
                }
            }
        }
    }

    fun postSecure(endpoint: String, outerPayload: JsonObject): JsonObject {
        val requestPayload = Envelope.encodeOuter(cfg, outerPayload)
        val body = Json.stringify(linkedMapOf<String, Any?>("request" to requestPayload))
        val conn = URL(cfg.baseUrl + endpoint).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = cfg.requestTimeoutMs
        conn.readTimeout = cfg.requestTimeoutMs
        conn.doOutput = true
        conn.setRequestProperty("accept-encoding", "identity")
        conn.setRequestProperty("content-type", "application/json; charset=UTF-8")
        conn.setRequestProperty("user-agent", "okhttp/4.12.0")
        conn.setRequestProperty("version", cfg.cnAppInnerVersion)
        conn.setRequestProperty("platform", "ANDROID")
        conn.setRequestProperty("BrandFlag", "dynasty")
        if (cookies.isNotEmpty()) conn.setRequestProperty("cookie", cookieHeader())
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            updateCookies(conn.headerFields)
            val text = BufferedReader(InputStreamReader(conn.inputStream ?: conn.errorStream, Charsets.UTF_8)).use { reader ->
                reader.readText()
            }
            if (code !in 200..299) throw RuntimeException("HTTP $code $endpoint: ${text.take(200)}")
            val root = Json.parseObject(text)
            val response = root["response"] as? String
                ?: throw RuntimeException("响应缺少 response 字段 ($endpoint): ${text.take(200)}")
            return Envelope.decodeOuter(response)
        } finally {
            conn.disconnect()
        }
    }
}
