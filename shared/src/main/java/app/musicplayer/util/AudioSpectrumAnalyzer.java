package app.musicplayer.util;

import java.util.Arrays;

/**
 * 轻量级纯 Java 实时音频频谱与能量分析器（桌面与 Android 共用）。
 *
 * <p>基于 256 点 Hann 窗 Radix-2 FFT 提取 32 段分贝频谱，并提供与桌面端完全一致的低中频能量平滑与 24 柱对称包络映射。
 */
public final class AudioSpectrumAnalyzer {
    public static final int FFT_SIZE = 256;
    public static final int BAND_COUNT = 32;
    public static final int BAR_COUNT = 24;
    public static final float THRESHOLD_DB = -65f;

    private static final float[] HANN_WINDOW = new float[FFT_SIZE];
    private static final int[] BAND_START_BINS = new int[BAND_COUNT];
    private static final int[] BAND_END_BINS = new int[BAND_COUNT];

    static {
        for (int i = 0; i < FFT_SIZE; i++) {
            HANN_WINDOW[i] =
                    (float) (0.5 * (1.0 - Math.cos(2.0 * Math.PI * i / (FFT_SIZE - 1))));
        }
        int nyquistBins = FFT_SIZE / 2 - 1; // bins 1..127
        int prevEnd = 1;
        for (int b = 0; b < BAND_COUNT; b++) {
            double progress = (double) (b + 1) / BAND_COUNT;
            // Mild quadratic curve concentrates resolution on low/mid vocal & bass bands.
            double curved = 0.35 * progress + 0.65 * progress * progress;
            int targetEnd =
                    Math.max(prevEnd + 1, Math.min(nyquistBins + 1, (int) Math.round(1 + curved * nyquistBins)));
            int remainingBands = BAND_COUNT - 1 - b;
            int maxAllowedEnd = (nyquistBins + 1) - remainingBands;
            if (targetEnd > maxAllowedEnd) {
                targetEnd = maxAllowedEnd;
            }
            BAND_START_BINS[b] = prevEnd;
            BAND_END_BINS[b] = Math.max(prevEnd + 1, targetEnd);
            prevEnd = BAND_END_BINS[b];
        }
        BAND_END_BINS[BAND_COUNT - 1] = nyquistBins + 1;
    }

    private AudioSpectrumAnalyzer() {}

    /**
     * 对最多 256 个单声道归一化 PCM 采样做 FFT 并输出 32 段分贝值（范围 [{@value #THRESHOLD_DB}, 0]）。
     *
     * @param samples256 输入单声道采样（[-1.0, 1.0]），不足 256 个时自动补零
     * @param outMagnitudes32 输出长度为 32 的分贝频谱数组
     */
    public static void analyzeMonoSamples(float[] samples256, float[] outMagnitudes32) {
        if (outMagnitudes32 == null || outMagnitudes32.length < BAND_COUNT) {
            return;
        }
        if (samples256 == null || samples256.length == 0) {
            Arrays.fill(outMagnitudes32, 0, BAND_COUNT, THRESHOLD_DB);
            return;
        }

        double[] real = new double[FFT_SIZE];
        double[] imag = new double[FFT_SIZE];
        int copyLen = Math.min(FFT_SIZE, samples256.length);
        for (int i = 0; i < copyLen; i++) {
            float sample = samples256[i];
            real[i] = Float.isFinite(sample) ? sample * HANN_WINDOW[i] : 0.0;
        }

        fftInPlace(real, imag);

        double norm = FFT_SIZE * 0.25;
        for (int b = 0; b < BAND_COUNT; b++) {
            int start = BAND_START_BINS[b];
            int end = BAND_END_BINS[b];
            double sumSquares = 0.0;
            int binCount = Math.max(1, end - start);
            for (int k = start; k < end; k++) {
                double re = real[k];
                double im = imag[k];
                double mag = Math.sqrt(re * re + im * im) / norm;
                sumSquares += mag * mag;
            }
            double rms = Math.sqrt(sumSquares / binCount);
            float db = rms > 1e-6 ? (float) (20.0 * Math.log10(rms)) : THRESHOLD_DB;
            outMagnitudes32[b] = Math.max(THRESHOLD_DB, Math.min(0f, db));
        }
    }

