package app.musicplayer.util;

/**
 * 封面动态主题色提取与派生工具（纯 Java，桌面与 Android 共用）。
 *
 * <p>对齐桌面端 {@code DominantColorExtractor} 的五点色板、高饱和流光提亮、主题强调色及过渡色规则，确保双端视觉一致。
 */
public final class DynamicThemeColors {
    /** 无封面或纯灰白封面时的默认环境主色（#4FA5FF）。 */
    public static final int DEFAULT_AMBIENT_RGB = 0xFF4FA5FF;

    /** 默认主题辅助流光色（#2CE6E6），与默认主色共同构成青蓝渐变。 */
    public static final int DEFAULT_ACCENT_GLOW_RGB = 0xFF2CE6E6;

    /** 明亮强调色按钮上的深色前景墨水色（#0B0E14）。 */
    public static final int DARK_INK_RGB = 0xFF0B0E14;

    private static final int PALETTE_SIZE = 5;

    private DynamicThemeColors() {}

    /** 返回默认的五色环境光色板。 */
    public static int[] defaultPalette() {
        int[] palette = new int[PALETTE_SIZE];
        for (int i = 0; i < PALETTE_SIZE; i++) {
            palette[i] = DEFAULT_AMBIENT_RGB;
        }
        return palette;
    }

    /**
     * 从 ARGB 像素数组中提取五色流体光效色板：整体平均色 + 四个象限区域色。
     *
     * @param argbPixels ARGB 像素数组（行优先）
     * @param width 图像宽度（像素）
     * @param height 图像高度（像素）
     * @return 长度为 5 的 ARGB 色板数组
     */
    public static int[] extractPalette(int[] argbPixels, int width, int height) {
        if (argbPixels == null
                || argbPixels.length == 0
                || width <= 0
                || height <= 0
                || (long) width * height > argbPixels.length) {
            return defaultPalette();
        }
        int midX = width / 2;
        int midY = height / 2;
        int[] palette = new int[PALETTE_SIZE];
        palette[0] = regionColor(argbPixels, width, 0, 0, width, height, DEFAULT_AMBIENT_RGB);
        palette[1] = regionColor(argbPixels, width, 0, 0, midX, midY, palette[0]);
        palette[2] = regionColor(argbPixels, width, midX, 0, width, midY, palette[0]);
        palette[3] = regionColor(argbPixels, width, 0, midY, midX, height, palette[0]);
        palette[4] = regionColor(argbPixels, width, midX, midY, width, height, palette[0]);
        return palette;
    }

    private static int regionColor(
            int[] pixels, int stride, int x0, int y0, int x1, int y1, int fallback) {
        if (x1 <= x0 || y1 <= y0) {
            return fallback;
        }
        long totalR = 0;
        long totalG = 0;
        long totalB = 0;
        int count = 0;
        int stepX = Math.max(1, (x1 - x0) / 8);
        int stepY = Math.max(1, (y1 - y0) / 8);
        for (int y = y0; y < y1; y += stepY) {
            int rowOffset = y * stride;
            for (int x = x0; x < x1; x += stepX) {
                int argb = pixels[rowOffset + x];
                int alpha = (argb >>> 24) & 0xFF;
                if (alpha < 25) {
                    continue;
                }
                totalR += (argb >>> 16) & 0xFF;
                totalG += (argb >>> 8) & 0xFF;
                totalB += argb & 0xFF;
                count++;
            }
        }
        if (count == 0) {
            return fallback;
        }
        int avgR = (int) Math.min(255, totalR / count);
        int avgG = (int) Math.min(255, totalG / count);
        int avgB = (int) Math.min(255, totalB / count);
        float[] hsb = new float[3];
        rgbToHsb(avgR, avgG, avgB, hsb);
        if (hsb[1] < 0.03f) {
            return fallback;
        }
        float saturation = clamp(hsb[1], 0.45f, 0.85f);
        float brightness = clamp(hsb[2], 0.50f, 0.85f);
        return hsbToRgb(hsb[0], saturation, brightness);
    }

