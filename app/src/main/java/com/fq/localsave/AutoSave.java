package com.fq.localsave;

/**
 * 自动保存调度器 —— 让「下载完就直接落到本地」不需要用户点任何按钮。
 *
 * 为什么不能「抓一章存一章」：
 *   番茄下载是并发+乱序的，中途落盘会得到一本残缺且顺序错乱的书，
 *   而且导出过程要重写整个 txt（合并保存），频繁写盘又慢又费电。
 *
 * 所以采用「静默判定」：
 *   每抓到一章就 poke() 一次，把「最后一次抓取时间」往后推；
 *   后台守护线程每隔一秒看一次，如果距离最后一次抓取已经静默超过 N 秒，
 *   就认为宿主下完了 → 触发一次合并保存。
 *
 * 关键设计：
 *   - 单飞（同一时刻只有一个保存任务），避免并发重写同一个 txt
 *   - 保存期间新来的章节不会打断，保存完若又抓到新章会再排一次
 *   - 全程守护线程，绝不拖住宿主进程退出
 *   - 所有异常吞掉只记日志，不让宿主崩
 */
public final class AutoSave {

    /** 静默多久算「下完了」。默认 6 秒；宿主批量下载时这个值足够大 */
    private static final long IDLE_DEFAULT_MS = 6000L;
    /** 每次自动保存前，至少要有这么多「新增」章节才值得写一次 */
    private static final int MIN_NEW_CHAPTERS = 1;
    /** 兜底：单本书连续抓取超过这个时长还没静默，也强制存一次（防止一直有零星章节） */
    private static final long MAX_WAIT_MS = 10 * 60 * 1000L;

    private static volatile Thread worker;
    private static final Object LOCK = new Object();

    /** 待保存目标（每次 poke 都更新，取最后一次） */
    private static volatile String pendBookId;
    private static volatile String pendBookName;
    private static volatile long pendAt = 0L;
    /** 已经自动保存过的章数，用于「有没有新增」的判定 */
    private static volatile int lastSavedCount = 0;
    private static volatile String lastSavedBook = null;

    private AutoSave() {
    }

    /**
     * 抓到新章时调用。
     * 只做两件事：记下待保存的书、把定时器往后推。真正的保存交给 worker。
     */
    public static void poke(String bookId, String bookName) {
        if (!Store.cfgAuto()) return;
        if (bookId == null) return;
        pendBookId = bookId;
        if (Files.notEmpty(bookName)) pendBookName = bookName;
        pendAt = System.currentTimeMillis();
        ensureWorker();
    }

    private static void ensureWorker() {
        if (worker != null && worker.isAlive()) return;
        synchronized (LOCK) {
            if (worker != null && worker.isAlive()) return;
            worker = new Thread(new Runnable() {
                @Override
                public void run() {
                    loop();
                }
            }, "fq-autosave");
            worker.setDaemon(true);
            worker.start();
            Logs.i("自动保存已启用：静默 " + (Store.cfgAutoIdleSec()) + " 秒后自动合并落盘");
        }
    }

    private static void loop() {
        long armedAt = 0L;
        while (true) {
            try {
                Thread.sleep(1000L);
            } catch (InterruptedException e) {
                return;
            }
            try {
                if (!Store.cfgAuto()) {
                    armedAt = 0L;
                    continue;
                }
                String bookId = pendBookId;
                long at = pendAt;
                if (bookId == null || at <= 0L) {
                    armedAt = 0L;
                    continue;
                }
                if (armedAt == 0L) armedAt = at;

                long idleMs = Store.cfgAutoIdleSec() * 1000L;
                if (idleMs <= 0) idleMs = IDLE_DEFAULT_MS;

                long quiet = System.currentTimeMillis() - at;
                boolean done = quiet >= idleMs;
                boolean forced = System.currentTimeMillis() - armedAt >= MAX_WAIT_MS;
                if (!done && !forced) continue;

                // ── 判定完成，检查是否有新增 ──
                int total = Store.bufCount(bookId);
                int base = bookId.equals(lastSavedBook) ? lastSavedCount : 0;
                int fresh = total - base;
                if (total <= 0 || fresh < MIN_NEW_CHAPTERS) {
                    // 没有新内容：清空待办，继续等下一次
                    pendBookId = null;
                    pendAt = 0L;
                    armedAt = 0L;
                    continue;
                }

                // 先清待办再保存：保存期间新抓的章会重新 poke 排下一轮
                String name = pendBookName;
                pendBookId = null;
                pendAt = 0L;
                armedAt = 0L;

                Logs.i("自动保存：检测到《" + name + "》下载静默 " + (quiet / 1000) + " 秒，"
                        + "本次新增 " + fresh + " 章（缓冲共 " + total + " 章），开始合并落盘");
                String summary = Exporter.export(bookId, name, Store.order(bookId), null);
                Logs.i("自动保存完成：" + summary.replace('\n', ' '));

                lastSavedBook = bookId;
                lastSavedCount = Store.bufCount(bookId);

                // 给个轻提示（有前台 Activity 才弹，后台静默）
                try {
                    android.app.Activity a = Store.current();
                    if (a != null) Toast.show(a, "已自动保存《" + (name == null ? "" : name) + "》");
                } catch (Throwable ignore) {
                }
            } catch (Throwable t) {
                Logs.e("自动保存循环异常", t);
                try {
                    Thread.sleep(3000L);
                } catch (InterruptedException ignore) {
                    return;
                }
            }
        }
    }

    /** 用户手动保存后同步一下基线，避免自动保存再重复写一遍 */
    public static void markSaved(String bookId, int count) {
        lastSavedBook = bookId;
        lastSavedCount = count;
    }
}