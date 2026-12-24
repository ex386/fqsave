package com.fq.localsave;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;

/**
 * miuix / HyperOS 4 视觉基础件（不依赖 Compose）。
 *
 * 为什么不用 Jetpack Compose 重写模块界面：
 *   本仓库的构建链是 javac + d8（见 build.sh），没有 Gradle、没有 AAR 解析，
 *   也拿不到 miuix（com.miui:miuix）与 androidx.compose 的编译期依赖；
 *   要在模块里写 @Composable 就必须引入 Kotlin 编译器 + Compose 编译器插件 + 一堆 AAR，
 *   等于把整个构建系统换掉。所以这里的做法是：
 *     · 视觉规范按 miuix（圆角 22/16/12、卡片、大标题、模糊吸顶、深浅色、过渡动画）逐个手写；
 *     · 富界面（保存页/设置页/日志页）用 WebView + 同一套设计令牌（HtmlTemplate）渲染，
 *       保证和导出 HTML 的观感完全一致，也天然支持离线和动画；
 *     · 宿主阅读页顶栏是 Compose 画的，我们不往它的组合里塞节点（做不到），
 *       而是在顶栏「下载」按钮的位置精确叠一个同尺寸、同间距的按钮，并跟它的显隐同步。
 */
final class Miuix {

    private Miuix() {
    }

    // ── 调色板 ────────────────────────────────────────────────

    static boolean dark(Context c) {
        try {
            int mode = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            if (mode == Configuration.UI_MODE_NIGHT_YES) return true;
            if (mode == Configuration.UI_MODE_NIGHT_NO) return false;
        } catch (Throwable ignore) {
        }
        // 兜底：按窗口背景亮度猜
        try {
            android.app.Activity a = Store.current();
            if (a != null) {
                android.graphics.drawable.Drawable d = a.getWindow().getDecorView().getBackground();
                if (d instanceof android.graphics.drawable.ColorDrawable) {
                    int bg = ((android.graphics.drawable.ColorDrawable) d).getColor();
                    return luminance(bg) < 0.5f;
                }
            }
        } catch (Throwable ignore) {
        }
        return false;
    }

    static float luminance(int color) {
        return (0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)) / 255f;
    }

    static int bg(Context c) {
        return dark(c) ? 0xFF0E0F11 : 0xFFF7F7F8;
    }

    static int surface(Context c) {
        return dark(c) ? 0xFF1A1C1F : 0xFFFFFFFF;
    }

    static int surface2(Context c) {
        return dark(c) ? 0xFF24272B : 0xFFEFF1F4;
    }

    static int onSurface(Context c) {
        return dark(c) ? 0xFFEEF0F3 : 0xFF0F1114;
    }

    static int onSurface2(Context c) {
        return dark(c) ? 0xFF9AA2AC : 0xFF5C636C;
    }

    static int primary(Context c) {
        return dark(c) ? 0xFF4C8DFF : 0xFF3482FF;
    }

    static int outline(Context c) {
        return dark(c) ? 0x1AFFFFFF : 0x14000000;
    }

    // ── 形状 ──────────────────────────────────────────────────

    static GradientDrawable card(Context c, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(surface(c));
        g.setCornerRadius(dp(c, radiusDp));
        g.setStroke(Math.max(1, dp(c, 1)), outline(c));
        return g;
    }

    static GradientDrawable pill(Context c, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, 999));
        return g;
    }

    /** 按下时轻微缩放 —— miuix 的按压反馈就是「轻、快」 */
    static void press(View v) {
        if (v == null) return;
        try {
            v.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View view, android.view.MotionEvent e) {
                    int a = e.getActionMasked();
                    if (a == android.view.MotionEvent.ACTION_DOWN) {
                        view.animate().scaleX(0.92f).scaleY(0.92f).setDuration(110).start();
                    } else if (a == android.view.MotionEvent.ACTION_UP
                            || a == android.view.MotionEvent.ACTION_CANCEL) {
                        view.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                    }
                    return false;
                }
            });
        } catch (Throwable ignore) {
        }
    }

    // ── 尺寸 ──────────────────────────────────────────────────

    static int dp(Context c, float v) {
        try {
            return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
        } catch (Throwable t) {
            return (int) v;
        }
    }

    /** 宿主顶栏图标按钮的常规边长：40dp（与宿主下载按钮一致） */
    static final float BTN_DP = 40f;

    static boolean isModern() {
        return Build.VERSION.SDK_INT >= 26;
    }
}