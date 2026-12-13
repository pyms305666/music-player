package app.musicplayer.ui;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.util.Duration;

/** 轻盈对称细丝声波条：随实时音频频谱平滑律动，暂停时自动衰减归于静止并停帧省电。 */
public final class SpectrumWaveView extends StackPane {
    static final int BAR_COUNT = 24;
    private static final double VIEW_HEIGHT = 24.0;
    private static final double MIN_BAR_HEIGHT = 2.4;

    private final Canvas canvas = new Canvas(180, VIEW_HEIGHT);
    private final double[] levels = new double[BAR_COUNT];
    private final double[] targets = new double[BAR_COUNT];
    private Color accentStart = Color.web("#4FA5FF");
    private Color accentEnd = Color.web("#2CE6E6");
    private Timeline decayTimeline;
    private int decayStepsRemaining;
    private boolean playing;
    private boolean centered;

    /** 创建声波条并绑定容器宽度及绘制监听。 */
    public SpectrumWaveView() {
        getStyleClass().add("spectrum-wave-view");
        setMouseTransparent(true);
        setMinHeight(VIEW_HEIGHT);
        setPrefHeight(VIEW_HEIGHT);
        setMaxHeight(VIEW_HEIGHT);
        setMinWidth(0);

        canvas.setMouseTransparent(true);
        canvas.setHeight(VIEW_HEIGHT);
        canvas.widthProperty()
                .addListener(
                        (obs, oldW, newW) -> {
                            if (newW.doubleValue() > 0 && isVisible()) {
                                redraw();
                            }
                        });
        widthProperty()
                .addListener(
                        (obs, oldW, newW) -> {
                            double targetW = Math.max(0.0, newW.doubleValue());
                            if (targetW > 0 && Math.abs(canvas.getWidth() - targetW) >= 0.5) {
                                canvas.setWidth(targetW);
                            }
                        });
        visibleProperty()
                .addListener(
                        (obs, oldVal, visible) -> {
                            if (!visible) {
                                stopDecayTimer();
                            } else {
                                redraw();
                            }
                        });
        getChildren().add(canvas);
        redraw();
    }

    /** 将 MediaPlayer 频谱分贝数组映射到对称平滑包络的柱状目标高度（0.0 - 1.0）。 */
    static void mapBandsToBars(float[] magnitudes, float thresholdDb, double[] outTargets) {
        if (outTargets == null || outTargets.length == 0) {
            return;
        }
        int barCount = outTargets.length;
        if (magnitudes == null || magnitudes.length == 0 || thresholdDb >= 0f) {
            java.util.Arrays.fill(outTargets, 0.0);
            return;
        }
        double span = Math.abs(thresholdDb);
        int maxBand = Math.min(magnitudes.length, 24);
        int half = barCount / 2;
        for (int i = 0; i < barCount; i++) {
            // 对称映射：中间聚集低中频律动，两侧平滑过渡到高频并加柔顺边缘包络。
            double centerDist =
                    half <= 1 ? 0.0 : Math.abs((i + 0.5) - barCount / 2.0) / (barCount / 2.0);
            int bandIndex =
                    Math.min(
                            maxBand - 1,
                            Math.max(0, (int) Math.floor(centerDist * (maxBand - 1))));
            float mag = magnitudes[bandIndex];
            double raw =
                    Float.isFinite(mag)
                            ? Math.max(0.0, Math.min(1.0, (mag - thresholdDb) / span))
                            : 0.0;
            double envelope = 0.35 + 0.65 * Math.cos(centerDist * Math.PI * 0.45);
            outTargets[i] = Math.max(0.0, Math.min(1.0, raw * envelope));
        }
    }

    /** 接收实时频谱数据并做快升慢落平滑插值重绘。 */
    public void updateSpectrum(float[] magnitudes, float thresholdDb) {
        if (!playing || !isVisible()) {
            return;
        }
        stopDecayTimer();
        mapBandsToBars(magnitudes, thresholdDb, targets);
        for (int i = 0; i < BAR_COUNT; i++) {
            double alpha = targets[i] >= levels[i] ? 0.42 : 0.18;
            levels[i] = Math.max(0.0, Math.min(1.0, levels[i] + (targets[i] - levels[i]) * alpha));
        }
        redraw();
    }

