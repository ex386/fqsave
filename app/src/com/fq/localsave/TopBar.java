package com.fq.localsave;

import android.app.Activity;
import android.graphics.Rect;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import java.util.ArrayList;
import java.util.List;

/**
 * 阅读页顶栏「下载」按钮定位器（番茄 7.4.5.32 实测）。
 *
 * ── 为什么不能按文案找 TextView ──────────────────────────────
 *  7.x 的阅读页顶栏是 Compose 画的，原生 View 树里没有那个按钮的实体：
 *      com.dragon.read.kmp.reader.download.DownloadButtonKt
 *          DownloadButtonContent(...)        ← 文字形态
 *          DownloadIconButtonContent(...)    ← 图标形态（顶栏用的就是这个）
 *      DownloadUiState / DownloadViewMgr / DownloadVisualState
 *  所以旧版「findByTexts(ANCHORS) 找 TextView 并排插入」在 7.x 上必然落空，
 *  只能退化成悬浮红点。
 *
 * ── 按特征找（不依赖任何易变的混淆名）────────────────────────
 *  Compose 会把语义树通过 ViewGroup.getAccessibilityNodeProvider() 暴露出来
 *  （androidx.compose.ui.platform.AndroidComposeView#getAccessibilityNodeProvider）。
 *  流程：
 *    ① 在宿主视图树里找 Compose 宿主：一个占屏宽 ≥60% 的 ViewGroup，且它的
 *       nodeProvider 类名里带 Compose 的语义委托（或 View 自身就是 ComposeView）。
 *       —— 这里不看任何 com.dragon.read.* 的类名，宿主改包名/混淆也不影响。
 *    ② 从 nodeProvider 取 HOST_VIEW_ID 根节点，深度优先遍历虚拟节点；
 *    ③ 节点的 contentDescription / text 命中「下载/缓存/离线/已下载/下载中」等词，
 *       且它的矩形落在屏幕上部且体积像图标按钮 → 就是宿主下载按钮；
 *    ④ getBoundsInScreen 拿矩形；
 *    ⑤ 都没命中时兜底：取顶部那一排可点击节点里最靠右的一个（顶栏下载在最右）。
 *  全部失败才回退悬浮按钮，并把原因写进日志。
 *
 * 找到矩形后，Ui 按同一矩形/间距叠一个同尺寸按钮，用「顶栏是否可见」信号同步显隐
 * （Compose 顶栏收起时该节点不再出现在语义树里 → 我们的按钮一起藏）。
 */
final class TopBar {

    private TopBar() {
    }

    /** 命中结果 */
    static final class Hit {
        public final Rect rect;      // 屏幕坐标
        public final String label;   // 命中的文案（日志/调试用）
        public final boolean byFeature;

        Hit(Rect rect, String label, boolean byFeature) {
            this.rect = rect;
            this.label = label;
            this.byFeature = byFeature;
        }
    }

    /** 命中关键词：宿主下载按钮的文案/描述候选 */
    private static final String[] WORDS = {
            "下载", "缓存", "离线", "全书下载", "下载全书", "下载本", "已下载", "下载中",
            "download", "Download", "DOWNLOAD"
    };

    /** 找宿主下载按钮的屏幕矩形；找不到返回 null。必须主线程调用。 */
    static Hit find(Activity act) {
        if (act == null) return null;
        try {
            View decor = act.getWindow().getDecorView();
            List<View> composes = new ArrayList<View>();
            collectComposeViews(decor, composes);
            if (composes.isEmpty()) {
                Logs.i("TopBar: 视图树里没有 Compose 宿主");
                return null;
            }
            for (View cv : composes) {
                Hit h = searchInCompose(cv);
                if (h != null) return h;
            }
            for (View cv : composes) {
                Hit h = fallbackRightmost(act, cv);
                if (h != null) {
                    Logs.w("TopBar: 文案特征没命中，使用「顶栏最右可点击节点」兜底");
                    return h;
                }
            }
        } catch (Throwable t) {
            Logs.e("TopBar.find", t);
        }
        return null;
    }

    // ══════════════════════════════════════════════════════════
    //  ① 找 Compose 宿主 View
    // ══════════════════════════════════════════════════════════

    private static void collectComposeViews(View v, List<View> out) {
        if (v == null) return;
        if (v instanceof ViewGroup) {
            if (looksLikeCompose(v)) out.add(v);
            ViewGroup g = (ViewGroup) v;
            int n = g.getChildCount();
            for (int i = 0; i < n; i++) {
                collectComposeViews(g.getChildAt(i), out);
            }
        }
    }

    private static boolean looksLikeCompose(View v) {
        try {
            String cn = v.getClass().getName();
            if (cn.indexOf("AndroidComposeView") >= 0 || cn.indexOf("ComposeView") >= 0) return true;
            if (Build.VERSION.SDK_INT >= 16) {
                AccessibilityNodeProvider p = v.getAccessibilityNodeProvider();
                if (p == null) return false;
                String pn = p.getClass().getName();
                if (pn.indexOf("AndroidComposeView") < 0
                        && pn.indexOf("Semantics") < 0
                        && pn.indexOf("AccessibilityNodeProvider") < 0) {
                    return false;
                }
                // Compose 的 provider 挂在占屏宽的全屏容器上
                int w = v.getWidth();
                int screenW = 0;
                try {
                    screenW = v.getResources().getDisplayMetrics().widthPixels;
                } catch (Throwable ignore) {
                }
                return w > 0 && v.getHeight() > 0 && screenW > 0 && w >= screenW * 0.6f;
            }
        } catch (Throwable ignore) {
        }
        return false;
    }

