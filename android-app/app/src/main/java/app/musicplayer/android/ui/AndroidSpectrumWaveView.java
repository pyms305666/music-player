package app.musicplayer.android.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.musicplayer.util.AudioSpectrumAnalyzer;
import app.musicplayer.util.DynamicThemeColors;

import java.util.Arrays;

/**
 * 高动态对称纤细声波条（Android 版）：对齐桌面端 32 柱频谱重塑、60fps 弹性律动、
 * 慢落峰值小帽（Peak Cap）、亮度呼吸与高潮柔光辉映，暂停归零后自动停帧省电。
 */
public final class AndroidSpectrumWaveView extends View {
    private static final int BAR_COUNT = AudioSpectrumAnalyzer.BAR_COUNT;
    private static final double ACTIVE_EPSILON = 0.008;

    private final Paint auraPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bloomPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stemPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF barRect = new RectF();

    private final double[] rawTargets = new double[BAR_COUNT];
    private final double[] prevAgcTargets = new double[BAR_COUNT];
    private final double[] boostedTargets = new double[BAR_COUNT];
    private final double[] targets = new double[BAR_COUNT];
    private final double[] levels = new double[BAR_COUNT];
    private final double[] peakLevels = new double[BAR_COUNT];
    private final double[] peakHoldTimers = new double[BAR_COUNT];
    private final double[] peakVelocities = new double[BAR_COUNT];

    private final float minBarHeightPx;
    private final float peakHeadroomPx;
    private final float gapPx;
    private final float maxDrawWidthPx;
    private final float minBarWidthPx;
    private final float maxBarWidthPx;
    private final float dotOffsetPx;
    private final float bloomExpandPx;
    private final float bloomExtraHeightPx;
    private final float maxDotSizePx;
    private final float haloExpandPx;

    private int accentStart = DynamicThemeColors.DEFAULT_AMBIENT_RGB;
    private int accentEnd = DynamicThemeColors.DEFAULT_ACCENT_GLOW_RGB;
    private boolean auraShaderDirty = true;
    private boolean playing;
    private boolean powerSaving;
    private boolean frameLoopPosted;
    private long lastFrameNanos;
    private double adaptivePeak = 0.45;
    private double prevFrameEnergy;
    private double climaxTarget;
    private double climaxGlow;

    private final Runnable frameTick =
            new Runnable() {
                @Override
                public void run() {
                    frameLoopPosted = false;
                    if (!isAttachedToWindow() || getVisibility() != VISIBLE) {
                        lastFrameNanos = 0L;
                        return;
                    }
                    long now = System.nanoTime();
                    double dt =
                            lastFrameNanos == 0L
                                    ? 0.016
                                    : (now - lastFrameNanos) / 1_000_000_000.0;
                    lastFrameNanos = now;
                    double clampedDt = Math.max(0.004, Math.min(0.05, dt));

                    boolean anyActive =
                            AudioSpectrumAnalyzer.stepPhysics(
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
                    climaxGlow =
                            Math.max(
                                    0.0,
                                    Math.min(
                                            1.0,
                                            climaxGlow + (targetClimax - climaxGlow) * glowAlpha));

                    if (!playing && !anyActive && climaxGlow < ACTIVE_EPSILON) {
                        resetState();
                        invalidate();
                        return;
                    }
                    invalidate();
                    scheduleNextFrame();
                }
            };

    public AndroidSpectrumWaveView(Context context) {
        this(context, null);
    }

    public AndroidSpectrumWaveView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        float density = getResources().getDisplayMetrics().density;
        minBarHeightPx = 2.8f * density;
        peakHeadroomPx = 6.0f * density;
        gapPx = 3.2f * density;
        maxDrawWidthPx = 300f * density;
        minBarWidthPx = 2.2f * density;
        maxBarWidthPx = 4.2f * density;
        dotOffsetPx = 2.8f * density;
        bloomExpandPx = 2.0f * density;
        bloomExtraHeightPx = 4.5f * density;
        maxDotSizePx = 3.4f * density;
        haloExpandPx = 2.8f * density;
    }

