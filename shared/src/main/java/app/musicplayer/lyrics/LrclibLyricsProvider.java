package app.musicplayer.lyrics;

import app.musicplayer.model.OnlineLyricsResult;
import app.musicplayer.model.Track;
import app.musicplayer.util.JsonSupport;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** LRCLIB 歌词渠道。支持结构化查询与多语种自由关键词检索，返回排序后的同步或纯文本歌词候选。 */
public final class LrclibLyricsProvider implements OnlineLyricsProvider {
    private static final String PROVIDER = "LRCLIB";
    private static final String SEARCH_URL = "https://lrclib.net/api/search";

    /** 按查询文字搜索歌曲，返回本来源的最佳匹配结果。 */
    @Override
    public Optional<OnlineLyricsResult> search(Track track, Duration duration, LyricsHttp http) {
        List<OnlineLyricsResult> candidates = searchCandidates(track, duration, null, 1, http);
        return candidates.stream().max(Comparator.comparingInt(OnlineLyricsResult::score));
    }

    /** 搜索多条 LRCLIB 歌词候选，支持任意语种和自定义关键词。 */
    @Override
    public List<OnlineLyricsResult> searchCandidates(
            Track track, Duration duration, String customQuery, int limit, LyricsHttp http) {
        if (limit <= 0) {
            return List.of();
        }
        try {
            JsonArray array = null;
            if (customQuery != null && !customQuery.isBlank()) {
                array =
                        GsonHelper.parseArray(
                                http.fetch(
                                        SEARCH_URL + "?q=" + JsonSupport.encode(customQuery.trim()),
                                        SEARCH_URL));
            } else {
                String structured = buildStructuredQuery(track, duration, limit == 1);
                if (!structured.isEmpty()) {
                    array = GsonHelper.parseArray(http.fetch(SEARCH_URL + "?" + structured, SEARCH_URL));
                }
                if ((array == null || array.isEmpty()) && track != null) {
                    String fallback = JsonSupport.queryText(track);
                    if (!fallback.isBlank()) {
                        array =
                                GsonHelper.parseArray(
                                        http.fetch(
                                                SEARCH_URL + "?q=" + JsonSupport.encode(fallback),
                                                SEARCH_URL));
                    }
                }
            }
            if (array == null || array.isEmpty()) {
                return List.of();
            }

            List<OnlineLyricsResult> candidates = new ArrayList<>();
            Set<String> seenLyrics = new LinkedHashSet<>();
            for (JsonElement element : array) {
                if (!element.isJsonObject()) {
                    continue;
                }
                toCandidate(element.getAsJsonObject(), track, duration)
                        .ifPresent(
                                cand -> {
                                    if (seenLyrics.add(cand.rawLyrics().trim())) {
                                        candidates.add(cand);
                                    }
                                });
            }
            candidates.sort(Comparator.comparingInt(OnlineLyricsResult::score).reversed());
            return candidates.size() <= limit
                    ? candidates
                    : new ArrayList<>(candidates.subList(0, limit));
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private static String buildStructuredQuery(Track track, Duration duration, boolean includeDuration) {
        if (track == null || track.title() == null || track.title().isBlank()) {
            return "";
        }
        StringBuilder query = new StringBuilder();
        appendQuery(query, "track_name", track.title());
        if (track.artist() != null
                && !track.artist().isBlank()
                && !"未知歌手".equals(track.artist())) {
            appendQuery(query, "artist_name", track.artist());
        }
        if (includeDuration && duration != null && !duration.isNegative() && !duration.isZero()) {
            appendQuery(query, "duration", String.valueOf(duration.toSeconds()));
        }
        return query.toString();
    }

    private static void appendQuery(StringBuilder query, String key, String value) {
        if (query.length() > 0) {
            query.append('&');
        }
        query.append(JsonSupport.encode(key));
        query.append('=');
        query.append(JsonSupport.encode(value));
    }

    private Optional<OnlineLyricsResult> toCandidate(
            JsonObject obj, Track track, Duration duration) {
        String syncedLyrics = GsonHelper.str(obj, "syncedLyrics");
        String plainLyrics = GsonHelper.str(obj, "plainLyrics");
        String trackName = GsonHelper.str(obj, "trackName");
        String artistName = GsonHelper.str(obj, "artistName");
        String albumName = GsonHelper.str(obj, "albumName");
        long durationSec = GsonHelper.num(obj, "duration");
        long durationMs = durationSec > 0 ? durationSec * 1000L : 0L;
        String source = PROVIDER + "：" + GsonHelper.readableName(trackName, artistName);

        if (syncedLyrics != null && !syncedLyrics.isBlank()) {
            int score =
                    LyricsMatching.score(
                            track, duration, trackName, artistName, durationMs, true, false, 20);
            return Optional.of(
                    new OnlineLyricsResult(
                            source,
                            syncedLyrics,
                            null,
                            score,
                            PROVIDER,
                            trackName,
                            artistName,
                            albumName,
                            durationMs,
                            null));
        }
        if (plainLyrics != null && !plainLyrics.isBlank()) {
            int score =
                    LyricsMatching.score(
                            track, duration, trackName, artistName, durationMs, false, false, 10);
            return Optional.of(
                    new OnlineLyricsResult(
                            source,
                            plainLyrics,
                            null,
                            score,
                            PROVIDER,
                            trackName,
                            artistName,
                            albumName,
                            durationMs,
                            null));
        }
        return Optional.empty();
    }
}
