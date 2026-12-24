package com.fq.localsave;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

/**
 * HyperOS 4 风格的保存页（WebView 承载）。
 *
 * 为什么用 WebView 而不是原生 View 拼：
 *   · 视觉规范（设计令牌、圆角卡片、磨砂、过渡动画）已经为导出 HTML 写了一份（HtmlTemplate），
 *     保存页直接复用同一套令牌，观感和导出文件一致，且天然离线、不需要额外依赖；
 *   · 本仓库构建链是 javac+d8，拿不到 Compose/miuix 的编译期依赖（见 Miuix 头注释）；
 *   · 保存页要展示 格式选择 / 章节范围 / 进度 / 结果 / 设置 / 日志 —— 用 HTML 写状态
 *     和刷新逻辑比手写一堆 View.setXxx 更不容易出错。
 *
 * 交互走 JS <-> 原生桥：
 *   FQAndroid.state()              → 当前状态 JSON
 *   FQAndroid.save(from,to,html,img) → 触发导出（带章节范围）
 *   FQAndroid.set(key,value)       → 改设置
 *   FQAndroid.logs()               → 日志尾部
 *   FQAndroid.dump()               → 打印章节原始字段
 *   FQAndroid.close()              → 关闭
 *   fqProgress(pct,text)           → 原生回调 JS 刷新进度
 *   fqDone(summary)                → 原生回调 JS 显示结果
 */
final class SavePanel {

    private SavePanel() {
    }

    static void show(final Activity act, final String bookIdIn, final String bookNameIn) {
        if (act == null) return;
        final String bookId = bookIdIn == null ? Store.lastBookId : bookIdIn;
        String nm = bookNameIn != null ? bookNameIn
                : (Store.lastBookName == null ? "_未捕获" : Store.lastBookName);
        final String bookName = nm;

        final Dialog dlg = new Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        final WebView web = new WebView(act);
        web.setBackgroundColor(Color.TRANSPARENT);
        web.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setTextZoom(100);
        web.setWebViewClient(new WebViewClient());
        web.addJavascriptInterface(new Bridge(act, web, dlg, bookId, bookName), "FQAndroid");
        dlg.setContentView(web);
        dlg.setCanceledOnTouchOutside(true);
        dlg.show();

        web.loadDataWithBaseURL("file:///android_asset/", page(act, bookName), "text/html", "utf-8", null);
    }

