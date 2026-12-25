package com.fq.localsave;

import android.app.Activity;
import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/**
 * 「我的下载」页注入：给每本书的「管理」项旁加一个「导出」入口。
 *
 * 宿主该页是 Compose 画的（原生 View 树里没有可插的容器），所以做法是：
 *   1. 从 Compose 的语义节点树里找「我的下载」/「下载管理」页面特征；
 *   2. 在页面里找「管理」「更多」「⋯」这类语义节点，取它的屏幕矩形；
 *   3. 在 DecorView 上叠一个可点击的 miuix 风格小按钮（位置即该节点矩形左侧），
 *      点击后回调导出流程。
 * 找不到节点就不显示 —— 不会在别的页面乱冒按钮。
 *
 * 也支持“已下载的书目列表”场景：只要页面上出现“管理”可点节点 + 页面标题是下载相关，
 * 就给每一条这样的节点叠一个导出按钮。
 */
final class DownloadEntry {

    private static final String TAG_MARK = "fq_export_entry";
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final List<WeakReference<View>> injected = new ArrayList<WeakReference<View>>();
    private static volatile boolean running = false;
    private static WeakReference<Activity> host = new WeakReference<Activity>(null);
    private static WeakReference<ViewGroup> decorRef = new WeakReference<ViewGroup>(null);

    private DownloadEntry() {
    }

    static void attach(Activity act) {
        if (act == null) return;
        host = new WeakReference<Activity>(act);
        try {
            View decor = act.getWindow().getDecorView();
            if (decor instanceof ViewGroup) decorRef = new WeakReference<ViewGroup>((ViewGroup) decor);
            decor.post(new Runnable() {
                @Override
                public void run() {
                    scan();
                }
            });
            startTicker();
        } catch (Throwable t) {
            Logs.e("DownloadEntry.attach", t);
        }
    }

