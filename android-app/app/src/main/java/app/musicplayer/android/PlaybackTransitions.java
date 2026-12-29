package app.musicplayer.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.ShuffleOrder;

import java.util.ArrayList;
import java.util.function.Consumer;

/**
 * 后台播放服务拥有定时与过渡。普通播放不启动轮询；淡化只在首尾高频更新。
 * 交叉淡化预先准备下一首，移交控制权后让前一首继续淡出，不跳过下一首已经播放的片段。
 */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)
final class PlaybackTransitions implements Player.Listener,
        SharedPreferences.OnSharedPreferenceChangeListener, AutoCloseable {
    private final Context context;
    private final Consumer<ExoPlayer> publish;
    private final Player.Listener notification;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::updateFade;
    private final Runnable timer = this::pauseForSleep;
    private final Runnable apply = this::applySettings;
    private PlaybackTools.Settings settings;
    private PlaybackDeck current, prepared, outgoing;
    private long overlapMillis;
    private long deadline;

    PlaybackTransitions(Context context, Player.Listener notification, Consumer<ExoPlayer> publish) {
        this.context = context;
        this.notification = notification;
        this.publish = publish;
        prefs = PlaybackTools.preferences(context);
        // 仅音效需要跨进程保留。定时以本次服务生命周期为准，重开播放器不继承已过期的任务。
        prefs.edit().remove(PlaybackTools.TIMER).apply();
        prefs.registerOnSharedPreferenceChangeListener(this);
        settings = PlaybackTools.Settings.read(prefs);
        current = new PlaybackDeck(context, settings, true);
        current.player.setRepeatMode(Player.REPEAT_MODE_ALL);
        current.player.setVolume(0.7f);
        current.player.addListener(notification);
        current.player.addListener(this);
    }

    ExoPlayer player() {
        return current.player;
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        if (PlaybackTools.TIMER.equals(key)) {
            main.removeCallbacks(timer);
            deadline = prefs.getLong(key, 0);
            boolean atEnd = deadline == PlaybackTools.END_OF_TRACK;
            current.player.setPauseAtEndOfMediaItems(atEnd);
            if (atEnd) discardPrepared();
            if (deadline > 0) main.postDelayed(timer, Math.max(0, deadline - SystemClock.elapsedRealtime()));
        } else {
            // SharedPreferences 每个键分别通知，合并为一次曲线更新。
            main.removeCallbacks(apply);
            main.post(apply);
        }
    }

    private void applySettings() {
        settings = PlaybackTools.Settings.read(prefs);
        current.processor.configureEffects(settings);
        clearOverlap();
        restartFade();
    }

    private void pauseForSleep() {
        prefs.edit().remove(PlaybackTools.TIMER).apply();
        current.player.pause();
    }

    @Override
    public void onPlayWhenReadyChanged(boolean ready, int reason) {
        if (!ready && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM
                && deadline == PlaybackTools.END_OF_TRACK) {
            prefs.edit().remove(PlaybackTools.TIMER).apply();
        }
    }

    @Override
    public void onTimelineChanged(Timeline timeline, int reason) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
            clearOverlap();
            restartFade();
            if (timeline.isEmpty() && deadline != 0) prefs.edit().remove(PlaybackTools.TIMER).apply();
        }
    }

    @Override
    public void onMediaItemTransition(MediaItem item, int reason) {
        clearOverlap();
        if (deadline == PlaybackTools.END_OF_TRACK
                && (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
                    || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)) {
            // 部分封装只报告自然切换，通过该回调补齐本曲结束语义。
            pauseForSleep();
        }
        restartFade();
    }

    @Override
    public void onPlaybackStateChanged(int state) {
        if (state == Player.STATE_ENDED && deadline == PlaybackTools.END_OF_TRACK) pauseForSleep();
    }

    @Override
    public void onIsPlayingChanged(boolean playing) {
        if (!playing) clearOverlap();
        if (playing && deadline > 0 && deadline <= SystemClock.elapsedRealtime()) {
            pauseForSleep();
            return;
        }
        restartFade();
    }

    @Override
    public void onPositionDiscontinuity(Player.PositionInfo oldPosition,
            Player.PositionInfo newPosition, int reason) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK) {
            clearOverlap();
            restartFade();
        }
    }

    @Override
    public void onRepeatModeChanged(int mode) {
        discardPrepared();
    }

    @Override
    public void onShuffleModeEnabledChanged(boolean enabled) {
        discardPrepared();
    }

    @Override
    public void onVolumeChanged(float volume) {
        if (outgoing != null) outgoing.player.setVolume(volume);
    }

    private void restartFade() {
        main.removeCallbacks(tick);
        if (settings.fade() == 0 || !current.player.isPlaying()) {
            current.setGain(1);
        } else {
            updateFade();
        }
    }

    private void updateFade() {
        var player = current.player;
        long position = player.getCurrentPosition();
        if (outgoing != null) {
            // 两条等功率曲线在重叠期间保持感知音量平稳。进度跟随播放时钟，暂停不继续跑。
            double phase = Math.min(1, (double) position / overlapMillis) * Math.PI / 2;
            current.setGain((float) Math.sin(phase));
            outgoing.setGain((float) Math.cos(phase));
            if (position >= overlapMillis || outgoing.player.getPlaybackState() == Player.STATE_ENDED) {
                clearOverlap();
                current.setGain(1);
            }
            main.postDelayed(tick, 24);
            return;
        }

        long duration = player.getDuration();
        long window = settings.seconds() * 1000L;
        if (duration > 0) window = Math.min(window, duration / 3);
        long remaining = duration > 0 ? Math.max(0, duration - position) : Long.MAX_VALUE;
        if (window > 0 && remaining <= window + 1800
                && settings.fade() == PlaybackTools.CROSSFADE
                && deadline != PlaybackTools.END_OF_TRACK
                && player.getRepeatMode() != Player.REPEAT_MODE_ONE) {
            int next = player.getNextMediaItemIndex();
            if (next != C.INDEX_UNSET && next != player.getCurrentMediaItemIndex()) {
                if (prepared == null && remaining > window) prepareNext(next);
                if (remaining <= window && remaining > 100 && prepared != null
                        && prepared.player.getPlaybackState() == Player.STATE_READY
                        && prepared.player.getDuration() >= window * 2) {
                    beginOverlap(remaining);
                    return;
                }
            }
        }

        // 关闭交叉淡化、下一首未就绪、短曲与单曲循环均只用一个播放器。
        long edge = Math.min(position, remaining);
        current.setGain(window == 0 ? 1 : (float) Math.min(1.0, (double) edge / window));
        main.postDelayed(tick, edge <= window ? 24 : Math.min(500, edge - window));
    }

    private void prepareNext(int index) {
        var player = current.player;
        var next = new PlaybackDeck(context, settings, false);
        prepared = next;
        int count = player.getMediaItemCount();
        var items = new ArrayList<MediaItem>(count);
        for (int i = 0; i < count; i++) items.add(player.getMediaItemAt(i));
        next.player.setMediaItems(items, index, 0);
        next.player.setRepeatMode(player.getRepeatMode());
        if (player.getShuffleModeEnabled()) {
            // 沿用已有随机排列，保留重复条目的独立位置和上一首语义。
            Timeline timeline = player.getCurrentTimeline();
            int[] order = new int[count];
            int item = timeline.getFirstWindowIndex(true);
            for (int i = 0; i < count; i++) {
                order[i] = item;
                item = timeline.getNextWindowIndex(item, Player.REPEAT_MODE_OFF, true);
            }
            next.player.setShuffleOrder(new ShuffleOrder.DefaultShuffleOrder(order, System.nanoTime()));
            next.player.setShuffleModeEnabled(true);
        }
        next.player.prepare();
    }

    private void beginOverlap(long remaining) {
        overlapMillis = remaining;
        outgoing = current;
        current = prepared;
        prepared = null;
        outgoing.player.removeListener(this);
        outgoing.player.removeListener(notification);
        outgoing.player.setPauseAtEndOfMediaItems(true);
        outgoing.setForeground(false);
        current.setForeground(true);
        current.player.setVolume(outgoing.player.getVolume());
        current.player.setPlaybackParameters(outgoing.player.getPlaybackParameters());
        current.player.play();
        current.player.addListener(this);
        current.player.addListener(notification);
        // 后续耳机键、通知和页面上的切歌/音量立即作用于新曲。旧曲只保留淡出所需的短暂生命周期。
        publish.accept(current.player);
        if (current.player.isPlaying()) main.postDelayed(tick, 24);
        else {
            clearOverlap();
            current.setGain(1);
        }
    }

    private void discardPrepared() {
        if (prepared == null) return;
        prepared.player.release();
        prepared = null;
    }

    private void clearOverlap() {
        discardPrepared();
        if (outgoing == null) return;
        outgoing.player.release();
        outgoing = null;
    }

    @Override
    public void close() {
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        main.removeCallbacksAndMessages(null);
        current.player.removeListener(this);
        current.player.removeListener(notification);
        clearOverlap();
        current.player.release();
    }
}
