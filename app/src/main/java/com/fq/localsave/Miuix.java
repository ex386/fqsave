package com.fq.localsave;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;

/**
 * 宿主进程内（原生 View）用的 miuix 视觉小工具。
 *
 * 设置页/主面板走模块自己的 Activity（miuix Compose 组件库，见 MiuixUiActivity.kt），
 * 这里只服务于「我的下载」页上那一个原生「导出」小按钮 —— 它必须叠在宿主的
 * View 树上，只能用原生 View 画。配色/圆角/按压反馈对齐 miuix 设计令牌。
 */
final class Miuix {

    private Miuix() {
    }

    static boolean dark(Context c) {
        try {
            int mode = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            return mode == Configuration.UI_MODE_NIGHT_YES;
        } catch (Throwable t) {
            return false;
        }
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

    static int primary(Context c) {
        return dark(c) ? 0xFF4C8DFF : 0xFF3482FF;
    }

    static GradientDrawable pill(Context c, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, 999));
        return g;
    }

    static int dp(Context c, float v) {
        try {
            return (int) (v * c.getResources().getDisplayMetrics().density + 0.5f);
        } catch (Throwable t) {
            return (int) v;
        }
    }

    /** miuix 的按压反馈：轻、快 */
    static void press(final View v) {
        if (v == null) return;
        try {
            v.setOnTouchListener(new View.OnTouchListener() {
                @Override
                public boolean onTouch(View view, MotionEvent e) {
                    int a = e.getActionMasked();
                    if (a == MotionEvent.ACTION_DOWN) {
                        view.animate().scaleX(0.92f).scaleY(0.92f).setDuration(110).start();
                    } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                        view.animate().scaleX(1f).scaleY(1f).setDuration(160).start();
                    }
                    return false;
                }
            });
        } catch (Throwable ignore) {
        }
    }
}
