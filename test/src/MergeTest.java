package com.fq.localsave;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 验证「增量合并保存」的核心行为。
 *
 * 这是本次改造最容易出错的地方：一旦合并逻辑写错，用户几十万字的旧书
 * 会被新下载的几章覆盖掉。所以这里把关键场景全钉一遍。
 */
public class MergeTest {
    static int pass = 0, fail = 0;

    static Library.Chap chap(String title, String body) {
        Library.Chap c = new Library.Chap();
        c.title = title;
        c.key = Xhtml.titleKey(title);
        c.ord = Xhtml.ordinal(title);
        c.body.append(body);
        if (!body.endsWith("\n")) c.body.append('\n');
        c.chars = Xhtml.nonWsLen(c.body.toString());
        return c;
    }

    static List<Library.Chap> list(Library.Chap... cs) {
        List<Library.Chap> l = new ArrayList<Library.Chap>();
        for (Library.Chap c : cs) l.add(c);
        return l;
    }

    static void ok(String name, boolean cond, String detail) {
        if (cond) {
            pass++;
            System.out.println("  ✔ " + name);
        } else {
            fail++;
            System.out.println("  ✘ " + name + "  " + detail);
        }
    }

    /** 渲染 → 解析，模拟真实的一次「读旧文件」 */
    static List<Library.Chap> roundTrip(List<Library.Chap> chaps, Set<String> hints) {
        String txt = Library.render("测试书", "2024-01-01 00:00:00", chaps);
        return Library.parse(txt, hints);
    }

