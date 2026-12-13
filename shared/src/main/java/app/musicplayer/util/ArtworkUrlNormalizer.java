package app.musicplayer.util;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** 规范化与校验专辑封面地址。修复模板占位符、拒绝对应默认占位图并升级已知 HTTPS 图床。 */
public final class ArtworkUrlNormalizer {
    private static final Pattern SIZE_TEMPLATE = Pattern.compile("\\{size\\}", Pattern.CASE_INSENSITIVE);
    private static final Pattern ITUNES_SIZE = Pattern.compile("/100x100bb\\.", Pattern.CASE_INSENSITIVE);
    private static final String NETEASE_PLACEHOLDER = "5639395138885805.jpg";
    private static final List<String> HTTPS_UPGRADE_HOSTS =
            List.of(
                    "music.126.net",
                    "imge.kugou.com",
                    "y.gtimg.cn",
                    "mzstatic.com",
                    "cdnmusic.migu.cn",
                    "kwcdn.kuwo.cn");

    /** 工具类不需要实例化。 */
    private ArtworkUrlNormalizer() {}

    /** 清洗并校验封面地址；无效、空白或已知通用占位图返回 null。 */
    public static String normalize(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String cleaned = SIZE_TEMPLATE.matcher(url.trim()).replaceAll("400");
        if (cleaned.contains(NETEASE_PLACEHOLDER)) {
            return null;
        }
        URI uri;
        try {
            uri = URI.create(cleaned);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (scheme == null || host == null || host.isBlank()) {
            return null;
        }
        String lowerScheme = scheme.toLowerCase(Locale.ROOT);
        if (!"http".equals(lowerScheme) && !"https".equals(lowerScheme)) {
            return null;
        }
        String lowerHost = host.toLowerCase(Locale.ROOT);
        if (hostMatches(lowerHost, "mzstatic.com")) {
            cleaned = ITUNES_SIZE.matcher(cleaned).replaceFirst("/600x600bb.");
        }
        if ("http".equals(lowerScheme) && shouldUpgradeHttps(lowerHost)) {
            cleaned = "https://" + cleaned.substring("http://".length());
        }
        return cleaned;
    }

    /** 判断给定封面地址在规范化后是否有效可用。 */
    public static boolean isValid(String url) {
        return normalize(url) != null;
    }

    private static boolean shouldUpgradeHttps(String lowerHost) {
        for (String suffix : HTTPS_UPGRADE_HOSTS) {
            if (hostMatches(lowerHost, suffix)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hostMatches(String lowerHost, String suffix) {
        return lowerHost.equals(suffix) || lowerHost.endsWith("." + suffix);
    }
}
