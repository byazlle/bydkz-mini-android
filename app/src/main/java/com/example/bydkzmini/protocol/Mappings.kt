package com.example.bydkzmini.protocol

object Mappings {
    private val STATUS_FIELDS = listOf(
        "okLight", "vehicleState", "trunkLid", "leftFrontDoor", "rightFrontDoor",
        "leftRearDoor", "rightRearDoor", "leftFrontDoorLock", "rightFrontDoorLock",
        "leftRearDoorLock", "rightRearDoorLock", "leftFrontWindow", "rightFrontWindow",
        "leftRearWindow", "rightRearWindow", "skylight", "leftFrontTirepressure",
        "rightFrontTirepressure", "leftRearTirepressure", "rightRearTirepressure",
        "elecPercent", "evEndurance", "oilPercent", "oilEndurance", "hevMileage",
        "evMileage", "totalMileage", "energyConsumption", "totalConsumption", "time",
        "smallUiSmartChargeTips", "remainingHours", "remainingMinutes", "chargingPower", "onlineState",
    )

    class Context(
        val cfg: BydConfig,
        val client: BydClient,
        val vin: String,
        val getStatus: () -> JsonObject,
        val getGps: () -> JsonObject,
        val log: (String) -> Unit,
        val refreshAfterCommand: () -> Unit = {},
    )

    private fun statusJson(info: JsonObject?): JsonObject {
        val out = JsonObject()
        out["ret"] = 200
        out["msg"] = "ok"
        if (info == null) {
            out["ret"] = 500
            out["msg"] = "车况数据暂不可用"
            return out
        }
        STATUS_FIELDS.forEach { key -> if (info[key] != null) out[key] = info[key] }
        return out
    }

    private fun gpsJson(info: JsonObject?): JsonObject {
        val out = JsonObject()
        out["ret"] = 200
        out["msg"] = "ok"
        if (info == null) {
            out["ret"] = 500
            out["msg"] = "定位数据暂不可用"
            return out
        }
        out.putAll(info)
        val lat = out["latitude"] ?: out["lat"]
        val lng = out["longitude"] ?: out["lng"]
        if (lat != null) { out["latitude"] = lat; out["lat"] = lat }
        if (lng != null) { out["longitude"] = lng; out["lng"] = lng }
        return out
    }

    private fun isLocked(info: JsonObject): Boolean? {
        val fields = listOf("leftFrontDoorLock", "rightFrontDoorLock", "leftRearDoorLock", "rightRearDoorLock")
        val values = fields.mapNotNull { info[it]?.toString()?.toDoubleOrNull() }
        if (values.isEmpty()) return null
        return values.count { it == 1.0 } >= Math.ceil(values.size / 2.0).toInt()
    }

    fun dispatch(id: String, ctx: Context): JsonObject {
        when (id) {
            "ssck", "ssck1" -> return statusJson(ctx.getStatus())
            "gps", "cxwz", "cxwz1" -> return gpsJson(ctx.getGps())
        }
        val smart = Commands.SMART_COMMANDS[id]
        if (smart != null) {
            val info = ctx.getStatus()
            val locked = isLocked(info)
                ?: return linkedMapOf("ret" to 500, "msg" to "无法判断车辆锁状态")
            val command = if (locked) "OPENDOOR" else "LOCKDOOR"
            val autoType = if (locked && smart.withPower) "1" else null
            val params = if (locked && smart.withPower) Json.stringify(linkedMapOf("autoType" to "1")) else null
            ctx.client.sendCommand(ctx.vin, command, params, autoType)
            ctx.refreshAfterCommand()
            return linkedMapOf("ret" to 200, "msg" to if (locked) "车辆已解锁" else "车辆已锁定")
        }
        val climateLevel = Commands.parseClimate(id)
        if (id == "ktdk" || climateLevel != null) {
            val level = climateLevel ?: 9
            ctx.client.sendCommand(
                ctx.vin, "OPENAIR",
                Json.stringify(Commands.buildClimateParams(ctx.cfg, level)),
            )
            ctx.refreshAfterCommand()
            try {
                val after = ctx.getStatus()
                ctx.log("空调下发后 vehicleState=${after["vehicleState"]} onlineState=${after["onlineState"]} time=${after["time"]}")
            } catch (_: Exception) {
            }
            return linkedMapOf("ret" to 200, "msg" to "空调已开启（档位 $level）")
        }
        val def = Commands.BYD_COMMANDS[id]
        if (def != null) {
            var params: String? = null
            var autoType = def.autoType
            if (def.seat != null) {
                val info = try { ctx.getStatus() } catch (_: Exception) { null }
                params = Json.stringify(Commands.buildSeatParams(info, def.seat))
            } else if (def.params != null) {
                val p = def.params!!()
                params = Json.stringify(p)
                if (p["autoType"] != null) autoType = p["autoType"].toString()
            }
            try {
                ctx.client.sendCommand(ctx.vin, def.commandType, params, autoType)
            } catch (e: Exception) {
                if (def.fallbackCommandType == null) throw e
                ctx.client.sendCommand(ctx.vin, def.fallbackCommandType, params, autoType)
            }
            ctx.refreshAfterCommand()
            return linkedMapOf("ret" to 200, "msg" to "${def.desc}：操作成功")
        }
        return linkedMapOf("ret" to 404, "msg" to "未知指令：$id")
    }
}