    /** 从封面主色派生适合深色界面高对比度交互元素（进度条、播放键、选中态）的主题强调色。 */
    public static int deriveAccent(int primaryRgb) {
        if ((primaryRgb & 0x00FFFFFF) == (DEFAULT_AMBIENT_RGB & 0x00FFFFFF)) {
            return DEFAULT_AMBIENT_RGB;
        }
        float[] hsb = new float[3];
        rgbToHsb((primaryRgb >>> 16) & 0xFF, (primaryRgb >>> 8) & 0xFF, primaryRgb & 0xFF, hsb);
        if (hsb[1] < 0.05f) {
            return DEFAULT_AMBIENT_RGB;
        }
        float saturation = clamp(hsb[1], 0.58f, 0.85f);
        float brightness = clamp(hsb[2], 0.82f, 0.96f);
        return hsbToRgb(hsb[0], saturation, brightness);
    }

    /** 从封面主色派生渐变终点及外发光辅助色；默认幽蓝主色固定映射到青色流光。 */
    public static int deriveAccentGlow(int primaryRgb) {
        if ((primaryRgb & 0x00FFFFFF) == (DEFAULT_AMBIENT_RGB & 0x00FFFFFF)) {
            return DEFAULT_ACCENT_GLOW_RGB;
        }
        float[] hsb = new float[3];
        rgbToHsb((primaryRgb >>> 16) & 0xFF, (primaryRgb >>> 8) & 0xFF, primaryRgb & 0xFF, hsb);
        if (hsb[1] < 0.05f) {
            return DEFAULT_ACCENT_GLOW_RGB;
        }
        int accent = deriveAccent(primaryRgb);
        rgbToHsb((accent >>> 16) & 0xFF, (accent >>> 8) & 0xFF, accent & 0xFF, hsb);
        float hue = (hsb[0] + 26f) % 360f;
        float saturation = clamp(hsb[1], 0.60f, 0.88f);
        float brightness = clamp(hsb[2], 0.90f, 0.98f);
        return hsbToRgb(hue, saturation, brightness);
    }

    /** 提取色团高饱和高亮渲染色，保持色相并在深底上呈现通透流光感。 */
    public static int vividBlobColor(int tintRgb) {
        float[] hsb = new float[3];
        rgbToHsb((tintRgb >>> 16) & 0xFF, (tintRgb >>> 8) & 0xFF, tintRgb & 0xFF, hsb);
        return hsbToRgb(hsb[0], 0.72f, 0.92f);
    }

