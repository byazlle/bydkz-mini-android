package com.example.bydkzmini.protocol

/** Bydkz-Linux/src/byd/envelope.js 的 Kotlin 移植。 */
object Envelope {
    data class TokenEnvelope(val outer: JsonObject, val contentKey: String)

    private fun buildInnerCN(cfg: BydConfig, nowMs: Long, extra: JsonObject?): JsonObject {
        val inner = linkedMapOf<String, Any?>(
            "deviceName" to "${cfg.mobileBrand}${cfg.mobileModel}",
            "deviceType" to cfg.deviceType,
            "imeiMD5" to cfg.imeiMD5,
            "mobileBrand" to cfg.mobileBrand,
            "mobileModel" to cfg.mobileModel,
            "networkOperator" to cfg.networkOperator,
            "networkType" to cfg.networkType,
            "osType" to "Android",
            "osVersion" to cfg.osVersion,
            "random" to Crypto.randomHex16(),
            "softType" to cfg.softType,
            "timeStamp" to nowMs.toString(),
            "version" to cfg.cnAppInnerVersion,
        )
        if (extra != null) inner.putAll(extra)
        return inner
    }

    private fun addCnDeviceFields(cfg: BydConfig, payload: JsonObject) {
        payload["ostype"] = cfg.ostype
        payload["imei"] = cfg.imei
        payload["mac"] = cfg.mac
        payload["model"] = cfg.model
        payload["sdk"] = cfg.sdk
        payload["serviceTime"] = System.currentTimeMillis().toString()
        payload["mod"] = cfg.mod
        payload["checkcode"] = Crypto.sha256Hex(Json.stringify(payload))
    }

    fun encodeOuter(cfg: BydConfig, payload: JsonObject): String {
        addCnDeviceFields(cfg, payload)
        return Wbsk.encryptEnvelope(Json.stringify(payload))
    }

    fun decodeOuter(raw: String): JsonObject = Json.parseObject(Wbsk.decryptEnvelope(raw.trim()))

    fun buildLoginOuter(cfg: BydConfig, nowMs: Long): JsonObject {
        val loginKey = Crypto.pwdLoginKey(cfg.password)
        val inner = linkedMapOf<String, Any?>(
            "appInnerVersion" to cfg.cnAppInnerVersion,
            "appVersion" to cfg.cnAppVersion,
            "deviceType" to cfg.deviceType,
            "devicename" to "${cfg.mobileBrand}${cfg.mobileModel}",
            "imeiMD5" to cfg.imeiMD5,
            "isAuto" to "0",
            "mobileBrand" to cfg.mobileBrand,
            "mobileModel" to cfg.mobileModel,
            "networkOperator" to cfg.networkOperator,
            "networkType" to "WiFi",
            "osType" to "Android",
            "osVersion" to cfg.osVersion,
            "random" to Crypto.randomHex16(),
            "softType" to cfg.softType,
            "timeStamp" to nowMs.toString(),
        )
        val encryData = Crypto.aesEncryptHex(Json.stringify(inner), loginKey)
        val signFields = linkedMapOf<String, Any?>()
        signFields.putAll(inner)
        signFields["appChannel"] = cfg.appChannel
        signFields["identifier"] = cfg.username
        signFields["loginType"] = 0
        signFields["reqTimestamp"] = nowMs.toString()
        signFields["targetBrand"] = cfg.targetBrand
        val sign = Crypto.sha1Mixed(Crypto.buildSignString(signFields, Crypto.md5Hex(cfg.password)))
        return linkedMapOf(
            "appChannel" to cfg.appChannel,
            "encryData" to encryData,
            "identifier" to cfg.username,
            "imeiMD5" to cfg.imeiMD5,
            "isAuto" to "0",
            "loginType" to 0,
            "reqTimestamp" to nowMs.toString(),
            "sign" to sign,
            "targetBrand" to cfg.targetBrand,
        )
    }

