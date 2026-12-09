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
        // 充电相关（字段名与云端一致，见 BeYourDreams/byd_china 的 realtime 模型）
        "chargeState", "chargingState", "waitStatus", "rate", "fullHour", "fullMinute",
        "lessOneMin", "chargingSystem", "bookingChargeState",
        // 行车与空调补充
        "powerGear", "speed", "connectState", "tempInCar", "mainSettingTempNew",
        "mainSettingTemp", "cycleMode", "airRunState", "airConditioningState", "acState",
        "windLevel", "windLevelStatus", "frontCover",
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

    /**
     * 车门锁状态。云端取值：0=不可用、1=未上锁、2=已上锁（见 LockState 枚举）。
     * 旧实现把 1 当已锁，导致官方 APP 显示已锁、这里显示未上锁。
     */
    private fun isLocked(info: JsonObject): Boolean? {
        val fields = listOf("leftFrontDoorLock", "rightFrontDoorLock", "leftRearDoorLock", "rightRearDoorLock")
        val known = fields.mapNotNull { info[it]?.toString()?.toDoubleOrNull() }.filter { it != 0.0 }
        if (known.isEmpty()) return null
        return known.all { it == 2.0 }
    }

    /**
     * 一键锁车：关窗 → 关空调（实测关空调即下电） → 锁车。
     * 云端没有独立的 POWEROFF 指令；关空调用 CLOSEAIR，失败只记录不中断，保证锁车一定执行。
     */
    private fun lockDownAll(ctx: Context): JsonObject {
        val steps = mutableListOf<String>()
        var locked = false

        try {
            ctx.client.sendCommand(ctx.vin, "CLOSEWINDOW")
            steps.add("关窗完成")
        } catch (e: Exception) {
            steps.add("关窗失败(${e.message?.take(30)})")
        }
        Thread.sleep(700)

        try {
            ctx.client.sendCommand(ctx.vin, "CLOSEAIR")
            steps.add("关空调(下电)完成")
        } catch (e: Exception) {
            steps.add("下电未确认")
            ctx.log("CLOSEAIR 失败：${e.message}")
        }
        Thread.sleep(700)

        try {
            ctx.client.sendCommand(ctx.vin, "LOCKDOOR")
            steps.add("锁车完成")
            locked = true
        } catch (e: Exception) {
            steps.add("锁车失败(${e.message?.take(30)})")
        }

        ctx.refreshAfterCommand()
        return linkedMapOf(
            "ret" to if (locked) 200 else 500,
            "msg" to steps.joinToString("，"),
        )
    }

    fun dispatch(id: String, ctx: Context): JsonObject {
        when (id) {
            "ssck", "ssck1" -> return statusJson(ctx.getStatus())
            "gps", "cxwz", "cxwz1" -> return gpsJson(ctx.getGps())
            "yssc" -> return lockDownAll(ctx)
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
