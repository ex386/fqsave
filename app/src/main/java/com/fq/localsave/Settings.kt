package com.fq.localsave

import android.content.Context

/**
 * 模块 app 自己的配置（存在模块进程 SharedPreferences）。
 *
 * 番茄进程（hook 侧）要读这些配置，由 [SettingsProvider] 以 ContentProvider 方式暴露；
 * 反过来番茄侧要改，也是通过它写回来 —— 这样「设置页只在模块 app 里」这个约束成立。
 */
object Settings {

    private const val PREF = "fq_settings"

    const val KEY_MODE = "export_mode"        // 0=读宿主已下载缓存，1=重新解密
    const val KEY_IDLE = "auto_idle"          // 自动保存静默判定（秒）
    const val KEY_HTML = "html"               // 导出 HTML（每章一个文件）
    const val KEY_IMAGES = "images"           // 导出插图
    const val KEY_AUTO = "auto"               // 自动保存

    data class Cfg(
        val mode: Int = 1,
        val idle: Int = 6,
        val html: Boolean = true,
        val images: Boolean = true,
        val auto: Boolean = true
    )

    fun read(ctx: Context): Cfg {
        val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        return Cfg(
            mode = p.getInt(KEY_MODE, 1),
            idle = p.getInt(KEY_IDLE, 6),
            html = p.getBoolean(KEY_HTML, true),
            images = p.getBoolean(KEY_IMAGES, true),
            auto = p.getBoolean(KEY_AUTO, true)
        )
    }

    fun write(ctx: Context, c: Cfg) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putInt(KEY_MODE, c.mode)
            .putInt(KEY_IDLE, c.idle)
            .putBoolean(KEY_HTML, c.html)
            .putBoolean(KEY_IMAGES, c.images)
            .putBoolean(KEY_AUTO, c.auto)
            .apply()
    }
}
