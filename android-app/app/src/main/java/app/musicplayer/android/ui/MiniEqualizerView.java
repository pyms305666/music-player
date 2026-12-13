package app.musicplayer.android.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.musicplayer.util.DynamicThemeColors;

/**
 * 曲库列表当前播放行的三柱跳动音浪控件（Android 版）；播放时随音频能量起伏，暂停或不可见时自动停帧。
 */
public final class MiniEqualizerView extends View {
    private static final float[] REST_HEIGHTS_DP = {3.5f, 5.5f, 4.0f};
    private static final double[] PHASES = {0.0, 1.9, 3.7};
    private static final double[] SPEEDS = {1.0, 1.35, 0.85};

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF barRect = new RectF();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final float barWidthPx;
    private final float gapPx;
    private final float minBarHeightPx;
    private final float maxBarHeightPx;
    private final float[] barHeights = new float[3];

    private boolean playing;
    private boolean tickerRunning;
    private float energy;
    private double tick;

    private final Runnable frameRunnable =
            new Runnable() {
                @Override
                public void run() {
                    if (!shouldAnimate()) {
                        tickerRunning = false;
                        return;
                    }
                    advanceFrame();
                    handler.postDelayed(this, 85L);
                }
            };

    public MiniEqualizerView(Context context) {
        this(context, null);
    }

    public MiniEqualizerView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        float density = getResources().getDisplayMetrics().density;
        barWidthPx = 2.6f * density;
        gapPx = 2.0f * density;
        minBarHeightPx = 3.0f * density;
        maxBarHeightPx = 13.5f * density;
        barPaint.setColor(DynamicThemeColors.DEFAULT_ACCENT_GLOW_RGB);
        resetToRest();
    }

    /** 设置当前是否处于播放状态，暂停时恢复静止基线并停止计时。 */
    public void setPlaying(boolean playing) {
        if (this.playing == playing) {
            return;
        }
        this.playing = playing;
        if (!playing) {
            resetToRest();
        }
        syncAnimationState();
    }

    /** 同步主题强调色。 */
    public void setAccentColor(int color) {
        if (barPaint.getColor() == color) {
            return;
        }
        barPaint.setColor(color);
        invalidate();
    }

    /** 更新实时音频低中频能量（0.0 - 1.0）。 */
    public void setEnergy(float energy) {
        this.energy = Float.isFinite(energy) ? Math.max(0f, Math.min(1f, energy)) : 0f;
    }

    /** 停止动画并回到静止状态。 */
    public void stop() {
        playing = false;
        stopTicker();
        resetToRest();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        syncAnimationState();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        syncAnimationState();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopTicker();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        if (width <= 0f || height <= 0f) {
            return;
        }
        float totalW = 3f * barWidthPx + 2f * gapPx;
        float startX = Math.max(0f, (width - totalW) * 0.5f);
        float radius = barWidthPx * 0.5f;
        for (int i = 0; i < 3; i++) {
            float barH = Math.min(height, barHeights[i]);
            float left = startX + i * (barWidthPx + gapPx);
            float top = height - barH;
            barRect.set(left, top, left + barWidthPx, height);
            canvas.drawRoundRect(barRect, radius, radius, barPaint);
        }
    }

    private boolean shouldAnimate() {
        return playing && isAttachedToWindow() && getVisibility() == VISIBLE && isShown();
    }

    private void syncAnimationState() {
        if (shouldAnimate()) {
            if (!tickerRunning) {
                tickerRunning = true;
                handler.post(frameRunnable);
            }
        } else {
            stopTicker();
        }
    }

    private void stopTicker() {
        tickerRunning = false;
        handler.removeCallbacks(frameRunnable);
    }

    private void advanceFrame() {
        tick += 0.42;
        float boost = 0.55f + energy * 0.45f;
        for (int i = 0; i < barHeights.length; i++) {
            double wave = 0.5 + 0.5 * Math.sin(tick * SPEEDS[i] + PHASES[i]);
            barHeights[i] =
                    minBarHeightPx + (float) wave * (maxBarHeightPx - minBarHeightPx) * boost;
        }
        invalidate();
    }

    private void resetToRest() {
        float density = getResources().getDisplayMetrics().density;
        for (int i = 0; i < barHeights.length; i++) {
            barHeights[i] = REST_HEIGHTS_DP[i] * density;
        }
        invalidate();
    }
}
