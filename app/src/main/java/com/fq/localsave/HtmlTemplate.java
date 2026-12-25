package com.fq.localsave;

/**
 * HyperOS 4 / miuix 风格的离线单文件 HTML 模板。
 *
 * 分四块：
 *   css()    —— 设计令牌（深浅色）+ 圆角卡片 + 磨砂吸顶栏 + 过渡动画
 *   chrome() —— 吸顶搜索栏（输入框 / 匹配计数 / 上下条 / 主题切换 / 结果虚拟列表）
 *   toc()    —— 可折叠目录卡片
 *   script() —— 搜索内核：预建文本索引 + 分片扫描 + 虚拟列表 + 按章高亮
 *
 * 搜索性能（对比旧版）：
 *   旧版每次按键都 querySelectorAll('#fqBody p') + 逐段 innerHTML 重写 + 正则高亮。
 *   1000 章 ≈ 3 万个 <p>，一次按键要重写几万个节点 → 500ms~2s，滚动跟着抖。
 *   新版：正文在首屏之后 idle 时抽成纯文本索引（每章一条）；
 *         搜索只做字符串 indexOf，按 80 章一片做时间切片、可中断；
 *         输入 110ms 防抖；
 *         结果用固定行高虚拟列表（永远只渲染屏幕内的十几行）；
 *         高亮只在「跳转到的那一章」里做，不再整本重写 DOM。
 */
final class HtmlTemplate {

    private HtmlTemplate() {
    }

    // ══════════════════════════════════════════════════════════
    //  CSS
    // ══════════════════════════════════════════════════════════