    // ══════════════════════════════════════════════════════════
    //  ② 遍历语义节点，按文案特征找下载按钮
    // ══════════════════════════════════════════════════════════

    private static Hit searchInCompose(View composeView) {
        if (Build.VERSION.SDK_INT < 16) return null;
        try {
            AccessibilityNodeProvider np = composeView.getAccessibilityNodeProvider();
            if (np == null) return null;
            AccessibilityNodeInfo root =
                    np.createAccessibilityNodeInfo(AccessibilityNodeProvider.HOST_VIEW_ID);
            if (root == null) return null;
            Hit h = walk(root, 0);
            if (h != null) {
                Logs.i("TopBar: 语义树命中「" + h.label + "」 rect=" + h.rect.left + ","
                        + h.rect.top + "," + h.rect.right + "," + h.rect.bottom);
            }
            return h;
        } catch (Throwable t) {
            Logs.e("TopBar.searchInCompose", t);
            return null;
        }
    }

    private static Hit walk(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 40) return null;

        String desc = str(n.getContentDescription());
        String text = str(n.getText());
        String label = pickWord(desc, text);
        if (label != null) {
            Rect r = rectOf(n);
            if (r != null && inTopArea(r)) return new Hit(r, label, true);
        }

        int cnt = 0;
        try {
            cnt = n.getChildCount();
        } catch (Throwable ignore) {
        }
        for (int i = 0; i < cnt; i++) {
            AccessibilityNodeInfo c = null;
            try {
                c = n.getChild(i);
            } catch (Throwable ignore) {
            }
            if (c == null) continue;
            Hit h = walk(c, depth + 1);
            if (h != null) return h;
            recycle(c);
        }
        return null;
    }

    private static String pickWord(String a, String b) {
        for (String w : WORDS) {
            if (a != null && a.indexOf(w) >= 0) return w;
            if (b != null && b.indexOf(w) >= 0) return w;
        }
        return null;
    }

    private static String str(CharSequence cs) {
        return cs == null ? null : cs.toString();
    }

    private static Rect rectOf(AccessibilityNodeInfo n) {
        Rect r = new Rect();
        try {
            n.getBoundsInScreen(r);
        } catch (Throwable t) {
            return null;
        }
        if (r.width() <= 0 || r.height() <= 0) return null;
        return r;
    }

    /** 是否在屏幕顶部、且体积像图标按钮 */
    private static boolean inTopArea(Rect r) {
        int screenH = 1920;
        try {
            screenH = android.content.res.Resources.getSystem()
                    .getDisplayMetrics().heightPixels;
        } catch (Throwable ignore) {
        }
        if (screenH <= 0) screenH = 1920;
        if (r.top > screenH * 0.25f) return false;
        int w = r.width(), h = r.height();
        // 图标按钮 40dp 左右（≈90~220px）；太大是整行/整块，太小是文字碎片
        if (w > 340 || h > 340) return false;
        return w >= 36 && h >= 36;
    }

    // ══════════════════════════════════════════════════════════
    //  ③ 兜底：顶栏最右侧的可点击节点
    // ══════════════════════════════════════════════════════════

    private static final class Cand {
        Rect r;
        String label;
    }

    private static Hit fallbackRightmost(Activity act, View composeView) {
        if (Build.VERSION.SDK_INT < 16) return null;
        try {
            AccessibilityNodeProvider np = composeView.getAccessibilityNodeProvider();
            if (np == null) return null;
            AccessibilityNodeInfo root =
                    np.createAccessibilityNodeInfo(AccessibilityNodeProvider.HOST_VIEW_ID);
            if (root == null) return null;
            List<Cand> cands = new ArrayList<Cand>();
            collectClickable(root, 0, cands);
            if (cands.isEmpty()) return null;
            int minTop = Integer.MAX_VALUE;
            for (int i = 0; i < cands.size(); i++) {
                if (cands.get(i).r.top < minTop) minTop = cands.get(i).r.top;
            }
            int slack = Miuix.dp(act, 28);
            Cand best = null;
            for (int i = 0; i < cands.size(); i++) {
                Cand c = cands.get(i);
                if (c.r.top - minTop > slack) continue;
                if (best == null || c.r.left > best.r.left) best = c;
            }
            if (best == null) return null;
            return new Hit(best.r, best.label == null ? "?" : best.label, false);
        } catch (Throwable t) {
            return null;
        }
    }

    private static void collectClickable(AccessibilityNodeInfo n, int depth, List<Cand> out) {
        if (n == null || depth > 40) return;
        boolean clickable = false;
        try {
            clickable = n.isClickable();
        } catch (Throwable ignore) {
        }
        if (clickable) {
            Rect r = rectOf(n);
            if (r != null && inTopArea(r)) {
                Cand c = new Cand();
                c.r = r;
                String d = str(n.getContentDescription());
                c.label = d != null ? d : str(n.getText());
                out.add(c);
            }
        }
        int cnt = 0;
        try {
            cnt = n.getChildCount();
        } catch (Throwable ignore) {
        }
        for (int i = 0; i < cnt; i++) {
            AccessibilityNodeInfo c = null;
            try {
                c = n.getChild(i);
            } catch (Throwable ignore) {
            }
            if (c == null) continue;
            collectClickable(c, depth + 1, out);
            recycle(c);
        }
    }

    private static void recycle(AccessibilityNodeInfo n) {
        try {
            if (Build.VERSION.SDK_INT < 33) n.recycle();
        } catch (Throwable ignore) {
        }
    }
}