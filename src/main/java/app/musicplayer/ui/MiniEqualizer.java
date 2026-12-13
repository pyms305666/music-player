package app.musicplayer.ui;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Pos;
import javafx.scene.layout.HBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

/** 曲库当前播放行的三柱跳动音浪控件；播放时随音频能量起伏，暂停与不可见时自动停帧省电。 */
public final class MiniEqualizer extends HBox {
    private static final double BAR_WIDTH = 2.6;
    private static final double MAX_HEIGHT = 13.5;
    private static final double[] REST_HEIGHTS = {3.5, 5.5, 4.0};
    private static final double[] PHASES = {0.0, 1.9, 3.7};
    private static final double[] SPEEDS = {1.0, 1.35, 0.85};

    private final Rectangle[] bars = new Rectangle[3];
    private final Timeline pulseTimeline;
    private boolean playing;
    private double energy;
    private double tick;

    /** 创建三柱音浪控件并绑定可见性与场景生命周期。 */
    public MiniEqualizer() {
        super(2);
        setAlignment(Pos.BOTTOM_CENTER);
        setMinSize(14, 14);
        setPrefSize(14, 14);
        setMaxSize(14, 14);
        getStyleClass().add("mini-equalizer");

        Color defaultColor = Color.web("#2CE6E6");
        for (int i = 0; i < bars.length; i++) {
            Rectangle bar = new Rectangle(BAR_WIDTH, REST_HEIGHTS[i]);
            bar.setArcWidth(2);
            bar.setArcHeight(2);
            bar.setFill(defaultColor);
            bars[i] = bar;
        }
        getChildren().setAll(bars);

        pulseTimeline = new Timeline(new KeyFrame(Duration.millis(85), event -> advanceFrame()));
        pulseTimeline.setCycleCount(Animation.INDEFINITE);

        visibleProperty().addListener((obs, oldVal, visible) -> syncAnimationState());
        sceneProperty().addListener((obs, oldScene, newScene) -> syncAnimationState());
    }

    /** 设置当前是否处于播放中状态。 */
    public void setPlaying(boolean playing) {
        if (this.playing == playing) {
            return;
        }
        this.playing = playing;
        syncAnimationState();
        if (!playing) {
            resetToRest();
        }
    }

    /** 同步主题强调色到三根音浪柱。 */
    public void setAccentColor(Color color) {
        Color safe = color == null ? Color.web("#2CE6E6") : color;
        for (Rectangle bar : bars) {
            bar.setFill(safe);
        }
    }

    /** 更新实时音频能量（0.0 - 1.0）以调节音浪跳动幅度。 */
    public void setEnergy(double energy) {
        if (!Double.isFinite(energy)) {
            this.energy = 0.0;
            return;
        }
        this.energy = Math.max(0.0, Math.min(1.0, energy));
    }

    /** 停止内部动画，供销毁与列表清理调用。 */
    public void stop() {
        playing = false;
        pulseTimeline.stop();
        resetToRest();
    }

    private void syncAnimationState() {
        boolean active = playing && isVisible() && getScene() != null;
        if (active) {
            if (pulseTimeline.getStatus() != Animation.Status.RUNNING) {
                pulseTimeline.play();
            }
        } else {
            pulseTimeline.pause();
        }
    }

    private void advanceFrame() {
        tick += 0.42;
        double boost = 0.55 + energy * 0.45;
        for (int i = 0; i < bars.length; i++) {
            double wave = 0.5 + 0.5 * Math.sin(tick * SPEEDS[i] + PHASES[i]);
            double height = 3.0 + wave * (MAX_HEIGHT - 3.0) * boost;
            bars[i].setHeight(height);
        }
    }

    private void resetToRest() {
        for (int i = 0; i < bars.length; i++) {
            bars[i].setHeight(REST_HEIGHTS[i]);
        }
    }
}
