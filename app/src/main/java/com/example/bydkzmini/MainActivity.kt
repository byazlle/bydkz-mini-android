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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.bydkzmini.protocol.JsonObject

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
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MainApp()
                }
            }
        }
    }
}

typealias CommandRunner = (String, String, (JsonObject) -> Unit) -> Unit

@Composable
fun MainApp() {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(0) }

    fun run(label: String, id: String, onResult: (JsonObject) -> Unit) {
        AppLogger.log("UI", "点击 $label (id=$id)")
        Thread {
            try {
                val result = BydEngine.execute(id)
                val msg = result["msg"]?.toString() ?: result.toString()
                AppLogger.log("UI", "$label 返回：$msg")
                Handler(Looper.getMainLooper()).post {
                    onResult(result)
                    Toast.makeText(context, "$label：$msg", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                AppLogger.log("UI", "$label 失败：${e.message}")
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(context, "$label 失败：${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    val tabs = listOf(
        "控制" to Icons.Filled.DirectionsCar,
        "车况" to Icons.Filled.Speed,
        "设备" to Icons.Filled.Bluetooth,
        "设置" to Icons.Filled.Settings,
    )

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { index, (label, icon) ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label) },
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Bydkz Mini", style = MaterialTheme.typography.headlineMedium)
            when (tab) {
                0 -> ControlScreen { label, id, cb -> run(label, id, cb) }
                1 -> StatusScreen { label, id, cb -> run(label, id, cb) }
                2 -> DeviceScreen()
                3 -> SettingsScreen()
            }
        }
    }
}

@Composable
fun SectionCard(title: String, items: List<Pair<String, String>>, run: CommandRunner) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            items.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (label, id) ->
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            onClick = { run(label, id) {} },
                        ) { Text(label) }
                    }
                }
            }
        }
    }
}

@Composable
fun ControlScreen(run: CommandRunner) {
    SectionCard(
        "常用控制",
        listOf(
            "车辆解锁" to "jscm", "车辆锁车" to "sdcm",
            "解锁上电" to "jssd", "智能解锁" to "znpd",
            "智能上电" to "znpds", "闪灯提醒" to "sdmd",
            "车窗透气" to "cctq", "一键关窗" to "gbcc",
            "打开后备箱" to "hbxk", "关闭后备箱" to "hbxg",
        ),
        run,
    )
    SectionCard(
        "空调与温控",
        listOf(
            "空调开启" to "ktdk9", "空调关闭" to "ktgb",
            "主驾通风" to "ztfk", "关主驾通风" to "ztfg",
            "主驾加热" to "zjrk", "关主驾加热" to "zjrg",
            "副驾通风" to "ftfk", "关副驾通风" to "ftfg",
            "副驾加热" to "fjrk", "关副驾加热" to "fjrg",
        ),
        run,
    )
}