    static String css() {
        StringBuilder sb = new StringBuilder(8192);
        sb.append("<style id=\"fqStyle\">\n");
        sb.append(":root{\n");
        sb.append("  --bg:#f7f7f8; --surface:#ffffff; --surface-2:#eff1f4; --on-surface:#0f1114;\n");
        sb.append("  --on-surface-2:#5c636c; --outline:rgba(0,0,0,.08); --primary:#3482ff;\n");
        sb.append("  --mark:#ffe28a; --mark-on:#1a1a1a;\n");
        sb.append("  --radius-l:22px; --radius-m:16px; --radius-s:12px;\n");
        sb.append("  --blur:saturate(170%) blur(18px);\n");
        sb.append("  --shadow:0 1px 2px rgba(0,0,0,.05),0 10px 30px rgba(0,0,0,.06);\n");
        sb.append("}\n");
        sb.append("[data-theme=\"dark\"]{\n");
        sb.append("  --bg:#0e0f11; --surface:#1a1c1f; --surface-2:#24272b; --on-surface:#eef0f3;\n");
        sb.append("  --on-surface-2:#9aa2ac; --outline:rgba(255,255,255,.10); --primary:#4c8dff;\n");
        sb.append("  --mark:#8a6d1f; --mark-on:#fff5d6;\n");
        sb.append("  --shadow:0 1px 2px rgba(0,0,0,.4),0 10px 30px rgba(0,0,0,.35);\n");
        sb.append("}\n");
        sb.append("@media (prefers-color-scheme:dark){\n");
        sb.append("  :root:not([data-theme=\"light\"]){\n");
        sb.append("    --bg:#0e0f11; --surface:#1a1c1f; --surface-2:#24272b; --on-surface:#eef0f3;\n");
        sb.append("    --on-surface-2:#9aa2ac; --outline:rgba(255,255,255,.10); --primary:#4c8dff;\n");
        sb.append("    --mark:#8a6d1f; --mark-on:#fff5d6;\n");
        sb.append("    --shadow:0 1px 2px rgba(0,0,0,.4),0 10px 30px rgba(0,0,0,.35);\n");
        sb.append("  }\n");
        sb.append("}\n");
        sb.append("*{box-sizing:border-box;-webkit-tap-highlight-color:transparent;}\n");
        sb.append("html,body{margin:0;padding:0;}\n");
        sb.append("body{background:var(--bg);color:var(--on-surface);padding:0 18px;\n");
        sb.append("  font-family:-apple-system,BlinkMacSystemFont,\"MiSans\",\"PingFang SC\",\"Noto Sans CJK SC\",\"Microsoft YaHei\",sans-serif;\n");
        sb.append("  font-size:17px;line-height:1.95;letter-spacing:.01em;\n");
        sb.append("  transition:background .28s ease,color .28s ease;}\n");
        sb.append("h1,.meta,.toc,#fqBody{max-width:46em;margin-left:auto;margin-right:auto;}\n");
        sb.append("h1{padding-top:18px;}\n");
        sb.append(".fqtop{right:max(18px,calc(50% - 23em + 18px));}\n");
        sb.append("#fqBody{padding-bottom:80px;}\n");
        sb.append(".fqbar{position:sticky;top:0;z-index:20;margin:0 -18px 16px;padding:10px 18px 12px;\n");
        sb.append("  background:rgba(247,247,248,.72);\n");
        sb.append("  -webkit-backdrop-filter:var(--blur);backdrop-filter:var(--blur);\n");
        sb.append("  border-bottom:1px solid var(--outline);\n");
        sb.append("  transition:background .28s ease,border-color .28s ease;}\n");
        sb.append("[data-theme=\"dark\"] .fqbar{background:rgba(14,15,17,.72);}\n");
        sb.append("@media (prefers-color-scheme:dark){:root:not([data-theme=\"light\"]) .fqbar{background:rgba(14,15,17,.72);}}\n");
        sb.append(".fqrow{display:flex;align-items:center;gap:8px;}\n");
        sb.append(".fqfield{flex:1;display:flex;align-items:center;gap:8px;height:44px;padding:0 14px;\n");
        sb.append("  background:var(--surface);border:1px solid var(--outline);border-radius:var(--radius-l);\n");
        sb.append("  box-shadow:var(--shadow);transition:box-shadow .22s ease,border-color .22s ease;}\n");
        sb.append(".fqfield:focus-within{border-color:var(--primary);box-shadow:0 0 0 3px rgba(52,130,255,.22),var(--shadow);}\n");
        sb.append(".fqfield svg{flex:none;width:18px;height:18px;opacity:.5;}\n");
        sb.append(".fqfield input{flex:1;min-width:0;height:100%;border:0;outline:0;background:transparent;\n");
        sb.append("  color:var(--on-surface);font-size:16px;font-family:inherit;}\n");
        sb.append(".fqfield input::placeholder{color:var(--on-surface-2);}\n");
        sb.append(".fqicon{flex:none;width:44px;height:44px;display:flex;align-items:center;justify-content:center;\n");
        sb.append("  border:1px solid var(--outline);border-radius:50%;background:var(--surface);\n");
        sb.append("  color:var(--on-surface);font-size:16px;cursor:pointer;user-select:none;\n");
        sb.append("  box-shadow:var(--shadow);transition:transform .18s ease,background .22s ease;}\n");
        sb.append(".fqicon:active{transform:scale(.92);}\n");
        sb.append(".fqmeta{display:flex;align-items:center;gap:10px;margin-top:8px;padding:0 4px;\n");
        sb.append("  font-size:13px;color:var(--on-surface-2);}\n");
        sb.append("#fqInfo{flex:1;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;}\n");
        sb.append(".fqsm{width:34px;height:34px;font-size:12px;}\n");
        sb.append(".fqres{max-height:0;overflow:auto;margin-top:10px;border-radius:var(--radius-m);\n");
        sb.append("  background:var(--surface);box-shadow:var(--shadow);\n");
        sb.append("  transition:max-height .28s cubic-bezier(.2,.8,.2,1),opacity .2s ease,transform .24s ease;\n");
        sb.append("  opacity:0;transform:translateY(-6px);-webkit-overflow-scrolling:touch;}\n");
        sb.append(".fqres.on{max-height:42vh;opacity:1;transform:none;}\n");
        sb.append(".fqres-in{position:relative;overflow:hidden;}\n");
        sb.append(".fqr{position:absolute;left:0;right:0;height:56px;display:flex;align-items:center;gap:10px;\n");
        sb.append("  padding:0 16px;cursor:pointer;transition:background .16s ease;}\n");
        sb.append(".fqr:active{background:var(--surface-2);}\n");
        sb.append(".fqr .fqt{flex:1;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;\n");
        sb.append("  font-size:15px;color:var(--on-surface);}\n");
        sb.append(".fqr .fqc{flex:none;font-size:12px;color:var(--on-surface-2);}\n");
        sb.append(".fqr .fqc em{font-style:normal;color:var(--primary);font-weight:600;}\n");
        sb.append(".fqempty{padding:18px 16px;font-size:14px;color:var(--on-surface-2);}\n");
        sb.append(".toc{background:var(--surface);border:1px solid var(--outline);border-radius:var(--radius-l);\n");
        sb.append("  box-shadow:var(--shadow);padding:6px 0;margin:4px 0 22px;overflow:hidden;\n");
        sb.append("  transition:background .28s ease,box-shadow .28s ease;}\n");
        sb.append(".toc summary{cursor:pointer;list-style:none;padding:14px 20px;font-size:16px;font-weight:600;\n");
        sb.append("  color:var(--on-surface);display:flex;align-items:center;justify-content:space-between;}\n");
        sb.append(".toc summary::-webkit-details-marker{display:none;}\n");
        sb.append(".toc summary::after{content:\"\\203A\";font-size:20px;color:var(--on-surface-2);\n");
        sb.append("  transition:transform .26s cubic-bezier(.2,.8,.2,1);}\n");
        sb.append(".toc[open] summary::after{transform:rotate(90deg);}\n");
        sb.append(".toc ol{max-height:52vh;overflow:auto;margin:0;padding:0 8px 8px;list-style:none;}\n");
        sb.append(".toc li a{display:block;padding:10px 12px;border-radius:var(--radius-s);\n");
        sb.append("  color:var(--on-surface);text-decoration:none;font-size:15px;\n");
        sb.append("  white-space:nowrap;overflow:hidden;text-overflow:ellipsis;transition:background .16s ease;}\n");
        sb.append(".toc li a:active{background:var(--surface-2);color:var(--primary);}\n");
        sb.append("h1{font-size:1.62em;font-weight:700;letter-spacing:-.01em;margin:22px 0 6px;line-height:1.35;}\n");
        sb.append(".meta{color:var(--on-surface-2);font-size:.82em;text-indent:0;margin:0 0 18px;}\n");
        sb.append("h2{font-size:1.16em;font-weight:700;margin:2.4em 0 1em;padding-bottom:.4em;\n");
        sb.append("  border-bottom:1px solid var(--outline);scroll-margin-top:8em;line-height:1.5;}\n");
        sb.append("p{margin:.85em 0;text-indent:2em;}\n");
        sb.append("img{max-width:100%;height:auto;display:block;margin:1.3em auto;border-radius:var(--radius-m);\n");
        sb.append("  box-shadow:var(--shadow);}\n");
        sb.append(".cap{text-align:center;color:var(--on-surface-2);font-size:.86em;text-indent:0;}\n");
        sb.append("#fqBody>p,#fqBody>img{content-visibility:auto;contain-intrinsic-size:auto 1.9em;}\n");
        sb.append("mark{background:var(--mark);color:var(--mark-on);border-radius:6px;padding:0 .12em;}\n");
        sb.append("mark.fqon{outline:2px solid var(--primary);}\n");
        sb.append(".fqtop{position:fixed;right:18px;bottom:22px;width:46px;height:46px;border-radius:50%;\n");
        sb.append("  display:flex;align-items:center;justify-content:center;background:var(--surface);\n");
        sb.append("  border:1px solid var(--outline);box-shadow:var(--shadow);color:var(--on-surface);\n");
        sb.append("  font-size:18px;cursor:pointer;opacity:0;pointer-events:none;z-index:21;\n");
        sb.append("  transition:opacity .26s ease,transform .26s cubic-bezier(.2,.8,.2,1);}\n");
        sb.append(".fqtop.on{opacity:1;pointer-events:auto;}\n");
        sb.append(".fqtop:active{transform:scale(.9);}\n");
        sb.append("@media (prefers-reduced-motion:reduce){*{transition:none!important;animation:none!important;}}\n");
        sb.append("</style>");
        return sb.toString();
    }

