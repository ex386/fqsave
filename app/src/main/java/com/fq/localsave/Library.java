package com.fq.localsave;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 本地书库：把「已经导出的 txt」读回来，拆成章，再和新抓到的章合并。
 *
 * 为什么需要它：
 *   番茄的「下载」是增量更新 —— 追更的书每次只下新章节。如果每次保存都直接
 *   覆盖 txt，之前下的几十万字就没了。所以保存前必须先读旧文件、按章拆开、
 *   和新章合并，再整体写回。
 *
 * 拆分依据：导出格式是我们自己定的，天然可解析 ——
 *     《书名》
 *     导出时间 ....  共 N 章
 *     ──────────────────────────────
 *
 *     第一章 标题            ← 章节标题行（独占一行，前面没有缩进）
 *     正文段落……             ← 正文
 *     ［插图］               ← 插图占位
 *
 *   判定「这一行是标题」用 Xhtml.titleKey() 归一化后比对：
 *   只要它在「已知标题集合」里，就认为是一章的边界。这样即使标题里混了
 *   「第3章」/「第三章」两种写法也能对上。
 *
 * 合并策略（关键）：
 *   - 旧章 + 新章按标题键去重；同名章取「正文更长」的那份
 *     （番茄会修文，新抓到的通常更全；但用户手动补过的旧文也不能被吞）
 *   - 排序：新章自带宿主序号/第N章，旧章保留原有相对顺序
 *   - 结果稳定：同一批输入两次合并，输出完全一致（幂等）
 */
public final class Library {

    /** 解析出来的一章 */
    public static final class Chap {
        public String title;
        public String key;          // Xhtml.titleKey(title)
        public int ord;             // 标题里的「第N章」，-1 = 无
        public final StringBuilder body = new StringBuilder(4096);
        /** 正文非空白字符数，用于「谁更全」的比较 */
        public int chars;

        public boolean isEmpty() {
            return chars == 0;
        }
    }

    private Library() {
    }

    // ══════════════════════════════════════════════════════════
    //  解析已有 txt
    // ══════════════════════════════════════════════════════════

    /**
     * 把旧 txt 拆成章。
     *
     * @param txt        旧文件全文；null / 空 → 返回空列表
     * @param titleHints 已知标题集合（归一化后的 titleKey），来自本次要写的新章。
     *                   旧文件的章标题只要命中这个集合就一定是边界；
     *                   没命中时退化成「看起来像标题」的启发式判定。
     * @return 按文件中原顺序排列的章节
     */
    public static List<Chap> parse(String txt, Set<String> titleHints) {
        List<Chap> out = new ArrayList<Chap>();
        if (txt == null || txt.isEmpty()) return out;
        if (titleHints == null) titleHints = new LinkedHashSet<String>();

        String[] lines = txt.split("\n", -1);
        Chap cur = null;
        boolean headerDone = false;
        int headerLines = 0;

        for (String raw : lines) {
            String line = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;

            // ── 头部：书名 / 导出时间 / 分隔线，直到第一条空行 ──
            if (!headerDone) {
                if (line.trim().isEmpty()) {
                    // 头部结束（分隔线后跟一个空行）
                    if (headerLines >= 2) {
                        headerDone = true;
                        continue;
                    }
                    continue;
                }
                if (isHeaderLine(line)) {
                    headerLines++;
                    continue;
                }
                headerDone = true;
                // 落到下面按正文/标题处理
            }

            if (line.trim().isEmpty()) {
                // 空行：只保留「段落间隔」语义，连续空行压成一个。
                // 这里必须压掉，否则每轮「读旧→写回」都会多一个换行，
                // 幂等性就没了（实测过：尾部空行会无限增长）。
                if (cur != null && cur.body.length() > 0
                        && cur.body.charAt(cur.body.length() - 1) != '\n') {
                    cur.body.append('\n');
                }
                continue;
            }

            if (isTitleLine(line, titleHints)) {
                // 新的一章开始
                if (cur != null) {
                    trimTail(cur);
                    cur.chars = Xhtml.nonWsLen(cur.body.toString());
                    out.add(cur);
                }
                cur = new Chap();
                cur.title = line.trim();
                cur.key = Xhtml.titleKey(cur.title);
                cur.ord = Xhtml.ordinal(cur.title);
                continue;
            }

            if (cur == null) {
                // 头部没识别出来、上来就是正文：造一个无名章兜住，绝不丢内容
                cur = new Chap();
                cur.title = "";
                cur.key = "";
                cur.ord = -1;
            }
            cur.body.append(line).append('\n');
        }
        if (cur != null) {
            trimTail(cur);
            cur.chars = Xhtml.nonWsLen(cur.body.toString());
            out.add(cur);
        }
        return out;
    }

