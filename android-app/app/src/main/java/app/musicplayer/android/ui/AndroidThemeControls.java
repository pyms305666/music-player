package app.musicplayer.android.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageButton;
import android.widget.SeekBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.ImageViewCompat;

import app.musicplayer.util.DynamicThemeColors;

/**
 * Android 动态控件样式套件：原地刷新进度条渐变与柔光滑块、播放键流光与对比色图标，以及弹簧按压微交互。
 */
public final class AndroidThemeControls {
    private static final DecelerateInterpolator EASE_OUT = new DecelerateInterpolator();

    private AndroidThemeControls() {}

    /** 原地更新进度条双色渐变轨与发光白色圆点，避免切歌过渡时闪烁或重建 Drawable。 */
    public static final class DynamicSeekBarStyle {
        private final SeekBar seekBar;
        private final GradientDrawable progressDrawable;
        private final GlowThumbDrawable thumbDrawable;

        public DynamicSeekBarStyle(SeekBar seekBar) {
            this.seekBar = seekBar;
            float density = seekBar.getResources().getDisplayMetrics().density;
            int trackHeightPx = Math.max(4, Math.round(5f * density));
            float radiusPx = 3f * density;

            GradientDrawable bgDrawable = new GradientDrawable();
            bgDrawable.setShape(GradientDrawable.RECTANGLE);
            bgDrawable.setCornerRadius(radiusPx);
            bgDrawable.setColor(0x24FFFFFF);

            GradientDrawable gradient =
                    new GradientDrawable(
                            GradientDrawable.Orientation.LEFT_RIGHT,
                            new int[] {
                                DynamicThemeColors.DEFAULT_AMBIENT_RGB,
                                DynamicThemeColors.DEFAULT_ACCENT_GLOW_RGB
                            });
            gradient.setShape(GradientDrawable.RECTANGLE);
            gradient.setCornerRadius(radiusPx);

            ClipDrawable progressClip =
                    new ClipDrawable(gradient, Gravity.START, ClipDrawable.HORIZONTAL);

            LayerDrawable layers = new LayerDrawable(new Drawable[] {bgDrawable, progressClip});
            layers.setId(0, android.R.id.background);
            layers.setId(1, android.R.id.progress);
            layers.setLayerHeight(0, trackHeightPx);
            layers.setLayerGravity(0, Gravity.CENTER_VERTICAL);
            layers.setLayerHeight(1, trackHeightPx);
            layers.setLayerGravity(1, Gravity.CENTER_VERTICAL);

            thumbDrawable = new GlowThumbDrawable(seekBar.getContext());

            seekBar.setSplitTrack(false);
            seekBar.setProgressTintList(null);
            seekBar.setProgressBackgroundTintList(null);
            seekBar.setThumbTintList(null);
            seekBar.setProgressDrawable(layers);
            // SeekBar 安装轨道时会为着色单独复制子图层。必须拿到实际在绘制的渐变，
            // 否则更新的只是安装前的模板，切换封面后轨道仍会停留在初始蓝色。
            var installed = (LayerDrawable) seekBar.getProgressDrawable();
            var clip = (ClipDrawable) installed.findDrawableByLayerId(android.R.id.progress);
            progressDrawable = (GradientDrawable) clip.getDrawable();
            seekBar.setThumb(thumbDrawable);
            int pad = Math.round(9f * density);
            seekBar.setThumbOffset(pad);
            seekBar.setPadding(pad, seekBar.getPaddingTop(), pad, seekBar.getPaddingBottom());
        }

        /** 原地更新进度条渐变的起止色与滑块外发光色调。 */
        public void updateColors(int accentStart, int accentEnd) {
            progressDrawable.setColors(new int[] {accentStart, accentEnd});
            thumbDrawable.setGlowColor(accentEnd);
            seekBar.invalidate();
        }
    }

    /** 原地更新圆形播放按钮的渐变底、外发光光晕与对比色图标。 */
    public static final class DynamicPlayButtonStyle {
        private final ImageButton playButton;
        private final @Nullable View glowView;
        private final GradientDrawable ovalDrawable;
        private final RadialGlowDrawable glowDrawable;