    public static void main(String[] a) {
        // ────────────────────────────────────────────────
        System.out.println("【1. 首次保存：无旧文件 → 全部写入】");
        {
            List<Library.Chap> news = list(
                    chap("第一章 开始", "正文一。\n正文二。"),
                    chap("第二章 继续", "正文三。"));
            List<Library.Chap> merged = Library.merge(new ArrayList<Library.Chap>(), news);
            ok("章数 = 2", merged.size() == 2, "实际 " + merged.size());
            ok("顺序保持", merged.get(0).title.contains("第一章")
                    && merged.get(1).title.contains("第二章"), "");
        }

        // ────────────────────────────────────────────────
        System.out.println("【2. 更新保存：旧 2 章 + 新 2 章（含 1 新）→ 不覆盖旧章】");
        {
            List<Library.Chap> olds = list(
                    chap("第一章 开始", "旧正文一。"),
                    chap("第二章 继续", "旧正文二。"));
            // 模拟「读回来」：旧文件确实能被解析成 2 章
            Set<String> hints = new LinkedHashSet<String>();
            hints.add(Xhtml.titleKey("第一章 开始"));
            hints.add(Xhtml.titleKey("第二章 继续"));
            List<Library.Chap> parsedOld = roundTrip(olds, hints);
            ok("旧文件解析出 2 章", parsedOld.size() == 2, "实际 " + parsedOld.size());

            List<Library.Chap> news = list(
                    chap("第二章 继续", "旧正文二。"),               // 重复
                    chap("第三章 转折", "全新正文。"));              // 新增
            List<Library.Chap> merged = Library.merge(parsedOld, news);
            ok("合并后 = 3 章（旧 2 + 新 1）", merged.size() == 3, "实际 " + merged.size());
            ok("第一章正文没被吞", merged.get(0).body.toString().contains("旧正文一"), "");
            ok("第三章已追加在末尾", merged.get(2).title.contains("第三章"), "");
        }

        // ────────────────────────────────────────────────
        System.out.println("【3. 旧文件有 10 章，本次只抓到 1 章 → 旧 10 章必须全保留】");
        {
            List<Library.Chap> olds = new ArrayList<Library.Chap>();
            for (int i = 1; i <= 10; i++) {
                olds.add(chap("第" + i + "章 标题" + i, "正文" + i + "。"));
            }
            Set<String> hints = new LinkedHashSet<String>();
            for (Library.Chap c : olds) hints.add(c.key);
            hints.add(Xhtml.titleKey("第11章 新的一章"));
            List<Library.Chap> parsedOld = roundTrip(olds, hints);
            ok("旧文件解析出 10 章", parsedOld.size() == 10, "实际 " + parsedOld.size());

            List<Library.Chap> merged = Library.merge(parsedOld,
                    list(chap("第11章 新的一章", "新正文。")));
            ok("合并后 = 11 章", merged.size() == 11, "实际 " + merged.size());
            ok("第 1 章仍在", merged.get(0).title.contains("第1章"), merged.get(0).title);
            ok("第 10 章仍在", merged.get(9).title.contains("第10章"), merged.get(9).title);
            ok("第 11 章在末尾", merged.get(10).title.contains("第11章"), merged.get(10).title);
        }

        // ────────────────────────────────────────────────
        System.out.println("【4. 同一章新内容更长（作者修文）→ 替换成本次内容】");
        {
            List<Library.Chap> olds = list(chap("第一章 开始", "短。"));
            Set<String> hints = new LinkedHashSet<String>();
            hints.add(Xhtml.titleKey("第一章 开始"));
            List<Library.Chap> parsedOld = roundTrip(olds, hints);

            List<Library.Chap> merged = Library.merge(parsedOld,
                    list(chap("第一章 开始", "这是一段被作者改长了很多很多的新正文内容。")));
            ok("章数仍为 1", merged.size() == 1, "实际 " + merged.size());
            ok("内容已更新为新版", merged.get(0).body.toString().contains("改长了很多"), 
                    merged.get(0).body.toString());
        }

        // ────────────────────────────────────────────────
        System.out.println("【5. 同一章新内容更短（抓到残章）→ 保留旧的长内容】");
        {
            List<Library.Chap> olds = list(chap("第一章 开始", "这是一段完整的长正文，绝对不能丢。"));
            Set<String> hints = new LinkedHashSet<String>();
            hints.add(Xhtml.titleKey("第一章 开始"));
            List<Library.Chap> parsedOld = roundTrip(olds, hints);

            List<Library.Chap> merged = Library.merge(parsedOld,
                    list(chap("第一章 开始", "残。")));
            ok("章数仍为 1", merged.size() == 1, "实际 " + merged.size());
            ok("保留了旧的长内容", merged.get(0).body.toString().contains("绝对不能丢"),
                    merged.get(0).body.toString());
        }

        // ────────────────────────────────────────────────
        System.out.println("【6. 重复合并两次 → 结果完全一致（幂等）】");
        {
            List<Library.Chap> olds = list(
                    chap("第一章 开始", "正文一。"),
                    chap("第二章 继续", "正文二。"));
            Set<String> hints = new LinkedHashSet<String>();
            hints.add(olds.get(0).key);
            hints.add(olds.get(1).key);
            List<Library.Chap> parsedOld = roundTrip(olds, hints);
            List<Library.Chap> news = list(
                    chap("第二章 继续", "正文二。"),
                    chap("第三章 转折", "正文三。"));

            List<Library.Chap> m1 = Library.merge(parsedOld, news);
            String s1 = Library.render("测试书", "T", m1);

            // 用第一次的结果当旧文件，同一批新章再合一次
            List<Library.Chap> parsed2 = Library.parse(s1, hints);
            List<Library.Chap> m2 = Library.merge(parsed2, news);
            String s2 = Library.render("测试书", "T", m2);

            ok("两次合并输出逐字节一致", s1.equals(s2),
                    "len1=" + s1.length() + " len2=" + s2.length());
            ok("章数仍为 3", m2.size() == 3, "实际 " + m2.size());
        }

        // ────────────────────────────────────────────────
        System.out.println("【7. 中间插入新章 → 按「第N章」序号落到正确位置】");
        {
            List<Library.Chap> olds = list(
                    chap("第一章 开始", "正文一。"),
                    chap("第三章 转折", "正文三。"));
            Set<String> hints = new LinkedHashSet<String>();
            hints.add(olds.get(0).key);
            hints.add(olds.get(1).key);
            List<Library.Chap> parsedOld = roundTrip(olds, hints);

            List<Library.Chap> merged = Library.merge(parsedOld,
                    list(chap("第二章 中间", "正文二。")));
            ok("合并后 = 3 章", merged.size() == 3, "实际 " + merged.size());
            ok("第二章排在中间", merged.get(1).title.contains("第二章"),
                    "实际顺序: " + merged.get(0).title + " / " + merged.get(1).title
                            + " / " + merged.get(2).title);
        }

        // ────────────────────────────────────────────────
        System.out.println("【8. 中文数字标题与阿拉伯数字标题视为同一章】");
        {
            List<Library.Chap> olds = list(chap("第三章 开端", "旧内容在这里。"));
            Set<String> hints = new LinkedHashSet<String>();
            hints.add(Xhtml.titleKey("第3章 开端"));
            List<Library.Chap> parsedOld = Library.parse(
                    Library.render("书", "T", olds), hints);
            ok("旧文件解析出 1 章", parsedOld.size() == 1, "实际 " + parsedOld.size());

            List<Library.Chap> merged = Library.merge(parsedOld,
                    list(chap("第3章 开端", "新内容在这里。")));
            ok("没有变成 2 章（说明识别为同一章）", merged.size() == 1, "实际 " + merged.size());
        }

        // ────────────────────────────────────────────────
        System.out.println("【9. 正文里的「第三章」不会误判成章标题】");
        {
            List<Library.Chap> olds = list(
                    chap("第一章 开始", "他翻开书，看到第三章 开端这几个字。\n继续读下去。"));
            Set<String> hints = new LinkedHashSet<String>();
            hints.add(Xhtml.titleKey("第一章 开始"));
            List<Library.Chap> parsedOld = Library.parse(
                    Library.render("书", "T", olds), hints);
            ok("仍只解析出 1 章（正文没被切断）", parsedOld.size() == 1,
                    "实际 " + parsedOld.size());
            ok("正文完整保留", parsedOld.get(0).body.toString().contains("继续读下去"),
                    parsedOld.get(0).body.toString());
        }

        // ────────────────────────────────────────────────
        System.out.println("【10. 空/损坏的旧文件 → 不崩，按首次保存处理】");
        {
            ok("null 解析为空", Library.parse(null, null).isEmpty(), "");
            ok("空串解析为空", Library.parse("", null).isEmpty(), "");
            List<Library.Chap> merged = Library.merge(
                    Library.parse("", null), list(chap("第一章", "正文。")));
            ok("合并后 = 1 章", merged.size() == 1, "实际 " + merged.size());
        }

        System.out.println("\n结果: 通过 " + pass + " / 失败 " + fail);
        if (fail > 0) System.exit(1);
    }
}