    /** 保存页的 HTML（设计令牌与导出文件一致） */
    private static String page(Activity act, String bookName) {
        boolean dark = Miuix.dark(act);
        StringBuilder sb = new StringBuilder(16384);
        sb.append("<!DOCTYPE html><html lang=\"zh\"><head><meta charset=\"utf-8\">");
        sb.append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1,maximum-scale=1\">");
        sb.append("<title>保存到本地</title><style>");
        sb.append(":root{--bg:").append(hex(dark ? 0xFF0E0F11 : 0xFFF7F7F8)).append(";");
        sb.append("--surface:").append(hex(dark ? 0xFF1A1C1F : 0xFFFFFFFF)).append(";");
        sb.append("--surface-2:").append(hex(dark ? 0xFF24272B : 0xFFEFF1F4)).append(";");
        sb.append("--on:").append(hex(dark ? 0xFFEEF0F3 : 0xFF0F1114)).append(";");
        sb.append("--on2:").append(hex(dark ? 0xFF9AA2AC : 0xFF5C636C)).append(";");
        sb.append("--primary:").append(hex(dark ? 0xFF4C8DFF : 0xFF3482FF)).append(";");
        sb.append("--outline:").append(dark ? "rgba(255,255,255,.10)" : "rgba(0,0,0,.08)").append(";");
        sb.append("--radius-l:22px;--radius-m:16px;--radius-s:12px;");
        sb.append("--shadow:0 1px 2px rgba(0,0,0,.06),0 10px 30px rgba(0,0,0,.08);}");
        sb.append("*{box-sizing:border-box;-webkit-tap-highlight-color:transparent;}");
        sb.append("html,body{margin:0;padding:0;background:var(--bg);color:var(--on);");
        sb.append("font-family:-apple-system,BlinkMacSystemFont,\"MiSans\",\"PingFang SC\",\"Noto Sans CJK SC\",sans-serif;");
        sb.append("font-size:16px;line-height:1.6;}");
        sb.append(".page{max-width:34em;margin:0 auto;padding:16px 16px 40px;}");
        sb.append(".h1{font-size:28px;font-weight:700;letter-spacing:-.01em;margin:10px 0 4px;}");
        sb.append(".sub{color:var(--on2);font-size:13px;margin-bottom:16px;}");
        sb.append(".card{background:var(--surface);border:1px solid var(--outline);border-radius:var(--radius-l);");
        sb.append("box-shadow:var(--shadow);padding:16px;margin:12px 0;}");
        sb.append(".row{display:flex;align-items:center;justify-content:space-between;padding:10px 0;gap:12px;}");
        sb.append(".row+.row{border-top:1px solid var(--outline);}");
        sb.append(".lbl{font-size:15px;}.val{font-size:13px;color:var(--on2);}");
        sb.append(".sec{font-size:12px;color:var(--on2);margin:22px 4px 6px;letter-spacing:.04em;}");
        sb.append(".btn{display:flex;align-items:center;justify-content:center;height:46px;border-radius:var(--radius-l);");
        sb.append("font-size:15px;font-weight:600;cursor:pointer;user-select:none;transition:transform .16s ease,opacity .16s ease;}");
        sb.append(".btn:active{transform:scale(.97);}");
        sb.append(".btn.p{background:var(--primary);color:#fff;}");
        sb.append(".btn.g{background:var(--surface-2);color:var(--on);}");
        sb.append(".btn[disabled]{opacity:.4;pointer-events:none;}");
        sb.append(".sw{position:relative;width:50px;height:30px;border-radius:999px;background:var(--surface-2);");
        sb.append("transition:background .22s ease;flex:none;}");
        sb.append(".sw::after{content:'';position:absolute;top:3px;left:3px;width:24px;height:24px;border-radius:50%;");
        sb.append("background:#fff;box-shadow:0 1px 3px rgba(0,0,0,.28);transition:transform .22s cubic-bezier(.2,.8,.2,1);}");
        sb.append(".sw.on{background:var(--primary);}");
        sb.append(".sw.on::after{transform:translateX(20px);}");
        sb.append(".seg{display:flex;background:var(--surface-2);border-radius:var(--radius-m);padding:3px;gap:3px;}");
        sb.append(".seg div{flex:1;text-align:center;padding:8px 0;border-radius:12px;font-size:13px;cursor:pointer;transition:background .2s ease;}");
        sb.append(".seg div.on{background:var(--surface);color:var(--on);font-weight:600;box-shadow:0 1px 3px rgba(0,0,0,.12);}");
        sb.append(".rng{display:flex;align-items:center;gap:8px;}");
        sb.append(".rng input{width:84px;height:38px;border-radius:12px;border:1px solid var(--outline);");
        sb.append("background:var(--surface-2);color:var(--on);text-align:center;font-size:15px;outline:none;font-family:inherit;}");
        sb.append(".rng input:focus{border-color:var(--primary);}");
        sb.append(".bar{height:8px;border-radius:999px;background:var(--surface-2);overflow:hidden;margin-top:12px;}");
        sb.append(".bar>i{display:block;height:100%;width:0;border-radius:999px;background:var(--primary);");
        sb.append("transition:width .25s ease;}");
        sb.append(".pgt{font-size:13px;color:var(--on2);margin-top:8px;min-height:18px;}");
        sb.append(".res{white-space:pre-wrap;font-size:14px;line-height:1.7;}");
        sb.append(".hide{display:none;}");
        sb.append("pre.log{font-size:11px;line-height:1.5;color:var(--on2);max-height:40vh;overflow:auto;");
        sb.append("background:var(--surface-2);border-radius:12px;padding:10px;white-space:pre-wrap;word-break:break-all;}");
        sb.append(".top{display:flex;align-items:center;justify-content:space-between;margin-top:6px;}");
        sb.append(".close{width:36px;height:36px;border-radius:50%;background:var(--surface-2);");
        sb.append("display:flex;align-items:center;justify-content:center;font-size:16px;cursor:pointer;}");
        sb.append("</style></head><body><div class=\"page\">");

