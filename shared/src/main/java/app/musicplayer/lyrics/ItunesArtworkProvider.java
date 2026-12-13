package app.musicplayer.lyrics;

import app.musicplayer.model.Track;
import app.musicplayer.util.ArtworkUrlNormalizer;
import app.musicplayer.util.JsonSupport;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Locale;
import java.util.Optional;

/** 全球多语种封面补全渠道（iTunes Search API），用于欧美、日韩、小语种等中文站无封面的曲目。 */
public final class ItunesArtworkProvider {
    private static final String SEARCH_URL =
            "https://itunes.apple.com/search?media=music&entity=song&limit=5&term=";

    /** 根据歌曲或自定义关键词查询 600x600 专辑封面地址。 */
    public Optional<String> searchArtwork(Track track, String customQuery, LyricsHttp http) {
        String query = LyricsMatching.resolveQuery(track, customQuery);
        if (query.isBlank()) {
            return Optional.empty();
        }
        try {
            String json = http.fetch(SEARCH_URL + JsonSupport.encode(query), "https://music.apple.com/");
            JsonObject root = GsonHelper.parseObject(json);
            JsonArray results = GsonHelper.arr(root, "results");
            if (results == null || results.isEmpty()) {
                return Optional.empty();
            }

            String bestUrl = null;
            int bestScore = Integer.MIN_VALUE;
            for (JsonElement element : results) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject item = element.getAsJsonObject();
                String artwork =
                        ArtworkUrlNormalizer.normalize(
                                GsonHelper.str(item, "artworkUrl100", "artworkUrl60"));
                if (artwork == null) {
                    continue;
                }
                String title = GsonHelper.str(item, "trackName");
                String artist = GsonHelper.str(item, "artistName");
                int matchScore = matchScore(track, customQuery, title, artist, results.size());
                if (matchScore > bestScore) {
                    bestScore = matchScore;
                    bestUrl = artwork;
                }
            }
            return bestScore > 0 ? Optional.ofNullable(bestUrl) : Optional.empty();
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    private static int matchScore(
            Track track, String customQuery, String title, String artist, int totalResults) {
        if (track == null || (customQuery != null && !customQuery.isBlank())) {
            return 10;
        }
        String expectedTitle = norm(track.title());
        String actualTitle = norm(title);
        String expectedArtist = norm(track.artist());
        String actualArtist = norm(artist);

        int score = 0;
        if (!expectedTitle.isEmpty() && !actualTitle.isEmpty()) {
            if (actualTitle.equals(expectedTitle)) {
                score += 30;
            } else if (actualTitle.contains(expectedTitle) || expectedTitle.contains(actualTitle)) {
                score += 15;
            }
        }
        if (!expectedArtist.isEmpty()
                && !"未知歌手".equals(track.artist())
                && !actualArtist.isEmpty()
                && (actualArtist.equals(expectedArtist)
                        || actualArtist.contains(expectedArtist)
                        || expectedArtist.contains(actualArtist))) {
            score += 20;
        }
        // 单一明确结果或歌名匹配即可采纳；若多条结果均与歌名/歌手毫无关联则拒绝错配封面。
        if (score == 0 && totalResults == 1 && !expectedTitle.isEmpty()) {
            return 1;
        }
        return score;
    }

    private static String norm(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
