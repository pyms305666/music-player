package app.musicplayer.ui;

import javafx.scene.Group;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.FillRule;
import javafx.scene.shape.SVGPath;

import java.util.Map;

/** 桌面端矢量 SVG 图标工厂。使用纯路径生成与分辨率无关的单色图标，由 CSS 的 {@code .ui-icon} 统一着色。 */
public final class UiIcons {
    public static final String STYLE_CLASS = "ui-icon";

    private static final String PLAY =
            "M 8.2 5.1 C 8.2 4.3 9.1 3.8 9.8 4.2 L 19.8 11.1 C 20.5 11.5 20.5 12.5 19.8 12.9 L 9.8 19.8 C 9.1 20.2 8.2 19.7 8.2 18.9 Z";
    private static final String PAUSE =
            "M 7 5 Q 7 4 8 4 H 9.5 Q 10.5 4 10.5 5 V 19 Q 10.5 20 9.5 20 H 8 Q 7 20 7 19 Z M 13.5 5 Q 13.5 4 14.5 4 H 16 Q 17 4 17 5 V 19 Q 17 20 16 20 H 14.5 Q 13.5 20 13.5 19 Z";
    private static final String PREVIOUS =
            "M 5.5 5.5 H 7.6 V 18.5 H 5.5 Z M 18.5 5.8 L 9.4 12 L 18.5 18.2 Z";
    private static final String NEXT =
            "M 5.5 5.8 L 14.6 12 L 5.5 18.2 Z M 16.4 5.5 H 18.5 V 18.5 H 16.4 Z";
    private static final String VOLUME_HIGH =
            "M 3 9.5 H 7 L 12.5 5 V 19 L 7 14.5 H 3 Z M 15.5 8.5 C 17.2 10.3 17.2 13.7 15.5 15.5 L 14.2 14.2 C 15.2 13 15.2 11 14.2 9.8 Z M 18.3 6 C 21.3 9.2 21.3 14.8 18.3 18 L 17 16.7 C 19.3 14.1 19.3 9.9 17 7.3 Z";
    private static final String VOLUME_LOW =
            "M 3 9.5 H 7 L 12.5 5 V 19 L 7 14.5 H 3 Z M 15.5 8.5 C 17.2 10.3 17.2 13.7 15.5 15.5 L 14.2 14.2 C 15.2 13 15.2 11 14.2 9.8 Z";
    private static final String VOLUME_MUTE =
            "M 3 9.5 H 7 L 12.5 5 V 19 L 7 14.5 H 3 Z M 15.5 9.2 L 18 11.7 L 20.5 9.2 L 21.7 10.4 L 19.2 12.9 L 21.7 15.4 L 20.5 16.6 L 18 14.1 L 15.5 16.6 L 14.3 15.4 L 16.8 12.9 L 14.3 10.4 Z";
    private static final String RELOAD =
            "M 17.65 6.35 A 7.958 7.958 0 0 0 12 4 A 8 8 0 0 0 4 12 A 8 8 0 0 0 12 20 C 15.73 20 18.84 17.45 19.73 14 H 17.65 A 6 6 0 0 1 12 18 A 6 6 0 0 1 6 12 A 6 6 0 0 1 12 6 C 13.66 6 15.14 6.69 16.22 7.78 L 13 11 H 20 V 4 Z";
    private static final String LOCK =
            "M 18 9 H 17 V 7 A 5 5 0 0 0 7 7 V 9 H 6 A 2 2 0 0 0 4 11 V 19 A 2 2 0 0 0 6 21 H 18 A 2 2 0 0 0 20 19 V 11 A 2 2 0 0 0 18 9 Z M 9 7 A 3 3 0 0 1 15 7 V 9 H 9 Z M 12 16.5 A 1.8 1.8 0 1 1 12 12.9 A 1.8 1.8 0 1 1 12 16.5 Z";
    private static final String UNLOCK =
            "M 18 9 H 9 V 7 A 3 3 0 0 1 14.8 5.9 L 16.7 5.2 A 5 5 0 0 0 7 7 V 9 H 6 A 2 2 0 0 0 4 11 V 19 A 2 2 0 0 0 6 21 H 18 A 2 2 0 0 0 20 19 V 11 A 2 2 0 0 0 18 9 Z M 12 16.5 A 1.8 1.8 0 1 1 12 12.9 A 1.8 1.8 0 1 1 12 16.5 Z";
    private static final String ZOOM_IN =
            "M 8.5 5 L 3.5 19 H 5.6 L 6.9 15.2 H 12.1 L 13.4 19 H 15.5 L 10.5 5 Z M 7.5 13.4 L 9.5 7.6 L 11.5 13.4 Z M 17 5 V 8 H 14 V 9.8 H 17 V 12.8 H 18.8 V 9.8 H 21.8 V 8 H 18.8 V 5 Z";
    private static final String ZOOM_OUT =
            "M 8.5 5 L 3.5 19 H 5.6 L 6.9 15.2 H 12.1 L 13.4 19 H 15.5 L 10.5 5 Z M 7.5 13.4 L 9.5 7.6 L 11.5 13.4 Z M 14.5 8 H 21.5 V 9.8 H 14.5 Z";
    private static final String EXPAND =
            "M 14 4 H 20 V 10 H 18 V 7.4 L 13.7 11.7 L 12.3 10.3 L 16.6 6 H 14 Z M 4 14 H 6 V 16.6 L 10.3 12.3 L 11.7 13.7 L 7.4 18 H 10 V 20 H 4 Z";
    private static final String COLLAPSE =
            "M 20 5.4 L 15.4 10 H 18 V 12 H 12 V 6 H 14 V 8.6 L 18.6 4 Z M 4 18.6 L 8.6 14 H 6 V 12 H 12 V 18 H 10 V 15.4 L 5.4 20 Z";
    private static final String MUSIC_NOTE = "M 12 3 V 13.55 A 4 4 0 1 0 14 17 V 7 H 18 V 3 Z";
    private static final String SORT_ASC =
            "M 12 4.5 L 6.5 10 L 7.9 11.4 L 11 8.3 V 19.5 H 13 V 8.3 L 16.1 11.4 L 17.5 10 Z";
    private static final String SORT_DESC =
            "M 11 4.5 V 15.7 L 7.9 12.6 L 6.5 14 L 12 19.5 L 17.5 14 L 16.1 12.6 L 13 15.7 V 4.5 Z";
    private static final String CLOSE =
            "M 18.3 5.71 A 1 1 0 0 0 16.89 5.71 L 12 10.59 L 7.11 5.7 A 1 1 0 0 0 5.7 7.11 L 10.59 12 L 5.7 16.89 A 1 1 0 0 0 7.11 18.3 L 12 13.41 L 16.89 18.3 A 1 1 0 0 0 18.3 16.89 L 13.41 12 L 18.3 7.11 A 1 1 0 0 0 18.3 5.71 Z";
    private static final String WAVEFORM =
            "M 3 10 Q 3 9 4 9 Q 5 9 5 10 V 14 Q 5 15 4 15 Q 3 15 3 14 Z M 7 7 Q 7 6 8 6 Q 9 6 9 7 V 17 Q 9 18 8 18 Q 7 18 7 17 Z M 11 4 Q 11 3 12 3 Q 13 3 13 4 V 20 Q 13 21 12 21 Q 11 21 11 20 Z M 15 7.5 Q 15 6.5 16 6.5 Q 17 6.5 17 7.5 V 16.5 Q 17 17.5 16 17.5 Q 15 17.5 15 16.5 Z M 19 10.5 Q 19 9.5 20 9.5 Q 21 9.5 21 10.5 V 13.5 Q 21 14.5 20 14.5 Q 19 14.5 19 13.5 Z";
    private static final String LYRICS_PICKER =
            "M 4 6 H 15 V 8 H 4 Z M 4 11 H 13 V 13 H 4 Z M 4 16 H 11 V 18 H 4 Z M 16.5 12 A 3.5 3.5 0 1 1 16.5 19 A 3.5 3.5 0 1 1 16.5 12 Z M 16.5 13.8 A 1.7 1.7 0 1 0 16.5 17.2 A 1.7 1.7 0 1 0 16.5 13.8 Z M 18.7 17.7 L 21 20 L 19.7 21.3 L 17.4 19 Z";

