package app.musicplayer.android.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import app.musicplayer.util.AudioSpectrumAnalyzer;
import app.musicplayer.util.DynamicThemeColors;

import java.util.Arrays;

/**
 * 对称细丝实时频谱声波条（Android 版）：对齐桌面端 24 根胶囊波纹、快升慢落平滑、主题强调色渐变及暂停衰减停帧。
 */
public final class AndroidSpectrumWaveView extends View {
    private static final int BAR_COUNT = AudioSpectrumAnalyzer.BAR_COUNT;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF barRect = new RectF();
    private final double[] levels = new double[BAR_COUNT];
    private final double[] targets = new double[BAR_COUNT];
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final float minBarHeightPx;
    private final float gapPx;
    private final float maxDrawWidthPx;

    private int accentStart = DynamicThemeColors.DEFAULT_AMBIENT_RGB;
    private int accentEnd = DynamicThemeColors.DEFAULT_ACCENT_GLOW_RGB;
    private float shaderStartX = -1f;
    private float shaderTotalW = -1f;
    private boolean playing;
    private int decayStepsRemaining;

    private final Runnable decayStep =
            new Runnable() {
                @Override
                public void run() {
                    if (playing || !isAttachedToWindow()) {
                        return;
                    }
                    boolean anyRemaining = false;
                    for (int i = 0; i < BAR_COUNT; i++) {
                        levels[i] *= 0.74;
                        if (levels[i] < 0.015) {
                            levels[i] = 0.0;
                        } else {
                            anyRemaining = true;
                        }
                    }
                    invalidate();
                    decayStepsRemaining--;
                    if (anyRemaining && decayStepsRemaining > 0) {
                        handler.postDelayed(this, 42L);
                    } else {
                        Arrays.fill(levels, 0.0);
                        invalidate();
                    }
                }
            };

    public AndroidSpectrumWaveView(Context context) {
        this(context, null);
    }

    public AndroidSpectrumWaveView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        float density = getResources().getDisplayMetrics().density;
        minBarHeightPx = 2.4f * density;
        gapPx = 3.0f * density;
        maxDrawWidthPx = 260f * density;
    }

    /** 接收实时分贝频谱并做快升慢落平滑重绘。 */
    public void updateSpectrum(float[] magnitudes, float thresholdDb) {
        if (!playing || getVisibility() != VISIBLE || !isAttachedToWindow()) {
            return;
        }
        handler.removeCallbacks(decayStep);
        AudioSpectrumAnalyzer.mapBandsToBars(magnitudes, thresholdDb, targets);
        for (int i = 0; i < BAR_COUNT; i++) {
            double alpha = targets[i] >= levels[i] ? 0.42 : 0.18;
            levels[i] = Math.max(0.0, Math.min(1.0, levels[i] + (targets[i] - levels[i]) * alpha));
        }
        invalidate();
    }

    /** 切换播放状态；暂停时平滑衰减归于静态基线后停帧省电。 */
    public void setPlaying(boolean playing) {
        if (this.playing == playing) {
            return;
        }
        this.playing = playing;
        if (playing) {
            handler.removeCallbacks(decayStep);
        } else if (getVisibility() == VISIBLE && isAttachedToWindow()) {
            handler.removeCallbacks(decayStep);
            decayStepsRemaining = 16;
            handler.postDelayed(decayStep, 42L);
        } else {
            Arrays.fill(levels, 0.0);
            invalidate();
        }
    }

    /** 同步封面派生主题强调色渐变。 */
    public void setAccentColors(int startColor, int endColor) {
        if (this.accentStart == startColor && this.accentEnd == endColor) {
            return;
        }
        this.accentStart = startColor;
        this.accentEnd = endColor;
        shaderTotalW = -1f;
        if (getVisibility() == VISIBLE) {
            invalidate();
        }
    }

    /** 停止衰减回调并清零波纹。 */
    public void stop() {
        playing = false;
        handler.removeCallbacks(decayStep);
        Arrays.fill(levels, 0.0);
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacks(decayStep);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        if (width <= 8f || height <= 2f) {
            return;
        }

        float drawWidth = Math.min(width, maxDrawWidthPx);
        float barWidth = Math.max(2f, (drawWidth - gapPx * (BAR_COUNT - 1)) / BAR_COUNT);
        float totalWidth = BAR_COUNT * barWidth + (BAR_COUNT - 1) * gapPx;
        float startX = Math.max(0f, (width - totalWidth) / 2f);
        float centerY = height / 2f;

        if (Math.abs(startX - shaderStartX) > 0.5f || Math.abs(totalWidth - shaderTotalW) > 0.5f) {
            shaderStartX = startX;
            shaderTotalW = totalWidth;
            int c0 = DynamicThemeColors.withAlpha(accentStart, 0.72f);
            int c1 = DynamicThemeColors.withAlpha(accentEnd, 0.88f);
            int c2 = DynamicThemeColors.withAlpha(accentStart, 0.68f);
            paint.setShader(
                    new LinearGradient(
                            startX,
                            0f,
                            startX + totalWidth,
                            0f,
                            new int[] {c0, c1, c2},
                            new float[] {0f, 0.5f, 1f},
                            Shader.TileMode.CLAMP));
        }

        float maxDrawHeight = Math.max(minBarHeightPx, height - 2f);
        float radius = barWidth * 0.5f;
        for (int i = 0; i < BAR_COUNT; i++) {
            float h = minBarHeightPx + (float) levels[i] * (maxDrawHeight - minBarHeightPx);
            float x = startX + i * (barWidth + gapPx);
            float top = centerY - h * 0.5f;
            barRect.set(x, top, x + barWidth, top + h);
            canvas.drawRoundRect(barRect, radius, radius, paint);
        }
    }
}
