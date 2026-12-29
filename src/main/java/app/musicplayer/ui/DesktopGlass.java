package app.musicplayer.ui;

import app.musicplayer.artwork.DominantColorExtractor;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.geometry.Rectangle2D;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.DialogPane;
import javafx.scene.control.PopupControl;
import javafx.scene.effect.BoxBlur;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.paint.ImagePattern;
import javafx.scene.shape.Rectangle;
import javafx.scene.transform.Transform;
import javafx.stage.PopupWindow;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.Locale;

/**
 * 统一主窗、歌单、播放工具和下拉菜单的封面配色。JavaFX 菜单在独立的 PopupWindow 中，
 * 新打开的窗口要接收当前主题，已经打开的队列、迷你窗口也要在自动切歌后更新。
 */
public final class DesktopGlass implements AutoCloseable {
    private final Stage main;
    private String colors;
    private Color caption;
    private final ListChangeListener<Window> opened = changes -> {
        while (changes.next()) {
            for (Window window : changes.getAddedSubList()) apply(window);
        }
    };

    public DesktopGlass(Stage main) {
        this.main = main;
        Color base = DominantColorExtractor.DEFAULT_AMBIENT_COLOR;
        update(base, DominantColorExtractor.deriveAccent(base), DominantColorExtractor.deriveAccentGlow(base));
        Window.getWindows().addListener(opened);
    }

    /** 只在目标色板变化时重新着色，背景光斑动画的每帧插值不触发 CSS 或窗口重绘。 */
    public void update(Color primary, Color accent, Color glow) {
        colors = style(primary, accent, glow);
        caption = Color.hsb(accent.getHue(), Math.min(0.57, accent.getSaturation() * 0.76), 0.285);
        for (Window window : Window.getWindows()) apply(window);
    }

    private void apply(Window window) {
        // 迷你窗口需在主窗口隐藏后独立显示，因此没有系统 owner。其余弹窗沿所属窗口回溯。
        Window owner = window;
        while (owner instanceof PopupWindow popup) owner = popup.getOwnerWindow();
        while (owner instanceof Stage stage && stage.getOwner() != null) owner = stage.getOwner();
        if (owner != main && (owner == null || owner.getScene() == null
                || !owner.getScene().getRoot().getStyleClass().contains("playback-tools"))) return;

        if (window instanceof Stage stage) {
            var root = stage.getScene().getRoot();
            if (root instanceof DialogPane && !root.getStyleClass().contains("playlist-dialog")) {
                // 下载位置、目录确认等普通 DialogPane 也沿用工具窗口的字体、按钮和玻璃底色。
                root.getStyleClass().addAll("playlist-root", "playlist-dialog");
                root.getStylesheets().add(DesktopGlass.class.getResource("/styles-playlists.css").toExternalForm());
            }
            root.setStyle(colors);
            WindowsCaption.apply(stage, caption);
        } else if (window instanceof PopupControl popup && (popup instanceof ContextMenu
                || popup.getStyleClass().contains("combo-box-popup"))) {
            popup.setStyle(colors);
            // 位置由 JavaFX 在显示时根据屏幕边缘决定，等待它确定向上或向下弹出后再取背景。
            Platform.runLater(() -> frost(popup));
        }
    }

