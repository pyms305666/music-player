package app.musicplayer.android;

import android.content.Context;
import android.os.Handler;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;
import androidx.media3.exoplayer.audio.ForwardingAudioSink;
import androidx.media3.exoplayer.audio.TeeAudioProcessor;

import java.nio.ByteBuffer;

/**
 * 一个解码实例及其输出通道。只有在启用交叉淡化且即将切歌时才创建第二个实例。
 * 包络在音频输出端处理，系统音频焦点、用户调音和静音按钮仍由 Media3 管理。
 */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)
final class PlaybackDeck extends DefaultRenderersFactory implements TeeAudioProcessor.AudioBufferSink {
    static final AudioAttributes MUSIC = new AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build();

    final ExoPlayer player;
    final MusicAudioProcessor processor;
    private final Handler playback;
    private Output output;
    private float gain = 1;
    private int sampleRate, channelCount, encoding;
    private volatile boolean foreground;
    private boolean announced;

    PlaybackDeck(Context context, PlaybackTools.Settings settings, boolean foreground) {
        super(context);
        this.foreground = foreground;
        processor = new MusicAudioProcessor(settings);
        player = new ExoPlayer.Builder(context, this)
                .setAudioAttributes(MUSIC, foreground)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_LOCAL)
                .build();
        playback = new Handler(player.getPlaybackLooper());
        if (!foreground) setGain(0);
    }

    @Override
    protected AudioSink buildAudioSink(Context context, boolean enableFloatOutput,
            boolean enableAudioTrackPlaybackParams) {
        // Media3 在自定义处理器之前统一转为 16 位 PCM；浮点直通会绕过 EQ 和频谱。
        var sink = new DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(false)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessors(new androidx.media3.common.audio.AudioProcessor[]{
                        processor, new TeeAudioProcessor(this)})
                .build();
        output = new Output(sink);
        return output;
    }

    void setForeground(boolean value) {
        foreground = value;
        player.setAudioAttributes(MUSIC, value);
    }

    /** 音频输出的所有调用都在播放线程排队，避免用音量滑条值模拟渐变。 */
    void setGain(float value) {
        if (value == gain) return;
        gain = value;
        playback.post(() -> output.envelope(value));
    }

    @Override
    public void flush(int rate, int channels, int format) {
        sampleRate = rate;
        channelCount = channels;
        encoding = format;
        announced = false;
    }

    @Override
    public void handleBuffer(ByteBuffer buffer) {
        // 后台预加载不得改变正在显示的频谱采样率和声道数。
        if (!foreground) return;
        var bus = AudioSpectrumBus.audioSink();
        if (!announced) {
            bus.flush(sampleRate, channelCount, encoding);
            announced = true;
        }
        bus.handleBuffer(buffer);
    }

    private static final class Output extends ForwardingAudioSink {
        private float volume = 1;
        private float fade = 1;

        Output(AudioSink sink) {
            super(sink);
        }

        @Override
        public void setVolume(float value) {
            volume = value;
            super.setVolume(volume * fade);
        }

        void envelope(float value) {
            fade = value;
            super.setVolume(volume * fade);
        }
    }
}
