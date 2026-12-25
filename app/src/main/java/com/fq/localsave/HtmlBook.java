package com.fq.localsave;

import java.util.List;

/**
 * 分章节的 HTML 书（每章一个文件）。
 *
 * 结构：
 *   <书名>/index.html        目录（第 1 页）
 *   <书名>/index2.html       目录第 2 页（每页 200 章）
 *   <书名>/c0001.html        第 1 章：正文 + 固定顶部栏（目录 / 上一章 / 下一章）
 *
 * 为什么每章一个文件：
 *   单文件 1000 章时几十 MB，手机浏览器打开很慢；目录几千条也会卡。
 *   分文件后每章只有几十 KB，打开即秒开。
 *
 * 响应式：手机铺满；平板/大屏限制到 46em 居中（不再只占半屏）。
 */
final class HtmlBook {

    /** 目录每页章数 */
    static final int TOC_PAGE_SIZE = 200;

    private HtmlBook() {
    }

    static String chapterFileName(int index1) {
        return String.format(java.util.Locale.US, "c%04d.html", index1);
    }

    static String tocFileName(int page) {
        return page <= 1 ? "index.html" : ("index" + page + ".html");
    }

    // ══════════════════════════════════════════════════════════
    //  章节页
    // ══════════════════════════════════════════════════════════

    static String chapterPage(String book, int index1, int total,
                              String title, String bodyHtml) {
        StringBuilder sb = new StringBuilder(1 << 15);
        sb.append(head(book + " · " + title));
        sb.append("<body>\n");
        sb.append(bar(index1, total, title));
        sb.append("<div class=\"wrap\">\n");
        sb.append("<h1>").append(Xhtml.esc(title)).append("</h1>\n");
        sb.append("<div class=\"meta\">第 ").append(index1).append(" / ").append(total)
                .append(" 章</div>\n");
        sb.append(bodyHtml);
        sb.append("\n</div>\n");
        sb.append(nav(index1, total, true));
        sb.append("</body>\n</html>\n");
        return sb.toString();
    }

    private static String bar(int i, int total, String title) {
        StringBuilder sb = new StringBuilder(512);
        sb.append("<div class=\"bar\">")
                .append(link("index.html", "目录"))
                .append("<span class=\"ttl\">").append(Xhtml.esc(title)).append("</span>");
        sb.append(i > 1 ? link(chapterFileName(i - 1), "上一章") : off("上一章"));
        sb.append(i < total ? link(chapterFileName(i + 1), "下一章") : off("下一章"));
        sb.append("</div>\n");
        return sb.toString();
    }

    private static String nav(int i, int total, boolean big) {
        StringBuilder sb = new StringBuilder(512);
        sb.append("<div class=\"foot\">");
        sb.append(i > 1 ? link(chapterFileName(i - 1), "上一章") : off("上一章"));
        sb.append(link("index.html", "目录"));
        sb.append(i < total ? link(chapterFileName(i + 1), "下一章") : off("下一章"));
        sb.append("</div>\n");
        return sb.toString();
    }

    private static String link(String href, String text) {
        return "<a class=\"btn\" href=\"" + href + "\">" + text + "</a>";
    }

    private static String off(String text) {
        return "<span class=\"btn off\">" + text + "</span>";
    }

    // ══════════════════════════════════════════════════════════
    //  目录页
    // ══════════════════════════════════════════════════════════

    static String tocPage(String book, List<HtmlLib.Block> blocks, int page, int pageSize) {
        int total = blocks.size();
        int pages = Math.max(1, (total + pageSize - 1) / pageSize);
        if (page < 1) page = 1;
        if (page > pages) page = pages;
        int from = (page - 1) * pageSize;
        int to = Math.min(total, from + pageSize);

        StringBuilder sb = new StringBuilder(1 << 15);
        sb.append(head(book));
        sb.append("<body>\n");
        sb.append("<div class=\"wrap\">\n");
        sb.append("<h1>").append(Xhtml.esc(book)).append("</h1>\n");
        sb.append("<div class=\"meta\">共 ").append(total).append(" 章");
        if (pages > 1) sb.append(" · 第 ").append(page).append(" / ").append(pages).append(" 页");
        sb.append("</div>\n");
        sb.append("<ol class=\"toc\">\n");
        for (int i = from; i < to; i++) {
            sb.append("<li><a href=\"").append(chapterFileName(i + 1)).append("\">")
                    .append(Xhtml.esc(blocks.get(i).title)).append("</a></li>\n");
        }
        sb.append("</ol>\n");
        if (pages > 1) {
            sb.append("<div class=\"foot\">");
            sb.append(page > 1 ? link(tocFileName(page - 1), "上一页") : off("上一页"));
            sb.append("<span class=\"ttl\">第 ").append(page).append(" / ").append(pages).append(" 页</span>");
            sb.append(page < pages ? link(tocFileName(page + 1), "下一页") : off("下一页"));
            sb.append("</div>\n");
        }
        sb.append("</div>\n");
        sb.append("</body>\n</html>\n");
        return sb.toString();
    }

