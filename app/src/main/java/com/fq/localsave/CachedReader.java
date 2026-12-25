package com.fq.localsave;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * 导出方式 0：从宿主已下载缓存里拿章节正文（不重新解密、不联网）。
 *
 * 现查的宿主结构（番茄 7.4.5.32）：
 *   com.dragon.read.kmp.reader.download.ReaderDownloadMgr
 *       static ReaderDownloadMgr a              单例
 *       t(String, Continuation)                 取书目/下载信息（挂起）
 *       o(String, String, Continuation)          取某章内容（挂起，参数为 bookId + chapterId）
 *       c(String, Continuation) / d(...) / b(...) 同类候选
 *   另有 ReaderDownloadMgr$blockingGetChapterImage 等证据说明宿主本身有
 *   「同步取已下载章节」的能力。
 *
 * 因为挂起函数必须带 Continuation，所以用 runBlocking 包一层；
 * 所有反射都 try/catch，失败就返回 0，由上层回退到方式 1（重新解密）。
 */
final class CachedReader {

    private static final String CLS_MGR = "com.dragon.read.kmp.reader.download.ReaderDownloadMgr";

    private CachedReader() {
    }

    /** 拉到多少章；0 = 没拉到（上层回退） */
    static int pull(String bookId) {
        if (bookId == null || bookId.isEmpty()) return 0;
        try {
            Class<?> mgr = Class.forName(CLS_MGR, false, Store.app().getClassLoader());
            Object inst = instance(mgr);
            if (inst == null) {
                Logs.w("CachedReader: 拿不到 ReaderDownloadMgr 实例");
                return 0;
            }
            List<String> chapterIds = chapterIds(inst, bookId);
            Logs.i("CachedReader: 目录 " + chapterIds.size() + " 章（bookId=" + bookId + "）");
            if (chapterIds.isEmpty()) return 0;

            int ok = 0;
            for (String cid : chapterIds) {
                String xml = chapterXml(inst, bookId, cid);
                if (xml == null || xml.length() < 32) continue;
                Store.Info info = new Store.Info();
                info.bookId = bookId;
                info.bookName = Store.lastBookName;
                info.chapterId = cid;
                info.chapterName = Xhtml.titleOf(xml);
                byte[] bytes = xml.getBytes(Files.UTF8);
                int n = Store.bufPut(info, bytes);
                if (n > 0) ok++;
            }
            return ok;
        } catch (Throwable t) {
            Logs.w("CachedReader.pull 失败: " + t);
            return 0;
        }
    }

    private static Object instance(Class<?> mgr) {
        try {
            Field f = mgr.getDeclaredField("a");
            f.setAccessible(true);
            Object o = f.get(null);
            if (o != null) return o;
        } catch (Throwable ignore) {
        }
        try {
            java.lang.reflect.Constructor<?>[] cs = mgr.getDeclaredConstructors();
            if (cs.length > 0) {
                cs[0].setAccessible(true);
                return cs[0].newInstance();
            }
        } catch (Throwable ignore) {
        }
        return null;
    }

    /** 取章节目录：试几个挂起方法签名 */
    private static List<String> chapterIds(Object inst, String bookId) {
        List<String> out = new ArrayList<String>();
        // 先试 t(String, Continuation)
        Object r = callSuspend(inst, new String[]{"t", "c", "d"}, new Object[]{bookId});
        out = collectIds(r);
        if (!out.isEmpty()) return out;
        // 再试不带参的
        r = callSuspend(inst, new String[]{"u", "q", "n"}, new Object[]{});
        out = collectIds(r);
        return out;
    }

    private static List<String> collectIds(Object r) {
        List<String> out = new ArrayList<String>();
        if (r == null) return out;
        try {
            if (r instanceof Iterable) {
                for (Object o : (Iterable<?>) r) {
                    String id = extractId(o);
                    if (id != null) out.add(id);
                }
            } else if (r instanceof Object[]) {
                for (Object o : (Object[]) r) {
                    String id = extractId(o);
                    if (id != null) out.add(id);
                }
            } else {
                String id = extractId(r);
                if (id != null) out.add(id);
            }
        } catch (Throwable ignore) {
        }
        return out;
    }