    fun buildTokenOuter(
        cfg: BydConfig,
        session: BydSession,
        inner: JsonObject,
        nowMs: Long,
        idTypeOverride: Int? = null,
    ): TokenEnvelope {
        val contentKey = Crypto.md5Hex(session.encryToken)
        val signKey = Crypto.md5Hex(session.signToken)
        val encryData = Crypto.aesEncryptHex(Json.stringify(inner), contentKey)
        // 带 VIN 的请求默认 identifierType=0（车主）；授权/共享账号抓包实测必须用 1，否则云端返回 240。
        val idType = if (inner["vin"] != null) (idTypeOverride ?: 0) else 2
        val identifier = session.superId.ifEmpty { session.userId }
        val signFields = linkedMapOf<String, Any?>()
        signFields.putAll(inner)
        signFields["appChannel"] = cfg.appChannel
        signFields["identifier"] = identifier
        signFields["identifierType"] = idType
        signFields["imeiMD5"] = cfg.imeiMD5
        signFields["reqTimestamp"] = nowMs.toString()
        signFields["targetBrand"] = cfg.targetBrand
        signFields["vehicleBrand"] = cfg.vehicleBrand
        if (inner["vin"] != null) signFields["objective"] = inner["vin"]
        val sign = Crypto.sha1Mixed(Crypto.buildSignString(signFields, signKey))
        val outer = linkedMapOf<String, Any?>(
            "appChannel" to cfg.appChannel,
            "encryData" to encryData,
            "identifier" to identifier,
            "identifierType" to idType,
            "imeiMD5" to cfg.imeiMD5,
            "objective" to (inner["vin"] ?: null),
            "outModelTypes" to null,
            "reqTimestamp" to nowMs.toString(),
            "sign" to sign,
            "softType" to null,
            "targetBrand" to cfg.targetBrand,
            "vehicleBrand" to cfg.vehicleBrand,
            "version" to null,
        )
        addCnDeviceFields(cfg, outer)
        return TokenEnvelope(outer, contentKey)
    }

    fun buildList(cfg: BydConfig, session: BydSession, nowMs: Long, idTypeOverride: Int? = null): TokenEnvelope {
        val inner = buildInnerCN(cfg, nowMs, linkedMapOf("appUiName" to ""))
        return buildTokenOuter(cfg, session, inner, nowMs, idTypeOverride)
    }

    fun buildRealtime(
        cfg: BydConfig,
        session: BydSession,
        vin: String,
        serial: String?,
        nowMs: Long,
        idTypeOverride: Int? = null,
    ): TokenEnvelope {
        val extra = linkedMapOf<String, Any?>(
            "energyType" to "0",
            "isAuto" to "0",
            "tboxVersion" to cfg.tboxVersion,
            "vin" to vin,
        )
        if (serial != null) extra["requestSerial"] = serial
        return buildTokenOuter(cfg, session, buildInnerCN(cfg, nowMs, extra), nowMs, idTypeOverride)
    }

    fun buildGps(
        cfg: BydConfig,
        session: BydSession,
        vin: String,
        nowMs: Long,
        idTypeOverride: Int? = null,
    ): TokenEnvelope =
        buildTokenOuter(cfg, session, buildInnerCN(cfg, nowMs, linkedMapOf("vin" to vin)), nowMs, idTypeOverride)

    fun buildControl(
        cfg: BydConfig,
        session: BydSession,
        vin: String,
        commandType: String,
        commandPwd: String,
        controlParamsMap: String?,
        autoType: String?,
        nowMs: Long,
        idTypeOverride: Int? = null,
    ): TokenEnvelope {
        val extra = linkedMapOf<String, Any?>(
            "vin" to vin,
            "source" to "app",
            "tboxVersion" to cfg.tboxVersion,
            "asyncControl" to "0",
            "commandType" to commandType,
            "commandPwd" to commandPwd,
        )
        if (controlParamsMap != null) extra["controlParamsMap"] = controlParamsMap
        if (autoType != null) extra["autoType"] = autoType
        return buildTokenOuter(cfg, session, buildInnerCN(cfg, nowMs, extra), nowMs, idTypeOverride)
    }
}
