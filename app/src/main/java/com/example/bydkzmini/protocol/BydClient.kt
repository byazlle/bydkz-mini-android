package com.example.bydkzmini.protocol

class BydApiException(val code: String, message: String, val endpoint: String) :
    RuntimeException("[$endpoint] code=$code $message")

data class StoredSession(val session: BydSession, val cookies: Map<String, String>)

interface SessionStore {
    fun load(): StoredSession?
    fun save(data: StoredSession)
    fun clear()
}

/** Bydkz-Linux/src/byd/client.js 的 Kotlin 移植。所有方法为阻塞调用，由调用方放到后台线程。 */
class BydClient(
    private val cfg: BydConfig,
    private val store: SessionStore,
    private val log: (String) -> Unit = {},
) {
    private val transport = Transport(cfg)
    private var session: BydSession? = null

    fun startSession() {
        val stored = store.load()
        if (stored != null) {
            session = stored.session
            transport.importCookies(stored.cookies)
            log("已载入本地会话，未重新登录")
        } else {
            login()
        }
    }

    fun login() {
        val now = System.currentTimeMillis()
        val outer = Envelope.buildLoginOuter(cfg, now)
        val resp = transport.postSecure("/app/auth/login", outer)
        val code = Json.str(resp["code"])
        if (code != "0") throw BydApiException(code, Json.str(resp["message"]), "/app/auth/login")
        val loginKey = Crypto.pwdLoginKey(cfg.password)
        val inner = Json.parseObject(Crypto.aesDecryptUtf8(Json.str(resp["respondData"]), loginKey))
        val token = inner["token"] as? Map<*, *> ?: emptyMap<String, Any?>()
        val signToken = Json.str(token["signToken"])
        val encryToken = Json.str(token["encryToken"] ?: token["encryptToken"])
        val superId = Json.str(token["superId"])
        var userId = ""
        val map = token["superBindRelationDtoMap"] as? Map<*, *>
        val rel = map?.get(cfg.targetBrand) as? Map<*, *>
        if (rel != null) userId = Json.str(rel["userId"])
        if (userId.isEmpty()) userId = superId.ifEmpty { Json.str(token["userId"]) }
        if (userId.isEmpty() || signToken.isEmpty() || encryToken.isEmpty()) {
            throw RuntimeException("登录响应缺少 token 字段")
        }
        session = BydSession(userId, superId, signToken, encryToken, now)
        store.save(StoredSession(session!!, transport.exportCookies()))
        log("登录成功 userId=${mask(userId)} superId=${if (superId.isEmpty()) "无" else mask(superId)}（注意：会踢手机官方 APP）")
    }

    private fun mask(v: String): String =
        if (v.length <= 4) "****" else "${v.take(2)}****${v.takeLast(2)}"

    private fun ensureSession() {
        if (session == null) login()
    }

    private fun isSessionExpired(err: Exception): Boolean {
        if (err !is BydApiException) return false
        if (setOf("22", "224", "226", "401", "403").contains(err.code)) return true
        return Regex("登陆失效|登录失效|未登录|会话.*过期|token.*失效|重新登录|please\\s*login", RegexOption.IGNORE_CASE)
            .containsMatchIn(err.message ?: "")
    }

    private fun <T> withSession(fn: () -> T): T {
        ensureSession()
        return try {
            fn()
        } catch (e: Exception) {
            if (isSessionExpired(e)) {
                log("会话失效，重新登录一次")
                login()
                fn()
            } else throw e
        }
    }

    private fun checkCode(resp: JsonObject, endpoint: String): JsonObject {
        val code = Json.str(resp["code"])
        if (code != "0") throw BydApiException(code, Json.str(resp["message"]), endpoint)
        return resp
    }

    fun getVehicles(): List<JsonObject> = withSession {
        val now = System.currentTimeMillis()
        val env = Envelope.buildList(cfg, session!!, now)
        val resp = checkCode(transport.postSecure("/app/auth/getAllListByUserId", env.outer), "/app/auth/getAllListByUserId")
        val data = Json.parseObject(Crypto.aesDecryptUtf8(Json.str(resp["respondData"]), env.contentKey))
        val list = when (val v = data["diLinkAutoInfoList"]) {
            is List<*> -> v.filterIsInstance<Map<*, *>>().map { it as JsonObject }
            else -> listOf(data)
        }
        list.filter { it["vin"] != null }
    }

    fun getRealtime(vin: String): JsonObject = withSession {
        var resp = checkCode(
            transport.postSecure(
                "/vehicleInfo/vehicle/vehicleRealTimeRequest",
                Envelope.buildRealtime(cfg, session!!, vin, null, System.currentTimeMillis()).outer,
            ),
            "/vehicleInfo/vehicle/vehicleRealTimeRequest",
        )
        var env = Envelope.buildRealtime(cfg, session!!, vin, null, System.currentTimeMillis())
        var info = Json.parseObject(Crypto.aesDecryptUtf8(Json.str(resp["respondData"]), env.contentKey))
        var serial = info["requestSerial"]?.toString()
        repeat(10) {
            if (ready(info)) return@withSession info
            Thread.sleep(1500)
            env = Envelope.buildRealtime(cfg, session!!, vin, serial, System.currentTimeMillis())
            resp = checkCode(
                transport.postSecure("/vehicleInfo/vehicle/vehicleRealTimeResult", env.outer),
                "/vehicleInfo/vehicle/vehicleRealTimeResult",
            )
            info = Json.parseObject(Crypto.aesDecryptUtf8(Json.str(resp["respondData"]), env.contentKey))
            if (info["requestSerial"] != null) serial = info["requestSerial"].toString()
        }
        info
    }

    private fun ready(info: JsonObject): Boolean {
        if (Json.num(info["onlineState"]) == 2.0) return false
        val tires = listOf("leftFrontTirepressure", "rightFrontTirepressure", "leftRearTirepressure", "rightRearTirepressure")
        if (tires.any { Json.num(info[it]) > 0 }) return true
        return Json.num(info["time"]) > 0 || Json.num(info["enduranceMileage"]) > 0
    }

    fun getGps(vin: String): JsonObject = withSession {
        val env = Envelope.buildGps(cfg, session!!, vin, System.currentTimeMillis())
        val resp = checkCode(transport.postSecure("/vehicleInfo/gps/locationRequestService", env.outer), "/vehicleInfo/gps/locationRequestService")
        Json.parseObject(Crypto.aesDecryptUtf8(Json.str(resp["respondData"]), env.contentKey))
    }

    fun sendCommand(
        vin: String,
        commandType: String,
        controlParamsMap: String? = null,
        autoType: String? = null,
    ): JsonObject {
        ensureSession()
        var lastError: Exception? = null
        repeat(2) { attempt ->
            try {
                val env = Envelope.buildControl(
                    cfg, session!!, vin, commandType, Crypto.md5Hex(cfg.controlPin),
                    controlParamsMap, autoType, System.currentTimeMillis(),
                )
                val resp = checkCode(
                    transport.postSecure("/control/rc/remoteControl", env.outer),
                    "/control/rc/remoteControl",
                )
                return@sendCommand try {
                    Json.parseObject(Crypto.aesDecryptUtf8(Json.str(resp["respondData"]), env.contentKey))
                } catch (_: Exception) {
                    JsonObject()
                }
            } catch (e: Exception) {
                if (e is BydApiException && e.code == "2" && attempt == 0) {
                    lastError = e
                    Thread.sleep(800)
                } else {
                    throw e
                }
            }
        }
        throw lastError ?: RuntimeException("指令下发失败")
    }
}
