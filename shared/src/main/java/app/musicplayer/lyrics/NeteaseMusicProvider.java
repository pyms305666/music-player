package app.musicplayer.lyrics;

import app.musicplayer.model.OnlineLyricsResult;
import app.musicplayer.model.Track;
import app.musicplayer.util.ArtworkUrlNormalizer;
import app.musicplayer.util.JsonSupport;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** 网易云歌词渠道。优先使用 cloudsearch 接口并按 JSON 层级解析歌曲 ID、歌词、译文与专辑封面。 */
public final class NeteaseMusicProvider implements OnlineLyricsProvider {
    private static final String PROVIDER = "网易云音乐";
    private static final String REFERER = "https://music.163.com/";
    private static final int BASE_SCORE = 40;

    /** 按查询文字搜索歌曲，返回本来源的最佳匹配结果。 */
    @Override
    public Optional<OnlineLyricsResult> search(Track track, Duration duration, LyricsHttp http) {
        List<OnlineLyricsResult> candidates = searchCandidates(track, duration, null, 1, http);
        return candidates.stream().max(Comparator.comparingInt(OnlineLyricsResult::score));
    }

    /** 搜索多条网易云歌词候选（含原词与双语译文合并候选）。 */
    @Override
    public List<OnlineLyricsResult> searchCandidates(
            Track track, Duration duration, String customQuery, int limit, LyricsHttp http) {
        if (limit <= 0) {
            return List.of();
        }
        String query = LyricsMatching.resolveQuery(track, customQuery);
        if (query.isBlank()) {
            return List.of();
        }
        int searchLimit = Math.max(5, Math.min(12, limit * 2));
        JsonArray songs = fetchSongs(query, searchLimit, http);
        if (songs == null || songs.isEmpty()) {
            return List.of();
        }

        List<OnlineLyricsResult> results = new ArrayList<>();
        int lyricHits = 0;
        for (JsonElement element : songs) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject song = element.getAsJsonObject();
            String id = GsonHelper.str(song, "id");
            if (id == null || "0".equals(id)) {
                continue;
            }
            JsonObject lyricObj = fetchLyricObject(id, http);
            if (lyricObj == null) {
                continue;
            }
            JsonObject lrcObj = GsonHelper.obj(lyricObj, "lrc");
            String lyric = GsonHelper.str(lrcObj != null ? lrcObj : lyricObj, "lyric");
            if (lyric == null || lyric.isBlank()) {
                continue;
            }

            String name = GsonHelper.str(song, "name");
            String artist = extractArtist(song);
            JsonObject albumObj = extractAlbum(song);
            String albumName = GsonHelper.str(albumObj, "name");
            long durationMs = GsonHelper.num(song, "dt", "duration");
            String artworkUrl = ArtworkUrlNormalizer.normalize(GsonHelper.str(albumObj, "picUrl"));
            if (artworkUrl == null) {
                artworkUrl = fetchDetailArtwork(id, http);
            }

            boolean timed = LrcParser.parse("", lyric).timed();
            int score =
                    LyricsMatching.score(
                            track,
                            duration,
                            name,
                            artist,
                            durationMs,
                            timed,
                            artworkUrl != null,
                            BASE_SCORE);
            String readable = GsonHelper.readableName(name, artist);
            results.add(
                    new OnlineLyricsResult(
                            PROVIDER + "：" + readable,
                            lyric,
                            artworkUrl,
                            score,
                            PROVIDER,
                            name,
                            artist,
                            albumName,
                            durationMs,
                            null));

            if (limit > 1) {
                JsonObject tlyricObj = GsonHelper.obj(lyricObj, "tlyric");
                String tlyric = GsonHelper.str(tlyricObj, "lyric");
                String merged = LrcParser.mergeTranslation(lyric, tlyric);
                if (merged != null) {
                    results.add(
                            new OnlineLyricsResult(
                                    PROVIDER + "（双语）：" + readable,
                                    merged,
                                    artworkUrl,
                                    score - 1,
                                    PROVIDER,
                                    name,
                                    artist,
                                    albumName,
                                    durationMs,
                                    null));
                }
            }

            lyricHits++;
            if (lyricHits >= limit) {
                break;
            }
        }
        return results;
    }

    /** 仅检索网易云专辑封面地址，供无封面歌词补全使用。 */
    @Override
    public Optional<String> searchArtwork(Track track, String customQuery, LyricsHttp http) {
        String query = LyricsMatching.resolveQuery(track, customQuery);
        if (query.isBlank()) {
            return Optional.empty();
        }
        JsonArray songs = fetchSongs(query, 5, http);
        if (songs == null) {
            return Optional.empty();
        }
        for (JsonElement element : songs) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject song = element.getAsJsonObject();
            String url = ArtworkUrlNormalizer.normalize(GsonHelper.str(extractAlbum(song), "picUrl"));
            if (url != null) {
                return Optional.of(url);
            }
            String id = GsonHelper.str(song, "id");
            if (id != null && !"0".equals(id)) {
                url = fetchDetailArtwork(id, http);
                if (url != null) {
                    return Optional.of(url);
                }
            }
        }
        return Optional.empty();
    }

    private static JsonArray fetchSongs(String query, int searchLimit, LyricsHttp http) {
        String encoded = JsonSupport.encode(query);
        try {
            String cloudUrl =
                    "https://music.163.com/api/cloudsearch/pc?type=1&offset=0&limit="
                            + searchLimit
                            + "&s="
                            + encoded;
            JsonArray songs = extractSongsArray(http.fetch(cloudUrl, REFERER));
            if (songs != null && !songs.isEmpty()) {
                return songs;
            }
        } catch (Exception ignored) {
            // 回退旧接口兼容临时故障及离线单元测试夹具。
        }
        try {
            String webUrl =
                    "https://music.163.com/api/search/get/web?csrf_token=&type=1&offset=0&limit="
                            + searchLimit
                            + "&s="
                            + encoded;
            return extractSongsArray(http.fetch(webUrl, REFERER));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static JsonArray extractSongsArray(String json) {
        JsonObject root = GsonHelper.parseObject(json);
        if (root == null) {
            return null;
        }
        JsonObject result = GsonHelper.obj(root, "result");
        return GsonHelper.arr(result != null ? result : root, "songs");
    }

    private static JsonObject fetchLyricObject(String id, LyricsHttp http) {
        try {
            String json =
                    http.fetch(
                            "https://music.163.com/api/song/lyric?id="
                                    + JsonSupport.encode(id)
                                    + "&lv=1&kv=1&tv=-1",
                            REFERER);
            return GsonHelper.parseObject(json);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String fetchDetailArtwork(String id, LyricsHttp http) {
        try {
            String url =
                    "https://music.163.com/api/song/detail?id="
                            + JsonSupport.encode(id)
                            + "&ids=%5B"
                            + JsonSupport.encode(id)
                            + "%5D";
            JsonObject root = GsonHelper.parseObject(http.fetch(url, REFERER));
            JsonArray songs = GsonHelper.arr(root, "songs");
            if (songs == null || songs.isEmpty() || !songs.get(0).isJsonObject()) {
                return null;
            }
            JsonObject detail = songs.get(0).getAsJsonObject();
            return ArtworkUrlNormalizer.normalize(GsonHelper.str(extractAlbum(detail), "picUrl"));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String extractArtist(JsonObject song) {
        JsonArray ar = GsonHelper.arr(song, "ar");
        if (ar == null || ar.isEmpty()) {
            ar = GsonHelper.arr(song, "artists");
        }
        return GsonHelper.joinNames(ar, "name");
    }

    private static JsonObject extractAlbum(JsonObject song) {
        JsonObject al = GsonHelper.obj(song, "al");
        return al != null ? al : GsonHelper.obj(song, "album");
    }
}