        // 头部
        sb.append("<div class=\"top\"><div class=\"h1\">保存到本地</div>")
                .append("<div class=\"close\" onclick=\"FQAndroid.close()\">✕</div></div>");
        sb.append("<div class=\"sub\">《").append(Xhtml.esc(bookName)).append("》</div>");

        // 状态卡
        sb.append("<div class=\"card\">");
        sb.append("<div class=\"row\"><div><div class=\"lbl\">待保存章节</div>")
                .append("<div class=\"val\" id=\"cNow\">—</div></div>")
                .append("<div class=\"val\" id=\"cLocal\">—</div></div>");
        sb.append("<div class=\"row\"><div><div class=\"lbl\">章节顺序</div>")
                .append("<div class=\"val\" id=\"cOrder\">—</div></div></div>");
        sb.append("</div>");

        // 格式
        sb.append("<div class=\"sec\">保存格式</div>");
        sb.append("<div class=\"card\" style=\"padding:6px 16px\">");
        sb.append("<div class=\"row\"><div class=\"lbl\">纯文本 TXT</div>")
                .append("<div class=\"val\">始终生成</div></div>");
        sb.append("<div class=\"row\"><div class=\"lbl\">图文 HTML</div>")
                .append("<div class=\"sw\" id=\"swHtml\" onclick=\"toggle('html')\"></div></div>");
        sb.append("<div class=\"row\"><div class=\"lbl\">导出插图</div>")
                .append("<div class=\"sw\" id=\"swImg\" onclick=\"toggle('images')\"></div></div>");
        sb.append("</div>");

        // 章节范围
        sb.append("<div class=\"sec\">章节范围</div>");
        sb.append("<div class=\"card\">");
        sb.append("<div class=\"seg\" id=\"segRange\">")
                .append("<div class=\"on\" data-m=\"all\" onclick=\"setMode('all')\">全部</div>")
                .append("<div data-m=\"range\" onclick=\"setMode('range')\">指定范围</div></div>");
        sb.append("<div class=\"row hide\" id=\"rowRange\"><div class=\"rng\">")
                .append("<input id=\"rFrom\" type=\"number\" inputmode=\"numeric\" value=\"1\" min=\"1\">")
                .append("<span class=\"val\">至</span>")
                .append("<input id=\"rTo\" type=\"number\" inputmode=\"numeric\" value=\"1\" min=\"1\">")
                .append("<span class=\"val\">章</span></div></div>");
        sb.append("</div>");

        // 保存按钮 + 进度
        sb.append("<div class=\"card\">");
        sb.append("<div class=\"btn p\" id=\"btnSave\" onclick=\"doSave()\">开始保存</div>");
        sb.append("<div class=\"bar\"><i id=\"bar\"></i></div>");
        sb.append("<div class=\"pgt\" id=\"pgText\"></div>");
        sb.append("</div>");

        // 结果
        sb.append("<div class=\"card hide\" id=\"cardRes\"><div class=\"res\" id=\"res\"></div></div>");

        // 设置
        sb.append("<div class=\"sec\">设置</div>");
        sb.append("<div class=\"card\" style=\"padding:6px 16px\">");
        sb.append("<div class=\"row\"><div class=\"lbl\">自动保存（下载完直接存）</div>")
                .append("<div class=\"sw\" id=\"swAuto\" onclick=\"toggle('auto')\"></div></div>");
        sb.append("<div class=\"row\"><div class=\"lbl\">自动保存静默判定</div>")
                .append("<div class=\"val\" id=\"vIdle\" onclick=\"cycleIdle()\">—</div></div>");
        sb.append("</div>");

        // 诊断
        sb.append("<div class=\"sec\">诊断</div>");
        sb.append("<div class=\"card\">");
        sb.append("<div class=\"row\" onclick=\"showLog()\"><div class=\"lbl\">查看运行日志</div>")
                .append("<div class=\"val\">›</div></div>");
        sb.append("<div class=\"row\" onclick=\"doDump()\"><div class=\"lbl\">打印章节原始字段</div>")
                .append("<div class=\"val\">›</div></div>");
        sb.append("<pre class=\"log hide\" id=\"logBox\"></pre>");
        sb.append("</div>");

