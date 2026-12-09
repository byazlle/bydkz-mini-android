package com.example.bydkzmini

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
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
    private var appContext: Context? = null
    private var client: BydClient? = null
    private var cfg: BydConfig? = null
    private var vin: String = ""

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun prefs(): SharedPreferences {
        val ctx = appContext ?: throw IllegalStateException("BydEngine 未初始化")
        val masterKey = MasterKey.Builder(ctx)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            ctx,
            "bydmini_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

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

    fun saveConfig(username: String, password: String, pin: String, vin: String = "") {
        prefs().edit()
            .putString("username", username.trim())
            .putString("password", password)
            .putString("controlPin", pin.trim())
            .putString("vin", vin.trim())
            .apply()
        client = null
    }

    private val store = object : SessionStore {
        override fun load(): StoredSession? {
            val p = prefs()
            val signToken = p.getString("signToken", null) ?: return null
            val encryToken = p.getString("encryToken", null) ?: return null
            val userId = p.getString("userId", null) ?: return null
            val cookiesRaw = p.getString("cookies", "{}") ?: "{}"
            val cookies = JSONObject(cookiesRaw).let { obj ->
                obj.keys().asSequence().associate { it to obj.getString(it) }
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

    private var lastCommandAt = 0L

    @Synchronized
    fun execute(id: String): JsonObject {
        val now = System.currentTimeMillis()
        if (now - lastCommandAt < 1200) {
            return linkedMapOf("ret" to 429, "msg" to "操作过快，请 1 秒后再试")
        }
        lastCommandAt = now
        val config = cfg ?: loadConfig() ?: return linkedMapOf("ret" to 500, "msg" to "请先在设置里填写账号、密码和控车 PIN")
        if (client == null) {
            cfg = config
            client = BydClient(config, store) { AppLogger.log("PROTOCOL", it) }
            client!!.startSession()
            val vehicles = client!!.getVehicles()
            vin = config.vin.ifEmpty { vehicles.firstOrNull()?.get("vin")?.toString() ?: "" }
            if (vin.isEmpty()) throw IllegalStateException("账号下未查询到车辆")
        }
        val ctx = Mappings.Context(
            cfg = config,
            client = client!!,
            vin = vin,
            getStatus = { client!!.getRealtime(vin) },
            getGps = { client!!.getGps(vin) },
            log = { AppLogger.log("DISPATCH", it) },
        )
        AppLogger.log("ENGINE", "下发指令 id=$id vin=$vin")
        return Mappings.dispatch(id, ctx)
    }

    fun resetSession() {
        client = null
        store.clear()
    }
}