    /** 按比例线性插值两个 ARGB 颜色的各通道。 */
    public static int interpolateColor(int fromRgb, int toRgb, float fraction) {
        float t = Float.isFinite(fraction) ? clamp(fraction, 0f, 1f) : 1f;
        int a1 = (fromRgb >>> 24) & 0xFF;
        int r1 = (fromRgb >>> 16) & 0xFF;
        int g1 = (fromRgb >>> 8) & 0xFF;
        int b1 = fromRgb & 0xFF;

        int a2 = (toRgb >>> 24) & 0xFF;
        int r2 = (toRgb >>> 16) & 0xFF;
        int g2 = (toRgb >>> 8) & 0xFF;
        int b2 = toRgb & 0xFF;

        int a = Math.round(a1 + (a2 - a1) * t);
        int r = Math.round(r1 + (r2 - r1) * t);
        int g = Math.round(g1 + (g2 - g1) * t);
        int b = Math.round(b1 + (b2 - b1) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** 对两组环境色板做线性插值，用于切歌时流光与控件主题色的平滑过渡。 */
    public static int[] interpolatePalette(int[] from, int[] to, float fraction) {
        int len = Math.max(from == null ? 0 : from.length, to == null ? 0 : to.length);
        if (len == 0) {
            len = PALETTE_SIZE;
        }
        int[] result = new int[len];
        for (int i = 0; i < len; i++) {
            int a = from != null && from.length > 0 ? from[i % from.length] : DEFAULT_AMBIENT_RGB;
            int b = to != null && to.length > 0 ? to[i % to.length] : DEFAULT_AMBIENT_RGB;
            result[i] = interpolateColor(a, b, fraction);
        }
        return result;
    }

    /** 为颜色附加 0.0～1.0 范围的透明度并返回新 ARGB 值。 */
    public static int withAlpha(int rgb, float alpha) {
        float clamped = Float.isFinite(alpha) ? clamp(alpha, 0f, 1f) : 1f;
        int alphaByte = Math.round(clamped * 255f) & 0xFF;
        return (alphaByte << 24) | (rgb & 0x00FFFFFF);
    }

    /** 基于封面主色生成柔和暗色磨砂玻璃底色，保持色相统一且近灰封面回退默认幽蓝。 */
    public static int glassTint(int primaryRgb, float brightness, float alpha) {
        float[] hsb = new float[3];
        rgbToHsb((primaryRgb >>> 16) & 0xFF, (primaryRgb >>> 8) & 0xFF, primaryRgb & 0xFF, hsb);
        if (hsb[1] < 0.05f) {
            rgbToHsb(
                    (DEFAULT_AMBIENT_RGB >>> 16) & 0xFF,
                    (DEFAULT_AMBIENT_RGB >>> 8) & 0xFF,
                    DEFAULT_AMBIENT_RGB & 0xFF,
                    hsb);
        }
        float tintedSat = clamp(hsb[1], 0.26f, 0.62f) * 0.58f;
        int base = hsbToRgb(hsb[0], tintedSat, clamp(brightness, 0.05f, 0.95f));
        return withAlpha(base, alpha);
    }

    /** 根据背景感知亮度返回高对比度前景色（明亮底色用深色墨水 {@code #0B0E14}，深色底用纯白）。 */
    public static int contrastInk(int backgroundRgb) {
        int r = (backgroundRgb >>> 16) & 0xFF;
        int g = (backgroundRgb >>> 8) & 0xFF;
        int b = backgroundRgb & 0xFF;
        double luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
        return luminance >= 0.42 ? DARK_INK_RGB : 0xFFFFFFFF;
    }

    static void rgbToHsb(int r, int g, int b, float[] outHsb) {
        float rf = clamp(r / 255f, 0f, 1f);
        float gf = clamp(g / 255f, 0f, 1f);
        float bf = clamp(b / 255f, 0f, 1f);
        float max = Math.max(rf, Math.max(gf, bf));
        float min = Math.min(rf, Math.min(gf, bf));
        float delta = max - min;

        float hue;
        if (delta == 0f) {
            hue = 0f;
        } else if (max == rf) {
            hue = 60f * (((gf - bf) / delta) % 6f);
        } else if (max == gf) {
            hue = 60f * (((bf - rf) / delta) + 2f);
        } else {
            hue = 60f * (((rf - gf) / delta) + 4f);
        }
        if (hue < 0f) {
            hue += 360f;
        }
        float saturation = max == 0f ? 0f : delta / max;
        outHsb[0] = hue;
        outHsb[1] = saturation;
        outHsb[2] = max;
    }

    static int hsbToRgb(float hue, float saturation, float brightness) {
        float h = ((hue % 360f) + 360f) % 360f;
        float s = clamp(saturation, 0f, 1f);
        float v = clamp(brightness, 0f, 1f);

        float c = v * s;
        float x = c * (1f - Math.abs((h / 60f) % 2f - 1f));
        float m = v - c;

        float rPrime;
        float gPrime;
        float bPrime;
        if (h < 60f) {
            rPrime = c;
            gPrime = x;
            bPrime = 0f;
        } else if (h < 120f) {
            rPrime = x;
            gPrime = c;
            bPrime = 0f;
        } else if (h < 180f) {
            rPrime = 0f;
            gPrime = c;
            bPrime = x;
        } else if (h < 240f) {
            rPrime = 0f;
            gPrime = x;
            bPrime = c;
        } else if (h < 300f) {
            rPrime = x;
            gPrime = 0f;
            bPrime = c;
        } else {
            rPrime = c;
            gPrime = 0f;
            bPrime = x;
        }

        int r = clampByte(Math.round((rPrime + m) * 255f));
        int g = clampByte(Math.round((gPrime + m) * 255f));
        int b = clampByte(Math.round((bPrime + m) * 255f));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int clampByte(int value) {
        return Math.max(0, Math.min(255, value));
    }
}
