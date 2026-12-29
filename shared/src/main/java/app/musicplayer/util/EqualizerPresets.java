package app.musicplayer.util;

/** 桌面和 Android 共用的五段均衡器。频率单位为 Hz，增益单位为 dB，两端均按低频到高频排列。 */
public final class EqualizerPresets {
    public static final int[] FREQUENCIES = {60, 230, 910, 3600, 14000};
    public static final String[] NAMES = {"关闭", "人声", "流行", "低音", "摇滚", "自定义"};

    /** 预设只读。自定义曲线由各平台单独保存，切换到预设时不能覆盖上一次手调值。 */
    public static final int[][] GAINS = {
        {0, 0, 0, 0, 0},
        {-3, -1, 3, 4, 1},
        {2, 1, 2, 2, 3},
        {6, 3, 0, -1, 0},
        {4, 2, -2, 3, 4}
    };

    private EqualizerPresets() {}
}
