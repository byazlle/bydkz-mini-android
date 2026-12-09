package com.example.bydkzmini

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/** 近场感应：扫描 BLE，按设备名与 RSSI 触发解锁/上锁，指令交给 CommandBridge。 */
class ProximityService : Service() {
    private var scanCallback: ScanCallback? = null
    private var lastUnlock = 0L
    private var lastLock = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        AppLogger.init(this)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AppLogger.log("PROXIMITY", "近场服务启动")
        startForeground(1, buildNotification())
        startScan()
        return START_STICKY
    }

    override fun onDestroy() {
        stopScan()
        super.onDestroy()
    }

    private fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    private fun startScan() {
        if (!hasScanPermission()) return
        val scanner = BluetoothAdapter.getDefaultAdapter()?.bluetoothLeScanner ?: return
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = try {
                    result.device.name
                } catch (_: SecurityException) {
                    null
                } ?: return
                val bound = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_BOUND_DEVICE, "") ?: ""
                if (bound.isNotEmpty()) {
                    if (!name.equals(bound, ignoreCase = true)) return
                } else if (!name.contains("BYD", ignoreCase = true)) {
                    return
                }

                val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val unlockAt = prefs.getFloat(KEY_UNLOCK_AT, -70f)
                val lockAt = prefs.getFloat(KEY_LOCK_AT, -88f)
                val cooldown = prefs.getLong(KEY_COOLDOWN, 30_000L)
                val now = System.currentTimeMillis()
                val rssi = result.rssi

                if (rssi >= unlockAt && now - lastUnlock > cooldown) {
                    lastUnlock = now
                    AppLogger.log("PROXIMITY", "靠近 $name RSSI=$rssi，触发解锁")
                    Thread {
                        try {
                            BydEngine.execute(prefs.getString(KEY_UNLOCK_CMD, "jscm") ?: "jscm")
                        } catch (e: Exception) {
                            AppLogger.log("PROXIMITY", "解锁失败：${e.message}")
                        }
                    }.start()
                } else if (rssi <= lockAt && now - lastLock > cooldown) {
                    lastLock = now
                    AppLogger.log("PROXIMITY", "远离 $name RSSI=$rssi，触发锁车")
                    Thread {
                        try {
                            BydEngine.execute("sdcm")
                        } catch (e: Exception) {
                            AppLogger.log("PROXIMITY", "锁车失败：${e.message}")
                        }
                    }.start()
                }
            }
        }
        scanCallback = cb
        scanner.startScan(cb)
    }

    private fun stopScan() {
        val cb = scanCallback ?: return
        try {
            BluetoothAdapter.getDefaultAdapter()?.bluetoothLeScanner?.stopScan(cb)
        } catch (_: SecurityException) {
        }
        scanCallback = null
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL, "近场感应", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle("近场感应运行中")
            .setContentText("靠近解锁，远离上锁，指令直连内置协议栈")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(pi)
            .build()
    }

    companion object {
        const val PREFS = "bydmini"
        const val KEY_UNLOCK_AT = "unlock_at"
        const val KEY_LOCK_AT = "lock_at"
        const val KEY_COOLDOWN = "cooldown_ms"
        const val KEY_UNLOCK_CMD = "unlock_cmd"
        const val KEY_BOUND_DEVICE = "bound_device"
        const val KEY_ENABLED = "proximity_enabled"
        private const val CHANNEL = "byd_mini_channel"
    }
}
