package app.musicplayer.android;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.util.UnstableApi;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** 直接送入双声道正弦波，无需扬声器、网络或真实曲库。 */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)
public class MusicAudioProcessorTest {
    @Test
    public void emptyDrainBypassAndCustomGainKeepFrameOrder() throws Exception {
        double plain = measure(0, 0.2, false);
        double boosted = measure(6, 0.2, false);
        assertEquals(Math.pow(10, 6 / 20.0), boosted / plain, 0.02);
    }

    @Test
    public void levelingConvergesAndLimitsQuietBoost() throws Exception {
        assertEquals(measure(0, 0.7, true), measure(0, 0.2, true), 0.002);
        // 左声道峰值 0.12，静音右声道。音量均衡最多放大两倍。
        assertEquals(0.12 * 2 / Math.sqrt(2), measure(0, 0.12, true), 0.001);
    }

    private double measure(int gain, double amplitude, boolean normalize) throws Exception {
        var settings = new PlaybackTools.Settings(
                gain == 0 ? 0 : 5, new int[]{0, 0, gain, 0, 0}, normalize, 0, 3);
        var processor = new MusicAudioProcessor(settings);
        processor.configure(new AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT));
        processor.flush();
        // 首个输入也可能是 Media3 的共享空缓冲区，不能执行同一 ByteBuffer 的自复制。
        processor.queueInput(AudioProcessor.EMPTY_BUFFER);
        assertFalse(processor.getOutput().hasRemaining());
        ByteBuffer input = ByteBuffer.allocateDirect(480 * 4).order(ByteOrder.nativeOrder());
        double power = 0;
        for (int block = 0; block < 350; block++) {
            input.clear();
            for (int i = 0; i < 480; i++) {
                double angle = 2 * Math.PI * 910 * (i + 480 * block) / 48000;
                input.putShort((short) Math.round(32767 * amplitude * Math.sin(angle)));
                input.putShort((short) 0);
            }
            input.flip();
            processor.queueInput(input);
            var output = processor.getOutput();
            assertEquals(480 * 4, output.remaining());
            for (int i = 0; i < 480; i++) {
                short sample = output.getShort();
                assertEquals(0, output.getShort());
                if (gain == 0 && !normalize) assertEquals(input.getShort(i * 4), sample);
                // 等待包络稳定后，取最后一秒计算 RMS。
                if (block >= 250) power += Math.pow(sample / 32768.0, 2);
            }
        }
        return Math.sqrt(power / 48000);
    }
}