        public DynamicPlayButtonStyle(ImageButton playButton, @Nullable View glowView) {
            this.playButton = playButton;
            this.glowView = glowView;

            ovalDrawable =
                    new GradientDrawable(
                            GradientDrawable.Orientation.TL_BR,
                            new int[] {
                                DynamicThemeColors.DEFAULT_AMBIENT_RGB,
                                DynamicThemeColors.DEFAULT_ACCENT_GLOW_RGB
                            });
            ovalDrawable.setShape(GradientDrawable.OVAL);
            RippleDrawable ripple =
                    new RippleDrawable(ColorStateList.valueOf(0x45FFFFFF), ovalDrawable, null);
            playButton.setBackground(ripple);
            ImageViewCompat.setImageTintList(
                    playButton, ColorStateList.valueOf(DynamicThemeColors.DARK_INK_RGB));

            glowDrawable = new RadialGlowDrawable();
            if (glowView != null) {
                glowView.setBackground(glowDrawable);
            }
        }

        /** 同步封面派生主题色到播放按钮背景、图标对比色与外发光光晕。 */
        public void updateColors(int accentStart, int accentEnd) {
            ovalDrawable.setColors(new int[] {accentStart, accentEnd});
            int ink = DynamicThemeColors.contrastInk(accentStart);
            ImageViewCompat.setImageTintList(playButton, ColorStateList.valueOf(ink));
            glowDrawable.setGlowColor(accentEnd);
            playButton.invalidate();
            if (glowView != null) {
                glowView.invalidate();
            }
        }

        /** 根据实时低频音频能量微调播放按钮外发光呼吸强度与扩散尺度。 */
        public void setAudioEnergy(float energy) {
            if (glowView == null) {
                return;
            }
            float clamped = Float.isFinite(energy) ? Math.max(0f, Math.min(1f, energy)) : 0f;
            glowView.setAlpha(0.65f + clamped * 0.35f);
            float scale = 1.0f + clamped * 0.14f;
            glowView.setScaleX(scale);
            glowView.setScaleY(scale);
        }
    }

    /** 原地刷新的半透明磨砂玻璃面板背景：主色微染暗渐变 + 上部镜面高光 + 1dp 玻璃描边与顶部反光。 */
    public static final class DynamicGlassPanelStyle {
        private final GlassDrawable drawable;

        public DynamicGlassPanelStyle(
                View target, float cornerRadiusDp, float topAlpha, float bottomAlpha) {
            this(target.getContext(), cornerRadiusDp, topAlpha, bottomAlpha);
            target.setBackground(drawable);
        }

        /** 窗口和下拉菜单由系统持有背景，沿用页面面板的材质，不给弹层内每个列表项重复铺底。 */
        public DynamicGlassPanelStyle(
                Context context, float cornerRadiusDp, float topAlpha, float bottomAlpha) {
            float density = context.getResources().getDisplayMetrics().density;
            this.drawable =
                    new GlassDrawable(
                            cornerRadiusDp * density,
                            density,
                            topAlpha,
                            bottomAlpha);
        }

        public Drawable background() {
            return drawable;
        }

        /** 同步封面主色与强调色，原地更新玻璃底色与顶部环境反光而不重建 Drawable。 */
        public void updateColors(int primaryRgb, int accentStart) {
            drawable.updateColors(primaryRgb, accentStart);
        }
    }

    /** 复用画笔与缓存渐变的三层磨砂玻璃 Drawable，避免在绘制帧内重复分配对象。 */
    private static final class GlassDrawable extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glazePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint highlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final float radiusPx;
        private final float strokeWidthPx;
        private final float topAlpha;
        private final float bottomAlpha;

        private int primaryRgb = DynamicThemeColors.DEFAULT_AMBIENT_RGB;
        private int accentRgb = DynamicThemeColors.DEFAULT_AMBIENT_RGB;
        private int lastWidth = -1;
        private int lastHeight = -1;
        private boolean colorsDirty = true;

