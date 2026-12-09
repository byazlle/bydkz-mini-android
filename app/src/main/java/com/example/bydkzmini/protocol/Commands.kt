package com.example.bydkzmini.protocol

object Commands {
    data class CmdDef(
        val desc: String,
        val commandType: String,
        val autoType: String? = null,
        val params: (() -> JsonObject)? = null,
        val seat: JsonObject? = null,
        val fallbackCommandType: String? = null,
    )

    data class SmartDef(val desc: String, val withPower: Boolean)

    val BYD_COMMANDS: Map<String, CmdDef> = linkedMapOf(
        "jscm" to CmdDef("解锁车门", "OPENDOOR"),
        "jssd" to CmdDef("解锁上电", "OPENDOOR", "1", params = { linkedMapOf("autoType" to "1") }),
        "sdcm" to CmdDef("锁定车辆", "LOCKDOOR"),
        "ktgb" to CmdDef("关闭空调", "CLOSEAIR"),
        "gbcc" to CmdDef("关闭全车车窗", "CLOSEWINDOW"),
        "cctq" to CmdDef("一键降窗透气", "DOWNWINDOW", fallbackCommandType = "OPENWINDOW"),
        "hbxk" to CmdDef("打开后备箱", "OPENTRUNK"),
        "hbxg" to CmdDef("关闭后备箱", "CLOSETRUNK"),
        "clsd" to CmdDef("车辆闪灯", "FLASHLIGHTNOWHISTLE"),
        "sdmd" to CmdDef("闪灯鸣笛", "FINDCAR"),
        "ztfk" to CmdDef("主驾通风开", "VENTILATIONHEATING", seat = linkedMapOf("mainVentilation" to 1)),
        "ztfg" to CmdDef("主驾通风关", "VENTILATIONHEATING", seat = linkedMapOf("mainVentilation" to 3)),
        "zjrk" to CmdDef("主驾加热开", "VENTILATIONHEATING", seat = linkedMapOf("mainHeat" to 1)),
        "zjrg" to CmdDef("主驾加热关", "VENTILATIONHEATING", seat = linkedMapOf("mainHeat" to 3)),
        "ftfk" to CmdDef("副驾通风开", "VENTILATIONHEATING", seat = linkedMapOf("copilotVentilation" to 1)),
        "ftfg" to CmdDef("副驾通风关", "VENTILATIONHEATING", seat = linkedMapOf("copilotVentilation" to 3)),
        "fjrk" to CmdDef("副驾加热开", "VENTILATIONHEATING", seat = linkedMapOf("copilotHeat" to 1)),
        "fjrg" to CmdDef("副驾加热关", "VENTILATIONHEATING", seat = linkedMapOf("copilotHeat" to 3)),
    )

    val SMART_COMMANDS: Map<String, SmartDef> = linkedMapOf(
        "znpd" to SmartDef("智能判断解锁/锁定", false),
        "znpds" to SmartDef("智能判断解锁上电/锁定", true),
    )

    fun parseClimate(id: String): Int? {
        val m = Regex("^ktdk(\\d{1,2})$").matchEntire(id) ?: return null
        val level = m.groupValues[1].toInt()
        return if (level in 1..17) level else null
    }

    fun buildClimateParams(cfg: BydConfig, level: Int): JsonObject {
        val v = if (level in 1..17) level else 9
        return linkedMapOf(
            "mainSettingTemp" to v,
            "copilotSettingTemp" to v,
            "cycleMode" to 2,
            "remoteMode" to 4,
            "timeSpan" to cfg.climateTimeSpan,
        )
    }

    fun buildSeatParams(info: JsonObject?, changes: JsonObject): JsonObject {
        val base = linkedMapOf<String, Any?>(
            "mainVentilation" to 3, "mainHeat" to 3,
            "copilotVentilation" to 3, "copilotHeat" to 3,
            "lrSeatHeatState" to 0, "lrSeatVentilationState" to 0,
            "rrSeatHeatState" to 0, "rrSeatVentilationState" to 0,
            "lrThreeRowSeatHeatState" to 0, "lrThreeRowSeatVentilationState" to 0,
            "rrThreeRowSeatHeatState" to 0, "rrThreeRowSeatVentilationState" to 0,
            "remoteMode" to 1,
        )
        if (info != null) {
            for (key in base.keys) {
                if (key == "remoteMode") continue
                val v = Json.num(info[key])
                if (v >= 0 && v <= 3 && v == Math.floor(v)) base[key] = v.toInt()
            }
        }
        base.putAll(changes)
        return base
    }
}
