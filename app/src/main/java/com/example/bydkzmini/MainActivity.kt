package com.example.bydkzmini

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Luggage
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.bydkzmini.protocol.JsonObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------- 设计令牌：间距 4/8/12/16/24，圆角 10/16/24，单一强调色 ----------
private val BrandBlue = Color(0xFF1B6EF3)
private val DeepNavy = Color(0xFF0E1D33)
private val TextOnDark = Color(0xFFF4F7FC)
private val TextOnDarkMuted = Color(0xFF9FB0C7)
private val OkGreen = Color(0xFF19A974)

private val AppScheme = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3EDFF),
    onPrimaryContainer = Color(0xFF0A2B66),
    secondary = DeepNavy,
    background = Color(0xFFF5F7FB),
    surface = Color.White,
    surfaceVariant = Color(0xFFEDF1F8),
    onSurface = Color(0xFF121926),
    onSurfaceVariant = Color(0xFF55617A),
    error = Color(0xFFD14343),
)

/** 数字等宽，避免刷新时数值跳动 */
private val NumStyle = TextStyle(fontFeatureSettings = "tnum")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLogger.init(this)
        BydEngine.init(this)

        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions += Manifest.permission.BLUETOOTH_SCAN
            permissions += Manifest.permission.BLUETOOTH_CONNECT
        } else {
            permissions += Manifest.permission.ACCESS_FINE_LOCATION
            permissions += Manifest.permission.WRITE_EXTERNAL_STORAGE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions += Manifest.permission.POST_NOTIFICATIONS
        }
        val launcher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
        if (permissions.any { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }) {
            launcher.launch(permissions.toTypedArray())
        }

        setContent {
            MaterialTheme(colorScheme = AppScheme) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    MainApp()
                }
            }
        }
    }
}

// ---------- 数据解析 ----------

private fun num(o: JsonObject?, key: String): Double? = o?.get(key)?.toString()?.toDoubleOrNull()

private fun txt(o: JsonObject?, key: String): String {
    val v = o?.get(key)?.toString() ?: return "--"
    return if (v.isBlank() || v == "null" || v == "[]") "--" else v
}

/** 车门锁：0=不可用、1=未上锁、2=已上锁（LockState 枚举） */
private fun lockState(o: JsonObject?): Boolean? {
    val keys = listOf("leftFrontDoorLock", "rightFrontDoorLock", "leftRearDoorLock", "rightRearDoorLock")
    val known = keys.mapNotNull { num(o, it) }.filter { it != 0.0 }
    if (known.isEmpty()) return null
    return known.all { it == 2.0 }
}

/** 车窗：1=关闭、2=打开（WindowState 枚举） */
private fun windowsOpen(o: JsonObject?): Int =
    listOf("leftFrontWindow", "rightFrontWindow", "leftRearWindow", "rightRearWindow")
        .count { num(o, it) == 2.0 }

private fun fmtTime(ts: Long): String =
    if (ts <= 0) "--" else SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ts))

private class ChargeInfo(
    val charging: Boolean,
    val power: String?,
    val fullHours: Int?,
    val fullMinutes: Int?,
    val remainHours: Int?,
    val remainMinutes: Int?,
) {
    val timeToFull: String?
        get() {
            val h = fullHours ?: remainHours
            val m = fullMinutes ?: remainMinutes
            if (h == null && m == null) return null
            val hh = h ?: 0
            val mm = m ?: 0
            if (hh <= 0 && mm <= 0) return "不足 1 分钟"
            return if (hh > 0) "$hh 小时 $mm 分" else "$mm 分钟"
        }
}

/** 充电：chargeState/chargingState 中 1=充电中（ChargingState 枚举） */
private fun chargeInfo(o: JsonObject?): ChargeInfo {
    val state = num(o, "chargeState") ?: num(o, "chargingState")
    val powerRaw = o?.get("chargingPower")?.toString()
    val rate = num(o, "rate")
    val power = when {
        powerRaw != null && powerRaw != "null" && powerRaw.toDoubleOrNull() != null -> powerRaw
        rate != null && rate > 0 -> String.format(Locale.US, "%.1f", rate)
        else -> null
    }
    fun part(key: String): Int? = num(o, key)?.toInt()?.takeIf { it >= 0 }
    return ChargeInfo(
        charging = state == 1.0,
        power = power,
        fullHours = part("fullHour"),
        fullMinutes = part("fullMinute"),
        remainHours = part("remainingHours"),
        remainMinutes = part("remainingMinutes"),
    )
}

