package com.fq.localsave;

import java.util.ArrayList;
import java.util.List;

/**
 * 验证 HTML 图文版的增量合并。
 *
 * 重点不是「章合并」（那套逻辑和 txt 共用同一份语义，MergeTest 已覆盖），
 * 而是 HTML 独有的两件事：
 *   1) 能按 &lt;h2&gt; 正确切章、能原样保留头部样式
 *   2) 插图编号不会撞车 —— 这是合并 HTML 时最容易毁数据的地方
 */
public class HtmlMergeTest {
    static int pass = 0, fail = 0;

    static void ok(String name, boolean cond, String detail) {
        if (cond) {
            pass++;
            System.out.println("  ✔ " + name);
        } else {
            fail++;
            System.out.println("  ✘ " + name + "  " + detail);
        }
    }

    static HtmlLib.Block blk(String title, String body) {
        HtmlLib.Block b = new HtmlLib.Block(title);
        b.html.append(body);
        b.chars = Xhtml.nonWsLen(Exporter.htmlText(body));
        return b;
    }

    static List<HtmlLib.Block> list(HtmlLib.Block... bs) {
        List<HtmlLib.Block> l = new ArrayList<HtmlLib.Block>();
        for (HtmlLib.Block b : bs) l.add(b);
        return l;
    }

    /** 模拟一次完整导出：渲染 → 当作旧文件读回 */
    static String export(List<HtmlLib.Block> blocks, String book) {
        return HtmlLib.render(null, book, "2024-01-01", blocks.size(), blocks);
    }

