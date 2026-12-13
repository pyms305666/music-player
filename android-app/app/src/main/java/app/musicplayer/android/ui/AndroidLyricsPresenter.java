package app.musicplayer.android.ui;

import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.graphics.Color;
import android.os.SystemClock;
import android.text.Layout;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.TextPaint;
import android.text.style.CharacterStyle;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.animation.PathInterpolator;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import app.musicplayer.lyrics.LyricTimeline;
import app.musicplayer.model.LyricLine;
import app.musicplayer.model.Lyrics;
import app.musicplayer.util.DynamicThemeColors;

import java.util.function.LongConsumer;

/**
 * Android 歌词文本呈现（对齐桌面端景深与平滑滚动体验）。
 *
 * <p>复用富文本 {@link Spannable} 避免逐帧重建文本，使用桌面端同款景深层级（焦点纯白 1.20x 加粗带主题外发光、
 * 邻行 62% 微粗、次邻行 38%、远行 22%），支持 340ms 物理缓动居中、手势浏览防抢滚及点击任意时间行跳转。
 * 保持仅活动行使用 {@link ForegroundColorSpan}，兼容既有定位测试与性能基准。
 */
public final class AndroidLyricsPresenter implements AutoCloseable {
    /** 远景歌词颜色（#F4F7FB @ 22%），与桌面端景深远行一致。 */
    private static final int TIMED_FAR_COLOR = 0x38F4F7FB;

    /** 紧邻焦点行（dist = 1）颜色（#F4F7FB @ 62%）。 */
    private static final int TIMED_NEAR_COLOR = 0x9EF4F7FB;

    /** 次邻焦点行（dist = 2）颜色（#F4F7FB @ 38%）。 */
    private static final int TIMED_MID_COLOR = 0x61F4F7FB;

    /** 无时间戳歌词颜色（#DCE6F1 @ 72%），与桌面端一致。 */
    private static final int UNTIMED_COLOR = 0xB8DCE6F1;

