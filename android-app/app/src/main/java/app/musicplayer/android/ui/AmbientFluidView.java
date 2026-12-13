package app.musicplayer.android.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;

import androidx.annotation.Nullable;

import app.musicplayer.util.DynamicThemeColors;

/**
 * 全页五色流体氛围光效视图，对齐桌面端多色团异步漂移、呼吸脉动、700ms 切歌平滑过渡及音频能量响应。
 */
public final class AmbientFluidView extends View {
    /** 同步封面主色、主题强调色及辅助发光色的回调接口。 */
    public interface OnThemeColorListener {
        /** 在封面色调变化或过渡动画每一帧触发。 */
        void onThemeColors(int primaryRgb, int accentStart, int accentEnd);
    }

    private static final float[] BLOB_CX = {0.34f, 0.72f, 0.60f, 0.22f, 0.82f};
    private static final float[] BLOB_CY = {0.28f, 0.20f, 0.72f, 0.74f, 0.48f};
    private static final float[] BLOB_ALPHA = {0.65f, 0.55f, 0.48f, 0.42f, 0.36f};
    private static final float[] BLOB_PERIOD = {16f, 21f, 26f, 31f, 36f};

    private final Paint[] blobPaints = new Paint[BLOB_CX.length];
    private final int[] currentPalette = DynamicThemeColors.defaultPalette();
    private final Choreographer choreographer = Choreographer.getInstance();

    private @Nullable ValueAnimator paletteAnimator;
    private @Nullable ValueAnimator playbackOpacityAnimator;
    private @Nullable ValueAnimator pageOpacityAnimator;
    private @Nullable OnThemeColorListener colorListener;

    private boolean active;
    private boolean playing;
    private boolean frameScheduled;
    private long lastFrameNanos;
    private double phaseSeconds;
    private float currentSpeed = 0.20f;
    private float targetSpeed = 0.20f;
    private float playbackOpacity = 0.62f;
    private float pageOpacity = 1.0f;
    private float audioEnergy;

    private final Choreographer.FrameCallback frameCallback =
            new Choreographer.FrameCallback() {
                @Override
                public void doFrame(long frameTimeNanos) {
                    frameScheduled = false;
                    if (!active || !isAttachedToWindow()) {
                        return;
                    }
                    if (lastFrameNanos != 0L) {
                        float dt = Math.min(0.05f, Math.max(0f, (frameTimeNanos - lastFrameNanos) / 1e9f));
                        currentSpeed += (targetSpeed - currentSpeed) * Math.min(1f, dt * 6f);
                        phaseSeconds += dt * currentSpeed;
                    }
                    lastFrameNanos = frameTimeNanos;
                    invalidate();
                    scheduleNextFrame();
                }
            };

    public AmbientFluidView(Context context) {
        this(context, null);
    }

