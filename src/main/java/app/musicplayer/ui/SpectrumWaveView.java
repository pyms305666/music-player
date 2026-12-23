package app.musicplayer.ui;

import java.util.Arrays;

import javafx.animation.AnimationTimer;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;

/** 高动态对称纤细声波条：频谱重塑、60fps 弹性律动、慢落峰值小帽与高潮柔光辉映，暂停后自动停帧省电。 */
public final class SpectrumWaveView extends StackPane {
    static final int BAR_COUNT = 32;
    private static final double COMPACT_HEIGHT = 38.0;
    private static final double IMMERSIVE_HEIGHT = 58.0;
    private static final double MIN_BAR_HEIGHT = 3.0;
    private static final double PEAK_HEADROOM = 7.0;
    private static final double PEAK_HOLD_SECONDS = 0.18;
    private static final double PEAK_GRAVITY = 2.3;
    private static final double ACTIVE_EPSILON = 0.008;

    private final Canvas canvas = new Canvas(240, COMPACT_HEIGHT);
    private final double[] rawTargets = new double[BAR_COUNT];
    private final double[] prevAgcTargets = new double[BAR_COUNT];
    private final double[] boostedTargets = new double[BAR_COUNT];
    private final double[] targets = new double[BAR_COUNT];
    private final double[] levels = new double[BAR_COUNT];
    private final double[] peakLevels = new double[BAR_COUNT];
    private final double[] peakHoldTimers = new double[BAR_COUNT];
    private final double[] peakVelocities = new double[BAR_COUNT];

    private Color accentStart = Color.web("#4FA5FF");
    private Color accentEnd = Color.web("#2CE6E6");
    private AnimationTimer renderTimer;
    private long lastFrameNanos;
    private boolean renderLoopRunning;
    private boolean playing;
    private boolean centered;
    private double adaptivePeak = 0.45;
    private double prevFrameEnergy;
    private double climaxTarget;
    private double climaxGlow;

