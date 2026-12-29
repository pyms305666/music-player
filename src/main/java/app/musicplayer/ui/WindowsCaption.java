package app.musicplayer.ui;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;

import javafx.application.Platform;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.WindowEvent;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;

/** 由 Windows 绘制原生标题栏及系统按钮，只修改颜色，保留拖动、缩放和贴靠行为。 */
final class WindowsCaption {
    // Windows SDK dwmapi.h。旧版系统会忽略不支持的属性，保留该项系统样式。
    private static final int USE_IMMERSIVE_DARK_MODE = 20;
    private static final int CAPTION_COLOR = 35;
    private static final int TEXT_COLOR = 36;
    private static final Api API = load();

    private record Api(MethodHandle activeWindow, MethodHandle setAttribute) {}

    /** 只在 Windows 建立一次 JDK 原生调用。缺少系统库或未获原生访问权限时沿用默认标题栏。 */
    private static Api load() {
        if (!System.getProperty("os.name").startsWith("Windows")) return null;
        try {
            var linker = Linker.nativeLinker();
            var user = SymbolLookup.libraryLookup("user32", Arena.global());
            var dwm = SymbolLookup.libraryLookup("dwmapi", Arena.global());
            return new Api(
                    linker.downcallHandle(
                            user.findOrThrow("GetActiveWindow"), FunctionDescriptor.of(ADDRESS)),
                    linker.downcallHandle(
                            dwm.findOrThrow("DwmSetWindowAttribute"),
                            FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, JAVA_INT)));
        } catch (IllegalArgumentException | IllegalCallerException unavailable) {
            return null;
        }
    }

    private MemorySegment hwnd = MemorySegment.NULL;
    private int caption;

    private WindowsCaption(Stage stage) {
        // Window.getWindows() 通知新增时，活动窗口可能还是上一个 Stage。只在本窗口真正
        // 获得焦点后记录 JavaFX 线程的活动句柄，之后即使另一个窗口在前台也能各自换色。
        stage.focusedProperty().addListener((obs, old, focused) -> {
            if (focused) paint(stage);
        });
        // 刚隐藏又显示的 Stage 可能仍报告旧的 focused=true，此时不会再次收到焦点变更。
        // 等 WINDOW_SHOWN 后才从新显示的原生窗口取得句柄。
        stage.addEventHandler(WindowEvent.WINDOW_SHOWN, event -> paint(stage));
        // hide 后重新 show 会创建新的原生窗口，旧句柄不能带到下一个显示周期。
        stage.addEventHandler(WindowEvent.WINDOW_HIDDEN, event -> hwnd = MemorySegment.NULL);
        // 主题也可能在窗口已经显示并获得焦点后才首次安装。
        if (stage.isFocused()) Platform.runLater(() -> paint(stage));
    }

    /** 只从 JavaFX 线程调用。每个 Stage 持有一份状态，封面换色时复用监听器。 */
    static void apply(Stage stage, Color color) {
        if (API == null || stage.getStyle() == StageStyle.TRANSPARENT
                || stage.getStyle() == StageStyle.UNDECORATED) return;
        var state = (WindowsCaption) stage.getProperties()
                .computeIfAbsent(WindowsCaption.class, key -> new WindowsCaption(stage));
        // COLORREF 按 0x00BBGGRR 存储，透明度由系统标题栏管理。
        state.caption = (int) Math.round(color.getRed() * 255)
                | (int) Math.round(color.getGreen() * 255) << 8
                | (int) Math.round(color.getBlue() * 255) << 16;
        if (!state.hwnd.equals(MemorySegment.NULL)) state.paint(stage);
    }

    private void paint(Stage stage) {
        if (!stage.isShowing()) return;
        try (var arena = Arena.ofConfined()) {
            if (hwnd.equals(MemorySegment.NULL)) {
                if (!stage.isFocused()) return;
                hwnd = (MemorySegment) API.activeWindow.invokeExact();
                if (hwnd.equals(MemorySegment.NULL)) return;
            }
            // BOOL 和 COLORREF 都占 4 字节。设置深色系统按钮、封面暗色背景及白色标题文字。
            var value = arena.allocateFrom(JAVA_INT, 1);
            API.setAttribute.invoke(hwnd, USE_IMMERSIVE_DARK_MODE, value, Integer.BYTES);
            value.set(JAVA_INT, 0, caption);
            API.setAttribute.invoke(hwnd, CAPTION_COLOR, value, Integer.BYTES);
            value.set(JAVA_INT, 0, 0x00ffffff);
            API.setAttribute.invoke(hwnd, TEXT_COLOR, value, Integer.BYTES);
        } catch (Throwable error) {
            // MethodHandle.invoke 声明抛出 Throwable；保留 JVM 错误，普通调用失败不打断播放。
            if (error instanceof Error fatal) throw fatal;
        }
    }
}
