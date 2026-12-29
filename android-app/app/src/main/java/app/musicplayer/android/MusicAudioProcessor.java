package app.musicplayer.android;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;

import app.musicplayer.util.EqualizerPresets;

import java.nio.ByteBuffer;

/**
 * 只处理本播放器解码的 16 位 PCM，不修改系统音量，也不依赖设备厂商提供的音效模块。
 * 播放线程在每个缓冲区开头一次性接收界面设置，逐帧循环不分配对象。
 */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)
final class MusicAudioProcessor extends BaseAudioProcessor {
    private volatile PlaybackTools.Settings settings;
    private PlaybackTools.Settings active;
    private Peak[] peaks;
    private int frames;
    private double energy;
    private double meanSquare;
    private double gain = 1;
    private double target = 1;
    private double response;

    MusicAudioProcessor(PlaybackTools.Settings initial) {
        settings = initial;
    }

    void configureEffects(PlaybackTools.Settings value) {
        settings = value;
    }

    @Override
    protected AudioFormat onConfigure(AudioFormat input) {
        return input.encoding == C.ENCODING_PCM_16BIT ? input : AudioFormat.NOT_SET;
    }

    @Override
    protected void onFlush() {
        // 切歌、跳转或更换采样率时清除上一段的滤波记忆与音量统计。
        active = null;
        frames = 0;
        energy = meanSquare = 0;
        gain = target = 1;
    }

    @Override
    public void queueInput(ByteBuffer input) {
        // Media3 会传入共享的 EMPTY_BUFFER 排空管线。零长度调用 replaceOutputBuffer
        // 可能返回同一实例，ByteBuffer.put 不接受把自己复制到自己。
        if (!input.hasRemaining()) return;
        ByteBuffer output = replaceOutputBuffer(input.remaining());
        var current = settings;
        int rate = inputAudioFormat.sampleRate;
        int channels = inputAudioFormat.channelCount;
        if (current != active) {
            active = current;
            int[] gains = active.gains();
            peaks = new Peak[gains.length];
            for (int i = 0; i < gains.length; i++) {
                int frequency = EqualizerPresets.FREQUENCIES[i];
                // 低采样率音源跳过超过奈奎斯特频率的档位，保持其余频段可用。
                if (gains[i] != 0 && frequency * 2 < rate) {
                    peaks[i] = new Peak(frequency, gains[i], rate, channels);
                }
            }
            response = 1 - Math.exp(-1.0 / (rate * 0.35));
            if (!active.normalize()) {
                frames = 0;
                energy = meanSquare = 0;
                gain = target = 1;
            }
        }
        if (active.preset() == 0 && !active.normalize()) {
            output.put(input).flip();
            return;
        }
        while (input.hasRemaining()) {
            gain += (target - gain) * response;
            for (int channel = 0; channel < channels; channel++) {
                double sample = input.getShort() / 32768.0;
                for (Peak peak : peaks) {
                    if (peak != null) sample = peak.process(sample, channel);
                }
                if (active.normalize()) energy += sample * sample;
                double value = sample * gain;
                // 峰值超过 90% 时平滑压限，避免提升低频或均衡安静曲目后在 16 位转换时溢出。
                if (Math.abs(value) > 0.9) {
                    double excess = Math.abs(value) - 0.9;
                    value = Math.copySign(0.9 + excess / (1 + excess * 10), value);
                }
                output.putShort((short) Math.round(value * 32767));
            }
            if (active.normalize() && ++frames >= rate / 4) {
                // 250 ms 测量窗，忽略低于 -50 dB 的停顿。约 5 秒平滑，减少段落之间的抽吸感。
                double rmsSquared = energy / (frames * channels);
                if (rmsSquared > 0.00001) {
                    meanSquare = meanSquare == 0 ? rmsSquared : 0.95 * meanSquare + 0.05 * rmsSquared;
                    target = Math.max(0.25, Math.min(2, 0.126 / Math.sqrt(meanSquare)));
                }
                energy = 0;
                frames = 0;
            }
        }
        output.flip();
    }

    /** 二阶峰值均衡器，Q 约 0.8。各声道独立保存延迟项，避免左右声道串音。 */
    private static final class Peak {
        final double b0, b1, b2, a2;
        final double[] first, second;

        Peak(int frequency, int db, int sampleRate, int channels) {
            double omega = 2 * Math.PI * frequency / sampleRate;
            double alpha = Math.sin(omega) / 1.6;
            double a = Math.pow(10, db / 40.0);
            double a0 = 1 + alpha / a;
            b0 = (1 + alpha * a) / a0;
            b1 = -2 * Math.cos(omega) / a0;
            b2 = (1 - alpha * a) / a0;
            a2 = (1 - alpha / a) / a0;
            first = new double[channels];
            second = new double[channels];
        }

        double process(double sample, int channel) {
            double value = sample * b0 + first[channel];
            first[channel] = b1 * (sample - value) + second[channel];
            second[channel] = b2 * sample - a2 * value;
            return value;
        }
    }
}