    // ══════════════════════════════════════════════════════════
    //  吸顶搜索栏 / 目录 / 回到顶部
    // ══════════════════════════════════════════════════════════

    static String chrome() {
        StringBuilder sb = new StringBuilder(4096);
        sb.append("<div class=\"fqbar\">\n");
        sb.append("<div class=\"fqrow\">\n");
        sb.append("<div class=\"fqfield\">\n");
        sb.append("<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"2\">")
                .append("<circle cx=\"11\" cy=\"11\" r=\"7\"/><path d=\"M20 20l-3.6-3.6\"/></svg>\n");
        sb.append("<input id=\"fqQ\" type=\"search\" placeholder=\"搜索全书…\" autocomplete=\"off\" ")
                .append("enterkeyhint=\"search\" oninput=\"fqFind(this.value)\">\n");
        sb.append("</div>\n");
        sb.append("<a class=\"fqicon\" id=\"fqTheme\" href=\"javascript:void 0\" onclick=\"fqTheme()\" ")
                .append("aria-label=\"切换深浅色\">&#9790;</a>\n");
        sb.append("</div>\n");
        sb.append("<div class=\"fqmeta\">\n");
        sb.append("<span id=\"fqInfo\">输入关键词搜索全书</span>\n");
        sb.append("<a class=\"fqicon fqsm\" href=\"javascript:void 0\" onclick=\"fqStep(-1)\" ")
                .append("aria-label=\"上一个\">&#9650;</a>\n");
        sb.append("<a class=\"fqicon fqsm\" href=\"javascript:void 0\" onclick=\"fqStep(1)\" ")
                .append("aria-label=\"下一个\">&#9660;</a>\n");
        sb.append("</div>\n");
        sb.append("<div class=\"fqres\" id=\"fqRes\"><div class=\"fqres-in\" id=\"fqResIn\"></div></div>\n");
        sb.append("</div>\n");
        return sb.toString();
    }