    /** 提取频谱低中频段（前 7 个频段）归一化能量并做快升慢落指数平滑，输出范围 [0.0, 1.0]。 */
    public static double smoothEnergy(double previous, float[] magnitudes, float thresholdDb) {
        double prev = Double.isFinite(previous) ? Math.max(0.0, Math.min(1.0, previous)) : 0.0;
        if (magnitudes == null || magnitudes.length == 0 || thresholdDb >= 0f) {
            return prev * 0.82 < 0.01 ? 0.0 : prev * 0.82;
        }
        int bands = Math.min(7, magnitudes.length);
        double span = Math.abs(thresholdDb);
        double sum = 0.0;
        for (int i = 0; i < bands; i++) {
            float mag = magnitudes[i];
            if (!Float.isFinite(mag)) {
                continue;
            }
            double normalized = Math.max(0.0, Math.min(1.0, (mag - thresholdDb) / span));
            sum += normalized;
        }
        double target = sum / bands;
        double alpha = target >= prev ? 0.38 : 0.18;
        double next = prev + (target - prev) * alpha;
        return Math.max(0.0, Math.min(1.0, next));
    }

    /** 将 32 段分贝数组映射到 24 根对称平滑包络柱的目标高度（0.0 - 1.0）。 */
    public static void mapBandsToBars(float[] magnitudes, float thresholdDb, double[] outTargets) {
        if (outTargets == null || outTargets.length == 0) {
            return;
        }
        int barCount = outTargets.length;
        if (magnitudes == null || magnitudes.length == 0 || thresholdDb >= 0f) {
            Arrays.fill(outTargets, 0.0);
            return;
        }
        double span = Math.abs(thresholdDb);
        int maxBand = Math.min(magnitudes.length, BAR_COUNT);
        int half = barCount / 2;
        for (int i = 0; i < barCount; i++) {
            double centerDist =
                    half <= 1 ? 0.0 : Math.abs((i + 0.5) - barCount / 2.0) / (barCount / 2.0);
            int bandIndex =
                    Math.min(
                            maxBand - 1,
                            Math.max(0, (int) Math.floor(centerDist * (maxBand - 1))));
            float mag = magnitudes[bandIndex];
            double raw =
                    Float.isFinite(mag)
                            ? Math.max(0.0, Math.min(1.0, (mag - thresholdDb) / span))
                            : 0.0;
            double envelope = 0.35 + 0.65 * Math.cos(centerDist * Math.PI * 0.45);
            outTargets[i] = Math.max(0.0, Math.min(1.0, raw * envelope));
        }
    }

    private static void fftInPlace(double[] real, double[] imag) {
        int n = real.length;
        int j = 0;
        for (int i = 1; i < n; i++) {
            int bit = n >> 1;
            while ((j & bit) != 0) {
                j ^= bit;
                bit >>= 1;
            }
            j ^= bit;
            if (i < j) {
                double tr = real[i];
                real[i] = real[j];
                real[j] = tr;
                double ti = imag[i];
                imag[i] = imag[j];
                imag[j] = ti;
            }
        }

        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2.0 * Math.PI / len;
            double wlenRe = Math.cos(ang);
            double wlenIm = Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                double wRe = 1.0;
                double wIm = 0.0;
                int halfLen = len >> 1;
                for (int k = 0; k < halfLen; k++) {
                    int evenIdx = i + k;
                    int oddIdx = evenIdx + halfLen;
                    double uRe = real[evenIdx];
                    double uIm = imag[evenIdx];
                    double vRe = real[oddIdx] * wRe - imag[oddIdx] * wIm;
                    double vIm = real[oddIdx] * wIm + imag[oddIdx] * wRe;
                    real[evenIdx] = uRe + vRe;
                    imag[evenIdx] = uIm + vIm;
                    real[oddIdx] = uRe - vRe;
                    imag[oddIdx] = uIm - vIm;
                    double nextWRe = wRe * wlenRe - wIm * wlenIm;
                    wIm = wRe * wlenIm + wIm * wlenRe;
                    wRe = nextWRe;
                }
            }
        }
    }
}