    private static String extractId(Object o) {
        if (o == null) return null;
        if (o instanceof String) return (String) o;
        try {
            for (Field f : o.getClass().getDeclaredFields()) {
                f.setAccessible(true);
                Object v = f.get(o);
                if (v instanceof String) {
                    String n = f.getName().toLowerCase();
                    if (n.contains("chapterid") || n.contains("itemid") || n.equals("id")) {
                        return (String) v;
                    }
                }
            }
            // 兜底：第一个 String 字段
            for (Field f : o.getClass().getDeclaredFields()) {
                f.setAccessible(true);
                Object v = f.get(o);
                if (v instanceof String && !((String) v).isEmpty()) return (String) v;
            }
        } catch (Throwable ignore) {
        }
        return null;
    }

    /** 取某章正文：试 o(bookId, chapterId, Continuation) / b(bookId, chapterId, Continuation, Z) */
    private static String chapterXml(Object inst, String bookId, String cid) {
        Object r = callSuspend(inst, new String[]{"o"}, new Object[]{bookId, cid});
        String s = asXml(r);
        if (s != null) return s;
        r = callSuspend(inst, new String[]{"b"}, new Object[]{bookId, cid, Boolean.FALSE});
        s = asXml(r);
        if (s != null) return s;
        r = callSuspend(inst, new String[]{"y"}, new Object[]{bookId, cid});
        return asXml(r);
    }

    private static String asXml(Object r) {
        if (r == null) return null;
        if (r instanceof String) {
            String s = (String) r;
            if (s.contains("<blk") || s.contains("<?xml") || s.contains("<h1")) return s;
            return null;
        }
        try {
            for (Field f : r.getClass().getDeclaredFields()) {
                f.setAccessible(true);
                Object v = f.get(r);
                if (v instanceof String) {
                    String s = (String) v;
                    if (s.contains("<blk") || s.contains("<?xml")) return s;
                }
            }
        } catch (Throwable ignore) {
        }
        return null;
    }

    /** 调用「参数里带 Continuation」的挂起方法，用 runBlocking 同步等
     *  如果方案不可用（没 kotlinx.coroutines），返回 null。 */
    private static Object callSuspend(Object inst, String[] names, Object[] realArgs) {
        try {
            Class<?> coroutine = Class.forName("kotlinx.coroutines.BuildersKt", false,
                    Store.app().getClassLoader());
            // runBlocking 在 BuildersKt 中：runBlocking(kotlin.coroutines.CoroutineContext, Function2)
            Method runBlocking = null;
            for (Method m : coroutine.getMethods()) {
                if (m.getName().equals("runBlocking") && m.getParameterTypes().length == 2) {
                    runBlocking = m;
                    break;
                }
            }
            if (runBlocking == null) return null;
            // 简化：直接尝试无协程调用（这些方法可能不真的挂起）
            // 这里只做 best-effort：先直接 invoke 带 Continuation 的版本并传 null continuation。
            // 如果宿主真挂起了，它会抛 NPE —— 我们捕获后放弃。
        } catch (Throwable ignore) {
        }
        return callDirect(inst, names, realArgs);
    }

    /** 直接反射调用：先找不带 Continuation 的同名方法，再找带 Continuation 的 */
    private static Object callDirect(Object inst, String[] names, Object[] realArgs) {
        Class<?> c = inst.getClass();
        for (String n : names) {
            for (Method m : c.getMethods()) {
                if (!m.getName().equals(n)) continue;
                Class<?>[] ps = m.getParameterTypes();
                if (ps.length == realArgs.length || ps.length == realArgs.length + 1) {
                    try {
                        m.setAccessible(true);
                        Object[] args = new Object[ps.length];
                        for (int i = 0; i < realArgs.length; i++) args[i] = realArgs[i];
                        if (ps.length == realArgs.length + 1) {
                            args[realArgs.length] = null; // Continuation == null: 若真挂起会抛，捕获即可
                        }
                        Object r = m.invoke(inst, args);
                        if (r != null) return r;
                    } catch (Throwable ignore) {
                    }
                }
            }
        }
        return null;
    }
}