    private static final Map<String, String> PATHS =
            Map.ofEntries(
                    Map.entry("play", PLAY),
                    Map.entry("pause", PAUSE),
                    Map.entry("previous", PREVIOUS),
                    Map.entry("next", NEXT),
                    Map.entry("volumeHigh", VOLUME_HIGH),
                    Map.entry("volumeLow", VOLUME_LOW),
                    Map.entry("volumeMute", VOLUME_MUTE),
                    Map.entry("reload", RELOAD),
                    Map.entry("lock", LOCK),
                    Map.entry("unlock", UNLOCK),
                    Map.entry("zoomIn", ZOOM_IN),
                    Map.entry("zoomOut", ZOOM_OUT),
                    Map.entry("expand", EXPAND),
                    Map.entry("collapse", COLLAPSE),
                    Map.entry("musicNote", MUSIC_NOTE),
                    Map.entry("sortAscending", SORT_ASC),
                    Map.entry("sortDescending", SORT_DESC),
                    Map.entry("close", CLOSE),
                    Map.entry("waveform", WAVEFORM),
                    Map.entry("lyricsPicker", LYRICS_PICKER));

    private UiIcons() {}

    /** 按名称返回 SVG 路径数据，供校验与扩展使用。 */
    static String svgContent(String name) {
        return PATHS.get(name);
    }

