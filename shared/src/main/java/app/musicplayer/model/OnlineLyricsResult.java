package app.musicplayer.model;

import app.musicplayer.lyrics.LrcParser;
import app.musicplayer.util.ArtworkUrlNormalizer;

/** 在线歌词提供者的原始结果。保存来源、原始歌词、可选封面及曲目元数据，用于自动择优与多版本歌词选择。 */
public record OnlineLyricsResult(
        String source,
        String rawLyrics,
        String artworkUrl,
        int score,
        String providerName,
        String trackName,
        String artistName,
        String albumName,
        long durationMillis,
        String previewText) {
    /** 规范化封面地址与默认预览文本。 */
    public OnlineLyricsResult {
        artworkUrl = ArtworkUrlNormalizer.normalize(artworkUrl);
        providerName = providerName == null ? "" : providerName;
        trackName = trackName == null ? "" : trackName;
        artistName = artistName == null ? "" : artistName;
        albumName = albumName == null ? "" : albumName;
        durationMillis = Math.max(0L, durationMillis);
        if (previewText == null || previewText.isBlank()) {
            previewText = LrcParser.previewText(rawLyrics);
        }
    }

    /** 兼容四参数构造器，保留原有调用方和单测构造方式。 */
    public OnlineLyricsResult(String source, String rawLyrics, String artworkUrl, int score) {
        this(source, rawLyrics, artworkUrl, score, "", "", "", "", 0L, null);
    }

    /** 检查原始歌词内容是否可供解析和显示。 */
    public boolean hasLyrics() {
        return rawLyrics != null && !rawLyrics.isBlank();
    }

    /** 检查是否包含有效规范化后的封面地址。 */
    public boolean hasArtwork() {
        return ArtworkUrlNormalizer.isValid(artworkUrl);
    }

    /** 返回规范化后的封面地址，无效时返回 null。 */
    public String normalizedArtworkUrl() {
        return ArtworkUrlNormalizer.normalize(artworkUrl);
    }

    /** 检查原始歌词是否包含时间轴标签。 */
    public boolean isTimed() {
        return LrcParser.parse("", rawLyrics).timed();
    }
}
