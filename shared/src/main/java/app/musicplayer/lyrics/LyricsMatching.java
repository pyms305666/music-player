package app.musicplayer.lyrics;

import app.musicplayer.model.Track;
import app.musicplayer.util.JsonSupport;

import java.time.Duration;
import java.util.Locale;

/** 在线歌词候选匹配评分与文本格式化辅助。 */
public final class LyricsMatching {
    private LyricsMatching() {}

    /** 优先使用用户自定义关键词，空时回退歌曲默认搜索文本。 */
    public static String resolveQuery(Track track, String customQuery) {
        if (customQuery != null && !customQuery.isBlank()) {
            return customQuery.trim();
        }
        return track == null ? "" : JsonSupport.queryText(track);
    }

    /** 综合计算歌词候选的匹配分数，用于自动择优与多来源候选排序。 */
    public static int score(
            Track track,
            Duration duration,
            String title,
            String artist,
            long candidateDurationMs,
            boolean timed,
            boolean hasArtwork,
            int baseScore) {
        int score = baseScore;
        if (timed) {
            score += 25;
        }
        if (hasArtwork) {
            score += 8;
        }
        if (track != null) {
            String expectedTitle = normalizeText(track.title());
            String actualTitle = normalizeText(title);
            if (!expectedTitle.isEmpty() && !actualTitle.isEmpty()) {
                if (actualTitle.equals(expectedTitle)) {
                    score += 30;
                } else if (actualTitle.contains(expectedTitle)
                        || expectedTitle.contains(actualTitle)) {
                    score += 15;
                }
            }
            String expectedArtist = normalizeText(track.artist());
            String actualArtist = normalizeText(artist);
            if (!expectedArtist.isEmpty()
                    && !"未知歌手".equals(track.artist())
                    && !actualArtist.isEmpty()) {
                if (actualArtist.equals(expectedArtist)
                        || actualArtist.contains(expectedArtist)
                        || expectedArtist.contains(actualArtist)) {
                    score += 20;
                }
            }
        }
        if (duration != null && !duration.isNegative() && !duration.isZero() && candidateDurationMs > 0) {
            long diff = Math.abs(duration.toMillis() - candidateDurationMs);
            if (diff <= 3000L) {
                score += 20;
            } else if (diff <= 8000L) {
                score += 10;
            } else if (diff > 30_000L) {
                score -= 10;
            }
        }
        return score;
    }

    /** 格式化毫秒时长为 mm:ss，未知或非正值返回空串。 */
    public static String formatDuration(long durationMillis) {
        if (durationMillis <= 0L) {
            return "";
        }
        long totalSeconds = Math.round(durationMillis / 1000.0);
        return String.format(Locale.ROOT, "%02d:%02d", totalSeconds / 60, totalSeconds % 60);
    }

    private static String normalizeText(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
