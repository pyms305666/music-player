package app.musicplayer.ui;

import static org.junit.jupiter.api.Assertions.*;

import app.musicplayer.util.AudioSpectrumAnalyzer;
import org.junit.jupiter.api.Test;

/** 验证高动态声波条频谱重塑、高频补偿、对称包络以及帧率无关峰值小帽物理。 */
class SpectrumWaveViewTest {

    @Test
    void silenceAndInvalidThresholdProduceZeroBars() {
        double[] out = new double[AudioSpectrumAnalyzer.BAR_COUNT];
        java.util.Arrays.fill(out, 0.5);

        AudioSpectrumAnalyzer.mapBandsToBars(null, -72f, out);
        for (double v : out) {
            assertEquals(0.0, v);
        }

        float[] quiet = new float[48];
        java.util.Arrays.fill(quiet, -78f);
        AudioSpectrumAnalyzer.mapBandsToBars(quiet, -72f, out);
        for (double v : out) {
            assertEquals(0.0, v);
        }

        AudioSpectrumAnalyzer.mapBandsToBars(new float[] {-10f}, 0f, out);
        for (double v : out) {
            assertEquals(0.0, v);
        }
    }

    @Test
    void fullScaleSpectrumStaysBoundedAndSymmetricallyEnveloped() {
        float[] full = new float[48];
        java.util.Arrays.fill(full, 0f);
        double[] out = new double[AudioSpectrumAnalyzer.BAR_COUNT];

        AudioSpectrumAnalyzer.mapBandsToBars(full, -72f, out);
        for (double v : out) {
            assertTrue(v > 0.0 && v <= 1.0, "Bar value out of bounds: " + v);
        }

        int mid = AudioSpectrumAnalyzer.BAR_COUNT / 2;
        assertTrue(out[mid] > out[0], "Center bars should have stronger envelope than outer edge");
        assertEquals(out[0], out[AudioSpectrumAnalyzer.BAR_COUNT - 1], 0.0001);
        assertEquals(out[mid - 1], out[mid], 0.0001);
    }

    @Test
    void frequencyTiltCompensationKeepsOuterBarsLivelyOnTrebleSlopedSpectrum() {
        float[] sloped = new float[48];
        for (int i = 0; i < sloped.length; i++) {
            // 模拟典型音乐频谱：低频 -25dB 线性滚降到高频 -45dB
            sloped[i] = -25f - (20f * i / (sloped.length - 1));
        }
        double[] out = new double[AudioSpectrumAnalyzer.BAR_COUNT];

        AudioSpectrumAnalyzer.mapBandsToBars(sloped, -72f, out);
        assertTrue(out[0] > 0.25, "Outer treble bars should stay lively after tilt compensation: " + out[0]);
        assertEquals(out[0], out[AudioSpectrumAnalyzer.BAR_COUNT - 1], 0.0001);
    }

    @Test
    void stepPhysicsHoldsPeakCapThenFallsWithGravityToRest() {
        double[] targets = {0.9};
        double[] levels = {0.0};
        double[] peakLevels = {0.0};
        double[] peakHoldTimers = {0.0};
        double[] peakVelocities = {0.0};

        // 快速起跳阶段
        assertTrue(
                AudioSpectrumAnalyzer.stepPhysics(
                        0.05, targets, levels, peakLevels, peakHoldTimers, peakVelocities));
        double jumpedLevel = levels[0];
        assertTrue(jumpedLevel > 0.55, "Bars should rise quickly on strong attack: " + jumpedLevel);
        assertEquals(jumpedLevel, peakLevels[0], 0.0001);
        assertEquals(0.18, peakHoldTimers[0], 0.0001);

        // 目标回零但仍在 180ms 悬停窗口内：柱体下落，峰值小帽悬停不动
        targets[0] = 0.0;
        AudioSpectrumAnalyzer.stepPhysics(0.05, targets, levels, peakLevels, peakHoldTimers, peakVelocities);
        assertTrue(levels[0] < jumpedLevel, "Bar level should fall once target drops");
        assertEquals(jumpedLevel, peakLevels[0], 0.0001, "Peak cap should hold during apex hang window");

        // 悬停窗口结束：峰值小帽开始受重力加速下落
        for (int i = 0; i < 4; i++) {
            AudioSpectrumAnalyzer.stepPhysics(0.05, targets, levels, peakLevels, peakHoldTimers, peakVelocities);
        }
        assertTrue(peakLevels[0] < jumpedLevel, "Peak cap should fall after hold expires");
        assertTrue(peakVelocities[0] > 0.0, "Peak cap velocity should accumulate under gravity");

        // 充分时间后归零并报告静止（用于自动停帧省电）
        boolean active = true;
        for (int i = 0; i < 40; i++) {
            active =
                    AudioSpectrumAnalyzer.stepPhysics(
                            0.05, targets, levels, peakLevels, peakHoldTimers, peakVelocities);
        }
        assertFalse(active, "Physics should settle cleanly to rest");
        assertEquals(0.0, levels[0]);
        assertEquals(0.0, peakLevels[0]);
    }
}
