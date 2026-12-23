package app.musicplayer.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** AudioSpectrumAnalyzer 的单元测试，验证静音归底、单频激活、高频补偿对称映射及峰值小帽物理。 */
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

        double energy =
                AudioSpectrumAnalyzer.smoothEnergy(0.0, bands, AudioSpectrumAnalyzer.THRESHOLD_DB);
        assertTrue(energy > 0.2);
        double decayed =
                AudioSpectrumAnalyzer.smoothEnergy(energy, null, AudioSpectrumAnalyzer.THRESHOLD_DB);
        assertTrue(decayed < energy);
    }

    @Test
    void tiltCompensationKeepsOuterBarsLivelyOnTrebleSlopedSpectrum() {
        float[] sloped = new float[AudioSpectrumAnalyzer.BAND_COUNT];
        for (int i = 0; i < sloped.length; i++) {
            sloped[i] = -25f - (20f * i / (sloped.length - 1));
        }
        double[] bars = new double[AudioSpectrumAnalyzer.BAR_COUNT];
        AudioSpectrumAnalyzer.mapBandsToBars(sloped, AudioSpectrumAnalyzer.THRESHOLD_DB, bars);
        assertTrue(bars[0] > 0.25, "Expected lively outer treble bar > 0.25, got " + bars[0]);
        assertEquals(bars[0], bars[bars.length - 1], 1e-6);
    }

    @Test
    void stepPhysicsHoldsPeakCapThenFallsToRest() {
        double[] targets = {0.9};
        double[] levels = {0.0};
        double[] peakLevels = {0.0};
        double[] peakHoldTimers = {0.0};
        double[] peakVelocities = {0.0};

        assertTrue(
                AudioSpectrumAnalyzer.stepPhysics(
                        0.05, targets, levels, peakLevels, peakHoldTimers, peakVelocities));
        double jumped = levels[0];
        assertTrue(jumped > 0.55);
        assertEquals(jumped, peakLevels[0], 1e-6);

        targets[0] = 0.0;
        AudioSpectrumAnalyzer.stepPhysics(
                0.05, targets, levels, peakLevels, peakHoldTimers, peakVelocities);
        assertTrue(levels[0] < jumped);
        assertEquals(jumped, peakLevels[0], 1e-6);

        for (int i = 0; i < 4; i++) {
            AudioSpectrumAnalyzer.stepPhysics(
                    0.05, targets, levels, peakLevels, peakHoldTimers, peakVelocities);
        }
        assertTrue(peakLevels[0] < jumped);
        assertTrue(peakVelocities[0] > 0.0);

        boolean active = true;
        for (int i = 0; i < 40; i++) {
            active =
                    AudioSpectrumAnalyzer.stepPhysics(
                            0.05, targets, levels, peakLevels, peakHoldTimers, peakVelocities);
        }
        assertFalse(active);
        assertEquals(0.0, levels[0]);
        assertEquals(0.0, peakLevels[0]);
    }
}
