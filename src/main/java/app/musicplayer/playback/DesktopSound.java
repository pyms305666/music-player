package app.musicplayer.playback;

import app.musicplayer.util.EqualizerPresets;

import javafx.animation.AnimationTimer;
import javafx.animation.PauseTransition;
import javafx.scene.media.EqualizerBand;
import javafx.scene.media.MediaPlayer;
import javafx.util.Duration;

import java.util.prefs.Preferences;

/**
 * 只在 JavaFX 线程管理音效。主音量来自滑块，曲目增益和淡化只作用在播放器输出，
 * 不回写滑块。交叉淡化期间只保留上一首的尾音，直到实际播完才归还兼容文件。
 */
public final class DesktopSound {
    public enum TransitionMode {
        OFF("关闭"), FADE("淡入淡出"), CROSS("交叉淡化");
        private final String label;
        TransitionMode(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    private final Preferences prefs;
    private int preset;
    private final int[] custom = new int[EqualizerPresets.FREQUENCIES.length];
    private boolean leveling;
    private TransitionMode mode;
    private int seconds;
    private double volume = 0.75;
    private double gain = 1;
    private double averagePower;
    private MediaPlayer player;
    private MediaPlayer tail;
    private PlaybackFileResolver.Resolution tailLease;
    private double tailGain;
    private double overlapSeconds;
    private boolean stopAtEnd;
    private final PauseTransition sleep = new PauseTransition();
    private long deadline;

    public DesktopSound(Preferences prefs) {
        this.prefs = prefs;
        preset = prefs.getInt("eq.preset", 0);
        for (int i = 0; i < custom.length; i++) custom[i] = prefs.getInt("eq.band." + i, 0);
        leveling = prefs.getBoolean("audio.level", false);
        mode = TransitionMode.values()[prefs.getInt("audio.transition", 0)];
        seconds = prefs.getInt("audio.fadeSeconds", 3);
    }

    public int preset() { return preset; }
    public int[] gains() {
        return (preset == EqualizerPresets.NAMES.length - 1 ? custom : EqualizerPresets.GAINS[preset]).clone();
    }
    public boolean leveling() { return leveling; }
    public TransitionMode mode() { return mode; }
    public int seconds() { return seconds; }
    public boolean stopAtEnd() { return stopAtEnd; }
    public boolean hasTail() { return tail != null; }

    /** 预设和手动频段独立存储，切换到其他预设后仍可找回自定义值。 */
    public void equalize(int index, int[] values) {
        preset = index;
        prefs.putInt("eq.preset", preset);
        if (values != null) {
            for (int i = 0; i < custom.length; i++) {
                custom[i] = values[i];
                prefs.putInt("eq.band." + i, custom[i]);
            }
        }
        if (player != null) applyBands();
    }

    private void applyBands() {
        var eq = player.getAudioEqualizer();
        if (preset == 0) {
            eq.setEnabled(false);
            return;
        }
        int[] values = gains();
        // JavaFX 默认频段与手机版不同。使用共同的五个中心频率，保证两端使用同一组参数。
        if (eq.getBands().size() != values.length) {
            eq.getBands().clear();
            for (int hz : EqualizerPresets.FREQUENCIES) {
                eq.getBands().add(new EqualizerBand(hz, hz, 0));
            }
        }
        for (int i = 0; i < values.length; i++) eq.getBands().get(i).setGain(values[i]);
        eq.setEnabled(true);
    }

    public void configure(boolean level, TransitionMode transition, int duration) {
        leveling = level;
        mode = transition;
        seconds = duration;
        prefs.putBoolean("audio.level", level);
        prefs.putInt("audio.transition", mode.ordinal());
        prefs.putInt("audio.fadeSeconds", duration);
        if (!level) gain = 1;
        if (mode != TransitionMode.CROSS) finishTail();
        if (player != null && player.getStatus() == MediaPlayer.Status.PLAYING) playing(true);
        refreshVolume();
    }

    public void attach(MediaPlayer next, double master) {
        player = next;
        volume = master;
        gain = 1;
        averagePower = 0;
        applyBands();
        refreshVolume();
    }

    public void volume(double value) {
        volume = value;
        refreshVolume();
    }

    /**
     * 用约数秒的能量均值抑制曲间响度突变。只衰减较响的段落，不把静音或底噪抬高。
     * 频谱回调每 33ms 触发，这里不申请数组，也不对音频文件做二次扫描。
     */
    public void measure(float[] db) {
        if (!leveling || player == null) return;
        double power = 0;
        for (float value : db) power += Math.pow(10, value / 10.0);
        if (power < 0.0001) return;
        averagePower = averagePower == 0 ? power : averagePower + (power - averagePower) * 0.015;
        double target = Math.clamp(0.14 / Math.sqrt(averagePower), 0.32, 1.0);
        gain += (target - gain) * (target < gain ? 0.08 : 0.012);
        refreshVolume();
    }

    /** 短曲目的两个淡化区间最多各占时长的三分之一。 */
    static double envelope(double position, double duration, double fade) {
        if (fade <= 0) return 1;
        double window = duration > 0 ? Math.min(fade, duration / 3) : fade;
        double remaining = duration > 0 ? duration - position : window;
        return Math.clamp(Math.min(position, remaining) / window, 0, 1);
    }

    private void refreshVolume() {
        if (tail != null) {
            double remaining = tail.getTotalDuration().toSeconds() - tail.getCurrentTime().toSeconds();
            tail.setVolume(volume * tailGain * Math.clamp(remaining / overlapSeconds, 0, 1));
        }
        if (player == null) return;
        double duration = player.getTotalDuration().toSeconds();
        double fade = mode == TransitionMode.OFF ? 0 : seconds;
        player.setVolume(volume * gain * envelope(player.getCurrentTime().toSeconds(), duration, fade));
    }

    /** 只有打开淡化时才使用额外的帧回调。暂停时不消耗帧，也不继续移动音量包络。 */
    private final AnimationTimer ramp = new AnimationTimer() {
        @Override public void handle(long now) {
            refreshVolume();
        }
    };

    public void playing(boolean active) {
        if (active && mode != TransitionMode.OFF) ramp.start();
        else ramp.stop();
        if (!active) finishTail();
    }

    public boolean shouldOverlap(Duration position) {
        if (mode != TransitionMode.CROSS || stopAtEnd || player == null || tail != null
                || player.getStatus() != MediaPlayer.Status.PLAYING) return false;
        double total = player.getTotalDuration().toSeconds();
        double left = total - position.toSeconds();
        return left > 0.15 && left <= Math.min(seconds, total / 3);
    }

    /** 切换曲目时移交旧播放器的所有权，避免被新曲的清理逻辑提前释放。 */
    public void overlap(PlaybackFileResolver.Resolution lease) {
        tail = player;
        player = null;
        tailGain = gain;
        tailLease = lease;
        overlapSeconds = Math.min(seconds, tail.getTotalDuration().toSeconds() / 3);
        tail.setAudioSpectrumListener(null);
        tail.setOnEndOfMedia(this::finishTail);
        tail.setOnError(this::finishTail);
    }

    public void finishTail() {
        if (tail == null) return;
        tail.setOnEndOfMedia(null);
        tail.setOnError(null);
        tail.dispose();
        tail = null;
        if (tailLease != null) tailLease.close();
        tailLease = null;
        if (player == null) ramp.stop();
    }

    public void detach() {
        player = null;
        ramp.stop();
        finishTail();
    }

    /** 分钟数为 0 表示取消，-1 表示当前曲目结束；定时只属于本次运行。 */
    public void setSleep(int minutes, Runnable onTimeout) {
        sleep.stop();
        stopAtEnd = minutes == -1;
        deadline = 0;
        if (minutes > 0) {
            deadline = System.nanoTime() + minutes * 60_000_000_000L;
            sleep.setDuration(Duration.minutes(minutes));
            sleep.setOnFinished(event -> {
                deadline = 0;
                onTimeout.run();
            });
            sleep.playFromStart();
        }
    }

    public String sleepStatus() {
        if (stopAtEnd) return "本曲结束后停止";
        if (deadline == 0) return "未设置";
        return "剩余约 " + Math.ceilDiv(Math.max(0, deadline - System.nanoTime()), 60_000_000_000L) + " 分钟";
    }
}
