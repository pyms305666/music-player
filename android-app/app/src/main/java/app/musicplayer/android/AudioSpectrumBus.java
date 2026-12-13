package app.musicplayer.android;

import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.audio.TeeAudioProcessor;

import app.musicplayer.util.AudioSpectrumAnalyzer;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 免权限音频频谱总线：通过 ExoPlayer {@link TeeAudioProcessor} 旁路读取实时解码 PCM，
 * 仅在界面存在活跃消费方时做 256 点 FFT 抽样并发布 32 段分贝快照。
 */
public final class AudioSpectrumBus {
    private static final long MIN_INTERVAL_NANOS = 30_000_000L;
    private static final AudioSpectrumBus INSTANCE = new AudioSpectrumBus();

    /** 包含 32 段分贝值与采集时间戳的不可变频谱快照。 */
    public record Snapshot(float[] magnitudes, long timestampNanos) {}

    private final AtomicInteger activeConsumers = new AtomicInteger();
    private final Sink sink = new Sink();
    private volatile @Nullable Snapshot snapshot;

    private AudioSpectrumBus() {}

    /** 返回供 {@link PlaybackService} 注册的全局音频旁路接收器。 */
    @UnstableApi
    public static TeeAudioProcessor.AudioBufferSink audioSink() {
        return INSTANCE.sink;
    }

    /** 界面进入前台时登记频谱消费者，允许开始抽样分析。 */
    public static void acquireConsumer() {
        INSTANCE.activeConsumers.incrementAndGet();
    }

    /** 界面退入后台时注销频谱消费者；无消费者时自动停做 FFT 零开销。 */
    public static void releaseConsumer() {
        INSTANCE.activeConsumers.updateAndGet(current -> Math.max(0, current - 1));
    }

    /** 清空残留频谱快照（切歌、刷新或停止时调用）。 */
    public static void clear() {
        INSTANCE.snapshot = null;
    }

    /** 读取未过期的最新频谱快照；超过 {@code maxAgeNanos} 或无数据时返回 null。 */
    @Nullable
    public static Snapshot latestSnapshot(long maxAgeNanos) {
        Snapshot current = INSTANCE.snapshot;
        if (current == null) {
            return null;
        }
        long age = System.nanoTime() - current.timestampNanos();
        if (age < 0 || age > maxAgeNanos) {
            return null;
        }
        return current;
    }

    @OptIn(markerClass = UnstableApi.class)
    private final class Sink implements TeeAudioProcessor.AudioBufferSink {
        private final float[] monoScratch = new float[AudioSpectrumAnalyzer.FFT_SIZE];
        private final float[] magScratch = new float[AudioSpectrumAnalyzer.BAND_COUNT];
        private volatile int channelCount = 2;
        private volatile int encoding = C.ENCODING_PCM_16BIT;
        private volatile long lastAnalyzeNanos;

        @Override
        public void flush(int sampleRateHz, int channelCount, int encoding) {
            this.channelCount = Math.max(1, channelCount);
            this.encoding = encoding;
            AudioSpectrumBus.this.snapshot = null;
        }

        @Override
        public void handleBuffer(ByteBuffer buffer) {
            if (activeConsumers.get() <= 0 || buffer == null || !buffer.hasRemaining()) {
                return;
            }
            long now = System.nanoTime();
            if (now - lastAnalyzeNanos < MIN_INTERVAL_NANOS) {
                return;
            }

            int channels = Math.max(1, channelCount);
            int pcmEncoding = encoding;
            int bytesPerSample;
            if (pcmEncoding == C.ENCODING_PCM_16BIT) {
                bytesPerSample = 2;
            } else if (pcmEncoding == C.ENCODING_PCM_FLOAT) {
                bytesPerSample = 4;
            } else {
                return;
            }

            int frameBytes = bytesPerSample * channels;
            ByteBuffer dup = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN);
            int availableFrames = dup.remaining() / frameBytes;
            if (availableFrames <= 0) {
                return;
            }
            lastAnalyzeNanos = now;

            int framesToRead = Math.min(AudioSpectrumAnalyzer.FFT_SIZE, availableFrames);
            for (int f = 0; f < framesToRead; f++) {
                float sum = 0f;
                for (int c = 0; c < channels; c++) {
                    float sample =
                            pcmEncoding == C.ENCODING_PCM_16BIT
                                    ? dup.getShort() / 32768f
                                    : dup.getFloat();
                    sum += sample;
                }
                monoScratch[f] = sum / channels;
            }
            for (int f = framesToRead; f < AudioSpectrumAnalyzer.FFT_SIZE; f++) {
                monoScratch[f] = 0f;
            }

            AudioSpectrumAnalyzer.analyzeMonoSamples(monoScratch, magScratch);
            snapshot = new Snapshot(magScratch.clone(), now);
        }
    }
}