        GlassDrawable(float radiusPx, float density, float topAlpha, float bottomAlpha) {
            this.radiusPx = radiusPx;
            this.strokeWidthPx = Math.max(1f, density);
            this.topAlpha = topAlpha;
            this.bottomAlpha = bottomAlpha;
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(strokeWidthPx);
            strokePaint.setColor(0x30FFFFFF);
        }

        void updateColors(int primaryRgb, int accentRgb) {
            if (this.primaryRgb == primaryRgb && this.accentRgb == accentRgb) {
                return;
            }
            this.primaryRgb = primaryRgb;
            this.accentRgb = accentRgb;
            this.colorsDirty = true;
            invalidateSelf();
        }

        private void ensureShaders(Rect bounds) {
            int w = bounds.width();
            int h = bounds.height();
            if (w <= 0 || h <= 0) {
                return;
            }
            if (!colorsDirty && w == lastWidth && h == lastHeight) {
                return;
            }
            lastWidth = w;
            lastHeight = h;
            colorsDirty = false;

            int topColor = DynamicThemeColors.glassTint(primaryRgb, 0.21f, topAlpha);
            int bottomColor = DynamicThemeColors.glassTint(primaryRgb, 0.12f, bottomAlpha);
            fillPaint.setShader(
                    new LinearGradient(
                            0f,
                            bounds.top,
                            0f,
                            bounds.bottom,
                            topColor,
                            bottomColor,
                            Shader.TileMode.CLAMP));

            glazePaint.setShader(
                    new LinearGradient(
                            0f,
                            bounds.top,
                            0f,
                            bounds.top + h * 0.56f,
                            new int[] {0x24FFFFFF, 0x08FFFFFF, 0x00FFFFFF},
                            new float[] {0f, 0.45f, 1f},
                            Shader.TileMode.CLAMP));

            highlightPaint.setShader(
                    new RadialGradient(
                            bounds.exactCenterX(),
                            bounds.top,
                            Math.max(48f, w * 0.58f),
                            DynamicThemeColors.withAlpha(accentRgb, 0.18f),
                            0x00000000,
                            Shader.TileMode.CLAMP));
        }

        @Override
        public void getOutline(@NonNull Outline outline) {
            outline.setRoundRect(getBounds(), radiusPx);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect bounds = getBounds();
            if (bounds.isEmpty()) {
                return;
            }
            ensureShaders(bounds);
            float half = strokeWidthPx * 0.5f;
            rect.set(bounds.left + half, bounds.top + half, bounds.right - half, bounds.bottom - half);
            float innerRadius = Math.max(0f, radiusPx - half);
            canvas.drawRoundRect(rect, innerRadius, innerRadius, fillPaint);
            canvas.drawRoundRect(rect, innerRadius, innerRadius, glazePaint);
            canvas.drawRoundRect(rect, innerRadius, innerRadius, highlightPaint);
            canvas.drawRoundRect(rect, innerRadius, innerRadius, strokePaint);
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            glazePaint.setAlpha(alpha);
            highlightPaint.setAlpha(alpha);
            strokePaint.setAlpha(Math.round(alpha * 0.19f));
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            glazePaint.setColorFilter(colorFilter);
            highlightPaint.setColorFilter(colorFilter);
            strokePaint.setColorFilter(colorFilter);
        }