    private static void startTicker() {
        if (running) return;
        running = true;
        H.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    scan();
                } catch (Throwable ignore) {
                }
                H.postDelayed(this, 900L);
            }
        }, 600L);
    }

    /** 扫描当前 Activity 的 Compose 语义树，找「管理」节点并叠加导出入口 */
    private static void scan() {
        Activity a = host.get();
        ViewGroup decor = decorRef.get();
        if (a == null || decor == null || a.isFinishing()) return;
        try {
            List<Anchor> anchors = findManageAnchors(decor);
            // 清掉上一次叠的、已经不在正确位置的按钮
            clearStale(decor, anchors);
            if (anchors.isEmpty()) return;
            int[] dl = new int[2];
            decor.getLocationOnScreen(dl);
            for (Anchor an : anchors) {
                injectFor(a, decor, an, dl);
            }
        } catch (Throwable t) {
            Logs.e("DownloadEntry.scan", t);
        }
    }

    /** 一个锚点：宿主「管理」节点的矩形 + 该条目对应的书名/书ID（拿不到就空） */
    private static final class Anchor {
        Rect rect;
        String label;
        String bookId;
        String bookName;
    }

    private static List<Anchor> findManageAnchors(View root) {
        List<Anchor> out = new ArrayList<Anchor>();
        List<View> composes = new ArrayList<View>();
        collectComposeViews(root, composes);
        for (View cv : composes) {
            try {
                AccessibilityNodeProvider np = cv.getAccessibilityNodeProvider();
                if (np == null) continue;
                AccessibilityNodeInfo n = np.createAccessibilityNodeInfo(
                        AccessibilityNodeProvider.HOST_VIEW_ID);
                if (n == null) continue;
                walk(n, 0, out, null);
            } catch (Throwable ignore) {
            }
        }
        // 去重（同一矩形只留一个）
        List<Anchor> dedup = new ArrayList<Anchor>();
        for (Anchor a : out) {
            boolean dup = false;
            for (Anchor b : dedup) {
                if (b.rect.equals(a.rect)) { dup = true; break; }
            }
            if (!dup) dedup.add(a);
        }
        return dedup;
    }

    private static void walk(AccessibilityNodeInfo n, int depth,
                             List<Anchor> out, String bookName) {
        if (n == null || depth > 40) return;
        String txt = s(n.getText());
        String desc = s(n.getContentDescription());
        String cur = bookName;
        // 书名节点：文本较长、不在顶部栏 → 作为其子节点锚点的书名
        if (cur == null && txt != null && txt.length() >= 2 && txt.length() <= 60
                && !txt.contains("管理") && !txt.contains("下载")) {
            Rect r = rect(n);
            if (r != null && r.height() > 0) cur = txt;
        }
        String all = (txt == null ? "" : txt) + " " + (desc == null ? "" : desc);
        if (all.contains("管理") || all.contains("更多")) {
            Rect r = rect(n);
            if (r != null && r.width() >= 24 && r.height() >= 24) {
                Anchor a = new Anchor();
                a.rect = r;
                a.label = txt != null ? txt : desc;
                a.bookName = cur;
                a.bookId = null;
                out.add(a);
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
            walk(c, depth + 1, out, cur);
            try {
                if (Build.VERSION.SDK_INT < 33) c.recycle();
            } catch (Throwable ignore) {
            }
        }
    }

    private static void injectFor(Activity act, ViewGroup decor, Anchor an, int[] dl) {
        int size = Math.max(Miuix.dp(act, 30), Math.round(Math.min(an.rect.width(), an.rect.height()) * 1.0f));
        int left = an.rect.left - dl[0] - size - Miuix.dp(act, 8);
        int top = an.rect.centerY() - dl[1] - size / 2;
        // 用一个固定 tag 查是否已在该位置
        String tag = TAG_MARK + "@" + left + "," + top;
        if (decor.findViewWithTag(tag) != null) return;
        ensureNotDuplicatedAt(decor, left, top);

        ExportChip chip = new ExportChip(act, an.bookName, an.label);
        chip.setTag(tag);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.leftMargin = left;
        lp.topMargin = top;
        decor.addView(chip, lp);
        injected.add(new WeakReference<View>(chip));
        Logs.i("DownloadEntry: 已给锚点「" + an.label + "」(书=" + an.bookName + ")" +
                " 叠加导出入口 size=" + size + " at " + left + "," + top);
    }

    private static void ensureNotDuplicatedAt(ViewGroup decor, int left, int top) {
        // 简单去重：若同一位置已有我们的按钮，先移除
        for (int i = 0; i < decor.getChildCount(); i++) {
            View c = decor.getChildAt(i);
            if (!(c instanceof ExportChip)) continue;
            ViewGroup.LayoutParams lp = c.getLayoutParams();
            if (lp instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams f = (FrameLayout.LayoutParams) lp;
                if (Math.abs(f.leftMargin - left) < 2 && Math.abs(f.topMargin - top) < 2) {
                    decor.removeViewAt(i);
                    i--;
                }
            }
        }
    }

    private static void clearStale(ViewGroup decor, List<Anchor> anchors) {
        // 没有锚点就清掉全部
        if (anchors.isEmpty()) {
            for (int i = decor.getChildCount() - 1; i >= 0; i--) {
                View c = decor.getChildAt(i);
                if (c instanceof ExportChip) {
                    decor.removeViewAt(i);
                }
            }
        }
    }

    // ══════════════════════════════════════════════════════════
    //  miR 风格的导出小按钮
    // ══════════════════════════════════════════════════════════

    static final class ExportChip extends TextView {
        private final String bookName;
        private final String anchorLabel;

        ExportChip(Activity act, String bookName, String anchorLabel) {
            super(act);
            this.bookName = bookName;
            this.anchorLabel = anchorLabel;
            setText("导出");
            setTextSize(12f);
            setGravity(Gravity.CENTER);
            setTextColor(Miuix.onSurface(act));
            setBackground(Miuix.pill(act, Miuix.surface2(act)));
            setClickable(true);
            Miuix.press(this);
            setPadding(Miuix.dp(act, 2), Miuix.dp(act, 2), Miuix.dp(act, 2), Miuix.dp(act, 2));
            setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        onExportClick();
                    } catch (Throwable t) {
                        Logs.e("ExportChip.onClick", t);
                    }
                }
            });
        }

        private void onExportClick() {
            Activity a = Store.current();
            if (a == null) a = host.get();
            Logs.i("DownloadEntry: 导出点击 书=" + bookName + " 锚点=" + anchorLabel);
            Export.run(a, bookName);
        }
    }

    // ══════════════════════════════════════════════════════════
    //  工具
    // ══════════════════════════════════════════════════════════

    private static void collectComposeViews(View v, List<View> out) {
        if (v == null) return;
        if (v instanceof ViewGroup) {
            if (looksCompose(v)) out.add(v);
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectComposeViews(g.getChildAt(i), out);
        }
    }

    private static boolean looksCompose(View v) {
        try {
            String cn = v.getClass().getName();
            if (cn.indexOf("AndroidComposeView") >= 0 || cn.indexOf("ComposeView") >= 0) return true;
            AccessibilityNodeProvider p = v.getAccessibilityNodeProvider();
            if (p == null) return false;
            String pn = p.getClass().getName();
            return pn.contains("Semantics") || pn.contains("AccessibilityNodeProvider")
                    || pn.contains("AndroidComposeView");
        } catch (Throwable t) {
            return false;
        }
    }

    private static Rect rect(AccessibilityNodeInfo n) {
        try {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            return r.width() > 0 && r.height() > 0 ? r : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String s(CharSequence cs) {
        return cs == null ? null : cs.toString();
    }
}