    /** 接收实时分贝频谱并执行自适应增益、瞬态爆发增强、空间耦合与高潮能量估算。 */
    public void updateSpectrum(float[] magnitudes, float thresholdDb) {
        if (!playing || getVisibility() != VISIBLE || !isAttachedToWindow()) {
            return;
        }
        AudioSpectrumAnalyzer.mapBandsToBars(magnitudes, thresholdDb, rawTargets);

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
        adaptivePeak = Math.max(0.38, Math.min(1.0, adaptivePeak));

        for (int i = 0; i < BAR_COUNT; i++) {
            double raw = rawTargets[i];
            double agc =
                    Math.max(0.0, Math.min(1.0, 0.58 * raw + 0.42 * Math.min(1.0, raw / adaptivePeak)));
            double flux = Math.max(0.0, agc - prevAgcTargets[i]);
            prevAgcTargets[i] = agc;
            boostedTargets[i] = Math.min(1.0, agc + flux * 0.68);
        }

        for (int i = 0; i < BAR_COUNT; i++) {
            double left = i > 0 ? boostedTargets[i - 1] : boostedTargets[i];
            double right = i < BAR_COUNT - 1 ? boostedTargets[i + 1] : boostedTargets[i];
            targets[i] =
                    Math.max(
                            0.0,
                            Math.min(1.0, 0.11 * left + 0.78 * boostedTargets[i] + 0.11 * right));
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
        climaxTarget = Math.max(0.0, Math.min(1.0, (frameEnergy - 0.25) / 0.55 + energyFlux * 0.9));

        scheduleNextFrame();
    }

    /** 切换播放状态；暂停时将目标清零，由渲染循环平滑衰减并自动停帧。 */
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
            if (getVisibility() == VISIBLE && isAttachedToWindow() && hasActiveEnergy()) {
                scheduleNextFrame();
            } else {
                stopFrameLoop();
                resetState();
                invalidate();
            }
        }
    }

    /** 同步封面派生主题强调色渐变。 */
    public void setAccentColors(int startColor, int endColor) {
        if (this.accentStart == startColor && this.accentEnd == endColor) {
            return;
        }
        this.accentStart = startColor;
        this.accentEnd = endColor;
        this.auraShaderDirty = true;
        if (getVisibility() == VISIBLE) {
            invalidate();
        }
    }

    /** 停止动画循环并清零全部声波状态。 */
    public void stop() {
        playing = false;
        stopFrameLoop();
        resetState();
        invalidate();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != VISIBLE) {
            stopFrameLoop();
        } else if (playing || hasActiveEnergy()) {
            scheduleNextFrame();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        stopFrameLoop();
        super.onDetachedFromWindow();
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

    /** 节能时降低绘制频率，物理衰减仍以实际帧间隔计算。 */
    public void setPowerSaving(boolean powerSaving) {
        this.powerSaving = powerSaving;
    }

    private void scheduleNextFrame() {
        if (!frameLoopPosted && isAttachedToWindow() && getVisibility() == VISIBLE) {
            frameLoopPosted = true;
            if (powerSaving) postOnAnimationDelayed(frameTick, 25L);
            else postOnAnimation(frameTick);
        }
    }

    private void stopFrameLoop() {
        if (frameLoopPosted) {
            removeCallbacks(frameTick);
            frameLoopPosted = false;
        }
        lastFrameNanos = 0L;
    }

    private void ensureAuraShader() {
        if (!auraShaderDirty) {
            return;
        }
        auraShaderDirty = false;
        auraPaint.setShader(
                new RadialGradient(
                        0f,
                        0f,
                        1.0f,
                        new int[] {
                            DynamicThemeColors.withAlpha(accentEnd, 0.36f),
                            DynamicThemeColors.withAlpha(accentStart, 0.20f),
                            0x00000000
                        },
                        new float[] {0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        if (width <= 8f || height <= 2f) {
            return;
        }

        float drawWidth = Math.min(width, maxDrawWidthPx);
        float rawBarW = (drawWidth - gapPx * (BAR_COUNT - 1)) / BAR_COUNT;
        float barWidth = Math.max(minBarWidthPx, Math.min(maxBarWidthPx, rawBarW));
        float totalWidth = BAR_COUNT * barWidth + (BAR_COUNT - 1) * gapPx;
        float startX = Math.max(0f, (width - totalWidth) / 2f);
        float centerX = startX + totalWidth * 0.5f;
        float centerY = height * 0.5f;
        float maxDrawHeight = Math.max(minBarHeightPx, height - peakHeadroomPx * 2f);
        float halfCenter = (BAR_COUNT - 1) * 0.5f;

        // Pass 1：高潮时铺设椭圆形软边氛围光晕（缓存着色器并通过透明度调制避免每帧分配）。
        if (climaxGlow > 0.04) {
            ensureAuraShader();
            auraPaint.setAlpha(Math.min(255, Math.round((float) climaxGlow * 255f)));
            float auraRx = Math.max(36f, totalWidth * 0.56f);
            float auraRy = Math.max(12f, height * 0.52f);
            canvas.save();
            canvas.translate(centerX, centerY);
            canvas.scale(auraRx, auraRy);
            canvas.drawCircle(0f, 0f, 1f, auraPaint);
            canvas.restore();
        }

        // Pass 2：高能量柱体的局部柔光外扩。
        for (int i = 0; i < BAR_COUNT; i++) {
            double lvl = levels[i];
            if (lvl <= 0.30) {
                continue;
            }
            float centerDist = halfCenter <= 0f ? 0f : Math.abs(i - halfCenter) / halfCenter;
            int base = DynamicThemeColors.interpolateColor(accentStart, accentEnd, 1f - centerDist);
            float h = minBarHeightPx + (float) lvl * (maxDrawHeight - minBarHeightPx);
            float x = startX + i * (barWidth + gapPx);
            float glowAlpha =
                    (float) Math.min(0.32, (lvl - 0.28) * 0.30 * (0.75 + 0.55 * climaxGlow));
            float bloomW = barWidth + bloomExpandPx * 2f;
            float bloomH = Math.min(height, h + bloomExtraHeightPx);
            float r = bloomW * 0.5f;
            bloomPaint.setColor(DynamicThemeColors.withAlpha(base, glowAlpha));
            barRect.set(x - bloomExpandPx, centerY - bloomH * 0.5f, x - bloomExpandPx + bloomW, centerY + bloomH * 0.5f);
            canvas.drawRoundRect(barRect, r, r, bloomPaint);
        }

        // Pass 3：纤细对称主音柱，高度与高潮共同驱动亮度与通透度呼吸。
        float stemRadius = barWidth * 0.5f;
        for (int i = 0; i < BAR_COUNT; i++) {
            double lvl = levels[i];
            float centerDist = halfCenter <= 0f ? 0f : Math.abs(i - halfCenter) / halfCenter;
            int base = DynamicThemeColors.interpolateColor(accentStart, accentEnd, 1f - centerDist);
            float whiteMix = (float) Math.min(0.62, lvl * 0.42 + climaxGlow * 0.20);
            int lit = DynamicThemeColors.interpolateColor(base, 0xFFFFFFFF, whiteMix);
            float alpha = (float) Math.min(0.98, 0.38 + lvl * 0.56 + climaxGlow * 0.08);
            float h = minBarHeightPx + (float) lvl * (maxDrawHeight - minBarHeightPx);
            float x = startX + i * (barWidth + gapPx);
            stemPaint.setColor(DynamicThemeColors.withAlpha(lit, alpha));
            barRect.set(x, centerY - h * 0.5f, x + barWidth, centerY + h * 0.5f);
            canvas.drawRoundRect(barRect, stemRadius, stemRadius, stemPaint);
        }

        // Pass 4：上下对称慢落峰值小点（Peak Cap）。
        float dotRadius = Math.min(barWidth, maxDotSizePx) * 0.5f;
        float haloRadius = dotRadius + haloExpandPx * 0.5f;
        for (int i = 0; i < BAR_COUNT; i++) {
            double peak = peakLevels[i];
            if (peak <= 0.04) {
                continue;
            }
            float centerDist = halfCenter <= 0f ? 0f : Math.abs(i - halfCenter) / halfCenter;
            int base = DynamicThemeColors.interpolateColor(accentStart, accentEnd, 1f - centerDist);
            int dotColor = DynamicThemeColors.interpolateColor(base, 0xFFFFFFFF, 0.58f);
            float dotAlpha = (float) Math.min(0.96, peak * 1.35);
            float peakH = minBarHeightPx + (float) peak * (maxDrawHeight - minBarHeightPx);
            float dotOffset = Math.min(height * 0.5f - dotRadius - 0.5f, peakH * 0.5f + dotOffsetPx);
            float cx = startX + i * (barWidth + gapPx) + barWidth * 0.5f;
            float topY = centerY - dotOffset;
            float bottomY = centerY + dotOffset;

            if (peak > 0.50) {
                dotPaint.setColor(DynamicThemeColors.withAlpha(base, dotAlpha * 0.25f));
                canvas.drawCircle(cx, topY, haloRadius, dotPaint);
                canvas.drawCircle(cx, bottomY, haloRadius, dotPaint);
            }
            dotPaint.setColor(DynamicThemeColors.withAlpha(dotColor, dotAlpha));
            canvas.drawCircle(cx, topY, dotRadius, dotPaint);
            canvas.drawCircle(cx, bottomY, dotRadius, dotPaint);
        }
    }
}
