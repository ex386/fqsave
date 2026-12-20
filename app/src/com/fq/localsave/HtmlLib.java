package com.fq.localsave;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HTML 图文版的增量合并。
 *
 * 和 txt 那边（Library）是一套思路，但 HTML 有额外的坑：
 *
 *   1) 章边界不是「标题行」，而是 {@code <h2>标题</h2>}。
 *      所以要按 h2 切块，而不是按行切。
 *
 *   2) 插图文件名会撞车 —— 这是最要命的。
 *      旧 HTML 里写着 {@code <img src="插图/i0001.jpg">}，那是上次导出的编号；
 *      这次新插图又从 i0001 开始编，两边一合并，新图会把旧图文件覆盖掉，
 *      旧章节引用的图片就全变成别的图了。
 *      解法：先把已有插图目录里的最大编号读出来，新图从它 +1 开始编号。
 *
 *   3) 旧 HTML 的头部（style / h1 / meta）要原样保留，
 *      只替换 body 里的章节块，避免每合并一次样式就漂移。
 */
public final class HtmlLib {

    /** 一章的 HTML 片段：h2 标题 + 正文/图片 */
    public static final class Block {
        public String title;
        public String key;
        public int ord;
        public final StringBuilder html = new StringBuilder(4096);
        /** 该章正文的非空白字符数，用于「谁更全」的比较 */
        public int chars;

        public Block() {
        }

        public Block(String title) {
            this.title = title;
            this.key = Xhtml.titleKey(title);
            this.ord = Xhtml.ordinal(title);
        }
    }

    /** 允许 h2 带属性（渲染时我们会写 id="cN" 当锚点） */
    private static final Pattern P_H2 = Pattern.compile("<h2[^>]*>(.*?)</h2>", Pattern.DOTALL);
    private static final Pattern P_TAG = Pattern.compile("<[^>]*>");
    private static final Pattern P_IMG_NUM = Pattern.compile("i(\\d+)\\.(?:jpg|png)");

    private HtmlLib() {
    }

    // ══════════════════════════════════════════════════════════
    //  解析旧 HTML
    // ══════════════════════════════════════════════════════════

    /** 解析结果：头部（可原样复用）+ 章节块 */
    public static final class Doc {
        public String head = "";
        public final List<Block> blocks = new ArrayList<Block>();
    }

    /**
     * 把旧 HTML 拆成「头部 + 章节块」。
     *
     * 头部 = 从开头到第一个 {@code <h2>} 之间的全部内容（含 body 开标签与书名 h1/meta）。
     * 尾部 {@code </body></html>} 由渲染时统一补，不在这里保留。
     */
    public static Doc parse(String html) {
        Doc doc = new Doc();
        if (html == null || html.isEmpty()) return doc;

        Matcher m = P_H2.matcher(html);
        List<int[]> spans = new ArrayList<int[]>();   // 每个 h2 的 [start, endOfTitleTag]
        List<String> titles = new ArrayList<String>();
        while (m.find()) {
            spans.add(new int[]{m.start(), m.end()});
            titles.add(Xhtml.cleanText(m.group(1)));
        }
        if (spans.isEmpty()) {
            // 没有 h2：整篇当头部，没有可合并的章节
            doc.head = html;
            return doc;
        }
// 头部 = 第一个 h2 之前的全部内容。
        // 上次渲染注入的目录/搜索/样式也落在这段里，stripOldToc 会摘掉它们，
        // 这样「读旧→写回」不会把目录越堆越多、样式越叠越厚。
        doc.head = stripOldToc(html.substring(0, spans.get(0)[0]));

        for (int i = 0; i < spans.size(); i++) {
            int from = spans.get(i)[1];
            int to = (i + 1 < spans.size()) ? spans.get(i + 1)[0] : html.length();
            String body = html.substring(from, to);
            // 去掉尾部的 </div></body></html>
            body = stripTail(body);
            // 去掉紧跟在 </h2> 后的换行 —— render 每次都会固定写一个，
            // 不削掉的话每轮「读旧→写回」都多一个空行，幂等性就没了
            int s = 0;
            while (s < body.length() && (body.charAt(s) == '\n' || body.charAt(s) == '\r')) s++;
            body = body.substring(s);

            Block b = new Block(titles.get(i));
            b.html.append(body);
            b.chars = Xhtml.nonWsLen(P_TAG.matcher(body).replaceAll(" "));
            doc.blocks.add(b);
        }
        return doc;
    }