// ---------- 主界面 ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainApp() {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    var configVersion by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf(BydEngine.cachedStatus()) }
    var statusTime by remember { mutableStateOf(BydEngine.cachedStatusTime()) }
    var loading by remember { mutableStateOf(false) }
    val configured = remember(configVersion) { BydEngine.isConfigured() }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    fun runCommand(label: String, id: String, onDone: (JsonObject) -> Unit = {}) {
        AppLogger.log("UI", "点击 $label (id=$id)")
        Thread {
            val result = BydEngine.execute(id)
            val msg = result["msg"]?.toString() ?: ""
            AppLogger.log("UI", "$label 返回：$msg")
            mainHandler.post {
                Toast.makeText(context, "$label：$msg", Toast.LENGTH_SHORT).show()
                onDone(result)
            }
        }.start()
    }

    fun refreshStatus() {
        if (loading) return
        loading = true
        Thread {
            val result = BydEngine.refreshStatus()
            mainHandler.post {
                loading = false
                if (result["ret"]?.toString() == "200") {
                    status = result
                    statusTime = System.currentTimeMillis()
                } else {
                    Toast.makeText(context, result["msg"]?.toString() ?: "车况获取失败", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    LaunchedEffect(configVersion) {
        if (configured) refreshStatus()
    }

    val tabs = listOf(
        "首页" to Icons.Filled.DirectionsCar,
        "车况" to Icons.Filled.Speed,
        "设备" to Icons.Filled.Bluetooth,
        "设置" to Icons.Filled.Settings,
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Bydkz Mini", fontWeight = FontWeight.Bold)
                        Text(
                            BydEngine.maskedAccount(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                tabs.forEachIndexed { index, (label, icon) ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label, fontSize = 12.sp) },
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (tab) {
                0 -> HomeScreen(
                    status = status,
                    statusTime = statusTime,
                    configured = configured,
                    loading = loading,
                    onRefresh = { refreshStatus() },
                    onGoSettings = { tab = 3 },
                    run = { label, id, cb -> runCommand(label, id, cb) },
                )
                1 -> StatusScreen(status, statusTime, loading, { refreshStatus() })
                2 -> DeviceScreen()
                else -> SettingsScreen(
                    configVersion = configVersion,
                    onConfigSaved = {
                        configVersion += 1
                        status = BydEngine.cachedStatus()
                    },
                )
            }
            Text(
                "非官方协议 · 仅供个人研究 · 日志：${AppLogger.logLocation()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 车辆状态主卡：锁状态 + 三指标 + 充电信息 + 右侧刷新 */
@Composable
private fun VehicleHeroCard(
    status: JsonObject?,
    statusTime: Long,
    configured: Boolean,
    loading: Boolean,
    onRefresh: () -> Unit,
    onGoSettings: () -> Unit,
) {
    val locked = lockState(status)
    val charge = chargeInfo(status)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = DeepNavy),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (locked == false) Icons.Filled.LockOpen else Icons.Filled.Lock,
                    contentDescription = null,
                    tint = TextOnDark,
                    modifier = Modifier.size(32.dp),
                )
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            !configured -> "未配置账号"
                            locked == true -> "车辆已上锁"
                            locked == false -> "车辆未上锁"
                            else -> "车况未知"
                        },
                        color = TextOnDark,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        when {
                            !configured -> "点「设置」填写账号与控车 PIN"
                            status == null -> "点右侧刷新获取车况"
                            else -> "更新于 ${fmtTime(statusTime)}"
                        },
                        color = TextOnDarkMuted,
                        fontSize = 13.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clickable { if (configured) onRefresh() else onGoSettings() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = TextOnDark,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = "刷新车况",
                            tint = TextOnDark,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                HeroMetric("电量", num(status, "elecPercent")?.let { "${it.toInt()}%" } ?: "--")
                HeroMetric("纯电续航", num(status, "evEndurance")?.let { "${it.toInt()} km" } ?: "--")
                HeroMetric("总里程", num(status, "totalMileage")?.let { "${it.toInt()} km" } ?: "--")
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.FlashOn,
                    contentDescription = null,
                    tint = if (charge.charging) OkGreen else TextOnDarkMuted,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    if (charge.charging) "充电中" else "未在充电",
                    color = if (charge.charging) OkGreen else TextOnDarkMuted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                val detail = buildString {
                    if (charge.charging) {
                        charge.power?.let { append("$it kW") }
                        charge.timeToFull?.let {
                            if (isNotEmpty()) append(" · ")
                            append("预计 $it 充满")
                        }
                    }
                }
                if (detail.isNotEmpty()) {
                    Spacer(Modifier.size(8.dp))
                    Text(detail, color = TextOnDarkMuted, fontSize = 13.sp, style = NumStyle)
                }
                Spacer(Modifier.weight(1f))
                val tips = status?.get("smallUiSmartChargeTips")?.toString()
                if (!tips.isNullOrBlank() && tips != "null") {
                    Text(tips, color = TextOnDarkMuted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun HeroMetric(label: String, value: String) {
    Column {
        Text(
            value,
            color = TextOnDark,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            style = NumStyle,
        )
        Text(label, color = TextOnDarkMuted, fontSize = 12.sp)
    }
}

private val QUICK_ACTIONS = listOf(
    Triple("解锁", "jscm", Icons.Filled.LockOpen),
    Triple("上锁", "sdcm", Icons.Filled.Lock),
    Triple("开空调", "ktdk9", Icons.Filled.AcUnit),
    Triple("后备箱", "hbxk", Icons.Filled.Luggage),
)

private val HOME_GROUPS: List<Pair<String, List<Pair<String, String>>>> = listOf(
    "车门与车窗" to listOf(
        "解锁上电" to "jssd", "智能解锁" to "znpd",
        "智能上电" to "znpds", "闪灯" to "clsd",
        "鸣笛寻车" to "sdmd", "车窗透气" to "cctq",
        "一键关窗" to "gbcc", "后备箱关" to "hbxg",
    ),
    "空调与座椅" to listOf(
        "开空调" to "ktdk9", "关空调" to "ktgb",
        "主驾通风" to "ztfk", "关主驾通风" to "ztfg",
        "主驾加热" to "zjrk", "关主驾加热" to "zjrg",
        "副驾通风" to "ftfk", "关副驾通风" to "ftfg",
        "副驾加热" to "fjrk", "关副驾加热" to "fjrg",
    ),
)

@Composable
private fun HomeScreen(
    status: JsonObject?,
    statusTime: Long,
    configured: Boolean,
    loading: Boolean,
    onRefresh: () -> Unit,
    onGoSettings: () -> Unit,
    run: (String, String, (JsonObject) -> Unit) -> Unit,
) {
    VehicleHeroCard(status, statusTime, configured, loading, onRefresh, onGoSettings)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("常用功能", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                QUICK_ACTIONS.forEach { (label, id, icon) ->
                    QuickAction(label, icon, Modifier.weight(1f)) { run(label, id) {} }
                }
            }
        }
    }

    HOME_GROUPS.forEach { (title, items) ->
        ActionCard(title, items, run)
    }
}

@Composable
private fun QuickAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Text(label, fontSize = 13.sp)
    }
}

@Composable
private fun ActionCard(
    title: String,
    items: List<Pair<String, String>>,
    run: (String, String, (JsonObject) -> Unit) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.size(4.dp))
            items.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (label, id) ->
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            onClick = { run(label, id) {} },
                        ) { Text(label, fontSize = 13.sp) }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun StatusScreen(
    status: JsonObject?,
    statusTime: Long,
    loading: Boolean,
    onRefresh: () -> Unit,
) {
    val charge = chargeInfo(status)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("车辆状态", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(
                "更新于 ${fmtTime(statusTime)}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(onClick = onRefresh, shape = RoundedCornerShape(10.dp)) {
            if (loading) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
            }
            Text("刷新")
        }
    }

    InfoCard(
        "充电",
        listOf(
            "状态" to if (charge.charging) "充电中" else "未充电",
            "充电功率" to (if (charge.charging) (charge.power?.let { "$it kW" } ?: "--") else "--"),
            "预计充满" to (if (charge.charging) (charge.timeToFull ?: "--") else "--"),
            "当前电量" to (num(status, "elecPercent")?.let { "${it.toInt()}%" } ?: "--"),
        ),
    )
    InfoCard(
        "能量与里程",
        listOf(
            "电量" to (num(status, "elecPercent")?.let { "${it.toInt()}%" } ?: "--"),
            "纯电续航" to (num(status, "evEndurance")?.let { "${it.toInt()} km" } ?: "--"),
            "燃油续航" to (num(status, "oilEndurance")?.let { "${it.toInt()} km" } ?: "--"),
            "总里程" to (num(status, "totalMileage")?.let { "${it.toInt()} km" } ?: "--"),
            "平均能耗" to txt(status, "energyConsumption"),
            "HEV 里程" to txt(status, "hevMileage"),
        ),
    )
    InfoCard(
        "胎压 (kPa)",
        listOf(
            "左前" to txt(status, "leftFrontTirepressure"),
            "右前" to txt(status, "rightFrontTirepressure"),
            "左后" to txt(status, "leftRearTirepressure"),
            "右后" to txt(status, "rightRearTirepressure"),
        ),
    )
    InfoCard(
        "门窗",
        listOf(
            "车门锁" to when (lockState(status)) {
                true -> "已上锁"
                false -> "未上锁"
                null -> "--"
            },
            "后备箱" to openLabel(status, "trunkLid"),
            "天窗" to openLabel(status, "skylight"),
            "车窗" to windowsOpen(status).let { if (it == 0) "全部关闭" else "$it 扇开启" },
        ),
    )
    InfoCard(
        "车辆状态",
        listOf(
            "在线" to when (num(status, "onlineState")) {
                1.0 -> "在线"
                2.0 -> "离线"
                else -> "--"
            },
            "电源档位" to when (num(status, "powerGear")) {
                1.0 -> "OFF"
                3.0 -> "ON"
                else -> "--"
            },
            "车速" to (num(status, "speed")?.let { "${it.toInt()} km/h" } ?: "--"),
            "车内温度" to (num(status, "tempInCar")?.let { "${it.toInt()} ℃" } ?: "--"),
        ),
    )
}

/** 车门/后备箱/天窗：0=关闭、1=打开（DoorOpenState） */
private fun openLabel(o: JsonObject?, key: String): String = when (num(o, key)) {
    1.0 -> "开启"
    0.0 -> "关闭"
    else -> "--"
}

@Composable
private fun InfoCard(title: String, rows: List<Pair<String, String>>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            rows.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEach { (k, v) ->
                        Column(Modifier.weight(1f)) {
                            Text(k, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(v, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, style = NumStyle)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DeviceScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ProximityService.PREFS, Context.MODE_PRIVATE) }
    var bound by remember { mutableStateOf(prefs.getString(ProximityService.KEY_BOUND_DEVICE, "") ?: "") }
    var proximityOn by remember {
        mutableStateOf(prefs.getBoolean(ProximityService.KEY_ENABLED, false))
    }
    var unlockAt by remember { mutableStateOf(prefs.getFloat(ProximityService.KEY_UNLOCK_AT, -70f)) }
    var lockAt by remember { mutableStateOf(prefs.getFloat(ProximityService.KEY_LOCK_AT, -88f)) }
    var devices by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(Unit) {
        devices = try {
            @Suppress("MissingPermission")
            BluetoothAdapter.getDefaultAdapter()?.bondedDevices?.mapNotNull { it.name }
                ?.filter { it.contains("BYD", ignoreCase = true) } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("靠近自动解锁", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        "后台扫描车辆蓝牙，按信号强度触发",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = proximityOn,
                    onCheckedChange = { on ->
                        proximityOn = on
                        prefs.edit().putBoolean(ProximityService.KEY_ENABLED, on).apply()
                        val intent = android.content.Intent(context, ProximityService::class.java)
                        if (on) context.startForegroundService(intent) else context.stopService(intent)
                        AppLogger.log("UI", "近场开关：${if (on) "开" else "关"}")
                    },
                )
            }
            HorizontalDivider()
            Text("解锁阈值 ${unlockAt.toInt()} dBm（越大越远触发）", fontSize = 13.sp)
            Slider(value = unlockAt, valueRange = -100f..-40f, onValueChange = {
                unlockAt = it
                prefs.edit().putFloat(ProximityService.KEY_UNLOCK_AT, it).apply()
            })
            Text("上锁阈值 ${lockAt.toInt()} dBm（越小越远触发）", fontSize = 13.sp)
            Slider(value = lockAt, valueRange = -100f..-40f, onValueChange = {
                lockAt = it
                prefs.edit().putFloat(ProximityService.KEY_LOCK_AT, it).apply()
            })
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("车辆蓝牙", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(
                if (bound.isEmpty()) "未绑定（默认匹配名称含 BYD 的任何设备）" else "已绑定：$bound",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            devices.forEach { name ->
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    onClick = {
                        bound = name
                        prefs.edit().putString(ProximityService.KEY_BOUND_DEVICE, name).apply()
                        Toast.makeText(context, "已绑定：$name", Toast.LENGTH_SHORT).show()
                    },
                ) { Text(name) }
            }
            if (devices.isEmpty()) {
                Text("没有已配对的 BYD 蓝牙。先在系统蓝牙里配对车辆，再回来刷新。", fontSize = 12.sp)
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Text(
            "蓝牙只用来判断远近，不解锁车辆；所有指令仍走云端。后台被杀后近场会失效。",
            modifier = Modifier.padding(16.dp),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

@Composable
private fun SettingsScreen(configVersion: Int, onConfigSaved: () -> Unit) {
    val context = LocalContext.current
    val saved = remember(configVersion) { BydEngine.loadConfig() }
    var editing by remember(configVersion) { mutableStateOf(saved == null) }
    var username by remember(configVersion) { mutableStateOf(saved?.username ?: "") }
    var password by remember(configVersion) { mutableStateOf(saved?.password ?: "") }
    var pin by remember(configVersion) { mutableStateOf(saved?.controlPin ?: "") }
    var vin by remember(configVersion) { mutableStateOf(saved?.vin ?: "") }
    var testing by remember { mutableStateOf(false) }

    Text("账号", fontWeight = FontWeight.Bold, fontSize = 16.sp)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!editing && saved != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = OkGreen,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("已保存并验证", fontWeight = FontWeight.SemiBold)
                        Text(
                            "${BydEngine.maskedAccount()} · ${BydEngine.accountRole()} · VIN ${saved.vin.ifEmpty { "自动" }}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        "修改",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 14.sp,
                        modifier = Modifier
                            .clickable { editing = true }
                            .padding(8.dp),
                    )
                }
                HorizontalDivider()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        onClick = { editing = true },
                    ) { Text("重新配置") }
                    Button(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        enabled = !testing,
                        onClick = {
                            val cfg = BydEngine.loadConfig()
                            if (cfg == null) {
                                editing = true
                                return@Button
                            }
                            testing = true
                            AppLogger.log("UI", "点击 验证配置")
                            Thread {
                                val r = BydEngine.testConfig(cfg.username, cfg.password, cfg.controlPin, cfg.vin)
                                Handler(Looper.getMainLooper()).post {
                                    testing = false
                                    Toast.makeText(context, r["msg"]?.toString() ?: "验证完成", Toast.LENGTH_LONG).show()
                                    if (r["ret"]?.toString() == "200") onConfigSaved()
                                }
                            }.start()
                        },
                    ) {
                        if (testing) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.White)
                            Spacer(Modifier.size(8.dp))
                        }
                        Text("验证")
                    }
                }
            } else {
                Text(
                    "填写后点「保存并测试」，会真实登录一次并读取车辆列表，成功才收起。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("手机号") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("登录密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it },
                    label = { Text("6 位控车 PIN") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = vin,
                    onValueChange = { vin = it },
                    label = { Text("VIN（留空自动获取）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        enabled = !testing,
                        onClick = {
                            testing = true
                            AppLogger.log("UI", "点击 保存并测试（手机号 ${username.take(3)}****）")
                            Thread {
                                val r = BydEngine.testConfig(username, password, pin, vin)
                                Handler(Looper.getMainLooper()).post {
                                    testing = false
                                    val msg = r["msg"]?.toString() ?: "完成"
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    AppLogger.log("UI", "保存并测试 返回：$msg")
                                    if (r["ret"]?.toString() == "200") {
                                        editing = false
                                        onConfigSaved()
                                    }
                                }
                            }.start()
                        },
                    ) {
                        if (testing) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.White)
                            Spacer(Modifier.size(8.dp))
                        }
                        Text(if (testing) "验证中…" else "保存并测试")
                    }
                    if (saved != null) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            onClick = {
                                editing = false
                                username = saved.username
                                password = saved.password
                                pin = saved.controlPin
                                vin = saved.vin
                            },
                        ) { Text("取消") }
                    }
                }
            }
        }
    }

    Text("其他", fontWeight = FontWeight.Bold, fontSize = 16.sp)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                onClick = {
                    BydEngine.resetSession()
                    Toast.makeText(context, "会话已清除，下次操作会重新登录", Toast.LENGTH_SHORT).show()
                },
            ) { Text("清除会话并重新登录") }
            HorizontalDivider()
            Text("日志文件：${AppLogger.logLocation()}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("版本 1.5.0（versionCode 5）· 单体 APK，无本地 HTTP", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "同账号登录会把官方 APP 挤下线；非官方协议有风控风险，自行评估。",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
