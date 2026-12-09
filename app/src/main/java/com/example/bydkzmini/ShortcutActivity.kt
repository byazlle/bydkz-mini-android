package com.example.bydkzmini

import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 长按桌面图标的快捷入口：底部弹出一个小卡片，直接执行指令并显示结果，
 * 成功后自动收起，不进主界面。
 */
class ShortcutActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLogger.init(this)
        BydEngine.init(this)

        window.setGravity(Gravity.BOTTOM)
        window.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
        )

        val id = intent?.getStringExtra("cmd").orEmpty()
        if (id.isEmpty()) {
            finish()
            return
        }
        AppLogger.log("SHORTCUT", "桌面快捷方式触发 $id")

        setContent {
            MaterialTheme(colorScheme = AppScheme) {
                Surface(color = Color.Transparent) {
                    ShortcutPanel(id) { finish() }
                }
            }
        }
    }
}

@Composable
private fun ShortcutPanel(id: String, onClose: () -> Unit) {
    var running by remember { mutableStateOf(true) }
    var ok by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("正在下发…") }
    val label = labelOf(id)

    LaunchedEffect(id) {
        val result = withContext(Dispatchers.IO) { BydEngine.execute(id) }
        val success = result["ret"]?.toString() == "200"
        message = result["msg"]?.toString() ?: if (success) "操作成功" else "操作失败"
        ok = success
        running = false
        AppLogger.log("SHORTCUT", "$label($id) → $message")
        if (success) {
            delay(1200)
            onClose()
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (running) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(
                        if (ok) "成功" else "失败",
                        color = if (ok) OkGreen else MaterialTheme.colorScheme.error,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Text(
                message,
                fontSize = 14.sp,
                color = if (ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!running && !ok) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        onClick = onClose,
                    ) { Text("关闭") }
                }
            }
            if (running) {
                TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                    Text("取消", fontSize = 13.sp)
                }
            }
            Spacer(Modifier.size(4.dp))
        }
    }
}