    /** 削掉尾部包裹标签：</div></body></html>（新结构有 fqBody 那个 div） */
    private static String stripTail(String s) {
        String t = s;
        int k = t.lastIndexOf(BODY_END);
        if (k >= 0) t = t.substring(0, k);
        k = t.lastIndexOf("</body>");
        if (k >= 0) t = t.substring(0, k);
        k = t.lastIndexOf("</html>");
        if (k >= 0) t = t.substring(0, k);
        // 最后一块才带 fqBody 的闭合 div
        k = t.lastIndexOf("</div>");
        if (k >= 0 && t.substring(k + 6).trim().isEmpty()) t = t.substring(0, k);
        return t;
    }

    // ══════════════════════════════════════════════════════════
    //  插图编号接续
    // ══════════════════════════════════════════════════════════

    /**
     * 扫旧 HTML 里所有 {@code 插图/iNNNN.jpg} 引用，返回最大编号。
     *
     * 为什么不直接列目录：MediaStore 下目录列举不可靠（不同 ROM 行为不一致），
     * 而 HTML 本身就是「哪些图还在用」的权威记录 —— 即便某张图文件被删了，
     * 编号也不该被复用，否则可能撞上别处残留的同名文件。
     */
    public static int maxImgNum(String html) {
        if (html == null) return 0;
        int max = 0;
        Matcher m = P_IMG_NUM.matcher(html);
        while (m.find()) {
            try {
                int v = Integer.parseInt(m.group(1));
                if (v > max) max = v;
            } catch (Throwable ignore) {
            }
        }
        return max;
    }

    // ══════════════════════════════════════════════════════════
    //  合并
    // ══════════════════════════════════════════════════════════

    /**
     * 合并旧块与新块，语义与 Library.merge 完全一致：
     *   - 按标题键去重
     *   - 同名章取正文更长的
     *   - 有序号时按序号稳定排序
     */
    public static List<Block> merge(List<Block> olds, List<Block> news) {
        List<Block> result = new ArrayList<Block>();
        java.util.Map<String, Block> byKey = new java.util.LinkedHashMap<String, Block>();

        if (olds != null) {
            for (Block b : olds) {
                String k = keyOf(b);
                if (k.isEmpty()) {
                    result.add(b);
                    continue;
                }
                Block exist = byKey.get(k);
                if (exist == null) {
                    byKey.put(k, b);
                    result.add(b);
                } else if (b.chars > exist.chars) {
                    exist.title = b.title;
                    exist.html.setLength(0);
                    exist.html.append(b.html);
                    exist.chars = b.chars;
                }
            }
        }

        int appended = 0, replaced = 0, skipped = 0;
        if (news != null) {
            for (Block n : news) {
                String k = keyOf(n);
                if (k.isEmpty()) {
                    result.add(n);
                    appended++;
                    continue;
                }
                Block old = byKey.get(k);
                if (old == null) {
                    byKey.put(k, n);
                    result.add(n);
                    appended++;
                } else if (n.chars > old.chars) {
                    old.title = n.title;
                    old.html.setLength(0);
                    old.html.append(n.html);
                    old.chars = n.chars;
                    replaced++;
                } else {
                    skipped++;
                }
            }
        }

        Logs.i("HTML 合并：旧 " + (olds == null ? 0 : olds.size())
                + " 章 + 新 " + (news == null ? 0 : news.size())
                + " 章 → 追加 " + appended + " / 更新 " + replaced + " / 跳过 " + skipped
                + " = 共 " + result.size() + " 章");

        if (hasOrdinal(result)) result = sortByOrdinal(result);
        return result;
    }