    /**
     * 去掉正文尾部的连续换行，只留到「最后一个非空行 + 一个换行」。
     *
     * 这是幂等性的关键：render 会在每章后面固定补一个空行（即两个 \n），
     * 如果不在这里削掉，下一次 parse 就会把空行当内容再累加进去，
     * 反复「读旧→写回」后文件会越来越长。
     */
    private static void trimTail(Chap c) {
        int n = c.body.length();
        while (n > 0 && c.body.charAt(n - 1) == '\n') n--;
        c.body.setLength(n);
        if (c.body.length() > 0) c.body.append('\n');
    }

    /** 导出头部：书名行 / 导出时间行 / 分隔线 */
    private static boolean isHeaderLine(String line) {
        String t = line.trim();
        if (t.isEmpty()) return false;
        if (t.startsWith("《") && t.endsWith("》")) return true;
        if (t.startsWith("导出时间")) return true;
        // 分隔线：一排 ─ 或 -
        int dash = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '─' || c == '-' || c == '=' || c == '—') dash++;
        }
        return dash >= 10 && dash >= t.length() - 2;
    }

    /**
     * 这一行是章标题吗？
     *
     * 三级判定，从确定到保守：
     *   ① 归一化后命中已知标题集合 → 是（最可靠，新章旧章都能对上）
     *   ② 长得像「第N章/节/回/卷」且不太长 → 是（旧文件里特有、本次没重下的章）
     *   ③ 否则不是
     *
     * 注意 ② 必须够严：正文里偶尔也有「第三章」开头的句子，
     * 所以额外要求「行短」且「不以标点结尾」。
     */
    private static boolean isTitleLine(String line, Set<String> hints) {
        String t = line.trim();
        if (t.isEmpty()) return false;
        // 插图占位不是标题
        if (t.startsWith("［插图］") || t.startsWith("[插图]")) return false;

        String k = Xhtml.titleKey(t);
        if (!k.isEmpty() && hints.contains(k)) return true;

        // ② 启发式：短 + 有「第N章」前缀 + 不以句号/逗号等结尾
        if (t.length() <= 40 && Xhtml.looksLikeChapterTitle(t)) {
            char last = t.charAt(t.length() - 1);
            if (last == '。' || last == '，' || last == '、' || last == '；'
                    || last == '：' || last == '”' || last == '…') {
                return false;
            }
            return true;
        }
        return false;
    }

    // ══════════════════════════════════════════════════════════
    //  合并
    // ══════════════════════════════════════════════════════════

    /**
     * 合并旧章与新章。
     *
     * @param oldChaps 旧文件里拆出来的章（按原顺序）
     * @param newChaps 本次新导出的章（已按权威顺序排好）
     * @return 合并后的章列表
     */
    public static List<Chap> merge(List<Chap> oldChaps, List<Chap> newChaps) {
        boolean oldEmpty = oldChaps == null || oldChaps.isEmpty();

        // 本次新章的标题集合 → 供旧文件解析时当 hint
        Set<String> newKeys = new LinkedHashSet<String>();
        if (newChaps != null) {
            for (Chap c : newChaps) {
                if (c.key != null && !c.key.isEmpty()) newKeys.add(c.key);
            }
        }

        if (oldEmpty) {
            List<Chap> only = new ArrayList<Chap>();
            if (newChaps != null) only.addAll(newChaps);
            return only;
        }

        // ① 先按 key 建索引：key → 章
        Map<String, Chap> byKey = new LinkedHashMap<String, Chap>();
        List<Chap> result = new ArrayList<Chap>(oldChaps.size() + (newChaps == null ? 0 : newChaps.size()));

        for (Chap c : oldChaps) {
            String k = keyOf(c);
            if (k.isEmpty()) {
                result.add(c);
                continue;
            }
            Chap exist = byKey.get(k);
            if (exist == null) {
                byKey.put(k, c);
                result.add(c);
            } else {
                // 旧文件里自己就有重复章 —— 留更全的那份，位置不动
                if (c.chars > exist.chars) {
                    exist.title = c.title;
                    exist.body.setLength(0);
                    exist.body.append(c.body);
                    exist.chars = c.chars;
                }
            }
        }

        // ② 新章逐条并入
        int appended = 0, replaced = 0, skipped = 0;
        if (newChaps != null) {
            for (Chap n : newChaps) {
                String k = keyOf(n);
                if (k.isEmpty()) {
                    // 没标题的新章：按顺序追加
                    result.add(n);
                    appended++;
                    continue;
                }
                Chap old = byKey.get(k);
                if (old == null) {
                    byKey.put(k, n);
                    result.add(n);
                    appended++;
                } else if (n.chars > old.chars) {
                    // 新章更全（作者修文 / 之前只抓到半章）→ 原地替换，不动顺序
                    old.title = n.title;
                    old.body.setLength(0);
                    old.body.append(n.body);
                    old.chars = n.chars;
                    replaced++;
                } else {
                    skipped++;
                }
            }
        }

        Logs.i("合并：旧 " + oldChaps.size() + " 章 + 新 " + (newChaps == null ? 0 : newChaps.size())
                + " 章 → 追加 " + appended + " 章 / 更新 " + replaced + " 章 / 跳过 " + skipped
                + " 章 = 共 " + result.size() + " 章");

        // ③ 如果新章自带权威序号，而旧章也有序号，就整体按序号重排
        //    这样「中间插入的章节」也能落到正确位置
        if (hasOrdinal(result)) {
            result = sortByOrdinal(result);
        }
        return result;
    }

    private static String keyOf(Chap c) {
        if (c == null) return "";
        if (c.key != null && !c.key.isEmpty()) return c.key;
        String k = Xhtml.titleKey(c.title);
        c.key = k;
        return k;
    }

    private static boolean hasOrdinal(List<Chap> list) {
        int withOrd = 0;
        for (Chap c : list) if (c.ord > 0) withOrd++;
        if (list.isEmpty()) return false;
        // 与 Store.order 的口径一致：覆盖率 90% 以上才敢用
        return withOrd >= Math.max(1, (int) (list.size() * 0.9));
    }

    /**
     * 按「第N章」的 N 稳定排序。
     * 没有序号的章（楔子、番外）保持原位：用「最近一个有序号的章的序号」当基准，
     * 保证它们不会被甩到开头或结尾。
     */
    private static List<Chap> sortByOrdinal(List<Chap> list) {
        final List<Chap> src = new ArrayList<Chap>(list);
        // 给每章算一个浮点排序键：有序号用序号，没序号沿用前一个
        final double[] key = new double[src.size()];
        double last = 0;
        for (int i = 0; i < src.size(); i++) {
            Chap c = src.get(i);
            if (c.ord > 0) {
                last = c.ord;
                key[i] = c.ord;
            } else {
                // 无序号：挂在上一章后面一点点
                key[i] = last + 0.001 * (i + 1);
            }
        }
        Integer[] idx = new Integer[src.size()];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        final double[] kk = key;
        java.util.Arrays.sort(idx, new java.util.Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                int r = Double.compare(kk[a], kk[b]);
                return r != 0 ? r : Integer.compare(a, b);   // 稳定
            }
        });
        List<Chap> out = new ArrayList<Chap>(src.size());
        for (Integer i : idx) out.add(src.get(i));
        return out;
    }

    // ══════════════════════════════════════════════════════════
    //  写出
    // ══════════════════════════════════════════════════════════

    /** 渲染成 txt 全文（头部 + 逐章） */
    public static String render(String bookName, String stamp, List<Chap> chaps) {
        StringBuilder sb = new StringBuilder(1 << 18);
        sb.append("《").append(bookName).append("》\n")
                .append("导出时间 ").append(stamp)
                .append("　共 ").append(chaps.size()).append(" 章\n")
                .append("──────────────────────────────\n\n");
        for (Chap c : chaps) {
            if (c.title != null && !c.title.isEmpty()) sb.append(c.title).append('\n');
            sb.append(c.body);
            if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
            sb.append('\n');
        }
        return sb.toString();
    }
}
