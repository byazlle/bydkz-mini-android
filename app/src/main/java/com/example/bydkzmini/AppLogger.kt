package com.example.bydkzmini

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 本地日志系统。
 * 位置：手机内部存储 /Download/BydkzMini/bydkz-mini.log（Android 10+ 通过 MediaStore 写入）。
 * 所有关键动作、失败原因、未捕获异常都会落盘，方便崩溃后定位。
 */
object AppLogger {
    private const val TAG = "BydkzMini"
    private const val SUBDIR = "BydkzMini"
    private const val FILENAME = "bydkz-mini.log"
    private var appContext: Context? = null
    private var mediaUri: Uri? = null
    private val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())

    fun init(context: Context) {
        appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                log("CRASH", "线程 ${thread.name} 未捕获异常：${Log.getStackTraceString(throwable)}")
            } catch (_: Exception) {
            }
            previous?.uncaughtException(thread, throwable)
        }
        log("APP", "日志系统已启动，位置：${logLocation()}")
    }

    fun log(tag: String, message: String) {
        val line = "${formatter.format(Date())} [$tag] $message\n"
        Log.d(TAG, line.trim())
        val ctx = appContext ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val uri = mediaUri ?: ensureMediaUri(ctx) ?: return
                ctx.contentResolver.openOutputStream(uri, "wa")?.use { it.write(line.toByteArray(Charsets.UTF_8)) }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), SUBDIR)
                if (!dir.exists()) dir.mkdirs()
                File(dir, FILENAME).appendText(line, Charsets.UTF_8)
            }
        } catch (e: Exception) {
            Log.w(TAG, "日志写入失败：${e.message}")
        }
    }

    fun logLocation(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "Download/$SUBDIR/$FILENAME"
        } else {
            @Suppress("DEPRECATION")
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "$SUBDIR/$FILENAME").absolutePath
        }

    private fun ensureMediaUri(ctx: Context): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, FILENAME)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$SUBDIR")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        mediaUri = uri
        return uri
    }
}
