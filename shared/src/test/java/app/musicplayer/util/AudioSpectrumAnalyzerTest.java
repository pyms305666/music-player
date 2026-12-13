package app.musicplayer.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** AudioSpectrumAnalyzer 的单元测试，验证静音归底、单频激活、对称映射及平滑能量衰减。 */
class AudioSpectrumAnalyzerTest {

    @Test
    void silenceProducesThresholdAcrossAllBands() {
        float[] samples = new float[AudioSpectrumAnalyzer.FFT_SIZE];
        float[] bands = new float[AudioSpectrumAnalyzer.BAND_COUNT];
        AudioSpectrumAnalyzer.analyzeMonoSamples(samples, bands);
        for (float db : bands) {
            assertEquals(AudioSpectrumAnalyzer.THRESHOLD_DB, db, 1e-4f);
        }
    }

    @Test
    void sineWaveRaisesTargetFrequencyBands() {
        float[] samples = new float[AudioSpectrumAnalyzer.FFT_SIZE];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = (float) Math.sin(2.0 * Math.PI * 10.0 * i / samples.length);
        }
        float[] bands = new float[AudioSpectrumAnalyzer.BAND_COUNT];
        AudioSpectrumAnalyzer.analyzeMonoSamples(samples, bands);
        float max = AudioSpectrumAnalyzer.THRESHOLD_DB;
        for (float db : bands) {
            if (db > max) max = db;
        }
        assertTrue(max > -20f, "Expected strong FFT peak > -20 dB, got " + max);
    }

    @Test
    void symmetricBarMappingAndSmoothEnergyDecayBehaveCleanly() {
        float[] bands = new float[AudioSpectrumAnalyzer.BAND_COUNT];
        for (int i = 0; i < bands.length; i++) {
            bands[i] = -15f;
        }
        double[] bars = new double[AudioSpectrumAnalyzer.BAR_COUNT];
        AudioSpectrumAnalyzer.mapBandsToBars(bands, AudioSpectrumAnalyzer.THRESHOLD_DB, bars);
        for (int i = 0; i < bars.length / 2; i++) {
            assertEquals(bars[i], bars[bars.length - 1 - i], 1e-6);
        }
        assertTrue(bars[bars.length / 2] > bars[0]);

        double energy = AudioSpectrumAnalyzer.smoothEnergy(0.0, bands, AudioSpectrumAnalyzer.THRESHOLD_DB);
        assertTrue(energy > 0.2);
        double decayed = AudioSpectrumAnalyzer.smoothEnergy(energy, null, AudioSpectrumAnalyzer.THRESHOLD_DB);
        assertTrue(decayed < energy);
    }
}