    /** 创建声波条并绑定容器宽度、高度与可见性监听。 */
    public SpectrumWaveView() {
        getStyleClass().add("spectrum-wave-view");
        setMouseTransparent(true);
        applyViewHeight(COMPACT_HEIGHT);
        setMinWidth(0);

        canvas.setMouseTransparent(true);
        canvas.setHeight(COMPACT_HEIGHT);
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
                                stopRenderLoop();
                            } else {
                                redraw();
                                if (playing || hasActiveEnergy()) {
                                    startRenderLoop();
                                }
                            }
                        });
        getChildren().add(canvas);
        redraw();
    }

    /** 将 MediaPlayer 频谱分贝数组重塑并映射到对称、高频补偿、高动态对比的目标高度（0.0 - 1.0）。 */
    static void mapBandsToBars(float[] magnitudes, float thresholdDb, double[] outTargets) {
        if (outTargets == null || outTargets.length == 0) {
            return;
        }
        int barCount = outTargets.length;
        if (magnitudes == null || magnitudes.length == 0 || thresholdDb >= 0f) {
            Arrays.fill(outTargets, 0.0);
            return;
        }
        double span = Math.abs(thresholdDb);
        int usableBands = Math.min(magnitudes.length, 36);
        int half = barCount / 2;
        if (half <= 0) {
            double norm = normalizeBand(magnitudes[0], thresholdDb, span);
            outTargets[0] = shapeBarValue(norm, 0.0);
            return;
        }

        for (int i = 0; i < half; i++) {
            double centerDist = half <= 1 ? 0.0 : (double) i / (half - 1);
            double normStart = Math.pow(i / (double) half, 1.35);
            double normEnd = Math.pow((i + 1) / (double) half, 1.35);
            int startBand = Math.min(usableBands - 1, Math.max(0, (int) Math.floor(normStart * usableBands)));
            int endBand =
                    Math.min(
                            usableBands,
                            Math.max(startBand + 1, (int) Math.ceil(normEnd * usableBands)));

            double maxNorm = 0.0;
            double sumNorm = 0.0;
            int count = 0;
            for (int b = startBand; b < endBand; b++) {
                double n = normalizeBand(magnitudes[b], thresholdDb, span);
                if (n > maxNorm) {
                    maxNorm = n;
                }
                sumNorm += n;
                count++;
            }
            double avgNorm = count > 0 ? sumNorm / count : 0.0;
            double combined = 0.68 * maxNorm + 0.32 * avgNorm;
            double value = shapeBarValue(combined, centerDist);

            outTargets[half - 1 - i] = value;
            outTargets[half + i] = value;
        }
        if (barCount % 2 == 1) {
            double norm = normalizeBand(magnitudes[usableBands - 1], thresholdDb, span);
            outTargets[barCount - 1] = shapeBarValue(norm, 1.0);
        }
    }

    private static double normalizeBand(float mag, float thresholdDb, double span) {
        if (!Float.isFinite(mag)) {
            return 0.0;
        }
        return clamp((mag - thresholdDb) / span, 0.0, 1.0);
    }

    private static double shapeBarValue(double combined, double centerDist) {
        // 粉红噪声斜率补偿，唤醒中高频旋律与击打感。
        double tiltGain = 1.0 + 0.65 * Math.pow(centerDist, 0.85);
        double tilted = combined * tiltGain;
        double gated = Math.max(0.0, (tilted - 0.05) / 0.95);
        double contrasted = Math.pow(Math.min(1.0, gated), 1.32);
        // 柔和对称拱形包络：保留边缘活力，同时中心略高突出律动层次。
        double envelope = 0.62 + 0.38 * Math.cos(centerDist * Math.PI * 0.42);
        return clamp(contrasted * envelope, 0.0, 1.0);
    }

    /** 执行一帧与帧率无关的弹性柱高及峰值小帽重力物理更新；仍有可见能量时返回 true。 */
    static boolean stepPhysics(
            double dt,
            double[] targets,
            double[] levels,
            double[] peakLevels,
            double[] peakHoldTimers,
            double[] peakVelocities) {
        double clampedDt = Double.isFinite(dt) ? clamp(dt, 0.004, 0.05) : 0.016;
        double riseAlpha = 1.0 - Math.exp(-clampedDt * 24.0);
        double fallAlpha = 1.0 - Math.exp(-clampedDt * 7.8);
        boolean anyActive = false;

        int count =
                Math.min(
                        Math.min(targets.length, levels.length),
                        Math.min(
                                peakLevels.length,
                                Math.min(peakHoldTimers.length, peakVelocities.length)));
        for (int i = 0; i < count; i++) {
            double target = clamp(targets[i], 0.0, 1.0);
            double alpha = target >= levels[i] ? riseAlpha : fallAlpha;
            levels[i] = clamp(levels[i] + (target - levels[i]) * alpha, 0.0, 1.0);
            if (levels[i] < ACTIVE_EPSILON && target <= 0.0) {
                levels[i] = 0.0;
            }

            if (levels[i] >= peakLevels[i]) {
                peakLevels[i] = levels[i];
                peakHoldTimers[i] = PEAK_HOLD_SECONDS;
                peakVelocities[i] = 0.0;
            } else if (peakHoldTimers[i] > 0.0) {
                peakHoldTimers[i] = Math.max(0.0, peakHoldTimers[i] - clampedDt);
            } else {
                peakVelocities[i] += PEAK_GRAVITY * clampedDt;
                peakLevels[i] = Math.max(levels[i], peakLevels[i] - peakVelocities[i] * clampedDt);
            }
            if (peakLevels[i] < ACTIVE_EPSILON && levels[i] == 0.0) {
                peakLevels[i] = 0.0;
                peakHoldTimers[i] = 0.0;
                peakVelocities[i] = 0.0;
            }

            if (levels[i] >= ACTIVE_EPSILON || peakLevels[i] >= ACTIVE_EPSILON) {
                anyActive = true;
            }
        }
        return anyActive;
    }

    /** 接收实时频谱数据，执行自适应增益、瞬态爆发增强、空间耦合与高潮能量估算。 */
    public void updateSpectrum(float[] magnitudes, float thresholdDb) {
        if (!playing || !isVisible()) {
            return;
        }
        mapBandsToBars(magnitudes, thresholdDb, rawTargets);

        double frameMax = 0.0;
        for (int i = 0; i < BAR_COUNT; i++) {
            if (rawTargets[i] > frameMax) {
                frameMax = rawTargets[i];
            }
        }
        if (frameMax > adaptivePeak) {
            adaptivePeak = adaptivePeak + (frameMax - adaptivePeak) * 0.24;
        } else {
            adaptivePeak *= 0.985;
        }
        adaptivePeak = clamp(adaptivePeak, 0.38, 1.0);

        for (int i = 0; i < BAR_COUNT; i++) {
            double raw = rawTargets[i];
            double agc = clamp(0.58 * raw + 0.42 * Math.min(1.0, raw / adaptivePeak), 0.0, 1.0);
            double flux = Math.max(0.0, agc - prevAgcTargets[i]);
            prevAgcTargets[i] = agc;
            boostedTargets[i] = Math.min(1.0, agc + flux * 0.68);
        }

        for (int i = 0; i < BAR_COUNT; i++) {
            double left = i > 0 ? boostedTargets[i - 1] : boostedTargets[i];
            double right = i < BAR_COUNT - 1 ? boostedTargets[i + 1] : boostedTargets[i];
            targets[i] = clamp(0.11 * left + 0.78 * boostedTargets[i] + 0.11 * right, 0.0, 1.0);
        }

        double[] sorted = targets.clone();
        Arrays.sort(sorted);
        double energySum = 0.0;
        int topStart = BAR_COUNT / 2;
        for (int i = topStart; i < BAR_COUNT; i++) {
            energySum += sorted[i];
        }
        double frameEnergy = energySum / (BAR_COUNT - topStart);
        double energyFlux = Math.max(0.0, frameEnergy - prevFrameEnergy);
        prevFrameEnergy = frameEnergy;
        climaxTarget = clamp((frameEnergy - 0.25) / 0.55 + energyFlux * 0.9, 0.0, 1.0);

        startRenderLoop();
    }

    /** 切换播放状态；暂停时将目标清零，交由 60fps 渲染循环自然衰减并自动停帧。 */
    public void setPlaying(boolean playing) {
        if (this.playing == playing) {
            return;
        }
        this.playing = playing;
        if (!playing) {
            Arrays.fill(targets, 0.0);
            Arrays.fill(prevAgcTargets, 0.0);
            climaxTarget = 0.0;
            prevFrameEnergy = 0.0;
            if (isVisible() && hasActiveEnergy()) {
                startRenderLoop();
            } else {
                resetState();
                stopRenderLoop();
                if (isVisible()) {
                    redraw();
                }
            }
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

    /** 切换声波条的居中或左对齐布局，并在沉浸模式下自动切换为舒展舞台高度。 */
    public void setCentered(boolean centered) {
        if (this.centered == centered) {
            return;
        }
        this.centered = centered;
        double targetHeight = centered ? IMMERSIVE_HEIGHT : COMPACT_HEIGHT;
        applyViewHeight(targetHeight);
        canvas.setHeight(targetHeight);
        if (isVisible()) {
            redraw();
        }
    }

    /** 停止渲染循环并清零所有动画状态，供应用退出调用。 */
    public void stop() {
        playing = false;
        stopRenderLoop();
        resetState();
    }

    private void applyViewHeight(double height) {
        setMinHeight(height);
        setPrefHeight(height);
        setMaxHeight(height);
    }

    private boolean hasActiveEnergy() {
        if (climaxGlow >= ACTIVE_EPSILON) {
            return true;
        }
        for (int i = 0; i < BAR_COUNT; i++) {
            if (levels[i] >= ACTIVE_EPSILON || peakLevels[i] >= ACTIVE_EPSILON) {
                return true;
            }
        }
        return false;
    }

    private void resetState() {
        Arrays.fill(rawTargets, 0.0);
        Arrays.fill(prevAgcTargets, 0.0);
        Arrays.fill(boostedTargets, 0.0);
        Arrays.fill(targets, 0.0);
        Arrays.fill(levels, 0.0);
        Arrays.fill(peakLevels, 0.0);
        Arrays.fill(peakHoldTimers, 0.0);
        Arrays.fill(peakVelocities, 0.0);
        climaxTarget = 0.0;
        climaxGlow = 0.0;
        prevFrameEnergy = 0.0;
        adaptivePeak = 0.45;
    }

    private void startRenderLoop() {
        if (renderLoopRunning || !isVisible()) {
            return;
        }
        if (renderTimer == null) {
            renderTimer =
                    new AnimationTimer() {
                        @Override
                        public void handle(long now) {
                            double dt =
                                    lastFrameNanos == 0L
                                            ? 0.016
                                            : (now - lastFrameNanos) / 1_000_000_000.0;
                            lastFrameNanos = now;
                            double clampedDt = clamp(dt, 0.004, 0.05);

                            boolean anyActive =
                                    stepPhysics(
                                            clampedDt,
                                            targets,
                                            levels,
                                            peakLevels,
                                            peakHoldTimers,
                                            peakVelocities);

                            double targetClimax = playing ? climaxTarget : 0.0;
                            double glowAlpha =
                                    targetClimax >= climaxGlow
                                            ? 1.0 - Math.exp(-clampedDt * 12.0)
                                            : 1.0 - Math.exp(-clampedDt * 3.2);
                            climaxGlow = clamp(climaxGlow + (targetClimax - climaxGlow) * glowAlpha, 0.0, 1.0);

                            if (!playing && !anyActive && climaxGlow < ACTIVE_EPSILON) {
                                resetState();
                                redraw();
                                stopRenderLoop();
                                return;
                            }
                            redraw();
                        }
                    };
        }
        lastFrameNanos = 0L;
        renderLoopRunning = true;
        renderTimer.start();
    }

    private void stopRenderLoop() {
        if (renderTimer != null && renderLoopRunning) {
            renderTimer.stop();
        }
        renderLoopRunning = false;
        lastFrameNanos = 0L;
    }

    private void redraw() {
        double width = canvas.getWidth();
        double height = canvas.getHeight();
        if (width <= 8 || height <= 0) {
            return;
        }
        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.clearRect(0, 0, width, height);

        double drawWidth = Math.min(width, centered ? 320.0 : 288.0);
        double gap = 4.0;
        double barWidth = Math.max(2.6, Math.min(4.8, (drawWidth - gap * (BAR_COUNT - 1)) / BAR_COUNT));
        double totalWidth = BAR_COUNT * barWidth + (BAR_COUNT - 1) * gap;
        double startX = centered ? Math.max(0.0, (width - totalWidth) / 2.0) : 0.0;
        double centerX = startX + totalWidth / 2.0;
        double centerY = height / 2.0;
        double maxDrawHeight = Math.max(MIN_BAR_HEIGHT, height - PEAK_HEADROOM * 2.0);
        double halfCenter = (BAR_COUNT - 1) / 2.0;

        // Pass 1：高潮时铺设椭圆形软边氛围光晕（纯 Canvas 径向渐变，避免 GaussianBlur 失效）。
        if (climaxGlow > 0.04) {
            double auraRx = Math.max(40.0, totalWidth * 0.56);
            double auraRy = Math.max(14.0, height * 0.52);
            RadialGradient aura =
                    new RadialGradient(
                            0,
                            0,
                            0,
                            0,
                            1.0,
                            false,
                            CycleMethod.NO_CYCLE,
                            new Stop(
                                    0.0,
                                    withAlpha(accentEnd, Math.min(0.40, 0.34 * climaxGlow))),
                            new Stop(
                                    0.52,
                                    withAlpha(accentStart, Math.min(0.24, 0.18 * climaxGlow))),
                            new Stop(1.0, Color.TRANSPARENT));
            gc.save();
            gc.translate(centerX, centerY);
            gc.scale(auraRx, auraRy);
            gc.setFill(aura);
            gc.fillOval(-1.0, -1.0, 2.0, 2.0);
            gc.restore();
        }

        // Pass 2：高能量柱体的局部柔光外扩。
        for (int i = 0; i < BAR_COUNT; i++) {
            double lvl = levels[i];
            if (lvl <= 0.30) {
                continue;
            }
            double centerDist = halfCenter <= 0 ? 0.0 : Math.abs(i - halfCenter) / halfCenter;
            Color base = accentStart.interpolate(accentEnd, 1.0 - centerDist);
            double h = MIN_BAR_HEIGHT + lvl * (maxDrawHeight - MIN_BAR_HEIGHT);
            double x = startX + i * (barWidth + gap);
            double glowAlpha =
                    Math.min(0.32, (lvl - 0.28) * 0.30 * (0.75 + 0.55 * climaxGlow));
            double bloomW = barWidth + 4.0;
            double bloomH = Math.min(height, h + 5.0);
            gc.setFill(withAlpha(base, glowAlpha));
            gc.fillRoundRect(x - 2.0, centerY - bloomH / 2.0, bloomW, bloomH, bloomW, bloomW);
        }

        // Pass 3：纤细对称主音柱，高度与高潮共同驱动亮度与通透度呼吸。
        for (int i = 0; i < BAR_COUNT; i++) {
            double lvl = levels[i];
            double centerDist = halfCenter <= 0 ? 0.0 : Math.abs(i - halfCenter) / halfCenter;
            Color base = accentStart.interpolate(accentEnd, 1.0 - centerDist);
            Color lit = base.interpolate(Color.WHITE, Math.min(0.62, lvl * 0.42 + climaxGlow * 0.20));
            double alpha = Math.min(0.98, 0.38 + lvl * 0.56 + climaxGlow * 0.08);
            double h = MIN_BAR_HEIGHT + lvl * (maxDrawHeight - MIN_BAR_HEIGHT);
            double x = startX + i * (barWidth + gap);
            gc.setFill(withAlpha(lit, alpha));
            gc.fillRoundRect(x, centerY - h / 2.0, barWidth, h, barWidth, barWidth);
        }

        // Pass 4：上下对称慢落峰值小点（Peak Cap）。
        double dotSize = Math.min(barWidth, 3.6);
        double haloSize = dotSize + 3.0;
        for (int i = 0; i < BAR_COUNT; i++) {
            double peak = peakLevels[i];
            if (peak <= 0.04) {
                continue;
            }
            double centerDist = halfCenter <= 0 ? 0.0 : Math.abs(i - halfCenter) / halfCenter;
            Color base = accentStart.interpolate(accentEnd, 1.0 - centerDist);
            Color dotColor = base.interpolate(Color.WHITE, 0.58);
            double dotAlpha = Math.min(0.96, peak * 1.35);
            double peakH = MIN_BAR_HEIGHT + peak * (maxDrawHeight - MIN_BAR_HEIGHT);
            double dotOffset = Math.min(height / 2.0 - dotSize / 2.0 - 0.5, peakH / 2.0 + 3.0);
            double cx = startX + i * (barWidth + gap) + barWidth / 2.0;
            double topY = centerY - dotOffset;
            double bottomY = centerY + dotOffset;

            if (peak > 0.50) {
                gc.setFill(withAlpha(base, dotAlpha * 0.25));
                gc.fillOval(cx - haloSize / 2.0, topY - haloSize / 2.0, haloSize, haloSize);
                gc.fillOval(cx - haloSize / 2.0, bottomY - haloSize / 2.0, haloSize, haloSize);
            }
            gc.setFill(withAlpha(dotColor, dotAlpha));
            gc.fillOval(cx - dotSize / 2.0, topY - dotSize / 2.0, dotSize, dotSize);
            gc.fillOval(cx - dotSize / 2.0, bottomY - dotSize / 2.0, dotSize, dotSize);
        }
    }

    private static Color withAlpha(Color color, double alpha) {
        return Color.color(
                color.getRed(),
                color.getGreen(),
                color.getBlue(),
                clamp(alpha, 0.0, 1.0));
    }

    private static double clamp(double value, double min, double max) {
        if (!Double.isFinite(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