@Composable
fun StatusScreen(run: CommandRunner) {
    var data by remember { mutableStateOf<JsonObject?>(null) }
    LaunchedEffect(Unit) { run("车况", "ssck") { data = it } }
    Button(onClick = { run("车况", "ssck") { data = it } }) {
        Icon(Icons.Filled.Refresh, contentDescription = null)
        Spacer(Modifier.padding(4.dp))
        Text("刷新车况")
    }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val d = data
            Text("电量：${d?.get("elecPercent") ?: "--"}%", style = MaterialTheme.typography.titleLarge)
            Text("纯电续航：${d?.get("evEndurance") ?: "--"} km")
            Text("燃油续航：${d?.get("oilEndurance") ?: "--"} km")
            Text("总里程：${d?.get("totalMileage") ?: "--"} km")
            Text("平均能耗：${d?.get("energyConsumption") ?: "--"}")
            Text("车辆状态：${d?.get("vehicleState") ?: "--"}")
            Text("在线状态：${d?.get("onlineState") ?: "--"}")
            Text("日志：${AppLogger.logLocation()}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun DeviceScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(ProximityService.PREFS, Context.MODE_PRIVATE) }
    var bound by remember { mutableStateOf(prefs.getString(ProximityService.KEY_BOUND_DEVICE, "") ?: "") }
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
    Text("近场感应绑定的车辆蓝牙", style = MaterialTheme.typography.titleMedium)
    Text("当前：${if (bound.isEmpty()) "未绑定，默认匹配名称含 BYD 的设备" else bound}")
    devices.forEach { name ->
        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                bound = name
                prefs.edit().putString(ProximityService.KEY_BOUND_DEVICE, name).apply()
                Toast.makeText(context, "已绑定：$name", Toast.LENGTH_SHORT).show()
            },
        ) { Text(name) }
    }
    if (devices.isEmpty()) {
        Text("未找到已配对的 BYD 蓝牙设备，请先在手机系统蓝牙里配对车辆。")
    }
}

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val saved = remember { BydEngine.loadConfig() }
    var username = remember { mutableStateOf(saved?.username ?: "") }
    var password = remember { mutableStateOf(saved?.password ?: "") }
    var pin = remember { mutableStateOf(saved?.controlPin ?: "") }
    var vin = remember { mutableStateOf(saved?.vin ?: "") }

    val prefs = remember { context.getSharedPreferences(ProximityService.PREFS, Context.MODE_PRIVATE) }
    var unlockAt = remember { mutableStateOf(prefs.getFloat(ProximityService.KEY_UNLOCK_AT, -70f)) }
    var lockAt = remember { mutableStateOf(prefs.getFloat(ProximityService.KEY_LOCK_AT, -88f)) }
    var proximityOn = remember { mutableStateOf(false) }

    Text("账号与安全", style = MaterialTheme.typography.titleMedium)
    OutlinedTextField(value = username.value, onValueChange = { username.value = it }, label = { Text("手机号") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(value = password.value, onValueChange = { password.value = it }, label = { Text("登录密码") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
    OutlinedTextField(value = pin.value, onValueChange = { pin.value = it }, label = { Text("6 位控车 PIN") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
    OutlinedTextField(value = vin.value, onValueChange = { vin.value = it }, label = { Text("VIN（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Button(
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            BydEngine.saveConfig(username.value, password.value, pin.value, vin.value)
            AppLogger.log("UI", "账号配置已保存（手机号 ${username.value.take(3)}****）")
            Toast.makeText(context, "已保存到系统安全存储", Toast.LENGTH_SHORT).show()
        },
    ) { Text("保存配置") }

    Spacer(Modifier.height(8.dp))
    Text("近场感应", style = MaterialTheme.typography.titleMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("启用靠近解锁 / 远离上锁", modifier = Modifier.weight(1f))
        Switch(
            checked = proximityOn.value,
            onCheckedChange = { on ->
                proximityOn.value = on
                val intent = android.content.Intent(context, ProximityService::class.java)
                if (on) context.startForegroundService(intent) else context.stopService(intent)
            },
        )
    }
    Text("解锁阈值 ${unlockAt.value.toInt()} dBm")
    Slider(value = unlockAt.value, valueRange = -100f..-40f, onValueChange = {
        unlockAt.value = it
        prefs.edit().putFloat(ProximityService.KEY_UNLOCK_AT, it).apply()
    })
    Text("锁定阈值 ${lockAt.value.toInt()} dBm")
    Slider(value = lockAt.value, valueRange = -100f..-40f, onValueChange = {
        lockAt.value = it
        prefs.edit().putFloat(ProximityService.KEY_LOCK_AT, it).apply()
    })

    Spacer(Modifier.height(8.dp))
    Text("其他", style = MaterialTheme.typography.titleMedium)
    Text("日志位置：${AppLogger.logLocation()}", style = MaterialTheme.typography.bodySmall)
    OutlinedButton(
        modifier = Modifier.fillMaxWidth(),
        onClick = {
            BydEngine.resetSession()
            Toast.makeText(context, "本地会话已清除，下次操作会重新登录", Toast.LENGTH_SHORT).show()
        },
    ) { Text("清除会话并重新登录") }
}