    /** 返回全部内置图标名称集合。 */
    static java.util.Set<String> iconNames() {
        return PATHS.keySet();
    }

    public static StackPane play(double size) {
        return icon(PLAY, size, false);
    }

    public static StackPane pause(double size) {
        return icon(PAUSE, size, false);
    }

    public static StackPane previous(double size) {
        return icon(PREVIOUS, size, false);
    }

    public static StackPane next(double size) {
        return icon(NEXT, size, false);
    }

    public static StackPane volumeHigh(double size) {
        return icon(VOLUME_HIGH, size, false);
    }

    public static StackPane volumeLow(double size) {
        return icon(VOLUME_LOW, size, false);
    }

    public static StackPane volumeMute(double size) {
        return icon(VOLUME_MUTE, size, false);
    }

    public static StackPane reload(double size) {
        return icon(RELOAD, size, false);
    }

    public static StackPane lock(double size) {
        return icon(LOCK, size, true);
    }

    public static StackPane unlock(double size) {
        return icon(UNLOCK, size, true);
    }

    public static StackPane zoomIn(double size) {
        return icon(ZOOM_IN, size, true);
    }

    public static StackPane zoomOut(double size) {
        return icon(ZOOM_OUT, size, true);
    }

    public static StackPane expand(double size) {
        return icon(EXPAND, size, false);
    }

    public static StackPane collapse(double size) {
        return icon(COLLAPSE, size, false);
    }

    public static StackPane musicNote(double size) {
        return icon(MUSIC_NOTE, size, false);
    }

    public static StackPane sortAscending(double size) {
        return icon(SORT_ASC, size, false);
    }

    public static StackPane sortDescending(double size) {
        return icon(SORT_DESC, size, false);
    }

    public static StackPane close(double size) {
        return icon(CLOSE, size, false);
    }

    public static StackPane waveform(double size) {
        return icon(WAVEFORM, size, false);
    }

    public static StackPane lyricsPicker(double size) {
        return icon(LYRICS_PICKER, size, true);
    }

    /** 将 24x24 坐标系下的路径按比例缩放并居于固定尺寸容器内，避免拉伸变形。 */
    private static StackPane icon(String pathData, double size, boolean evenOdd) {
        SVGPath path = new SVGPath();
        path.setContent(pathData);
        if (evenOdd) {
            path.setFillRule(FillRule.EVEN_ODD);
        }
        path.getStyleClass().add(STYLE_CLASS);
        double scale = size / 24.0;
        path.setScaleX(scale);
        path.setScaleY(scale);

        StackPane box = new StackPane(new Group(path));
        box.setMinSize(size, size);
        box.setPrefSize(size, size);
        box.setMaxSize(size, size);
        box.setMouseTransparent(true);
        return box;
    }
}