    private static String keyOf(Block b) {
        if (b == null) return "";
        if (b.key != null && !b.key.isEmpty()) return b.key;
        b.key = Xhtml.titleKey(b.title);
        return b.key;
    }

    private static boolean hasOrdinal(List<Block> list) {
        if (list.isEmpty()) return false;
        int n = 0;
        for (Block b : list) if (b.ord > 0) n++;
        return n >= Math.max(1, (int) (list.size() * 0.9));
    }

    private static List<Block> sortByOrdinal(List<Block> list) {
        final List<Block> src = new ArrayList<Block>(list);
        final double[] kk = new double[src.size()];
        double last = 0;
        for (int i = 0; i < src.size(); i++) {
            Block b = src.get(i);
            if (b.ord > 0) {
                last = b.ord;
                kk[i] = b.ord;
            } else {
                kk[i] = last + 0.001 * (i + 1);
            }
        }
        Integer[] idx = new Integer[src.size()];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        java.util.Arrays.sort(idx, new java.util.Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                int r = Double.compare(kk[a], kk[b]);
                return r != 0 ? r : Integer.compare(a, b);
            }
        });
        List<Block> out = new ArrayList<Block>(src.size());
        for (Integer i : idx) out.add(src.get(i));
        return out;
    }

    // ══════════════════════════════════════════════════════════
    //  渲染
    // ══════════════════════════════════════════════════════════

    /**
     * 拼回完整 HTML。
     *
     * head 用旧的（保住 style / h1 / meta），只在 meta 的章数对不上时更新它 ——
     * 这样反复合并不会让文件里出现两套 style，也不会让「共 N 章」一直停留在旧值。
     */
    public static String render(String head, String book, String stamp,
                                int chapterCount, List<Block> blocks) {
        StringBuilder sb = new StringBuilder(1 << 17);
        String h = head == null ? "" : head;
        if (h.isEmpty()) {
            h = defaultHead(book);
        }
        h = stripOldToc(h);            // 先摘掉上次生成的目录/搜索，避免重复叠加
        h = refreshMeta(h, book, stamp, chapterCount);
        sb.append(h);
        sb.append(injectCss());        // 目录/搜索/高亮的样式，随文件自带
        sb.append(tocHtml(blocks));    // 目录（可折叠）
        sb.append(searchHtml());       // 搜索框 + 高亮脚本
        sb.append(BODY_START).append("<div id=\"fqBody\">\n");

        for (int i = 0; i < blocks.size(); i++) {
            Block b = blocks.get(i);
            // 锚点用序号而不是 title：中文/空格/引号都不用转义，稳定且不会重复
            sb.append("<h2 id=\"c").append(i + 1).append("\">")
                    .append(Xhtml.esc(b.title)).append("</h2>\n");
            sb.append(b.html);
            if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
        }
        sb.append("</div>").append(BODY_END).append("\n</body>\n</html>\n");
        return sb.toString();
    }

    // ── 目录与搜索 ────────────────────────────────────────────

    private static final String TOC_START = "<!--FQ_TOC-->";
    private static final String TOC_END = "<!--/FQ_TOC-->";
    private static final String SEARCH_START = "<!--FQ_SEARCH-->";
    private static final String SEARCH_END = "<!--/FQ_SEARCH-->";

    /** 把上一次渲染注入的目录/搜索块摘掉，保证反复合并不会越堆越多 */
    private static final String CSS_START = "<!--FQ_CSS-->";
    private static final String CSS_END = "<!--/FQ_CSS-->";

    private static String stripOldToc(String html) {
        String s = html;
        s = cutBlock(s, TOC_START, TOC_END);
        s = cutBlock(s, SEARCH_START, SEARCH_END);
        s = cutBlock(s, CSS_START, CSS_END);
        // fqBody 的「开标记 + <div id=fqBody>」落在第一个 h2 之前，
        // 而它的闭合在文件末尾（属于最后一个章块）。只在 head 里剥掉开标记，
        // 闭合那半截由 stripTail 处理。
        s = s.replace(BODY_START + "<div id=\"fqBody\">\n", "");
        s = s.replace(BODY_START, "");
        return s;
    }

    private static String cutBlock(String s, String start, String end) {
        int a = s.indexOf(start);
        if (a < 0) return s;
        int b = s.indexOf(end, a);
        if (b < 0) return s;
        return s.substring(0, a) + s.substring(b + end.length());
    }

    private static String injectCss() {
        return CSS_START + "<style>\n"
                + ".toc{background:#fafafa;border:1px solid #e5e5e5;border-radius:8px;padding:.6em 1em;margin:1.2em 0;}\n"
                + ".toc summary{cursor:pointer;color:#e53935;font-weight:600;}\n"
                + ".toc ol{margin:.6em 0 0;padding-left:1.6em;}\n"
                + ".toc li{margin:.25em 0;}\n"
                + ".toc a{color:#333;text-decoration:none;}\n"
                + ".toc a:hover{color:#e53935;text-decoration:underline;}\n"
                + ".search{position:sticky;top:0;z-index:9;background:#ffffffee;backdrop-filter:blur(6px);"
                + "border-bottom:1px solid #e5e5e5;padding:.6em 0;margin-bottom:1em;}\n"
                + ".search input{width:68%;padding:.45em .7em;font-size:1em;border:1px solid #ccc;"
                + "border-radius:6px;outline:none;}\n"
                + ".search input:focus{border-color:#e53935;}\n"
                + ".search span{color:#999;font-size:.85em;margin-left:.6em;}\n"
                + ".search a{margin-left:.6em;color:#e53935;text-decoration:none;font-size:1.1em;}\n"
                + "mark{background:#ffd54f;}\n"
                + "h2{scroll-margin-top:4em;}\n"
                + "</style>" + CSS_END + "\n";
    }

    /** 可折叠目录：<details> 包住全部章节链接 */
    private static String tocHtml(List<Block> blocks) {
        StringBuilder sb = new StringBuilder(1 << 14);
        // 标记必须包在 <details> 外面 —— 否则摘除时外壳会残留（实测过）
        sb.append(TOC_START).append("<details class=\"toc\">")
                .append("<summary>目录（共 ").append(blocks.size()).append(" 章）</summary>\n<ol>\n");
        for (int i = 0; i < blocks.size(); i++) {
            sb.append("<li><a href=\"#c").append(i + 1).append("\">")
                    .append(Xhtml.esc(blocks.get(i).title)).append("</a></li>\n");
        }
        sb.append("</ol></details>\n").append(TOC_END).append('\n');
        return sb.toString();
    }

    /** fqBody 包裹层（供搜索脚本定位正文），同样要能被整体摘掉 */
    private static final String BODY_START = "<!--FQ_BODY-->";
    private static final String BODY_END = "<!--/FQ_BODY-->";

    /** 搜索框 + 高亮/跳转脚本 */
    private static String searchHtml() {
        return SEARCH_START + "\n<div class=\"search\">\n"
                + "<input id=\"fqQ\" type=\"search\" placeholder=\"搜索全书…\" "
                + "oninput=\"fqFind(this.value)\">"
                + "<span id=\"fqInfo\"></span>"
                + "<a id=\"fqPrev\" href=\"javascript:void 0\" onclick=\"fqStep(-1)\">▲</a>"
                + "<a id=\"fqNext\" href=\"javascript:void 0\" onclick=\"fqStep(1)\">▼</a>\n"
                + "<script>\n"
                + "var fqHits=[],fqAt=-1;\n"
                + "function fqFind(q){q=(q||'').trim();fqHits=[];fqAt=-1;\n"
                + "  var ps=document.querySelectorAll('#fqBody p');\n"
                + "  for(var i=0;i<ps.length;i++){var p=ps[i];\n"
                + "    var t=p.textContent; p.innerHTML=p.innerHTML.replace(/<mark[^>]*>(.*?)<\\/mark>/g,'$1');\n"
                + "    if(!q||t.indexOf(q)<0)continue;\n"
                + "    var re=new RegExp(q.replace(/[.*+?^${}()|[\\]\\\\]/g,'\\\\$&'),'gi');\n"
                + "    p.innerHTML=p.innerHTML.replace(re,function(m){fqHits.push(p);return '<mark>'+m+'</mark>';});\n"
                + "  }\n"
                + "  document.getElementById('fqInfo').textContent=fqHits.length?fqHits.length+' 处':'没有匹配';\n"
                + "  if(fqHits.length){fqAt=0;fqScroll();}}\n"
                + "function fqStep(d){if(!fqHits.length)return;fqAt=(fqAt+d+fqHits.length)%fqHits.length;fqScroll();}\n"
                + "function fqScroll(){var el=fqHits[fqAt];if(!el)return;\n"
                + "  el.scrollIntoView({behavior:'smooth',block:'center'});\n"
                + "  var ms=el.querySelectorAll('mark');\n"
                + "  for(var i=0;i<ms.length;i++){ms[i].style.background='#ffd54f';ms[i].style.outline='2px solid #e53935';}\n"
                + "  document.getElementById('fqInfo').textContent=(fqAt+1)+'/'+fqHits.length;}\n"
                + "</script>\n</div>\n" + SEARCH_END + "\n";
    }

    /**
     * 匹配 meta / h1 时要把后面跟的全部换行一起吃进来。
     * 只吃一个 \n 是不够的：多次合并后 meta 后面会攒出多个空行（实测幂等性就是挂在这）。
     */
    private static Pattern pMeta = Pattern.compile(
            "<p class=\"meta\">.*?</p>\\n*", Pattern.DOTALL);
    private static Pattern pH1 = Pattern.compile("<h1>.*?</h1>\\n*", Pattern.DOTALL);

    /** 把 head 里的 h1 与 meta 刷成当前书名/时间/章数 */
    private static String refreshMeta(String head, String book, String stamp, int count) {
        String out = head;
        String meta = "<p class=\"meta\">导出时间 " + stamp + "　共 " + count + " 章</p>\n";
        if (pMeta.matcher(out).find()) {
            out = pMeta.matcher(out).replaceFirst(Matcher.quoteReplacement(meta));
        } else if (out.contains("</body>")) {
            out = out.replace("</body>", meta + "</body>");
        } else {
            out = out + meta;
        }
        String h1 = "<h1>" + Xhtml.esc(book) + "</h1>\n";
        if (pH1.matcher(out).find()) {
            out = pH1.matcher(out).replaceFirst(Matcher.quoteReplacement(h1));
        }
        return out;
    }

    private static String defaultHead(String book) {
        return "<!DOCTYPE html>\n<html lang=\"zh\">\n<head>\n<meta charset=\"utf-8\">\n"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">\n"
                + "<title>" + Xhtml.esc(book) + "</title>\n<style>\n"
                + "body{max-width:42em;margin:2em auto;padding:0 1.2em;line-height:1.9;"
                + "font-family:-apple-system,BlinkMacSystemFont,\"PingFang SC\",\"Microsoft YaHei\",sans-serif;color:#222;}\n"
                + "h1{font-size:1.5em;}h2{font-size:1.2em;margin:2.2em 0 .8em;padding-bottom:.3em;border-bottom:1px solid #e5e5e5;}\n"
                + "p{margin:.9em 0;text-indent:2em;}\n"
                + "img{max-width:100%;height:auto;display:block;margin:1.2em auto;}\n"
                + ".cap{text-align:center;color:#999;font-size:.88em;text-indent:0;}\n"
                + ".meta{color:#999;font-size:.85em;text-indent:0;}\n"
                + "</style>\n</head>\n<body>\n"
                + "<h1>" + Xhtml.esc(book) + "</h1>\n";
    }
}