    public AmbientFluidView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        for (int i = 0; i < blobPaints.length; i++) {
            blobPaints[i] = new Paint(Paint.ANTI_ALIAS_FLAG);
        }
        rebuildShaders();
    }

    /** 注册主题色变化监听，并在注册时立即同步当前色调。 */
    public void setOnThemeColorListener(@Nullable OnThemeColorListener listener) {
        this.colorListener = listener;
        notifyThemeColors();
    }

    /** 返回当前插值中的封面主色。 */
    public int currentPrimaryRgb() {
        return currentPalette[0];
    }

    /** 返回当前派生主题强调色。 */
    public int currentAccentStart() {
        return DynamicThemeColors.deriveAccent(currentPalette[0]);
    }

    /** 返回当前派生主题辅助发光色。 */
    public int currentAccentEnd() {
        return DynamicThemeColors.deriveAccentGlow(currentPalette[0]);
    }

    /** 设置目标五色色板，{@code animated} 为 true 时使用 700ms 平滑交叉渐变。 */
    public void setPalette(int[] targetPalette, boolean animated) {
        int[] target =
                targetPalette != null && targetPalette.length > 0
                        ? targetPalette
                        : DynamicThemeColors.defaultPalette();
        if (paletteAnimator != null) {
            paletteAnimator.cancel();
            paletteAnimator = null;
        }
        if (!animated) {
            System.arraycopy(
                    DynamicThemeColors.interpolatePalette(target, target, 1f),
                    0,
                    currentPalette,
                    0,
                    currentPalette.length);
            rebuildShaders();
            notifyThemeColors();
            invalidate();
            return;
        }
        int[] from = currentPalette.clone();
        paletteAnimator = ValueAnimator.ofFloat(0f, 1f);
        paletteAnimator.setDuration(700L);
        paletteAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        paletteAnimator.addUpdateListener(
                anim -> {
                    float frac = (float) anim.getAnimatedValue();
                    int[] mixed = DynamicThemeColors.interpolatePalette(from, target, frac);
                    System.arraycopy(mixed, 0, currentPalette, 0, currentPalette.length);
                    rebuildShaders();
                    notifyThemeColors();
                    invalidate();
                });
        paletteAnimator.start();
    }

    /** 切换播放状态：播放时以常速流淌并完全亮起，暂停时降速至 0.2x 与 62% 亮度。 */
    public void setPlaying(boolean playing) {
        if (this.playing == playing) {
            return;
        }
        this.playing = playing;
        this.targetSpeed = playing ? 1.0f : 0.20f;
        animatePlaybackOpacity(playing ? 1.0f : 0.62f);
        if (!playing) {
            audioEnergy = 0f;
        }
    }

    /** 设置页面可见权重（歌词页全亮，曲库/在线页柔和衬底）。 */
    public void setPageOpacity(float targetOpacity) {
        float clamped = Math.max(0.15f, Math.min(1.0f, targetOpacity));
        if (Math.abs(clamped - pageOpacity) < 0.01f && pageOpacityAnimator == null) {
            return;
        }
        if (pageOpacityAnimator != null) {
            pageOpacityAnimator.cancel();
        }
        pageOpacityAnimator = ValueAnimator.ofFloat(pageOpacity, clamped);
        pageOpacityAnimator.setDuration(260L);
        pageOpacityAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        pageOpacityAnimator.addUpdateListener(
                anim -> {
                    pageOpacity = (float) anim.getAnimatedValue();
                    invalidate();
                });
        pageOpacityAnimator.start();
    }

    /** 接收实时低中频音频能量（0.0 - 1.0），轻度扩展光晕半径响应节拍。 */
    public void setAudioEnergy(float energy) {
        this.audioEnergy = Float.isFinite(energy) ? Math.max(0f, Math.min(1f, energy)) : 0f;
    }

    /** 启停帧循环，与页面生命周期 {@code onStart}/{@code onStop} 对齐，退居后台零耗电。 */
    public void setActive(boolean active) {
        this.active = active;
        if (active) {
            lastFrameNanos = 0L;
            scheduleNextFrame();
        } else {
            cancelScheduledFrame();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (active) {
            lastFrameNanos = 0L;
            scheduleNextFrame();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelScheduledFrame();
        if (paletteAnimator != null) {
            paletteAnimator.cancel();
            paletteAnimator = null;
        }
        if (playbackOpacityAnimator != null) {
            playbackOpacityAnimator.cancel();
            playbackOpacityAnimator = null;
        }
        if (pageOpacityAnimator != null) {
            pageOpacityAnimator.cancel();
            pageOpacityAnimator = null;
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        float radius = Math.max(width, height) * (0.58f + audioEnergy * 0.07f);
        float masterOpacity = playbackOpacity * pageOpacity;

        for (int i = 0; i < BLOB_CX.length; i++) {
            float periodX = BLOB_PERIOD[i];
            float periodY = periodX * 0.62f;
            float pulsePeriod = 4.0f + i * 1.3f;

            double oscX = -Math.cos(Math.PI * (phaseSeconds / periodX));
            double oscY = Math.cos(Math.PI * (phaseSeconds / periodY));
            double pulseWave = 0.5 - 0.5 * Math.cos(Math.PI * (phaseSeconds / pulsePeriod));

            float rangeX = width * (0.14f + i * 0.035f);
            float rangeY = height * (0.09f + i * 0.025f);
            float cx = BLOB_CX[i] * width + (float) oscX * rangeX;
            float cy = BLOB_CY[i] * height + (float) oscY * rangeY;
            float pulseOpacity = (float) (0.72 + 0.28 * pulseWave);

            blobPaints[i].setAlpha(Math.max(0, Math.min(255, Math.round(pulseOpacity * masterOpacity * 255f))));
            canvas.save();
            canvas.translate(cx, cy);
            canvas.scale(radius, radius);
            canvas.drawCircle(0f, 0f, 1f, blobPaints[i]);
            canvas.restore();
        }
    }

    private void rebuildShaders() {
        for (int i = 0; i < BLOB_CX.length; i++) {
            int vivid = DynamicThemeColors.vividBlobColor(currentPalette[i % currentPalette.length]);
            int centerColor = DynamicThemeColors.withAlpha(vivid, BLOB_ALPHA[i]);
            blobPaints[i].setShader(
                    new RadialGradient(0f, 0f, 1f, centerColor, 0x00000000, Shader.TileMode.CLAMP));
        }
    }

    private void notifyThemeColors() {
        if (colorListener != null) {
            colorListener.onThemeColors(
                    currentPalette[0], currentAccentStart(), currentAccentEnd());
        }
    }

    private void animatePlaybackOpacity(float target) {
        if (playbackOpacityAnimator != null) {
            playbackOpacityAnimator.cancel();
        }
        playbackOpacityAnimator = ValueAnimator.ofFloat(playbackOpacity, target);
        playbackOpacityAnimator.setDuration(350L);
        playbackOpacityAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        playbackOpacityAnimator.addUpdateListener(
                anim -> {
                    playbackOpacity = (float) anim.getAnimatedValue();
                    invalidate();
                });
        playbackOpacityAnimator.start();
    }

    private void scheduleNextFrame() {
        if (!frameScheduled && active && isAttachedToWindow()) {
            frameScheduled = true;
            choreographer.postFrameCallback(frameCallback);
        }
    }

    private void cancelScheduledFrame() {
        if (frameScheduled) {
            frameScheduled = false;
            choreographer.removeFrameCallback(frameCallback);
        }
    }
}
