package com.example.bydkzmini

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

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
        val launcher =
            registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
        if (permissions.any {
                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
            }
        ) {
            launcher.launch(permissions.toTypedArray())
        }

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MainScreen()
                }
            }
        }
    }
}

@Composable
fun MainScreen() {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences(ProximityService.PREFS, Context.MODE_PRIVATE)
    }
    var unlockAt = remember { mutableStateOf(prefs.getFloat(ProximityService.KEY_UNLOCK_AT, -70f)) }
    var lockAt = remember { mutableStateOf(prefs.getFloat(ProximityService.KEY_LOCK_AT, -88f)) }
    var cooldown = remember { mutableStateOf(prefs.getLong(ProximityService.KEY_COOLDOWN, 30_000L)) }
    var proximityOn = remember { mutableStateOf(false) }

    val saved = remember { BydEngine.loadConfig() }
    var username = remember { mutableStateOf(saved?.username ?: "") }
    var password = remember { mutableStateOf(saved?.password ?: "") }
    var pin = remember { mutableStateOf(saved?.controlPin ?: "") }
    var vin = remember { mutableStateOf(saved?.vin ?: "") }

    val commands = listOf(
        "车况" to "ssck", "定位" to "gps", "解锁" to "jscm", "上锁" to "sdcm",
        "解锁上电" to "jssd", "智能解锁" to "znpd", "开空调" to "ktdk9", "关空调" to "ktgb",
        "关全车窗" to "gbcc", "车窗透气" to "cctq", "开后备箱" to "hbxk", "关后备箱" to "hbxg",
        "闪灯鸣笛" to "sdmd",
    )

    fun runCommand(label: String, id: String) {
        AppLogger.log("UI", "点击 $label (id=$id)")
        Thread {
            try {
                val result = BydEngine.execute(id)
                val msg = result["msg"]?.toString() ?: result.toString()
                AppLogger.log("UI", "$label 返回：$msg")
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    Toast.makeText(context, "$label：$msg", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                AppLogger.log("UI", "$label 失败：${e.message}")
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    Toast.makeText(context, "$label 失败：${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Bydkz Mini", style = MaterialTheme.typography.headlineMedium)
        Text("单体 APK · 业务内置 · 无本地 HTTP", style = MaterialTheme.typography.bodySmall)
        Text("日志：${AppLogger.logLocation()}", style = MaterialTheme.typography.bodySmall)

        Spacer(Modifier.height(8.dp))
        Text("账号配置", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = username.value,
            onValueChange = { username.value = it },
            label = { Text("手机号") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password.value,
            onValueChange = { password.value = it },
            label = { Text("登录密码") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = pin.value,
            onValueChange = { pin.value = it },
            label = { Text("6 位控车 PIN") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = vin.value,
            onValueChange = { vin.value = it },
            label = { Text("VIN（可选，留空取第一辆）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                BydEngine.saveConfig(username.value, password.value, pin.value, vin.value)
                AppLogger.log("UI", "账号配置已保存（手机号 ${username.value.take(3)}****）")
                Toast.makeText(context, "配置已保存到系统安全存储", Toast.LENGTH_SHORT).show()
            },
        ) { Text("保存配置") }

        Spacer(Modifier.height(16.dp))
        Text("车控", style = MaterialTheme.typography.titleMedium)
        commands.chunked(2).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { (label, id) ->
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = { runCommand(label, id) },
                    ) { Text(label) }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Text("近场感应", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("靠近解锁 / 远离上锁", modifier = Modifier.weight(1f))
            Switch(
                checked = proximityOn.value,
                onCheckedChange = { on ->
                    proximityOn.value = on
                    val intent = Intent(context, ProximityService::class.java)
                    if (on) context.startForegroundService(intent) else context.stopService(intent)
                },
            )
        }
        Text("解锁阈值 ${unlockAt.value.toInt()} dBm")
        androidx.compose.material3.Slider(
            value = unlockAt.value,
            valueRange = -100f..-40f,
            onValueChange = {
                unlockAt.value = it
                prefs.edit().putFloat(ProximityService.KEY_UNLOCK_AT, it).apply()
            },
        )
        Text("锁定阈值 ${lockAt.value.toInt()} dBm")
        androidx.compose.material3.Slider(
            value = lockAt.value,
            valueRange = -100f..-40f,
            onValueChange = {
                lockAt.value = it
                prefs.edit().putFloat(ProximityService.KEY_LOCK_AT, it).apply()
            },
        )
        Text("冷却 ${cooldown.value / 1000} 秒")
        androidx.compose.material3.Slider(
            value = cooldown.value.toFloat(),
            valueRange = 10_000f..180_000f,
            onValueChange = {
                cooldown.value = it.toLong()
                prefs.edit().putLong(ProximityService.KEY_COOLDOWN, it.toLong()).apply()
            },
        )
    }
}