        sb.append("</div>");

        // 脚本
        sb.append("<script>");
        sb.append("var S={},mode='all',idle=6,busy=false;");
        sb.append("function $(id){return document.getElementById(id);}");
        sb.append("function render(){");
        sb.append("  $('cNow').textContent=S.buffered+' 章';");
        sb.append("  $('cLocal').textContent=S.local>0?('本地已有 '+S.local+' 章'):'本地暂无';");
        sb.append("  $('cOrder').textContent=S.order+(S.confident?' · 权威':' · 推定');");
        sb.append("  sw('swHtml',S.html);sw('swImg',S.images);sw('swAuto',S.auto);");
        sb.append("  $('vIdle').textContent=S.idle+' 秒';");
        sb.append("  $('rTo').value=S.buffered;");
        sb.append("  $('rFrom').max=S.buffered;$('rTo').max=S.buffered;");
        sb.append("  $('btnSave').textContent='开始保存'+(S.buffered>0?('（'+(mode==='all'?S.buffered:rangeCount())+' 章）'):'');");
        sb.append("}");
        sb.append("function sw(id,on){var e=$(id);if(!e)return;e.className='sw'+(on?' on':'');}");
        sb.append("function refresh(){try{S=JSON.parse(FQAndroid.state());idle=S.idle;render();}catch(e){}}");
        sb.append("function toggle(k){S[k]=!S[k];");
        sb.append("  if(k==='html'||k==='images'||k==='auto')FQAndroid.setBool(k,S[k]);");
        sb.append("  setTimeout(refresh,60);}");
        sb.append("function cycleIdle(){var v=idle>=15?3:idle+3;FQAndroid.setInt('auto_idle',v);setTimeout(refresh,60);}");
        sb.append("function setMode(m){mode=m;var a=$('segRange').children;");
        sb.append("  for(var i=0;i<a.length;i++){a[i].className=(a[i].getAttribute('data-m')===m)?'on':'';}");
        sb.append("  $('rowRange').className=(m==='range')?'row':('row hide');render();}");
        sb.append("function rangeCount(){var a=parseInt($('rFrom').value||'1')||1,b=parseInt($('rTo').value||'0')||0;");
        sb.append("  if(b<a)return 0;return Math.min(b,S.buffered)-a+1;}");
        sb.append("function doSave(){");
        sb.append("  if(busy)return;");
        sb.append("  if(!S.buffered){fqDone('还没有抓到章节 —— 先在番茄里点阅读页顶栏的「下载」或翻几章');return;}");
        sb.append("  var a=1,b=S.buffered;");
        sb.append("  if(mode==='range'){a=parseInt($('rFrom').value||'1')||1;b=parseInt($('rTo').value||'0')||0;");
        sb.append("    if(b<a||a<1){fqDone('章节范围不合法');return;}if(b>S.buffered)b=S.buffered;}");
        sb.append("  busy=true;$('btnSave').setAttribute('disabled','1');");
        sb.append("  $('cardRes').className='card hide';");
        sb.append("  fqProgress(0,'准备中…');");
        sb.append("  FQAndroid.save(a,b,S.html,S.images);");
        sb.append("}");
        sb.append("function fqProgress(p,t){$('bar').style.width=p+'%';$('pgText').textContent=t||'';}");
        sb.append("function fqDone(t){busy=false;$('btnSave').removeAttribute('disabled');");
        sb.append("  $('cardRes').className='card';$('res').textContent=t||'';");
        sb.append("  $('bar').style.width='100%';$('pgText').textContent='';refresh();}");
        sb.append("function showLog(){var e=$('logBox');if(e.className.indexOf('hide')<0){e.className='log hide';return;}");
        sb.append("  e.className='log';e.textContent=FQAndroid.logs();}");
        sb.append("function doDump(){FQAndroid.dump();showLog();}");
        sb.append("refresh();");
        sb.append("</script></body></html>");
        return sb.toString();
    }

    private static String hex(int c) {
        return String.format("#%06X", c & 0xFFFFFF);
    }

    // ══════════════════════════════════════════════════════════
    //  JS 桥
    // ══════════════════════════════════════════════════════════

    static final class Bridge {
        private final Activity act;
        private final WebView web;
        private final Dialog dlg;
        private final String bookId;
        private final String bookName;

        Bridge(Activity act, WebView web, Dialog dlg, String bookId, String bookName) {
            this.act = act;
            this.web = web;
            this.dlg = dlg;
            this.bookId = bookId;
            this.bookName = bookName;
        }

        @JavascriptInterface
        public String state() {
            try {
                JSONObject o = new JSONObject();
                o.put("book", bookName == null ? "" : bookName);
                o.put("buffered", Store.bufCount(bookId));
                Store.Order od = Store.order(bookId);
                o.put("order", od.strategy);
                o.put("confident", od.confident);
                o.put("html", Store.cfgHtml());
                o.put("images", Store.cfgImages());
                o.put("auto", Store.cfgAuto());
                o.put("idle", Store.cfgAutoIdleSec());
                int local = 0;
                try {
                    if (Files.notEmpty(bookName)) {
                        byte[] old = Files.read(Files.ROOT + "/" + Files.safe(bookName, 60),
                                Files.safe(bookName, 80) + ".txt");
                        if (old != null && old.length > 0) {
                            local = Library.parse(new String(old, Files.UTF8), null).size();
                        }
                    }
                } catch (Throwable ignore) {
                }
                o.put("local", local);
                return o.toString();
            } catch (Throwable t) {
                Logs.e("Bridge.state", t);
                return "{}";
            }
        }

        @JavascriptInterface
        public void setBool(String key, boolean v) {
            Store.setBool(key, v);
        }

        @JavascriptInterface
        public void setInt(String key, int v) {
            Store.setInt(key, v);
        }

        @JavascriptInterface
        public void save(final int from, final int to, final boolean html, final boolean img) {
            final Activity a = act;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    Store.setBool("html", html);
                    Store.setBool("images", img);
                    String summary;
                    try {
                        Store.Order full = Store.order(bookId);
                        java.util.List<Store.ChapterBuf> sub = new java.util.ArrayList<Store.ChapterBuf>();
                        int n = full.list.size();
                        int a1 = Math.max(1, from);
                        int b1 = Math.min(n, to <= 0 ? n : to);
                        for (int i = a1 - 1; i < b1; i++) sub.add(full.list.get(i));
                        // 只导出选中的章节区间；顺序沿用全书已算好的权威顺序
                        Store.Order scoped = new Store.Order(sub,
                                full.strategy, full.detail + "（范围 " + a1 + "-" + b1 + "）",
                                full.confident);
                        summary = Exporter.export(bookId, bookName, scoped, new Exporter.Prog() {
                            @Override
                            public void set(final int percent, final String text) {
                                post("fqProgress(" + percent + "," + jsStr(text) + ")");
                            }
                        });
                        Ui.syncAutoSaveBaseline(bookId);
                    } catch (Throwable t) {
                        Logs.e("Bridge.save", t);
                        summary = "保存失败: " + t;
                    }
                    post("fqDone(" + jsStr(summary) + ")");
                }
            }, "fq-panel-save").start();
        }

        @JavascriptInterface
        public String logs() {
            try {
                return Logs.tail(200);
            } catch (Throwable t) {
                return "";
            }
        }

        @JavascriptInterface
        public void dump() {
            try {
                Ui.dumpChapters(bookId);
            } catch (Throwable ignore) {
            }
        }

        @JavascriptInterface
        public void close() {
            try {
                dlg.dismiss();
            } catch (Throwable ignore) {
            }
        }

        private void post(final String js) {
            try {
                web.post(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            web.evaluateJavascript(js, null);
                        } catch (Throwable ignore) {
                        }
                    }
                });
            } catch (Throwable ignore) {
            }
        }

        private static String jsStr(String s) {
            if (s == null) return "''";
            StringBuilder b = new StringBuilder("'");
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '\\') b.append("\\\\");
                else if (c == '\'') b.append("\\'");
                else if (c == '\n') b.append("\\n");
                else if (c == '\r') b.append("");
                else if (c < 0x20) b.append(' ');
                else b.append(c);
            }
            return b.append("'").toString();
        }
    }
}