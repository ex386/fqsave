package com.fq.localsave;

import android.app.Activity;

/** 轻提示：宿主进程里 pop 一个 Toast（模块进程的 UI 不用它）。 */
final class Toast {

    private Toast() {
    }

    static void show(Activity a, final String msg) {
        if (a == null) return;
        try {
            a.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        android.widget.Toast.makeText(Store.app(), msg,
                                android.widget.Toast.LENGTH_LONG).show();
                    } catch (Throwable ignore) {
                    }
                }
            });
        } catch (Throwable ignore) {
        }
    }
}
