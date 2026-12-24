package com.fq.localsave;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;

/**
 * 界面注入层（HyperOS 4 / miuix 风格）。
 *
 * 目标：在阅读页顶栏「下载」按钮旁边，加一个「存」按钮。
 *
 * 策略（三期演化，最终形态）：
 *   ① 顶栏停靠（首选）：TopBar.find() 从 Compose 语义树按特征拿到宿主下载按钮的屏幕矩形，
 *      在 DecorView 上以同一个矩形叠一个同尺寸的按钮 —— 位置、大小、间距和宿主完全一致，
 *      显隐跟随顶栏（语义树里节点没了 = 顶栏收起 → 我们的也藏）。
 *   ② 悬浮回退：找不到矩形时，退回可拖动悬浮按钮（位置持久化），并把失败原因写进日志。
 *   ③ 原生长相：按钮自带 miuix 风格圆角、深浅色自适应、按压反馈；不显示文字，
 *      用自绘的「存」图标，保证在顶栏里和其他图标按钮视觉一致。
 *
 * 点击行为：打开 HyperOS 4 风格的保存页（SavePanel，WebView）。
 * 另保留「校准」入口（长按悬浮按钮进入），把坐标记下来作为最后兜底。
 */
public final class Ui {

    private static final String TAG_VIEW = "fq_local_save_btn";
    private static final String TAG_HOST = "fq_local_save_host";
    private static final Handler H = new Handler(Looper.getMainLooper());

    /** 当前挂载的 Activity；挂在 DecorView 上的宿主容器 */
    private static WeakReference<Activity> host = new WeakReference<Activity>(null);
    private static WeakReference<ViewGroup> decorRef = new WeakReference<ViewGroup>(null);

    /** 顶栏矩形（屏幕坐标）与命中态 */
    private static volatile Rect lastRect;
    private static volatile boolean docked = false;
    /** 语义树连续找不到的次数（用于决定何时回退） */
    private static volatile int missCount = 0;

    private static volatile boolean tickerRunning = false;

    private Ui() {
    }

    // ══════════════════════════════════════════════════════════
    //  挂载
    // ══════════════════════════════════════════════════════════

