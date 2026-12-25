package com.fq.localsave;

import android.app.Activity;
import android.content.ContentResolver;
import android.net.Uri;
import android.os.Bundle;

import java.util.List;

/**
 * 导出入口：从「我的下载」页点「导出」到真正落盘。
 *
 * 两个步骤：
 *   1. 读设置（模块 app 的 ContentProvider，作者：com.fq.localsave.settings）
 *   2. 按设置里的导出方式取章节正文：
 *        方式 0 = 读宿主已下载缓存（ReaderDownloadMgr 系）
 *        方式 1 = 用现有的抓取缓冲（Hooks 已经在后台把章节抓进 Store.BUF）
 *   3. 调 Exporter 落盘
 *
 * 注意：这个类跑在番茄进程（hook 侧），读不到模块 app 的内存，只能通过
 * ContentResolver 读设置；章节数据来自番茄进程内的 Store.BUF。
 */
final class Export {

    private static final String AUTH = "com.fq.localsave.settings";
    private static final Uri URI = Uri.parse("content://" + AUTH + "/cfg");

    private Export() {
    }

    static void run(final Activity act, final String bookName) {
        Store.pool().execute(new Runnable() {
            @Override
            public void run() {
                try {
                    doRun(act, bookName);
                } catch (Throwable t) {
                    Logs.e("Export.run", t);
                }
            }
        });
    }

    private static void doRun(Activity act, String bookName) {
        Cfg c = readCfg();
        Logs.i("Export: 设置 mode=" + c.mode + " idle=" + c.idle
                + " html=" + c.html + " images=" + c.images);

        // 找书：优先用书名，其次用 Store.lastBookId/lastBookName
        String bookId = Store.lastBookId;
        String book = bookName != null && !bookName.isEmpty() ? bookName : Store.lastBookName;
        int n = Store.bufCount(bookId);
        Logs.i("Export: 书=" + book + " bookId=" + bookId + " 缓冲 " + n + " 章");

        if (n <= 0) {
            // 缓存里没章：提示用户先在阅读页翻几章/下载，或去点宿主的下载
            if (act != null) {
                Toast.show(act, "还没抓到这本书的章节。先去阅读页翻几章（模块会后台缓存），或先在番茄里下载");
            }
            return;
        }

        if (c.mode == 0) {
            // 方式 0：读宿主已下载缓存
            int got = CachedReader.pull(bookId);
            Logs.i("Export: 方式 0 从宿主缓存拉到 " + got + " 章");
            if (got <= 0) {
                Logs.w("Export: 宿主缓存没拉到章节，回退方式 1");
            }
        }

        if (act != null) Toast.show(act, "开始导出《" + book + "》…");
        Store.setInt("export_running", 1);
        Store.setInt("export_progress", 0);
        Store.setStr("export_msg", "导出中");

        Store.Order od = Store.order(bookId);
        String summary = Exporter.export(bookId, book, od, new Exporter.Prog() {
            @Override
            public void set(int percent, String text) {
                Store.setInt("export_progress", percent);
                Store.setStr("export_msg", text == null ? "" : text);
            }
        });

        Store.setInt("export_running", 0);
        Store.setStr("export_msg", summary);
        Logs.i("Export 完成: " + summary.replace('\n', ' '));
        if (act != null) Toast.show(act, summary.length() > 120 ? summary.substring(0, 120) : summary);
    }

    // ══════════════════════════════════════════════════════════
    //  读模块 app 的设置（ContentProvider）
    // ══════════════════════════════════════════════════════════

    static final class Cfg {
        int mode = 1;
        int idle = 6;
        boolean html = true;
        boolean images = true;
        boolean auto = true;
    }

    private static Cfg readCfg() {
        Cfg c = new Cfg();
        // 先拿本地 SharedPreferences（宿主进程自己的，作为兜底）
        c.mode = Store.cfgExportMode();
        c.idle = Store.cfgAutoIdleSec();
        c.html = Store.cfgHtml();
        c.images = Store.cfgImages();
        c.auto = Store.cfgAuto();
        try {
            android.content.Context ctx = Store.app();
            if (ctx == null) return c;
            int code = -1;
            try {
                code = ctx.checkUriPermission(URI, android.os.Process.myPid(),
                        android.os.Process.myUid(), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Throwable ignore) {
            }
            ContentResolver cr = ctx.getContentResolver();
            Bundle b = cr.call(URI, "read", null, null);
            if (b != null) {
                if (b.containsKey("mode")) c.mode = b.getInt("mode", c.mode);
                if (b.containsKey("idle")) c.idle = b.getInt("idle", c.idle);
                if (b.containsKey("html")) c.html = b.getBoolean("html", c.html);
                if (b.containsKey("images")) c.images = b.getBoolean("images", c.images);
                if (b.containsKey("auto")) c.auto = b.getBoolean("auto", c.auto);
                Logs.i("Export: 读到模块设置 mode=" + c.mode + " idle=" + c.idle);
            }
        } catch (Throwable t) {
            Logs.w("Export: 读模块设置失败，用宿主侧兜底: " + t);
        }
        // 写回宿主侧，让 Exporter 用同一套
        Store.setBool("html", c.html);
        Store.setBool("images", c.images);
        Store.setBool("auto", c.auto);
        Store.setInt("auto_idle", c.idle);
        Store.setInt("export_mode", c.mode);
        return c;
    }
}