    // ══════════════════════════════════════════════════════════
    //  骨架 + 样式
    // ══════════════════════════════════════════════════════════

    private static String head(String title) {
        StringBuilder sb = new StringBuilder(4096);
        sb.append("<!DOCTYPE html>\n<html lang=\"zh\">\n<head>\n");
        sb.append("<meta charset=\"utf-8\">\n");
        sb.append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">\n");
        sb.append("<title>").append(Xhtml.esc(title)).append("</title>\n");
        sb.append("<style>\n");
        sb.append("*{box-sizing:border-box;-webkit-tap-highlight-color:transparent;}\n");
        sb.append("body{margin:0;background:#f7f7f8;color:#0f1114;\n");
        sb.append("  font-family:-apple-system,BlinkMacSystemFont,'MiSans','PingFang SC','Noto Sans CJK SC',sans-serif;\n");
        sb.append("  font-size:17px;line-height:1.9;}\n");
        // 手机铺满，平板/桌面收窄居中（不再只占一半屏）
        sb.append(".wrap{width:100%;max-width:46em;margin:0 auto;padding:16px 18px 90px;}\n");
        sb.append("h1{font-size:1.5em;line-height:1.4;margin:.6em 0 .2em;}\n");
        sb.append(".meta{color:#5c636c;font-size:.82em;margin-bottom:1.2em;}\n");
        sb.append(".bar{position:sticky;top:0;z-index:10;display:flex;align-items:center;gap:8px;\n");
        sb.append("  padding:10px max(20px,calc(50% - 23em));background:rgba(247,247,248,.9);\n");
        sb.append("  backdrop-filter:saturate(180%) blur(18px);-webkit-backdrop-filter:saturate(180%) blur(18px);\n");
        sb.append("  border-bottom:1px solid rgba(0,0,0,.08);}\n");
        sb.append(".bar .ttl{flex:1;min-width:0;font-size:13px;color:#5c636c;\n");
        sb.append("  overflow:hidden;text-overflow:ellipsis;white-space:nowrap;}\n");
        sb.append(".btn{flex:none;padding:6px 12px;border-radius:999px;background:#eff1f4;color:#0f1114;\n");
        sb.append("  text-decoration:none;font-size:13px;white-space:nowrap;}\n");
        sb.append(".btn.off{opacity:.35;pointer-events:none;}\n");
        sb.append(".foot{display:flex;align-items:center;justify-content:center;gap:8px;\n");
        sb.append("  padding:14px 18px 30px;}\n");
        sb.append(".foot .ttl{font-size:13px;color:#5c636c;}\n");
        sb.append("ol.toc{margin:0;padding:0;list-style:none;}\n");
        sb.append("ol.toc li{border-bottom:1px solid rgba(0,0,0,.06);}\n");
        sb.append("ol.toc a{display:block;padding:12px 4px;color:#0f1114;text-decoration:none;font-size:15px;}\n");
        sb.append("ol.toc a:active{background:#eff1f4;}\n");
        sb.append("p{margin:.9em 0;text-indent:2em;}\n");
        sb.append("img{max-width:100%;height:auto;display:block;margin:1.2em auto;border-radius:14px;}\n");
        sb.append(".cap{text-align:center;color:#5c636c;font-size:.86em;text-indent:0;}\n");
        sb.append("@media (prefers-color-scheme:dark){\n");
        sb.append("  body{background:#0e0f11;color:#eef0f3;}\n");
        sb.append("  .bar{background:rgba(14,15,17,.9);border-bottom-color:rgba(255,255,255,.1);}\n");
        sb.append("  .btn{background:#24272b;color:#eef0f3;}\n");
        sb.append("  ol.toc li{border-bottom-color:rgba(255,255,255,.08);}\n");
        sb.append("  ol.toc a{color:#eef0f3;}\n");
        sb.append("  .meta,.bar .ttl,.foot .ttl,.cap{color:#9aa2ac;}\n");
        sb.append("}\n");
        sb.append("</style>\n");
        sb.append("</head>\n");
        return sb.toString();
    }
}