    public static void main(String[] a) {
        // ────────────────────────────────────────────────
        System.out.println("【1. 解析：按 h2 切章，头部原样保留】");
        {
            String html = export(list(
                    blk("第一章 开始", "<p>正文一。</p>\n"),
                    blk("第二章 继续", "<p>正文二。</p>\n")), "测试书");

            HtmlLib.Doc doc = HtmlLib.parse(html);
            ok("切出 2 章", doc.blocks.size() == 2, "实际 " + doc.blocks.size());
            ok("第 1 章标题正确", "第一章 开始".equals(doc.blocks.get(0).title),
                    doc.blocks.get(0).title);
            ok("第 2 章标题正确", "第二章 继续".equals(doc.blocks.get(1).title),
                    doc.blocks.get(1).title);
            ok("头部含 style", doc.head.contains("<style>"), "");
            ok("头部含 h1", doc.head.contains("<h1>"), "");
            ok("头部不含章节内容", !doc.head.contains("正文一"), "");
        }

        // ────────────────────────────────────────────────
        System.out.println("【2. 核心：更新保存时旧图不被新图覆盖】");
        {
            // 旧版：2 章，各 1 张图 → 编号 i0001, i0002
            String oldHtml = export(list(
                    blk("第一章 开始", "<img src=\"插图/i0001.jpg\" alt=\"插图\" loading=\"lazy\">\n<p>正文一。</p>\n"),
                    blk("第二章 继续", "<img src=\"插图/i0002.jpg\" alt=\"插图\" loading=\"lazy\">\n<p>正文二。</p>\n")),
                    "测试书");

            ok("旧 HTML 最大编号 = 2", HtmlLib.maxImgNum(oldHtml) == 2,
                    "实际 " + HtmlLib.maxImgNum(oldHtml));

            // 新版：从 i0003 开始编号（Exporter 里就是这么算的）
            int start = HtmlLib.maxImgNum(oldHtml);
            HtmlLib.Block nb = blk("第三章 转折",
                    "<img src=\"插图/i" + String.format(java.util.Locale.US, "%04d", start + 1)
                            + ".jpg\" alt=\"插图\" loading=\"lazy\">\n<p>正文三。</p>\n");

            HtmlLib.Doc oldDoc = HtmlLib.parse(oldHtml);
            List<HtmlLib.Block> merged = HtmlLib.merge(oldDoc.blocks, list(nb));
            String out = HtmlLib.render(oldDoc.head, "测试书", "T", merged.size(), merged);

            ok("合并后 3 章", merged.size() == 3, "实际 " + merged.size());
            ok("旧图 i0001 仍在", out.contains("插图/i0001.jpg"), "");
            ok("旧图 i0002 仍在", out.contains("插图/i0002.jpg"), "");
            ok("新图 i0003 已加", out.contains("插图/i0003.jpg"), "");
            ok("没有编号重复", HtmlLib.maxImgNum(out) == 3,
                    "最大编号 " + HtmlLib.maxImgNum(out));
        }

        // ────────────────────────────────────────────────
        System.out.println("【3. 旧 3 章 + 本次只 1 章 → 旧章全保留】");
        {
            String oldHtml = export(list(
                    blk("第一章 开始", "<p>正文一。</p>\n"),
                    blk("第二章 继续", "<p>正文二。</p>\n"),
                    blk("第三章 转折", "<p>正文三。</p>\n")), "测试书");
            HtmlLib.Doc doc = HtmlLib.parse(oldHtml);
            List<HtmlLib.Block> merged = HtmlLib.merge(doc.blocks,
                    list(blk("第四章 终局", "<p>正文四。</p>\n")));
            String out = HtmlLib.render(doc.head, "测试书", "T", merged.size(), merged);

            ok("合并后 4 章", merged.size() == 4, "实际 " + merged.size());
            ok("正文一 还在", out.contains("正文一"), "");
            ok("正文二 还在", out.contains("正文二"), "");
            ok("正文三 还在", out.contains("正文三"), "");
            ok("正文四 已加", out.contains("正文四"), "");
        }

        // ────────────────────────────────────────────────
        System.out.println("【4. 同章内容更长 → 替换；更短 → 保留旧】");
        {
            String oldHtml = export(list(
                    blk("第一章 开始", "<p>这是一段完整的旧正文，比较长。</p>\n")), "测试书");
            HtmlLib.Doc doc = HtmlLib.parse(oldHtml);

            // 更短：应保留旧内容
            List<HtmlLib.Block> m1 = HtmlLib.merge(HtmlLib.parse(oldHtml).blocks,
                    list(blk("第一章 开始", "<p>残。</p>\n")));
            String o1 = HtmlLib.render(doc.head, "测试书", "T", m1.size(), m1);
            ok("新内容更短 → 保留旧正文", o1.contains("比较长"), o1);

            // 更长：应替换为新内容
            List<HtmlLib.Block> m2 = HtmlLib.merge(HtmlLib.parse(oldHtml).blocks,
                    list(blk("第一章 开始", "<p>这是作者后来改长的全新正文内容，明显更长一些。</p>\n")));
            String o2 = HtmlLib.render(doc.head, "测试书", "T", m2.size(), m2);
            ok("新内容更长 → 采用新正文", o2.contains("作者后来改长"), o2);
            ok("章数仍为 1", m2.size() == 1, "实际 " + m2.size());
        }

        // ────────────────────────────────────────────────
        System.out.println("【5. 幂等：连续合并两次输出一致】");
        {
            String oldHtml = export(list(
                    blk("第一章 开始", "<p>正文一。</p>\n"),
                    blk("第二章 继续", "<p>正文二。</p>\n")), "测试书");

            HtmlLib.Block nb = blk("第三章 转折", "<p>正文三。</p>\n");

            HtmlLib.Doc d1 = HtmlLib.parse(oldHtml);
            List<HtmlLib.Block> m1 = HtmlLib.merge(d1.blocks, list(nb));
            String o1 = HtmlLib.render(d1.head, "测试书", "T", m1.size(), m1);

            HtmlLib.Doc d2 = HtmlLib.parse(o1);
            List<HtmlLib.Block> m2 = HtmlLib.merge(d2.blocks, list(nb));
            String o2 = HtmlLib.render(d2.head, "测试书", "T", m2.size(), m2);

            ok("两次输出一致", o1.equals(o2),
                    "len1=" + o1.length() + " len2=" + o2.length());
            // 页面本来就有两个 <style>：基础排版样式 + 模板注入的 CSS。
            // 关键是不随合并次数增加 —— 固定为 2 才说明没越叠越多。
            ok("style 数量稳定为 2", o1.split("<style", -1).length - 1 == 2,
                    "实际 " + (o1.split("<style", -1).length - 1));
            ok("没有重复 body 闭合", o1.indexOf("</body>") == o1.lastIndexOf("</body>"), "");
        }

        // ────────────────────────────────────────────────
        System.out.println("【6. 中间插入新章 → 按序号落位】");
        {
            String oldHtml = export(list(
                    blk("第一章 开始", "<p>正文一。</p>\n"),
                    blk("第三章 转折", "<p>正文三。</p>\n")), "测试书");
            HtmlLib.Doc doc = HtmlLib.parse(oldHtml);
            List<HtmlLib.Block> merged = HtmlLib.merge(doc.blocks,
                    list(blk("第二章 中间", "<p>正文二。</p>\n")));

            ok("共 3 章", merged.size() == 3, "实际 " + merged.size());
            ok("第二章在中间", merged.get(1).title.contains("第二章"),
                    merged.get(0).title + " / " + merged.get(1).title + " / " + merged.get(2).title);
        }

        // ────────────────────────────────────────────────
        System.out.println("【7. 空/异常输入不崩】");
        {
            HtmlLib.Doc d = HtmlLib.parse(null);
            ok("null → 0 章", d.blocks.isEmpty(), "");
            ok("null → maxImgNum = 0", HtmlLib.maxImgNum(null) == 0, "");

            HtmlLib.Doc d2 = HtmlLib.parse("<html><body>没有 h2 的页面</body></html>");
            ok("无 h2 → 0 章", d2.blocks.isEmpty(), "");
            ok("无 h2 → 头部保留全文", d2.head.contains("没有 h2"), d2.head);

            List<HtmlLib.Block> m = HtmlLib.merge(null, list(blk("第一章", "<p>x</p>\n")));
            ok("null 旧块 + 1 新块 = 1 章", m.size() == 1, "实际 " + m.size());
        }

        // ────────────────────────────────────────────────
        System.out.println("【8. meta 章数会随合并更新】");
        {
            String oldHtml = export(list(
                    blk("第一章 开始", "<p>v1</p>\n")), "测试书");
            ok("旧文件写的是 共 1 章", oldHtml.contains("共 1 章"), "");

            HtmlLib.Doc doc = HtmlLib.parse(oldHtml);
            List<HtmlLib.Block> merged = HtmlLib.merge(doc.blocks,
                    list(blk("第二章 继续", "<p>v2</p>\n")));
            String out = HtmlLib.render(doc.head, "测试书", "T", merged.size(), merged);

            ok("新文件更新为 共 2 章", out.contains("共 2 章"), "");
            ok("旧 meta 没残留", !out.contains("共 1 章"), "");
        }

        // ────────────────────────────────────────────────
        System.out.println("【9. 目录：每章一个锚点链接，可跳转】");
        {
            String html = export(list(
                    blk("第一章 开始", "<p>正文一。</p>\n"),
                    blk("第二章 继续", "<p>正文二。</p>\n"),
                    blk("第三章 转折", "<p>正文三。</p>\n")), "测试书");

            ok("有目录块", html.contains("<details class=\"toc\">"), "");
            ok("目录含 3 个链接", count(html, "href=\"#c") == 3,
                    "实际 " + count(html, "href=\"#c"));
            ok("第 1 章锚点存在", html.contains("<h2 id=\"c1\">"), "");
            ok("第 2 章锚点存在", html.contains("<h2 id=\"c2\">"), "");
            ok("第 3 章锚点存在", html.contains("<h2 id=\"c3\">"), "");
            ok("链接指向 #c1", html.contains("href=\"#c1\""), "");
            ok("目录标题显示总章数", html.contains("目录（共 3 章）"), "");
        }

        // ────────────────────────────────────────────────
        System.out.println("【10. 搜索：输入框 + 脚本 + 正文包裹层】");
        {
            String html = export(list(blk("第一章 开始", "<p>正文一。</p>\n")), "测试书");

            ok("有搜索输入框", html.contains("id=\"fqQ\""), "");
            ok("有匹配数显示", html.contains("id=\"fqInfo\""), "");
            ok("有上一个/下一个", html.contains("fqStep(-1)") && html.contains("fqStep(1)"), "");
            ok("有高亮函数", html.contains("function fqFind("), "");
            ok("有正文包裹层", html.contains("id=\"fqBody\""), "");
            ok("搜索基于章节文本索引（不再遍历 DOM）", html.contains("function fqBuild(")
                    && html.contains("children"), "");
            ok("有 <mark> 高亮标签", html.contains("createElement('mark')"), "");
        }

        // ────────────────────────────────────────────────
        System.out.println("【11. 目录/搜索随合并更新，不重复堆积】");
        {
            String oldHtml = export(list(
                    blk("第一章 开始", "<p>正文一。</p>\n")), "测试书");
            ok("旧目录写 共 1 章", oldHtml.contains("目录（共 1 章）"), "");

            HtmlLib.Doc doc = HtmlLib.parse(oldHtml);
            List<HtmlLib.Block> merged = HtmlLib.merge(doc.blocks,
                    list(blk("第二章 继续", "<p>正文二。</p>\n")));
            String out = HtmlLib.render(doc.head, "测试书", "T", merged.size(), merged);

            ok("新目录写 共 2 章", out.contains("目录（共 2 章）"), "");
            ok("旧目录没残留", !out.contains("目录（共 1 章）"), "");
            ok("只有 1 个目录块", count(out, "<details class=\"toc\">") == 1,
                    "实际 " + count(out, "<details class=\"toc\">"));
            ok("只有 1 个搜索框", count(out, "id=\"fqQ\"") == 1,
                    "实际 " + count(out, "id=\"fqQ\""));
            ok("目录链接数是 2", count(out, "href=\"#c") == 2,
                    "实际 " + count(out, "href=\"#c"));
        }

        // ────────────────────────────────────────────────
        System.out.println("【12. txt 与 html 章节数/顺序必须一致】");
        {
            // 同一批新章，分别跑 Library 与 HtmlLib 两条合并管线
            List<Library.Chap> newTxt = new java.util.ArrayList<Library.Chap>();
            List<HtmlLib.Block> newHtml = new java.util.ArrayList<HtmlLib.Block>();
            String[] titles = {"第一章 开始", "第二章 继续", "第三章 转折"};
            for (String t : titles) {
                Library.Chap c = new Library.Chap();
                c.title = t;
                c.key = Xhtml.titleKey(t);
                c.ord = Xhtml.ordinal(t);
                c.body.append("正文。\n");
                c.chars = 4;
                newTxt.add(c);
                newHtml.add(blk(t, "<p>正文。</p>\n"));
            }

            // 旧文件先各有 1 章
            Library.Chap oldT = new Library.Chap();
            oldT.title = "第一章 开始";
            oldT.key = Xhtml.titleKey(oldT.title);
            oldT.ord = Xhtml.ordinal(oldT.title);
            oldT.body.append("旧正文。\n");
            oldT.chars = 4;
            List<Library.Chap> oldTxtList = new java.util.ArrayList<Library.Chap>();
            oldTxtList.add(oldT);

            String oldTxt = Library.render("测试书", "T", oldTxtList);
            List<Library.Chap> parsedOldTxt = Library.parse(oldTxt, null);
            List<Library.Chap> mergedTxt = Library.merge(parsedOldTxt, newTxt);

            String oldH = export(list(blk("第一章 开始", "<p>旧正文。</p>\n")), "测试书");
            HtmlLib.Doc d = HtmlLib.parse(oldH);
            List<HtmlLib.Block> mergedH = HtmlLib.merge(d.blocks, newHtml);

            ok("txt 章数 = 3", mergedTxt.size() == 3, "实际 " + mergedTxt.size());
            ok("html 章数 = 3", mergedH.size() == 3, "实际 " + mergedH.size());
            ok("两者章数相同", mergedTxt.size() == mergedH.size(),
                    mergedTxt.size() + " vs " + mergedH.size());
            boolean sameOrder = true;
            for (int i = 0; i < Math.min(mergedTxt.size(), mergedH.size()); i++) {
                if (!mergedTxt.get(i).title.equals(mergedH.get(i).title)) sameOrder = false;
            }
            ok("两者顺序一致", sameOrder, "");
        }

        System.out.println("\n结果: 通过 " + pass + " / 失败 " + fail);
        if (fail > 0) System.exit(1);
    }

    static int count(String s, String needle) {
        int n = 0, i = 0;
        while ((i = s.indexOf(needle, i)) >= 0) { n++; i += needle.length(); }
        return n;
    }
}