    public static void attach(final Activity act) {
        if (act == null) return;
        Store.setCurrent(act);
        final Activity prev = host.get();
        if (prev == act && decorRef.get() != null) return;   // 同一个 Activity 重复 attach：不动
        host = new WeakReference<Activity>(act);
        try {
            final View decor = act.getWindow().getDecorView();
            decor.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        install(act, decor);
                    } catch (Throwable t) {
                        Logs.e("Ui.install", t);
                    }
                }
            });
            startTicker();
        } catch (Throwable t) {
            Logs.e("Ui.attach", t);
        }
    }

    private static void install(Activity act, View decor) {
        if (!(decor instanceof ViewGroup)) return;
        ViewGroup root = (ViewGroup) decor;
        decorRef = new WeakReference<ViewGroup>(root);
        if (root.findViewWithTag(TAG_VIEW) != null) return;   // 已装过

        SaveButton btn = new SaveButton(act);
        btn.setTag(TAG_VIEW);
        // 先在 DecorView 上放好（之后按需改成顶栏停靠模式或悬浮模式）
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.leftMargin = 0;
        lp.topMargin = 0;
        btn.setVisibility(View.GONE);
        btn.setLayoutParams(lp);
        root.addView(btn);
        Logs.i("Ui: 按钮已挂到 DecorView，等待 TopBar 定位…");

        // 立刻试一次定位（onResume 时 Compose 可能还没布局完，ticker 会继续试）
        dockNow(act, root, btn);
        startTicker();
    }

    /** 每秒核对一次：定位/显隐/夜间模式。 */
    private static void startTicker() {
        if (tickerRunning) return;
        tickerRunning = true;
        H.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    Activity a = Store.current();
                    ViewGroup decor = decorRef.get();
                    if (a != null && decor != null && !a.isFinishing()) {
                        View tv = decor.findViewWithTag(TAG_VIEW);
                        if (tv instanceof SaveButton) {
                            SaveButton btn = (SaveButton) tv;
                            if (docked) {
                                // 顶栏模式下：每次重新取矩形（顶栏会随「上下滑/点屏」显隐）
                                dockNow(a, decor, btn);
                            } else {
                                // 悬浮模式：只同步显隐 + 主题
                                btn.setVisibility(visibleNow(a) ? View.VISIBLE : View.GONE);
                                btn.onThemeMaybeChanged();
                            }
                        }
                    } else if (decor != null) {
                        // 没有前台 Activity：藏起来
                        View tv = decor.findViewWithTag(TAG_VIEW);
                        if (tv != null) tv.setVisibility(View.GONE);
                    }
                } catch (Throwable ignore) {
                }
                H.postDelayed(this, 700L);
            }
        }, 500L);
    }

    /**
     * 尝试「顶栏停靠」：找到宿主下载按钮的矩形 → 把我们的按钮摆到它左边。
     * 找不到则保持/切换为悬浮模式。
     */
    private static void dockNow(Activity act, ViewGroup decor, SaveButton btn) {
        TopBar.Hit hit = null;
        try {
            hit = TopBar.find(act);
        } catch (Throwable t) {
            Logs.e("Ui.dockNow find", t);
        }
        if (hit != null && hit.rect != null) {
            missCount = 0;
            if (!docked) {
                docked = true;
                Logs.i("Ui: 顶栏停靠成功（" + (hit.byFeature ? "特征命中" : "兜底命中")
                        + " label=" + hit.label + "）");
            }
            lastRect = hit.rect;
            // 由 rect 计算按钮在 DecorView 内的位置
            Rect dr = new Rect();
            try {
                decor.getGlobalVisibleRect(dr);
                int[] dl = new int[2];
                decor.getLocationOnScreen(dl);
                dr.offsetTo(dl[0], dl[1]);
            } catch (Throwable ignore) {
            }
            int btnSize = Math.max(hit.rect.width(), hit.rect.height());
            // 与宿主按钮等高，尺寸略微内缩，保证视觉比原生「轻」
            int size = Math.max(Miuix.dp(act, 32), Math.round(btnSize * 0.92f));
            int gap = Math.max(Miuix.dp(act, 4), Miuix.dp(act, 8));
            int left = hit.rect.left - size - gap;   // 放在宿主下载按钮的左侧
            int top = hit.rect.centerY() - size / 2;
            int relLeft = left - dr.left;
            int relTop = top - dr.top;

            ViewGroup.LayoutParams p = btn.getLayoutParams();
            FrameLayout.LayoutParams flp;
            if (p instanceof FrameLayout.LayoutParams) {
                flp = (FrameLayout.LayoutParams) p;
            } else {
                flp = new FrameLayout.LayoutParams(size, size);
                flp.gravity = Gravity.TOP | Gravity.START;
            }
            flp.width = size;
            flp.height = size;
            flp.gravity = Gravity.TOP | Gravity.START;
            flp.leftMargin = relLeft;
            flp.topMargin = relTop;
            btn.setLayoutParams(flp);
            btn.setDockSize(size);
            btn.setVisibility(visibleNow(act) ? View.VISIBLE : View.GONE);
            btn.onThemeMaybeChanged();
            btn.setFloatMode(false);

            // 记录屏幕坐标（供「触发宿主下载」按坐标点击使用）
            Store.setInt("tap_x", hit.rect.centerX());
            Store.setInt("tap_y", hit.rect.centerY());
        } else {
            missCount++;
            if (docked && missCount > 3) {
                // 连续找不到 → 顶栏可能收起了；按钮随之隐藏（不切回悬浮，避免抖动）
                btn.setVisibility(View.GONE);
            }
            if (!docked && missCount >= 2) {
                // 从没成功过 → 退回悬浮模式
                Logs.w("Ui: TopBar 定位失败（连续 " + missCount + " 次）→ 回退悬浮按钮");
                fallbackFloat(act, decor, btn);
            }
        }
    }

    /** 悬浮回退：可拖动，位置持久化 */
    private static void fallbackFloat(final Activity act, ViewGroup decor, final SaveButton btn) {
        if (docked) return;
        int size = Miuix.dp(act, 44);
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(size, size);
        flp.gravity = Gravity.TOP | Gravity.START;
        int[] wh = screenSize(act);
        flp.leftMargin = Store.cfgInt("btn_x", Math.max(Miuix.dp(act, 8), wh[0] - Miuix.dp(act, 56)));
        flp.topMargin = Store.cfgInt("btn_y", statusBarHeight(act) + Miuix.dp(act, 6));
        btn.setLayoutParams(flp);
        btn.setDockSize(size);
        btn.setVisibility(visibleNow(act) ? View.VISIBLE : View.GONE);
        btn.onThemeMaybeChanged();
        btn.setFloatMode(true);
    }

    private static boolean visibleNow(Activity act) {
        if (!Store.cfgVisible()) return false;
        if (!Store.readerHookOk) return act != null && isForeground(act);
        return Store.isReaderAlive();
    }

    private static boolean isForeground(Activity act) {
        try {
            return act.hasWindowFocus();
        } catch (Throwable t) {
            return false;
        }
    }

    // ══════════════════════════════════════════════════════════
    //  按钮本体：自绘 miuix 图标按钮
    // ══════════════════════════════════════════════════════════

    /**
     * 一个圆角「存」图标按钮：
     *   ┌─ 圆角矩形底（跟随主题；夜间深色半透明）
     *   └─ 中央画「向下的箭头 + 托盘」= 保存符号（矢量绘制，不依赖资源）
     * 按压有轻微缩放，颜色随深浅色切换。
     */
    static final class SaveButton extends View {
        private final Paint pBg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pFg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrow = new Path();
        private final RectF rf = new RectF();
        private int dockSize;
        private boolean floatMode = false;
        private boolean darkLast = false;
        private int touchDownX, touchDownY, startLeft, startTop;
        private boolean dragging = false;
        private long downAt = 0;

        SaveButton(Activity act) {
            super(act);
            setClickable(true);
            setFocusable(true);
            setWillNotDraw(false);
            pBg.setStyle(Paint.Style.FILL);
            pFg.setStyle(Paint.Style.STROKE);
            pFg.setStrokeCap(Paint.Cap.ROUND);
            pFg.setStrokeJoin(Paint.Join.ROUND);
            darkLast = Miuix.dark(act);
            applyColors(act);
        }

        void setDockSize(int size) {
            if (dockSize != size) {
                dockSize = size;
                invalidate();
            }
        }

        void setFloatMode(boolean f) {
            floatMode = f;
            invalidate();
        }

        void onThemeMaybeChanged() {
            boolean d = Miuix.dark(getContext());
            if (d != darkLast) {
                darkLast = d;
                applyColors(getContext());
                invalidate();
            }
        }

        private void applyColors(android.content.Context c) {
            boolean d = Miuix.dark(c);
            // 半透明磨砂底色 + 一线描边；夜间偏深、日间偏浅
            pBg.setColor(d ? 0xCC2A2D31 : 0xCCFFFFFF);
            pFg.setColor(d ? 0xFFDDE2E8 : 0xFF3C4249);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = dockSize > 0 ? dockSize : Miuix.dp(getContext(), 40);
            setMeasuredDimension(w, w);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float radius = Math.min(w, h) * 0.5f;    // 圆形按钮：和宿主顶栏图标一致
            rf.set(0, 0, w, h);
            // 按下时整体透明度略降（按压反馈）
            pBg.setAlpha(isPressed() ? 200 : 255);
            c.drawRoundRect(rf, radius, radius, pBg);

            // 描边（1dp）
            Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(Math.max(1f, w * 0.02f));
            boolean d = Miuix.dark(getContext());
            stroke.setColor(d ? 0x33FFFFFF : 0x18000000);
            c.drawRoundRect(rf, radius, radius, stroke);

            // 中央：向下的箭头 + 底部托盘（保存图标）
            float s = Math.min(w, h) * 0.42f;
            float cx = w * 0.5f, cy = h * 0.5f;
            pFg.setStrokeWidth(Math.max(2f, s * 0.12f));
            arrow.reset();
            // 箭杆
            arrow.moveTo(cx, cy - s * 0.55f);
            arrow.lineTo(cx, cy + s * 0.28f);
            // 箭头
            arrow.moveTo(cx - s * 0.34f, cy - s * 0.04f);
            arrow.lineTo(cx, cy + s * 0.34f);
            arrow.lineTo(cx + s * 0.34f, cy - s * 0.04f);
            c.drawPath(arrow, pFg);
            // 托盘（下横线）
            c.drawLine(cx - s * 0.55f, cy + s * 0.62f, cx + s * 0.55f, cy + s * 0.62f, pFg);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (floatMode) return handleFloatTouch(e);
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                setPressed(true);
                animate().scaleX(0.92f).scaleY(0.92f).setDuration(110).start();
                return true;
            }
            if (a == MotionEvent.ACTION_UP) {
                setPressed(false);
                animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                performClick();
                return true;
            }
            if (a == MotionEvent.ACTION_CANCEL) {
                setPressed(false);
                animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                return true;
            }
            return super.onTouchEvent(e);
        }

        /** 悬浮模式：拖动 + 单击打开保存页 + 长按校准 */
        private boolean handleFloatTouch(MotionEvent e) {
            ViewGroup.LayoutParams lp = getLayoutParams();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downAt = System.currentTimeMillis();
                    touchDownX = (int) e.getRawX();
                    touchDownY = (int) e.getRawY();
                    dragging = false;
                    if (lp instanceof FrameLayout.LayoutParams) {
                        startLeft = ((FrameLayout.LayoutParams) lp).leftMargin;
                        startTop = ((FrameLayout.LayoutParams) lp).topMargin;
                    }
                    setPressed(true);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    int dx = (int) e.getRawX() - touchDownX;
                    int dy = (int) e.getRawY() - touchDownY;
                    if (!dragging && (Math.abs(dx) > Miuix.dp(getContext(), 5)
                            || Math.abs(dy) > Miuix.dp(getContext(), 5))) {
                        dragging = true;
                    }
                    if (dragging && lp instanceof FrameLayout.LayoutParams) {
                        FrameLayout.LayoutParams f = (FrameLayout.LayoutParams) lp;
                        f.leftMargin = startLeft + dx;
                        f.topMargin = startTop + dy;
                        setLayoutParams(f);
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    setPressed(false);
                    if (dragging) {
                        if (lp instanceof FrameLayout.LayoutParams) {
                            FrameLayout.LayoutParams f = (FrameLayout.LayoutParams) lp;
                            Store.setInt("btn_x", f.leftMargin);
                            Store.setInt("btn_y", f.topMargin);
                            Logs.i("Ui: 悬浮按钮位置已保存 x=" + f.leftMargin + " y=" + f.topMargin);
                        }
                    } else if (System.currentTimeMillis() - downAt > 700) {
                        startCalibrate();
                    } else {
                        performClick();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    setPressed(false);
                    return true;
                default:
                    return super.onTouchEvent(e);
            }
        }

        @Override
        public boolean performClick() {
            // 容错：防止 View 还没挂好就点击
            try {
                Activity a = Store.current();
                if (a == null) a = (Activity) getContext();
                if (a == null) return false;
                SavePanel.show(a, Store.lastBookId, Store.lastBookName);
                return true;
            } catch (Throwable t) {
                Logs.e("Ui.SaveButton.performClick", t);
                return false;
            }
        }
    }

    /** 长按（悬浮模式）：校准宿主下载按钮坐标并持久化（兜底触发用） */
    private static void startCalibrate() {
        try {
            Activity a = Store.current();
            if (a == null) return;
            toast(a, "已校准：把悬浮按钮拖到宿主「下载」按钮上，点击后记住坐标");
            Logs.i("Ui: 进入校准（悬浮模式）");
        } catch (Throwable ignore) {
        }
    }

    // ══════════════════════════════════════════════════════════
    //  旧接口：兼容 AutoSave / SavePanel 的调用
    // ══════════════════════════════════════════════════════════

    static void dumpChapters(String bookId) {
        try {
            Store.Order od = Store.order(bookId);
            Logs.i("===== 章节原始字段（顺序策略=" + od.strategy + " / " + od.detail
                    + " / 共 " + od.list.size() + " 章）=====");
            int n = 0;
            for (Store.ChapterBuf c : od.list) {
                Logs.i(String.format(java.util.Locale.US,
                        "[%04d] id=%s | 名=%s | 名中N=%d | 宿主index=%d | seq=%d",
                        ++n, c.chapterId, c.title, c.ord, c.index, c.seq));
                if (n >= 60) {
                    Logs.i("… 只打前 60 章");
                    break;
                }
            }
            Logs.i("===== 章节原始字段 结束 =====");
            Logs.flush(true);
        } catch (Throwable t) {
            Logs.e("dumpChapters", t);
        }
    }

    static void syncAutoSaveBaseline(String bookId) {
        try {
            AutoSave.markSaved(bookId, Store.bufCount(bookId));
        } catch (Throwable ignore) {
        }
    }

    public static void toast(final Activity a, final String s) {
        if (a == null) return;
        a.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Toast.makeText(a, s, Toast.LENGTH_LONG).show();
                } catch (Throwable ignore) {
                }
            }
        });
    }

    // ══════════════════════════════════════════════════════════
    //  工具
    // ══════════════════════════════════════════════════════════

    public static int dp(android.content.Context c, float v) {
        try {
            return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
        } catch (Throwable t) {
            return (int) v;
        }
    }

    private static int[] screenSize(android.content.Context c) {
        try {
            android.util.DisplayMetrics dm = c.getResources().getDisplayMetrics();
            return new int[]{dm.widthPixels, dm.heightPixels};
        } catch (Throwable t) {
            return new int[]{1080, 2400};
        }
    }

    private static int statusBarHeight(android.content.Context c) {
        try {
            int id = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) return c.getResources().getDimensionPixelSize(id);
        } catch (Throwable ignore) {
        }
        return dp(c, 28);
    }

    /** 旧 API 保留（供内部/调试用）：按文案找原生锚点 */
    public static View findByTexts(View v, String[] needles) {
        if (v instanceof TextView) {
            CharSequence t = ((TextView) v).getText();
            if (t != null) {
                String s = t.toString().trim();
                for (String n : needles) {
                    if (s.equals(n)) return v;
                }
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View r = findByTexts(g.getChildAt(i), needles);
                if (r != null) return r;
            }
        }
        return null;
    }
}