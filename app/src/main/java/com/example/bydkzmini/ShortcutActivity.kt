package com.example.bydkzmini

import android.app.Activity
import android.os.Bundle
import android.widget.Toast

/**
 * 长按桌面图标 → 快捷方式入口。
 * 只负责发一条指令、提示结果、立刻退出，不显示界面。
 */
class ShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLogger.init(this)
        BydEngine.init(this)
        val id = intent?.getStringExtra("cmd").orEmpty()
        if (id.isEmpty()) {
            finish()
            return
        }
        val label = labelOf(id)
        Thread {
            val result = BydEngine.execute(id)
            val msg = result["msg"]?.toString() ?: ""
            AppLogger.log("SHORTCUT", "$label($id) → $msg")
            runOnUiThread {
                Toast.makeText(this, "$label：$msg", Toast.LENGTH_SHORT).show()
                finish()
            }
        }.start()
    }
}
