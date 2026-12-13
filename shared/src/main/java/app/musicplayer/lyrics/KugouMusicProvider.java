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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** 酷狗歌词渠道。搜索匹配歌曲，读取播放信息或 LRC 候选，并清洗含 {size} 模板的专辑封面地址。 */
public final class KugouMusicProvider implements OnlineLyricsProvider {
    private static final String PROVIDER = "酷狗音乐";
    private static final String REFERER = "https://www.kugou.com/";
    private static final int BASE_SCORE = 30;

    /** 按查询文字搜索歌曲，返回本来源的最佳匹配结果。 */
    @Override
    public Optional<OnlineLyricsResult> search(Track track, Duration duration, LyricsHttp http) {
        List<OnlineLyricsResult> candidates = searchCandidates(track, duration, null, 1, http);
        return candidates.stream().max(Comparator.comparingInt(OnlineLyricsResult::score));
    }

    /** 搜索多条酷狗歌词候选，并尽量保留搜索结果中的有效封面。 */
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
        int pageSize = Math.max(5, Math.min(12, limit * 2));
        JsonArray list = fetchSongs(query, pageSize, http);
        if (list == null || list.isEmpty()) {
            return List.of();
        }

        List<OnlineLyricsResult> results = new ArrayList<>();
        for (JsonElement element : list) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject song = element.getAsJsonObject();
            String hash = GsonHelper.str(song, "FileHash", "filehash", "Hash", "hash");
            if (hash == null) {
                continue;
            }
            String albumId = GsonHelper.str(song, "AlbumID", "album_id", "AlbumId");
            String songName =
                    JsonSupport.stripHtml(
                            GsonHelper.str(song, "SongName", "songname", "FileName", "filename"));
            String singer = JsonSupport.stripHtml(GsonHelper.str(song, "SingerName", "singername"));
            String albumName =
                    JsonSupport.stripHtml(GsonHelper.str(song, "AlbumName", "albumname"));
            long durationSec = GsonHelper.num(song, "Duration", "duration");
            long durationMs = durationSec > 0 ? durationSec * 1000L : 0L;
            String searchArtwork =
                    ArtworkUrlNormalizer.normalize(GsonHelper.str(song, "Image", "image"));

            List<String> lyricsList = new ArrayList<>();
            String playArtwork = null;
            JsonObject playObj = fetchPlayData(hash, albumId, http);
            if (playObj != null) {
                String playLyric = GsonHelper.str(playObj, "lyrics");
                if (playLyric != null) {
                    lyricsList.add(playLyric);
                }
                playArtwork =
                        ArtworkUrlNormalizer.normalize(
                                GsonHelper.str(playObj, "img", "album_img", "Image", "image"));
            }
            String artworkUrl = playArtwork != null ? playArtwork : searchArtwork;
            if (lyricsList.isEmpty()) {
                int candidateMax = limit > 1 ? 2 : 1;
                lyricsList.addAll(downloadLrcCandidates(http, query, duration, hash, candidateMax));
            }

            Set<String> seenText = new LinkedHashSet<>();
            for (String lyric : lyricsList) {
                if (lyric == null || lyric.isBlank() || !seenText.add(lyric.trim())) {
                    continue;
                }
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
                results.add(
                        new OnlineLyricsResult(
                                PROVIDER + "：" + GsonHelper.readableName(songName, singer),
                                lyric,
                                artworkUrl,
                                score,
                                PROVIDER,
                                songName,
                                singer,
                                albumName,
                                durationMs,
                                null));
                if (results.size() >= limit) {
                    return results;
                }
            }
        }
        return results;
    }

    /** 仅检索酷狗专辑封面地址，并清洗 {size} 占位符。 */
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
            String url =
                    ArtworkUrlNormalizer.normalize(
                            GsonHelper.str(element.getAsJsonObject(), "Image", "image"));
            if (url != null) {
                return Optional.of(url);
            }
        }
        return Optional.empty();
    }

    private static JsonArray fetchSongs(String query, int pageSize, LyricsHttp http) {
        try {
            String searchUrl =
                    "https://songsearch.kugou.com/song_search_v2"
                            + "?page=1&pagesize="
                            + pageSize
                            + "&userid=-1&clientver=&platform=WebFilter&tag=em"
                            + "&filter=2&iscorrection=1&privilege_filter=0&keyword="
                            + JsonSupport.encode(query);
            JsonObject root = GsonHelper.parseObject(http.fetch(searchUrl, REFERER));
            if (root == null) {
                return null;
            }
            JsonObject data = GsonHelper.obj(root, "data");
            return GsonHelper.arr(data != null ? data : root, "lists");
        } catch (Exception ignored) {
            return null;
        }
    }

    private static JsonObject fetchPlayData(String hash, String albumId, LyricsHttp http) {
        try {
            StringBuilder url =
                    new StringBuilder(
                                    "https://wwwapi.kugou.com/yy/index.php?r=play/getdata&platid=4&hash=")
                            .append(JsonSupport.encode(hash));
            if (albumId != null && !albumId.isBlank()) {
                url.append("&album_id=").append(JsonSupport.encode(albumId));
            }
            JsonObject root = GsonHelper.parseObject(http.fetch(url.toString(), REFERER));
            JsonObject data = GsonHelper.obj(root, "data");
            return data != null ? data : root;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static List<String> downloadLrcCandidates(
            LyricsHttp http, String query, Duration duration, String hash, int maxCandidates) {
        List<String> lyrics = new ArrayList<>();
        try {
            long millis =
                    duration == null || duration.isNegative() || duration.isZero()
                            ? 0L
                            : duration.toMillis();
            String searchUrl =
                    "https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword="
                            + JsonSupport.encode(query)
                            + "&duration="
                            + millis
                            + "&hash="
                            + JsonSupport.encode(hash);
            JsonObject searchObj = GsonHelper.parseObject(http.fetch(searchUrl, REFERER));
            JsonArray candidates = GsonHelper.arr(searchObj, "candidates");
            if (candidates == null) {
                return lyrics;
            }
            for (JsonElement item : candidates) {
                if (!item.isJsonObject()) {
                    continue;
                }
                JsonObject cand = item.getAsJsonObject();
                String id = GsonHelper.str(cand, "id");
                String accessKey = GsonHelper.str(cand, "accesskey");
                if (id == null || accessKey == null) {
                    continue;
                }
                String downloadUrl =
                        "https://lyrics.kugou.com/download?ver=1&client=pc&fmt=lrc&charset=utf8&id="
                                + JsonSupport.encode(id)
                                + "&accesskey="
                                + JsonSupport.encode(accessKey);
                JsonObject downloadObj = GsonHelper.parseObject(http.fetch(downloadUrl, REFERER));
                String text = JsonSupport.decodeBase64Text(GsonHelper.str(downloadObj, "content"));
                if (text != null && !text.isBlank()) {
                    lyrics.add(text);
                    if (lyrics.size() >= maxCandidates) {
                        break;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return lyrics;
    }
}