    /** 目录：<details> 外壳 + 逐章锚点链接 */
    static String toc(java.util.List<HtmlLib.Block> blocks) {
        StringBuilder sb = new StringBuilder(1 << 14);
        sb.append("<details class=\"toc\"><summary>目录（共 ").append(blocks.size())
                .append(" 章）</summary>\n<ol>\n");
        for (int i = 0; i < blocks.size(); i++) {
            sb.append("<li><a href=\"#c").append(i + 1).append("\">")
                    .append(Xhtml.esc(blocks.get(i).title)).append("</a></li>\n");
        }
        sb.append("</ol></details>\n");
        return sb.toString();
    }

    /** 回到顶部按钮（放在 body 末尾） */
    static String backTop() {
        return "<a class=\"fqtop\" id=\"fqTop\" href=\"javascript:void 0\" onclick=\"fqGoTop()\" "
                + "aria-label=\"回到顶部\">&#8593;</a>\n";
    }

    // ══════════════════════════════════════════════════════════
    //  脚本
    // ══════════════════════════════════════════════════════════

    static String script() {
        StringBuilder sb = new StringBuilder(16384);
        sb.append("<script>\n");
        sb.append("var FQ={idx:null,tok:0,res:[],ri:-1,marks:[],mi:-1,q:'',timer:0,row:56,win:16,raf:0,theme:''};\n");
        sb.append("function fqEl(id){return document.getElementById(id);}\n");
        sb.append("function fqEsc(s){return String(s==null?'':s)")
                .append(".replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;');}\n");

        sb.append("function fqApplyTheme(t){\n");
        sb.append("  if(t==='dark'||t==='light'){document.documentElement.setAttribute('data-theme',t);}\n");
        sb.append("  else{document.documentElement.removeAttribute('data-theme');t='';}\n");
        sb.append("  FQ.theme=t;\n");
        sb.append("  var b=fqEl('fqTheme');\n");
        sb.append("  if(b){b.innerHTML=(t==='dark')?'&#9728;':'&#9790;';}\n");
        sb.append("}\n");
        sb.append("function fqTheme(){\n");
        sb.append("  var dark=(FQ.theme==='dark')||(!FQ.theme&&window.matchMedia&&")
                .append("window.matchMedia('(prefers-color-scheme:dark)').matches);\n");
        sb.append("  var t=dark?'light':'dark';\n");
        sb.append("  try{localStorage.setItem('fqTheme',t);}catch(e){}\n");
        sb.append("  fqApplyTheme(t);\n");
        sb.append("}\n");

        // 索引：把每章正文抽成一条纯文本
        sb.append("function fqBuild(){\n");
        sb.append("  if(FQ.idx) return FQ.idx;\n");
        sb.append("  var body=fqEl('fqBody'), chs=[];\n");
        sb.append("  if(!body){FQ.idx=chs;return chs;}\n");
        sb.append("  var kids=body.children, cur=null, i, el, tx;\n");
        sb.append("  for(i=0;i<kids.length;i++){\n");
        sb.append("    el=kids[i];\n");
        sb.append("    if(el.tagName==='H2'){\n");
        sb.append("      cur={id:el.id||'',title:el.textContent||'',text:'',low:'',tlow:(el.textContent||'').toLowerCase()};\n");
        sb.append("      chs.push(cur);\n");
        sb.append("    }else if(cur){\n");
        sb.append("      tx=el.textContent;\n");
        sb.append("      if(tx) cur.text+=tx+'\\n';\n");
        sb.append("    }\n");
        sb.append("  }\n");
        sb.append("  for(i=0;i<chs.length;i++){chs[i].low=chs[i].text.toLowerCase();chs[i].text='';}\n");
        sb.append("  FQ.idx=chs;return chs;\n");
        sb.append("}\n");

        sb.append("function fqFind(v){\n");
        sb.append("  FQ.q=(v||'').trim();\n");
        sb.append("  if(FQ.timer){clearTimeout(FQ.timer);FQ.timer=0;}\n");
        sb.append("  if(!FQ.q){fqShow([],'输入关键词搜索全书');return;}\n");
        sb.append("  FQ.timer=setTimeout(fqRun,110);\n");
        sb.append("}\n");

        sb.append("function fqRun(){\n");
        sb.append("  var q=FQ.q.toLowerCase();\n");
        sb.append("  if(!q) return;\n");
        sb.append("  var idx=fqBuild(), tok=++FQ.tok, out=[], i=0, n=idx.length;\n");
        sb.append("  fqInfo('搜索中…');\n");
        sb.append("  function step(){\n");
        sb.append("    if(tok!==FQ.tok) return;\n");
        sb.append("    var end=Math.min(n,i+80), k, pos, hits, c;\n");
        sb.append("    for(;i<end;i++){\n");
        sb.append("      c=idx[i];hits=0;pos=0;\n");
        sb.append("      while(c.low&&(k=c.low.indexOf(q,pos))>=0){hits++;pos=k+q.length;if(hits>400)break;}\n");
        sb.append("      if(hits>0||(c.tlow&&c.tlow.indexOf(q)>=0)) out.push({i:i,hits:hits});\n");
        sb.append("    }\n");
        sb.append("    if(i<n){setTimeout(step,0);return;}\n");
        sb.append("    FQ.ri=-1;\n");
        sb.append("    fqShow(out,out.length?(out.length+' 章匹配 · 共 '+fqHits(out)+' 处'):'没有匹配');\n");
        sb.append("    if(out.length){FQ.ri=0;fqJump(0);}\n");
        sb.append("  }\n");
        sb.append("  step();\n");
        sb.append("}\n");
        sb.append("function fqHits(a){var s=0,i;for(i=0;i<a.length;i++)s+=a[i].hits;return s;}\n");
        sb.append("function fqInfo(t){var e=fqEl('fqInfo');if(e)e.innerHTML=t;}\n");

        sb.append("function fqShow(arr,msg){\n");
        sb.append("  var box=fqEl('fqRes'), inn=fqEl('fqResIn');\n");
        sb.append("  if(!box||!inn) return;\n");
        sb.append("  FQ.res=arr;\n");
        sb.append("  if(!arr.length){\n");
        sb.append("    inn.style.height='auto';\n");
        sb.append("    inn.innerHTML='<div class=\"fqempty\">'+fqEsc(msg)+'</div>';\n");
        sb.append("    box.className='fqres on';\n");
        sb.append("    fqInfo(fqEsc(msg));\n");
        sb.append("    return;\n");
        sb.append("  }\n");
        sb.append("  inn.style.height=(arr.length*FQ.row)+'px';\n");
        sb.append("  box.className='fqres on';\n");
        sb.append("  fqInfo(msg);\n");
        sb.append("  box.onscroll=function(){\n");
        sb.append("    if(FQ.raf) return;\n");
        sb.append("    FQ.raf=requestAnimationFrame(function(){FQ.raf=0;fqPaint();});\n");
        sb.append("  };\n");
        sb.append("  box.scrollTop=0;\n");
        sb.append("  fqPaint();\n");
        sb.append("}\n");
        sb.append("function fqPaint(){\n");
        sb.append("  var box=fqEl('fqRes'), inn=fqEl('fqResIn'), idx=FQ.idx;\n");
        sb.append("  if(!box||!inn||!idx) return;\n");
        sb.append("  var first=Math.floor(box.scrollTop/FQ.row)-2;\n");
        sb.append("  if(first<0) first=0;\n");
        sb.append("  var last=first+FQ.win;\n");
        sb.append("  if(last>FQ.res.length) last=FQ.res.length;\n");
        sb.append("  var h='',i,r,c,t;\n");
        sb.append("  for(i=first;i<last;i++){\n");
        sb.append("    r=FQ.res[i];c=idx[r.i];\n");
        sb.append("    t=c?c.title:('第 '+(r.i+1)+' 章');\n");
        sb.append("    h+='<div class=\"fqr\" style=\"top:'+(i*FQ.row)+'px\" onclick=\"fqPick('+i+')\">'\n");
        sb.append("      +'<div class=\"fqt\">'+fqEsc(t)+'</div>'\n");
        sb.append("      +'<div class=\"fqc\">'+(r.hits?('共 <em>'+r.hits+'</em> 处'):'标题匹配')+'</div></div>';\n");
        sb.append("  }\n");
        sb.append("  inn.innerHTML=h;\n");
        sb.append("}\n");
        sb.append("function fqPick(i){FQ.ri=i;fqJump(i);}\n");

        sb.append("function fqJump(i){\n");
        sb.append("  var idx=FQ.idx||fqBuild(), r=FQ.res[i];\n");
        sb.append("  if(!r||!idx[r.i]) return;\n");
        sb.append("  var h2=document.getElementById(idx[r.i].id);\n");
        sb.append("  if(!h2) return;\n");
        sb.append("  try{h2.scrollIntoView({behavior:'smooth',block:'start'});}catch(e){h2.scrollIntoView();}\n");
        sb.append("  fqHi(h2);\n");
        sb.append("  FQ.mi=FQ.marks.length?0:-1;\n");
        sb.append("  fqMark();\n");
        sb.append("  fqInfo('第 '+(FQ.ri+1)+'/'+FQ.res.length+' 章'+(FQ.marks.length?(' · '+(FQ.mi+1)+'/'+FQ.marks.length+' 处'):''));\n");
        sb.append("}\n");
        sb.append("function fqHi(h2){\n");
        sb.append("  fqClear();\n");
        sb.append("  if(!FQ.q) return;\n");
        sb.append("  var q=FQ.q.toLowerCase(), el=h2.nextElementSibling;\n");
        sb.append("  while(el&&el.tagName!=='H2'){fqMarkIn(el,q);el=el.nextElementSibling;}\n");
        sb.append("}\n");
        sb.append("function fqMarkIn(root,q){\n");
        sb.append("  var nodes=[],i;\n");
        sb.append("  if(root.nodeType===3){nodes.push(root);}\n");
        sb.append("  else{\n");
        sb.append("    var w=document.createTreeWalker(root,4,null,false),n;\n");
        sb.append("    while((n=w.nextNode())){if(n.nodeValue&&n.nodeValue.length)nodes.push(n);}\n");
        sb.append("  }\n");
        sb.append("  for(i=0;i<nodes.length;i++){\n");
        sb.append("    var tn=nodes[i],tx=tn.nodeValue,low=tx.toLowerCase(),pos=0,k,last=0,frag=null;\n");
        sb.append("    while((k=low.indexOf(q,pos))>=0){\n");
        sb.append("      if(!frag) frag=document.createDocumentFragment();\n");
        sb.append("      if(k>last) frag.appendChild(document.createTextNode(tx.substring(last,k)));\n");
        sb.append("      var mk=document.createElement('mark');\n");
        sb.append("      mk.textContent=tx.substr(k,q.length);\n");
        sb.append("      frag.appendChild(mk);FQ.marks.push(mk);\n");
        sb.append("      last=k+q.length;pos=last;\n");
        sb.append("    }\n");
        sb.append("    if(frag){\n");
        sb.append("      if(last<tx.length) frag.appendChild(document.createTextNode(tx.substring(last)));\n");
        sb.append("      if(tn.parentNode) tn.parentNode.replaceChild(frag,tn);\n");
        sb.append("    }\n");
        sb.append("  }\n");
        sb.append("}\n");
        sb.append("function fqClear(){\n");
        sb.append("  for(var i=0;i<FQ.marks.length;i++){\n");
        sb.append("    var m=FQ.marks[i],p=m.parentNode;\n");
        sb.append("    if(!p) continue;\n");
        sb.append("    p.replaceChild(document.createTextNode(m.textContent),m);\n");
        sb.append("    if(p.normalize) p.normalize();\n");
        sb.append("  }\n");
        sb.append("  FQ.marks=[];FQ.mi=-1;\n");
        sb.append("}\n");
        sb.append("function fqMark(){\n");
        sb.append("  for(var i=0;i<FQ.marks.length;i++){\n");
        sb.append("    FQ.marks[i].className=(i===FQ.mi)?'fqon':'';\n");
        sb.append("  }\n");
        sb.append("  if(FQ.mi>=0&&FQ.marks[FQ.mi]){\n");
        sb.append("    try{FQ.marks[FQ.mi].scrollIntoView({behavior:'smooth',block:'center'});}catch(e){}\n");
        sb.append("  }\n");
        sb.append("}\n");

        sb.append("function fqStep(d){\n");
        sb.append("  if(!FQ.res.length) return;\n");
        sb.append("  if(FQ.marks.length>0){\n");
        sb.append("    var ni=FQ.mi+d;\n");
        sb.append("    if(ni>=0&&ni<FQ.marks.length){\n");
        sb.append("      FQ.mi=ni;fqMark();\n");
        sb.append("      fqInfo('第 '+(FQ.ri+1)+'/'+FQ.res.length+' 章 · '+(FQ.mi+1)+'/'+FQ.marks.length+' 处');\n");
        sb.append("      return;\n");
        sb.append("    }\n");
        sb.append("    if(d>0&&FQ.ri+1>=FQ.res.length) return;\n");
        sb.append("    if(d<0&&FQ.ri<=0) return;\n");
        sb.append("  }\n");
        sb.append("  FQ.ri=(FQ.ri+d+FQ.res.length)%FQ.res.length;\n");
        sb.append("  fqJump(FQ.ri);\n");
        sb.append("}\n");

        sb.append("function fqGoTop(){\n");
        sb.append("  try{window.scrollTo({top:0,behavior:'smooth'});}catch(e){window.scrollTo(0,0);}\n");
        sb.append("}\n");
        sb.append("function fqTop(){\n");
        sb.append("  var b=fqEl('fqTop');\n");
        sb.append("  if(b) b.className=(window.scrollY>600)?'fqtop on':'fqtop';\n");
        sb.append("}\n");
        sb.append("window.addEventListener('scroll',fqTop,{passive:true});\n");

        sb.append("(function(){\n");
        sb.append("  try{var t=localStorage.getItem('fqTheme');fqApplyTheme(t||'');}catch(e){fqApplyTheme('');}\n");
        sb.append("  var idle=window.requestIdleCallback||function(f){return setTimeout(f,300);};\n");
        sb.append("  idle(function(){fqBuild();});\n");
        sb.append("  fqTop();\n");
        sb.append("})();\n");
        sb.append("</script>");
        return sb.toString();
    }
}