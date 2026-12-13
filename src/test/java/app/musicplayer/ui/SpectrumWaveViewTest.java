package app.musicplayer.ui;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** 验证桌面声波条频谱映射对静音、满量程、低频权重及对称边缘衰减的行为。 */
class SpectrumWaveViewTest {

    @Test
    void silenceAndInvalidThresholdProduceZeroBars() {
        double[] out = new double[SpectrumWaveView.BAR_COUNT];
        java.util.Arrays.fill(out, 0.5);

        SpectrumWaveView.mapBandsToBars(null, -65f, out);
        for (double v : out) {
            assertEquals(0.0, v);
        }

        float[] quiet = new float[32];
        java.util.Arrays.fill(quiet, -70f);
        SpectrumWaveView.mapBandsToBars(quiet, -65f, out);
        for (double v : out) {
            assertEquals(0.0, v);
        }

        SpectrumWaveView.mapBandsToBars(new float[] {-10f}, 0f, out);
        for (double v : out) {
            assertEquals(0.0, v);
        }
    }

    @Test
    void fullScaleSpectrumStaysBoundedAndSymmetricallyEnveloped() {
        float[] full = new float[32];
        java.util.Arrays.fill(full, 0f);
        double[] out = new double[SpectrumWaveView.BAR_COUNT];

        SpectrumWaveView.mapBandsToBars(full, -65f, out);
        for (double v : out) {
            assertTrue(v > 0.0 && v <= 1.0, "Bar value out of bounds: " + v);
        }

        int mid = SpectrumWaveView.BAR_COUNT / 2;
        assertTrue(out[mid] > out[0], "Center bars should have stronger envelope than outer edge");
        assertEquals(out[0], out[SpectrumWaveView.BAR_COUNT - 1], 0.0001);
        assertEquals(out[mid - 1], out[mid], 0.0001);
    }
}
