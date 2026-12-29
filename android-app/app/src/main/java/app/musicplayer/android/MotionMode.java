package app.musicplayer.android;

import android.content.Context;

/** 界面动效偏好只影响渲染和频谱采样，不改变播放器音量、音效或音频输出。 */
enum MotionMode {
    FLUID("流畅 · 流光与动态频谱"),
    ECO("节能 · 固定背景，频谱降帧"),
    STATIC("静态 · 保留主题色，无律动");

    final String label;

    MotionMode(String label) {
        this.label = label;
    }

    static MotionMode load(Context context) {
        String name = context.getSharedPreferences("display", Context.MODE_PRIVATE).getString("motion", "");
        for (MotionMode mode : values()) if (mode.name().equals(name)) return mode;
        return FLUID;
    }

    void save(Context context) {
        context.getSharedPreferences("display", Context.MODE_PRIVATE).edit().putString("motion", name()).apply();
    }
}
