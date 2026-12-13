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

/** QQ 音乐歌词渠道。使用 musicu.fcg 搜索歌曲与专辑信息，读取歌词与 800px 封面图。 */
public final class QqMusicProvider implements OnlineLyricsProvider {
    private static final String PROVIDER = "QQ音乐";
    private static final String REFERER = "https://y.qq.com/";
    private static final int BASE_SCORE = 35;

    /** 按查询文字搜索歌曲，返回本来源的最佳匹配结果。 */
    @Override
    public Optional<OnlineLyricsResult> search(Track track, Duration duration, LyricsHttp http) {
        List<OnlineLyricsResult> candidates = searchCandidates(track, duration, null, 1, http);
        return candidates.stream().max(Comparator.comparingInt(OnlineLyricsResult::score));
    }

    /** 搜索多条 QQ 音乐歌词候选（含原词与翻译合并候选）。 */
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
        JsonArray list = fetchSongs(query, searchLimit, http);
        if (list == null || list.isEmpty()) {
            return List.of();
        }

        List<OnlineLyricsResult> results = new ArrayList<>();
        int lyricHits = 0;
        for (JsonElement element : list) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject song = element.getAsJsonObject();
            String songMid = GsonHelper.str(song, "mid", "songmid");
            if (songMid == null) {
                continue;
            }
            JsonObject lyricObj = fetchLyricObject(songMid, http);
            if (lyricObj == null) {
                continue;
            }
            String lyric = decodeLyricField(GsonHelper.str(lyricObj, "lyric"));
            if (lyric == null || lyric.isBlank()) {
                continue;
            }

            String songName = GsonHelper.str(song, "name", "songname");
            String singer = GsonHelper.joinNames(GsonHelper.arr(song, "singer"), "name");
            JsonObject albumObj = GsonHelper.obj(song, "album");
            String albumName =
                    albumObj != null
                            ? GsonHelper.str(albumObj, "name")
                            : GsonHelper.str(song, "albumname");
            String albumMid =
                    albumObj != null
                            ? GsonHelper.str(albumObj, "mid")
                            : GsonHelper.str(song, "albummid");
            String artworkUrl = buildAlbumUrl(albumMid);
            long intervalSec = GsonHelper.num(song, "interval");
            long durationMs = intervalSec > 0 ? intervalSec * 1000L : 0L;

            boolean timed = LrcParser.parse("", lyric).timed();
            int score =
                    LyricsMatching.score(
                            track,
                            duration,
                            songName,
                            singer,
                            durationMs,
                            timed,
                            artworkUrl != null,
                            BASE_SCORE);
            String readable = GsonHelper.readableName(songName, singer);
            results.add(
                    new OnlineLyricsResult(
                            PROVIDER + "：" + readable,
                            lyric,
                            artworkUrl,
                            score,
                            PROVIDER,
                            songName,
                            singer,
                            albumName,
                            durationMs,
                            null));

