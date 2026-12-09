package com.example.bydkzmini

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/**
 * 桌面图标长按（Android 7.1+）：动态快捷方式，内容跟随「常用功能」的前四个。
 * 设置页调整顺序/增删后立即同步。
 */
object Shortcuts {
    private const val ACTION = "com.example.bydkzmini.SHORTCUT"
    private const val MAX_SHORTCUTS = 4

    fun sync(context: Context, ids: List<String>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        val picked = ids.take(MAX_SHORTCUTS)
        if (picked.isEmpty()) return
        val shortcutList = picked.mapIndexed { index, id ->
            ShortcutInfoCompat.Builder(context, "cmd_$id")
                .setShortLabel(labelOf(id))
                .setLongLabel(labelOf(id))
                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut))
                .setIntent(
                    Intent(context, ShortcutActivity::class.java)
                        .setAction(ACTION)
                        .putExtra("cmd", id),
                )
                .setRank(index)
                .build()
        }
        try {
            ShortcutManagerCompat.setDynamicShortcuts(context, shortcutList)
            AppLogger.log("SHORTCUT", "桌面快捷方式已同步：${picked.joinToString(",")}")
        } catch (e: Exception) {
            AppLogger.log("SHORTCUT", "快捷方式同步失败：${e.message}")
        }
    }
}
