package com.example.bydkzmini

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.bydkzmini.protocol.BydApiException
import com.example.bydkzmini.protocol.BydClient
import com.example.bydkzmini.protocol.BydConfig
import com.example.bydkzmini.protocol.BydSession
import com.example.bydkzmini.protocol.Json
import com.example.bydkzmini.protocol.JsonObject
import com.example.bydkzmini.protocol.Mappings
import com.example.bydkzmini.protocol.SessionStore
import com.example.bydkzmini.protocol.StoredSession
import org.json.JSONObject

/** 应用内业务内核：同进程直接调用，不监听端口、不经过 HTTP。 */
object BydEngine {
    private const val SECURE_PREFS = "bydmini_secure"
    private const val STATUS_PREFS = "bydmini_status"
    private val READ_ONLY_IDS = setOf("ssck", "ssck1", "gps", "cxwz", "cxwz1")

    private var appContext: Context? = null
    private var securePrefs: SharedPreferences? = null
    private var client: BydClient? = null
    private var clientCfg: BydConfig? = null
    private var resolvedVin: String = ""
    private var lastCommandAt = 0L
    private var loggedStatusKeys = false

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun ctx(): Context = appContext ?: throw IllegalStateException("BydEngine 未初始化")

    private fun prefs(): SharedPreferences {
        securePrefs?.let { return it }
        val masterKey = MasterKey.Builder(ctx())
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        val created = EncryptedSharedPreferences.create(
            ctx(),
            SECURE_PREFS,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
        securePrefs = created
        return created
    }

    // ---------- 配置 ----------

    fun loadConfig(): BydConfig? {
        val p = prefs()
        val username = p.getString("username", "") ?: ""
        val password = p.getString("password", "") ?: ""
        val pin = p.getString("controlPin", "") ?: ""
        if (username.isEmpty() || password.isEmpty() || pin.isEmpty()) return null
        return BydConfig(
            username = username,
            password = password,
            controlPin = pin,
            vin = p.getString("vin", "") ?: "",
        )
    }

    fun isConfigured(): Boolean = loadConfig() != null

    fun maskedAccount(): String {
        val name = loadConfig()?.username ?: return "未配置"
        return if (name.length >= 7) "${name.take(3)}****${name.takeLast(4)}" else name
    }

    /**
     * 保存配置。账号变了就丢弃旧会话，避免拿上一个人的 token 去打云端（这是之前 240 的诱因之一）。
     * 无论是否变化，都重建客户端并清空 VIN 缓存，确保新 PIN / 新密码立即生效。
     */
    private fun persist(username: String, password: String, pin: String, vin: String) {
        val p = prefs()
        val oldUser = p.getString("username", "") ?: ""
        val changed = oldUser != username.trim()
        p.edit()
            .putString("username", username.trim())
            .putString("password", password)
            .putString("controlPin", pin.trim())
            .putString("vin", vin.trim())
            .apply()
        if (changed) {
            AppLogger.log("APP", "账号已变更（$oldUser → ${username.trim().take(3)}****），清空旧会话")
            store.clear()
        }
        client = null
        clientCfg = null
        resolvedVin = ""
    }

    fun saveConfig(username: String, password: String, pin: String, vin: String = "") {
        persist(username, password, pin, vin)
    }

    /**
     * 设置页的「保存并测试」：保存后立刻跑一次真实登录 + 车辆列表，
     * 成功才把 VIN 落盘并返回 ret=200，失败把云端原文带回去。
     */
    fun testConfig(username: String, password: String, pin: String, vin: String): JsonObject {
        val user = username.trim()
        if (user.isEmpty() || password.isEmpty() || pin.trim().length < 4) {
            return linkedMapOf("ret" to 400, "msg" to "请填写手机号、登录密码和控车 PIN（至少 4 位）")
        }
        persist(user, password, pin, vin)
        val config = loadConfig() ?: return linkedMapOf("ret" to 400, "msg" to "配置写入失败")
        return try {
            val c = buildClient(config)
            val vehicles = c.getVehicles()
            val v = config.vin.ifEmpty { vehicles.firstOrNull()?.get("vin")?.toString() ?: "" }
            if (v.isEmpty()) {
                return linkedMapOf("ret" to 500, "msg" to "登录成功，但账号下没有可用车辆")
            }
            resolvedVin = v
            prefs().edit().putString("vin", v).apply()
            AppLogger.log("APP", "配置验证通过：车辆 ${vehicles.size} 辆，VIN=$v")
            // 顺手读一次车况：能读说明该账号对这台车有权限，240 会在这里暴露出来
            val statusNote = try {
                c.getRealtime(v)
                "车况可读"
            } catch (e: Exception) {
                AppLogger.log("APP", "验证时车况读取失败：${humanize(e)}")
                "车况失败：${humanize(e)}"
            }
            linkedMapOf<String, Any?>(
                "ret" to 200,
                "msg" to "验证通过，共 ${vehicles.size} 辆车（${BydEngine.accountRole()}，$statusNote）",
                "vin" to v,
                "count" to vehicles.size,
            )
        } catch (e: Exception) {
            val msg = humanize(e)
            AppLogger.log("APP", "配置验证失败：$msg")
            linkedMapOf("ret" to 500, "msg" to msg)
        }
    }

    // ---------- 会话存储 ----------

    private val store = object : SessionStore {
        override fun load(): StoredSession? {
            val p = prefs()
            val signToken = p.getString("signToken", null) ?: return null
            val encryToken = p.getString("encryToken", null) ?: return null
            val userId = p.getString("userId", null) ?: return null
            val cookiesRaw = p.getString("cookies", "{}") ?: "{}"
            val cookies = try {
                JSONObject(cookiesRaw).let { obj ->
                    obj.keys().asSequence().associateWith { obj.optString(it) }
                }
            } catch (_: Exception) {
                emptyMap()
            }
            return StoredSession(
                BydSession(
                    userId = userId,
                    superId = p.getString("superId", "") ?: "",
                    signToken = signToken,
                    encryToken = encryToken,
                    loginTime = p.getLong("loginTime", 0L),
                ),
                cookies,
            )
        }

        override fun save(data: StoredSession) {
            prefs().edit()
                .putString("userId", data.session.userId)
                .putString("superId", data.session.superId)
                .putString("signToken", data.session.signToken)
                .putString("encryToken", data.session.encryToken)
                .putLong("loginTime", data.session.loginTime)
                .putString("cookies", JSONObject(data.cookies).toString())
                .apply()
        }

        override fun clear() {
            prefs().edit()
                .remove("userId").remove("superId").remove("signToken")
                .remove("encryToken").remove("loginTime").remove("cookies")
                .apply()
        }
    }

    // ---------- 执行 ----------

    private fun sharedFlagKey(user: String) = "shared_" + user

    /** 账号角色：车主账号 identifierType=0，授权账号必须 1，否则云端 240。学到的结果按账号记住。 */
    fun accountRole(): String {
        val user = loadConfig()?.username ?: return "未配置"
        val p = prefs()
        if (!p.contains(sharedFlagKey(user))) return "未判定"
        return if (p.getBoolean(sharedFlagKey(user), false)) "授权账号" else "车主账号"
    }

    private fun buildClient(config: BydConfig): BydClient {
        val c = BydClient(
            config,
            store,
            log = { AppLogger.log("PROTOCOL", it) },
            sharedAccount = prefs().getBoolean(sharedFlagKey(config.username), false),
            onSharedDetected = { shared ->
                prefs().edit().putBoolean(sharedFlagKey(config.username), shared).apply()
                AppLogger.log(
                    "PROTOCOL",
                    "账号类型判定：${if (shared) "授权账号（identifierType=1）" else "车主账号（identifierType=0）"}",
                )
            },
        )
        client = c
        clientCfg = config
        return c
    }

    private fun obtainClient(config: BydConfig): BydClient {
        client?.let { existing ->
            if (clientCfg == config) return existing
        }
        AppLogger.log("PROTOCOL", "创建客户端并准备会话")
        val c = buildClient(config)
        c.startSession()
        val vehicles = c.getVehicles()
        val vin = config.vin.ifEmpty { vehicles.firstOrNull()?.get("vin")?.toString() ?: "" }
        if (vin.isEmpty()) throw RuntimeException("账号下未查询到车辆")
        resolvedVin = vin
        AppLogger.log("PROTOCOL", "车辆列表 ${vehicles.size} 辆，使用 VIN=$vin")
        vehicles.firstOrNull()?.let { first ->
            AppLogger.log("PROTOCOL", "车辆字段：${first.keys.joinToString(",")}")
        }
        return c
    }

    @Synchronized
    fun execute(id: String): JsonObject {
        val config = loadConfig()
            ?: return linkedMapOf("ret" to 400, "msg" to "请先在「设置」里填写账号、密码和控车 PIN")
        if (id !in READ_ONLY_IDS) {
            val now = System.currentTimeMillis()
            if (now - lastCommandAt < 1200) {
                return linkedMapOf("ret" to 429, "msg" to "操作过快，请 1 秒后再试")
            }
            lastCommandAt = now
        }
        return try {
            val c = obtainClient(config)
            val vin = resolvedVin
            val context = Mappings.Context(
                cfg = config,
                client = c,
                vin = vin,
                getStatus = { c.getRealtime(vin) },
                getGps = { c.getGps(vin) },
                log = { AppLogger.log("DISPATCH", it) },
            )
            AppLogger.log("ENGINE", "下发指令 id=$id vin=$vin")
            val result = Mappings.dispatch(id, context)
            if (id in READ_ONLY_IDS) {
                cacheStatus(result)
                if (!loggedStatusKeys && result["ret"]?.toString() == "200") {
                    loggedStatusKeys = true
                    AppLogger.log("STATUS", "车况字段：${result.keys.joinToString(",")}")
                }
            }
            result
        } catch (e: Exception) {
            val msg = humanize(e)
            AppLogger.log("ENGINE", "指令 $id 失败：$msg")
            linkedMapOf("ret" to 500, "msg" to msg)
        }
    }

    /** 只刷车况，供首页卡片使用。 */
    fun refreshStatus(): JsonObject = execute("ssck")

    fun cachedStatus(): JsonObject? {
        val p = ctx().getSharedPreferences(STATUS_PREFS, Context.MODE_PRIVATE)
        val raw = p.getString("last", null) ?: return null
        return try {
            Json.parseObject(raw)
        } catch (_: Exception) {
            null
        }
    }

    fun cachedStatusTime(): Long =
        ctx().getSharedPreferences(STATUS_PREFS, Context.MODE_PRIVATE).getLong("ts", 0L)

    private fun cacheStatus(result: JsonObject) {
        if (result["ret"]?.toString() != "200") return
        try {
            ctx().getSharedPreferences(STATUS_PREFS, Context.MODE_PRIVATE).edit()
                .putString("last", Json.stringify(result))
                .putLong("ts", System.currentTimeMillis())
                .apply()
        } catch (_: Exception) {
        }
    }

    fun resetSession() {
        client = null
        clientCfg = null
        resolvedVin = ""
        store.clear()
        AppLogger.log("APP", "本地会话已清除")
    }

    /** 把云端原始错误翻译成人能看懂的话。 */
    private fun humanize(e: Exception): String {
        if (e is BydApiException) {
            return when (e.code) {
                "240" ->
                    "云端拒绝（code=240）：已按「${accountRole()}」标识请求，账号对这台车仍无远程控制权限。" +
                        "请在官方 APP 里确认该账号的车辆授权包含「远程控制 / 控车密码」，或改用车主账号登录。"
                "242" ->
                    "云端拒绝（code=242，无权限）：这条指令当前账号没有权限。远程开窗/溜缝多数车型只对车主账号开放，" +
                        "授权账号通常只能关窗；请换车主账号，或在官方 APP 里确认该车是否支持远程开窗。"
                "2" -> "云端繁忙（code=2），已自动重试仍失败，稍后再试。"
                "283" -> "车辆需处于熄火状态才能远程关窗（code=283）。"
                "22", "224", "226" -> "登录状态已失效（code=${e.code}），已尝试重新登录，请再试一次。"
                else -> e.message ?: "云端返回 code=${e.code}"
            }
        }
        return e.message ?: e.toString()
    }
}