            if (limit > 1) {
                String trans = decodeLyricField(GsonHelper.str(lyricObj, "trans"));
                String merged = LrcParser.mergeTranslation(lyric, trans);
                if (merged != null) {
                    results.add(
                            new OnlineLyricsResult(
                                    PROVIDER + "（双语）：" + readable,
                                    merged,
                                    artworkUrl,
                                    score - 1,
                                    PROVIDER,
                                    songName,
                                    singer,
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

    /** 仅检索 QQ 音乐专辑封面地址，供无封面歌词补全使用。 */
    @Override
    public Optional<String> searchArtwork(Track track, String customQuery, LyricsHttp http) {
        String query = LyricsMatching.resolveQuery(track, customQuery);
        if (query.isBlank()) {
            return Optional.empty();
        }
        JsonArray list = fetchSongs(query, 5, http);
        if (list == null) {
            return Optional.empty();
        }
        for (JsonElement element : list) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject song = element.getAsJsonObject();
            JsonObject albumObj = GsonHelper.obj(song, "album");
            String albumMid =
                    albumObj != null
                            ? GsonHelper.str(albumObj, "mid")
                            : GsonHelper.str(song, "albummid");
            String url = buildAlbumUrl(albumMid);
            if (url != null) {
                return Optional.of(url);
            }
        }
        return Optional.empty();
    }

    private static JsonArray fetchSongs(String query, int numPerPage, LyricsHttp http) {
        try {
            String requestJson = buildMusicuSearchJson(query, numPerPage);
            String musicuUrl =
                    "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&data="
                            + JsonSupport.encode(requestJson);
            JsonObject root = GsonHelper.parseObject(http.fetch(musicuUrl, REFERER));
            JsonArray songs = extractMusicuList(root);
            if (songs != null && !songs.isEmpty()) {
                return songs;
            }
        } catch (Exception ignored) {
            // 回退旧接口兼容离线测试夹具。
        }
        try {
            String legacyUrl =
                    "https://c.y.qq.com/soso/fcgi-bin/client_search_cp"
                            + "?format=json&n="
                            + numPerPage
                            + "&p=1&cr=1&g_tk=5381&t=0&loginUin=0&hostUin=0"
                            + "&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0&w="
                            + JsonSupport.encode(query);
            JsonObject root = GsonHelper.parseObject(http.fetch(legacyUrl, REFERER));
            JsonObject songData = GsonHelper.obj(root, "song");
            return GsonHelper.arr(songData != null ? songData : root, "list");
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String buildMusicuSearchJson(String query, int numPerPage) {
        JsonObject comm = new JsonObject();
        comm.addProperty("ct", "19");
        comm.addProperty("cv", "1859");
        comm.addProperty("uin", "0");

        JsonObject param = new JsonObject();
        param.addProperty("grp", 1);
        param.addProperty("num_per_page", numPerPage);
        param.addProperty("page_num", 1);
        param.addProperty("query", query);
        param.addProperty("search_type", 0);

        JsonObject req = new JsonObject();
        req.addProperty("method", "DoSearchForQQMusicDesktop");
        req.addProperty("module", "music.search.SearchCgiService");
        req.add("param", param);

        JsonObject root = new JsonObject();
        root.add("comm", comm);
        root.add("req", req);
        return root.toString();
    }

    private static JsonArray extractMusicuList(JsonObject root) {
        JsonObject req = GsonHelper.obj(root, "req");
        JsonObject data = GsonHelper.obj(req, "data");
        JsonObject body = GsonHelper.obj(data, "body");
        JsonObject song = GsonHelper.obj(body, "song");
        JsonArray list = GsonHelper.arr(song, "list");
        if (list != null) {
            return list;
        }
        JsonObject legacySong = GsonHelper.obj(root, "song");
        return GsonHelper.arr(legacySong != null ? legacySong : root, "list");
    }

    private static JsonObject fetchLyricObject(String songMid, LyricsHttp http) {
        try {
            String lyricUrl =
                    "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg"
                            + "?format=json&nobase64=1&g_tk=5381&loginUin=0&hostUin=0"
                            + "&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0"
                            + "&songmid="
                            + JsonSupport.encode(songMid);
            return GsonHelper.parseObject(http.fetch(lyricUrl, REFERER));
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String decodeLyricField(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String decodedHtml = JsonSupport.htmlDecode(raw);
        String base64 = JsonSupport.decodeBase64Text(decodedHtml);
        if (base64 != null && !base64.isBlank()) {
            return base64;
        }
        return decodedHtml;
    }

    private static String buildAlbumUrl(String albumMid) {
        if (albumMid == null || albumMid.isBlank()) {
            return null;
        }
        return ArtworkUrlNormalizer.normalize(
                "https://y.gtimg.cn/music/photo_new/T002R800x800M000"
                        + albumMid.trim()
                        + ".jpg?max_age=2592000");
    }
}