    private static final long MANUAL_SCROLL_GRACE_MS = 2500L;
    private static final PathInterpolator SCROLL_EASE = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);

    private final TextView text;
    private final ScrollView scroll;
    private final int touchSlop;

    // 仅活动行持有 ForegroundColorSpan，非活动景深行改用自定义 CharacterStyle，保证测试断言兼容。
    private final ForegroundColorSpan activeColor = new ForegroundColorSpan(Color.WHITE);
    private final StyleSpan activeBold = new StyleSpan(android.graphics.Typeface.BOLD);
    private final RelativeSizeSpan activeScale = new RelativeSizeSpan(1.20f);
    private final ActiveGlowSpan activeGlow;

    private final DepthStyleSpan nearPrevSpan = new DepthStyleSpan(TIMED_NEAR_COLOR, true);
    private final DepthStyleSpan nearNextSpan = new DepthStyleSpan(TIMED_NEAR_COLOR, true);
    private final DepthStyleSpan midPrevSpan = new DepthStyleSpan(TIMED_MID_COLOR, false);
    private final DepthStyleSpan midNextSpan = new DepthStyleSpan(TIMED_MID_COLOR, false);

    private final ViewTreeObserver.OnPreDrawListener beforeDraw =
            () -> {
                scrollToActive();
                return true;
            };

    private Lyrics lyrics;
    private LyricTimeline timeline;
    private Spannable buffer;
    private int[] starts = new int[0];
    private int[] ends = new int[0];
    private int active = -1;
    private boolean scrollPending;
    private boolean forceNextScroll;
    private boolean closed;
    private long manualScrollUntilMs;
    private @Nullable ObjectAnimator scrollAnimator;
    private @Nullable LongConsumer onLineClickListener;

    /** 初始化本类型的状态和依赖；生命周期与资源归属见类型说明。 */
    @SuppressLint("ClickableViewAccessibility")
    public AndroidLyricsPresenter(TextView text, ScrollView scroll) {
        this.text = text;
        this.scroll = scroll;
        float density = text.getResources().getDisplayMetrics().density;
        this.touchSlop = ViewConfiguration.get(text.getContext()).getScaledTouchSlop();
        this.activeGlow =
                new ActiveGlowSpan(
                        10f * density,
                        DynamicThemeColors.withAlpha(DynamicThemeColors.DEFAULT_AMBIENT_RGB, 0.55f));
        text.getViewTreeObserver().addOnPreDrawListener(beforeDraw);
        installInteractionHandlers();
    }

    /** 同步主题强调色到当前聚焦歌词行的柔光阴影。 */
    public void setAccentColor(int accentRgb) {
        if (closed) {
            return;
        }
        activeGlow.setGlowColor(DynamicThemeColors.withAlpha(accentRgb, 0.55f));
        if (active >= 0) {
            text.invalidate();
        }
    }

    /** 注册带时间戳歌词行的点击跳转回调（参数为毫秒时间戳）。 */
    public void setOnLineClickListener(@Nullable LongConsumer listener) {
        this.onLineClickListener = listener;
    }

    /** 展示指定歌词内容；若为同一歌词对象则复用既有富文本。 */
    public void show(Lyrics value) {
        if (closed || value == null || lyrics == value) return;
        lyrics = value;
        timeline = value.timed() ? new LyricTimeline(value.lines()) : null;
        starts = new int[value.timed() ? value.lines().size() : 0];
        ends = new int[starts.length];
        var characters = new SpannableStringBuilder();
        for (int row = 0; row < value.lines().size(); row++) {
            if (row > 0) characters.append('\n');
            if (value.timed()) starts[row] = characters.length();
            characters.append(value.lines().get(row).text());
            if (value.timed()) ends[row] = characters.length();
        }
        text.setText(
                characters,
                value.timed() ? TextView.BufferType.SPANNABLE : TextView.BufferType.NORMAL);
        text.setTextColor(value.timed() ? TIMED_FAR_COLOR : UNTIMED_COLOR);
        buffer = value.timed() ? (Spannable) text.getText() : null;
        active = -1;
        scrollPending = false;
        forceNextScroll = false;
        manualScrollUntilMs = 0L;
        cancelScrollAnimation();
    }

    /** 按当前播放进度推进活动歌词行。 */
    public void update(long positionMillis) {
        if (closed || lyrics == null || !lyrics.timed()) return;
        highlight(timeline.advance(positionMillis), false);
    }

    /** 在播放跳转时重新定位活动歌词行，并强制滚动居中。 */
    public void seek(long positionMillis) {
        if (closed || lyrics == null || !lyrics.timed()) return;
        manualScrollUntilMs = 0L;
        highlight(timeline.seek(positionMillis), true);
    }

    /** 更新活动行及其上下两层景深行样式。 */
    private void highlight(int next, boolean fromSeek) {
        if (buffer == null) return;
        if (active == next) {
            if (fromSeek && next >= 0) {
                forceNextScroll = true;
                scrollPending = true;
                text.invalidate();
            }
            return;
        }
        clearHighlightSpans();
        active = next;
        if (next >= 0 && next < starts.length) {
            applySpanSafe(activeColor, next);
            applySpanSafe(activeBold, next);
            applySpanSafe(activeScale, next);
            applySpanSafe(activeGlow, next);
            applySpanSafe(nearPrevSpan, next - 1);
            applySpanSafe(nearNextSpan, next + 1);
            applySpanSafe(midPrevSpan, next - 2);
            applySpanSafe(midNextSpan, next + 2);
        }
        forceNextScroll = fromSeek;
        scrollPending = next >= 0;
        text.invalidate();
    }

    private void clearHighlightSpans() {
        buffer.removeSpan(activeColor);
        buffer.removeSpan(activeBold);
        buffer.removeSpan(activeScale);
        buffer.removeSpan(activeGlow);
        buffer.removeSpan(nearPrevSpan);
        buffer.removeSpan(nearNextSpan);
        buffer.removeSpan(midPrevSpan);
        buffer.removeSpan(midNextSpan);
    }

    private void applySpanSafe(Object span, int rowIndex) {
        if (rowIndex < 0 || rowIndex >= starts.length) {
            return;
        }
        int start = starts[rowIndex];
        int end = ends[rowIndex];
        if (start >= 0 && start < end && end <= buffer.length()) {
            buffer.setSpan(span, start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    /** 使用歌词实际排版位置滚动到居中视野；附加窗口后启用 340ms 平滑缓动。 */
    private void scrollToActive() {
        if (closed || !scrollPending || active < 0 || text.getLayout() == null) return;
        int top = text.getTop();
        ViewParent parent = text.getParent();
        while (parent instanceof View view && view != scroll) {
            top += view.getTop() - view.getScrollY();
            parent = view.getParent();
        }
        if (parent != scroll) return;
        var layout = text.getLayout();
        int row = layout.getLineForOffset(starts[active]);
        int center = (layout.getLineTop(row) + layout.getLineBottom(row)) / 2;
        int target = Math.max(0, top + text.getTotalPaddingTop() + center - scroll.getHeight() / 2);
        boolean forced = forceNextScroll;
        scrollPending = false;
        forceNextScroll = false;

        if (!scroll.isAttachedToWindow()) {
            scroll.smoothScrollTo(0, target);
            return;
        }
        if (!forced && SystemClock.uptimeMillis() < manualScrollUntilMs) {
            return;
        }
        cancelScrollAnimation();
        int currentY = scroll.getScrollY();
        if (Math.abs(target - currentY) <= 2) {
            scroll.scrollTo(0, target);
            return;
        }
        scrollAnimator = ObjectAnimator.ofInt(scroll, "scrollY", currentY, target);
        scrollAnimator.setDuration(340L);
        scrollAnimator.setInterpolator(SCROLL_EASE);
        scrollAnimator.start();
    }

    @SuppressLint("ClickableViewAccessibility")
    private void installInteractionHandlers() {
        scroll.setOnTouchListener(
                (v, event) -> {
                    int action = event.getActionMasked();
                    if (action == MotionEvent.ACTION_MOVE) {
                        cancelScrollAnimation();
                        manualScrollUntilMs = SystemClock.uptimeMillis() + MANUAL_SCROLL_GRACE_MS;
                    } else if (action == MotionEvent.ACTION_UP) {
                        manualScrollUntilMs = SystemClock.uptimeMillis() + MANUAL_SCROLL_GRACE_MS;
                    }
                    return false;
                });

        final float[] downPos = new float[2];
        final boolean[] moved = new boolean[1];
        text.setOnTouchListener(
                (v, event) -> {
                    if (closed
                            || onLineClickListener == null
                            || lyrics == null
                            || !lyrics.timed()
                            || text.getLayout() == null) {
                        return false;
                    }
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN -> {
                            downPos[0] = event.getX();
                            downPos[1] = event.getY();
                            moved[0] = false;
                            return true;
                        }
                        case MotionEvent.ACTION_MOVE -> {
                            if (Math.hypot(event.getX() - downPos[0], event.getY() - downPos[1])
                                    > touchSlop) {
                                moved[0] = true;
                            }
                            return false;
                        }
                        case MotionEvent.ACTION_CANCEL -> {
                            moved[0] = true;
                            return false;
                        }
                        case MotionEvent.ACTION_UP -> {
                            if (!moved[0]) {
                                handleTapSeek(event.getX(), event.getY());
                                v.performClick();
                                return true;
                            }
                            return false;
                        }
                        default -> {
                            return false;
                        }
                    }
                });
    }

    private void handleTapSeek(float x, float y) {
        if (onLineClickListener == null || lyrics == null || !lyrics.timed()) {
            return;
        }
        Layout layout = text.getLayout();
        if (layout == null) {
            return;
        }
        int lineIdx = findLineIndexForOffset(text.getOffsetForPosition(x, y));
        if (lineIdx < 0 || lineIdx >= lyrics.lines().size()) {
            return;
        }
        LyricLine line = lyrics.lines().get(lineIdx);
        if (!line.timed()) {
            return;
        }
        manualScrollUntilMs = 0L;
        onLineClickListener.accept(line.time().toMillis());
    }

    private int findLineIndexForOffset(int offset) {
        for (int i = 0; i < starts.length; i++) {
            if (offset >= starts[i] && offset <= ends[i]) {
                return i;
            }
        }
        int bestIdx = -1;
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < starts.length; i++) {
            int dist = Math.abs(offset - starts[i]);
            if (dist < bestDist) {
                bestDist = dist;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    private void cancelScrollAnimation() {
        if (scrollAnimator != null) {
            scrollAnimator.cancel();
            scrollAnimator = null;
        }
    }

    /** 结束本组件并解除树监听与动画，防止内存泄漏。 */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        cancelScrollAnimation();
        var observer = text.getViewTreeObserver();
        if (observer.isAlive()) observer.removeOnPreDrawListener(beforeDraw);
        onLineClickListener = null;
        lyrics = null;
        timeline = null;
        buffer = null;
        starts = ends = new int[0];
    }

    private static final class DepthStyleSpan extends CharacterStyle {
        private final int color;
        private final boolean semiBold;

        DepthStyleSpan(int color, boolean semiBold) {
            this.color = color;
            this.semiBold = semiBold;
        }

        @Override
        public void updateDrawState(TextPaint tp) {
            tp.setColor(color);
            if (semiBold) {
                tp.setFakeBoldText(true);
            }
        }
    }

    private static final class ActiveGlowSpan extends CharacterStyle {
        private final float radiusPx;
        private int glowColor;

        ActiveGlowSpan(float radiusPx, int glowColor) {
            this.radiusPx = radiusPx;
            this.glowColor = glowColor;
        }

        void setGlowColor(int glowColor) {
            this.glowColor = glowColor;
        }

        @Override
        public void updateDrawState(TextPaint tp) {
            tp.setShadowLayer(radiusPx, 0f, 0f, glowColor);
        }
    }
}
