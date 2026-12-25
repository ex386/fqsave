package com.fq.localsave

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri

/**
 * 把模块设置暴露给番茄进程（hook 侧）。
 *
 * 宿主侧用 ContentResolver.call() 读：
 *   content://com.fq.localsave.settings/cfg   call("read")  -> Bundle{mode, idle, html, images, auto}
 *   content://com.fq.localsave.settings/cfg   call("write", ..args..)
 *
 * 用 call（而不是 query）是为了避免拼 Uri 字符串，代码也短。
 * 这个 provider exported=true，任何应用可读（本来就只是几个开关，没有隐私）。
 */
class SettingsProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: android.os.Bundle?): android.os.Bundle {
        val ctx = context ?: return android.os.Bundle()
        val out = android.os.Bundle()
        when (method) {
            "read" -> {
                val c = Settings.read(ctx)
                out.putInt("mode", c.mode)
                out.putInt("idle", c.idle)
                out.putBoolean("html", c.html)
                out.putBoolean("images", c.images)
                out.putBoolean("auto", c.auto)
            }
            "write" -> {
                if (extras != null) {
                    val cur = Settings.read(ctx)
                    Settings.write(
                        ctx,
                        cur.copy(
                            mode = extras.getInt("mode", cur.mode),
                            idle = extras.getInt("idle", cur.idle),
                            html = extras.getBoolean("html", cur.html),
                            images = extras.getBoolean("images", cur.images),
                            auto = extras.getBoolean("auto", cur.auto)
                        )
                    )
                }
            }
        }
        return out
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, sa: Array<out String>?, so: String?): Cursor? =
        null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, sa: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, sa: Array<out String>?): Int = 0
}