        @Override
        @SuppressWarnings("deprecation")
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** 为按钮安装轻量弹簧按压缩放手感（不消费点击事件）。 */
    @SuppressLint("ClickableViewAccessibility")
    public static void installSpringTouch(View view, float pressedScale) {
        if (view == null) {
            return;
        }
        view.setOnTouchListener(
                (v, event) -> {
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN ->
                                v.animate()
                                        .scaleX(pressedScale)
                                        .scaleY(pressedScale)
                                        .setDuration(95L)
                                        .setInterpolator(EASE_OUT)
                                        .start();
                        case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                                v.animate()
                                        .scaleX(1.0f)
                                        .scaleY(1.0f)
                                        .setDuration(130L)
                                        .setInterpolator(EASE_OUT)
                                        .start();
                        default -> {}
                    }
                    return false;
                });
    }

    /** 带径向柔光外环的 SeekBar 白色圆点滑块。 */
    private static final class GlowThumbDrawable extends Drawable {
        private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int sizePx;
        private final float restCoreRadiusPx;
        private final float pressedCoreRadiusPx;
        private final float haloRadiusPx;
        private int glowColor = DynamicThemeColors.DEFAULT_ACCENT_GLOW_RGB;
        private boolean pressed;

        GlowThumbDrawable(Context context) {
            float density = context.getResources().getDisplayMetrics().density;
            sizePx = Math.round(22f * density);
            restCoreRadiusPx = 5.5f * density;
            pressedCoreRadiusPx = 7.0f * density;
            haloRadiusPx = 11.0f * density;
            corePaint.setColor(Color.WHITE);
            rebuildShader();
        }

        void setGlowColor(int color) {
            if (glowColor == color) {
                return;
            }
            glowColor = color;
            rebuildShader();
            invalidateSelf();
        }

        private void rebuildShader() {
            float alpha = pressed ? 0.78f : 0.48f;
            haloPaint.setShader(
                    new RadialGradient(
                            0f,
                            0f,
                            haloRadiusPx,
                            DynamicThemeColors.withAlpha(glowColor, alpha),
                            0x00000000,
                            Shader.TileMode.CLAMP));
        }

        @Override
        public boolean isStateful() {
            return true;
        }

        @Override
        protected boolean onStateChange(@NonNull int[] state) {
            boolean nextPressed = false;
            for (int s : state) {
                if (s == android.R.attr.state_pressed) {
                    nextPressed = true;
                    break;
                }
            }
            if (nextPressed != pressed) {
                pressed = nextPressed;
                rebuildShader();
                invalidateSelf();
                return true;
            }
            return false;
        }

        @Override
        public int getIntrinsicWidth() {
            return sizePx;
        }

        @Override
        public int getIntrinsicHeight() {
            return sizePx;
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect bounds = getBounds();
            float cx = bounds.exactCenterX();
            float cy = bounds.exactCenterY();
            canvas.save();
            canvas.translate(cx, cy);
            canvas.drawCircle(0f, 0f, haloRadiusPx, haloPaint);
            canvas.drawCircle(0f, 0f, pressed ? pressedCoreRadiusPx : restCoreRadiusPx, corePaint);
            canvas.restore();
        }

        @Override
        public void setAlpha(int alpha) {
            corePaint.setAlpha(alpha);
            haloPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            corePaint.setColorFilter(colorFilter);
            haloPaint.setColorFilter(colorFilter);
        }

        @Override
        @SuppressWarnings("deprecation")
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /** 播放键外发光软边径向光晕 Drawable。 */
    private static final class RadialGlowDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int glowColor = DynamicThemeColors.DEFAULT_ACCENT_GLOW_RGB;
        private int lastRadius = -1;

        void setGlowColor(int color) {
            if (glowColor == color) {
                return;
            }
            glowColor = color;
            lastRadius = -1;
            invalidateSelf();
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            int r = Math.min(b.width(), b.height()) / 2;
            if (r <= 0) {
                return;
            }
            if (r != lastRadius) {
                lastRadius = r;
                paint.setShader(
                        new RadialGradient(
                                0f,
                                0f,
                                r,
                                DynamicThemeColors.withAlpha(glowColor, 0.56f),
                                0x00000000,
                                Shader.TileMode.CLAMP));
            }
            canvas.save();
            canvas.translate(b.exactCenterX(), b.exactCenterY());
            canvas.drawCircle(0f, 0f, r, paint);
            canvas.restore();
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(@Nullable ColorFilter colorFilter) {
            paint.setColorFilter(colorFilter);
        }

        @Override
        @SuppressWarnings("deprecation")
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