    /** 切换播放状态；暂停时用短时衰减动画回到柔和基线后自动停帧。 */
    public void setPlaying(boolean playing) {
        if (this.playing == playing) {
            return;
        }
        this.playing = playing;
        if (playing) {
            stopDecayTimer();
        } else if (isVisible()) {
            startDecayToRest();
        } else {
            java.util.Arrays.fill(levels, 0.0);
        }
    }

    /** 同步主题强调色渐变。 */
    public void setAccentColors(Color start, Color end) {
        this.accentStart = start == null ? Color.web("#4FA5FF") : start;
        this.accentEnd = end == null ? Color.web("#2CE6E6") : end;
        if (isVisible()) {
            redraw();
        }
    }

    /** 切换声波条在容器内的居中或左对齐绘制方式，适配常规与沉浸布局。 */
    public void setCentered(boolean centered) {
        if (this.centered == centered) {
            return;
        }
        this.centered = centered;
        if (isVisible()) {
            redraw();
        }
    }

    /** 停止衰减动画并清零状态，供应用退出调用。 */
    public void stop() {
        playing = false;
        stopDecayTimer();
        java.util.Arrays.fill(levels, 0.0);
    }

    private void startDecayToRest() {
        stopDecayTimer();
        decayStepsRemaining = 16;
        decayTimeline =
                new Timeline(
                        new KeyFrame(
                                Duration.millis(42),
                                event -> {
                                    boolean anyRemaining = false;
                                    for (int i = 0; i < BAR_COUNT; i++) {
                                        levels[i] *= 0.74;
                                        if (levels[i] < 0.015) {
                                            levels[i] = 0.0;
                                        } else {
                                            anyRemaining = true;
                                        }
                                    }
                                    redraw();
                                    decayStepsRemaining--;
                                    if (!anyRemaining || decayStepsRemaining <= 0) {
                                        java.util.Arrays.fill(levels, 0.0);
                                        redraw();
                                        stopDecayTimer();
                                    }
                                }));
        decayTimeline.setCycleCount(Animation.INDEFINITE);
        decayTimeline.play();
    }

    private void stopDecayTimer() {
        if (decayTimeline != null) {
            decayTimeline.stop();
            decayTimeline = null;
        }
    }

    private void redraw() {
        double width = canvas.getWidth();
        double height = canvas.getHeight();
        if (width <= 8 || height <= 0) {
            return;
        }
        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.clearRect(0, 0, width, height);

        double drawWidth = Math.min(width, 280.0);
        double gap = 3.5;
        double barWidth = Math.max(2.0, (drawWidth - gap * (BAR_COUNT - 1)) / BAR_COUNT);
        double totalWidth = BAR_COUNT * barWidth + (BAR_COUNT - 1) * gap;
        double startX = centered ? Math.max(0.0, (width - totalWidth) / 2.0) : 0.0;
        double centerY = height / 2.0;

        LinearGradient fill =
                new LinearGradient(
                        0,
                        0,
                        1,
                        0,
                        true,
                        CycleMethod.NO_CYCLE,
                        new Stop(
                                0.0,
                                Color.color(
                                        accentStart.getRed(),
                                        accentStart.getGreen(),
                                        accentStart.getBlue(),
                                        0.72)),
                        new Stop(
                                0.5,
                                Color.color(
                                        accentEnd.getRed(),
                                        accentEnd.getGreen(),
                                        accentEnd.getBlue(),
                                        0.86)),
                        new Stop(
                                1.0,
                                Color.color(
                                        accentStart.getRed(),
                                        accentStart.getGreen(),
                                        accentStart.getBlue(),
                                        0.68)));
        gc.setFill(fill);

        double maxDrawHeight = height - 2.0;
        for (int i = 0; i < BAR_COUNT; i++) {
            double h = MIN_BAR_HEIGHT + levels[i] * (maxDrawHeight - MIN_BAR_HEIGHT);
            double x = startX + i * (barWidth + gap);
            double y = centerY - h / 2.0;
            gc.fillRoundRect(x, y, barWidth, h, barWidth, barWidth);
        }
    }
}