    /**
     * 只取播放器自身被菜单覆盖的小块背景，按 1/6 分辨率模糊一次。无需桌面截图权限，
     * 也不会把菜单文字一起模糊。子菜单越出父窗的部分由主题底色补齐。
     */
    private void frost(PopupControl popup) {
        if (!popup.isShowing()) return;
        // 使用皮肤实际绘制的区域，CSS 桥接节点本身没有背景和菜单圆角。
        if (!(popup.getSkin().getNode() instanceof Region surface)
                || surface.getWidth() <= 0 || surface.getHeight() <= 0) return;
        Window owner = popup.getOwnerWindow();
        while (owner instanceof PopupWindow parent) owner = parent.getOwnerWindow();
        var source = owner.getScene().getRoot();
        var origin = source.screenToLocal(surface.localToScreen(0, 0));
        double scale = 1.0 / 6;
        var sample = new SnapshotParameters();
        sample.setFill(caption);
        sample.setTransform(Transform.scale(scale, scale));
        sample.setViewport(new Rectangle2D(origin.getX() * scale, origin.getY() * scale,
                surface.getWidth() * scale, surface.getHeight() * scale));
        ImageView diffuse = new ImageView(source.snapshot(sample, null));
        diffuse.setEffect(new BoxBlur(5, 5, 2));
        var crop = new SnapshotParameters();
        crop.setFill(caption);
        var bounds = diffuse.getLayoutBounds();
        crop.setViewport(new Rectangle2D(0, 0, bounds.getWidth(), bounds.getHeight()));
        var texture = new ImagePattern(diffuse.snapshot(crop, null));

        // 虚拟列表在选中、悬停时会重新应用 CSS。把底图放在皮肤下方，避免被重置，
        // 也不替换原控件的背景、边框、键盘导航或鼠标命中范围。
        if (popup.getScene().getRoot() instanceof Pane layer) {
            Rectangle backdrop = (Rectangle) layer.lookup(".glass-backdrop");
            if (backdrop == null) {
                backdrop = new Rectangle();
                backdrop.getStyleClass().add("glass-backdrop");
                backdrop.setManaged(false);
                backdrop.setMouseTransparent(true);
                backdrop.setArcWidth(28);
                backdrop.setArcHeight(28);
                layer.getChildren().addFirst(backdrop);
            }
            var point = layer.sceneToLocal(surface.localToScene(0, 0));
            backdrop.setX(point.getX());
            backdrop.setY(point.getY());
            backdrop.setWidth(surface.getWidth());
            backdrop.setHeight(surface.getHeight());
            backdrop.setFill(texture);
        }
    }

    /** 主窗口与歌单使用相同的明暗曲线。弹层比背景更实一些，避免浅色封面降低文字对比度。 */
    static String style(Color primary, Color accent, Color glow) {
        double hue = accent.getHue();
        double sat = Math.clamp(primary.getSaturation(), 0.28, 0.62);
        Color frost = Color.hsb(hue, sat * 0.72, 0.36);
        Color shade = Color.hsb(hue, sat * 0.66, 0.155);
        return "-app-accent: " + rgba(accent, 1) + "; -app-accent-glow: " + rgba(glow, 1)
                + "; -glass-bar-top: " + rgba(Color.hsb(hue, sat * 0.52, 0.20), 0.56)
                + "; -glass-bar-bottom: " + rgba(Color.hsb(hue, sat * 0.46, 0.13), 0.48)
                + "; -glass-panel-top: " + rgba(Color.hsb(hue, sat * 0.48, 0.18), 0.54)
                + "; -glass-panel-bottom: " + rgba(Color.hsb(hue, sat * 0.42, 0.11), 0.64)
                + "; -glass-highlight: " + rgba(accent, 0.14)
                + "; -glass-frost: " + rgba(frost, 0.66)
                + "; -glass-shade: " + rgba(shade, 0.78)
                + "; -glass-rim: " + rgba(glow.interpolate(Color.WHITE, 0.48), 0.52)
                + "; -glass-selected: " + rgba(accent, 0.30)
                + "; -glass-ink: " + rgba(accent.interpolate(Color.WHITE, 0.55), 1)
                + "; -glass-action: " + rgba(Color.hsb(hue, 0.72, 0.52), 1) + ";";
    }

    private static String rgba(Color color, double alpha) {
        return String.format(Locale.ROOT, "rgba(%d,%d,%d,%.3f)", Math.round(color.getRed() * 255),
                Math.round(color.getGreen() * 255), Math.round(color.getBlue() * 255), alpha);
    }

    @Override public void close() {
        Window.getWindows().removeListener(opened);
    }
}
