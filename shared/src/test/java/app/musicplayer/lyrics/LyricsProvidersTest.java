package app.musicplayer.lyrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.musicplayer.model.LyricsLookupResult;
import app.musicplayer.model.OnlineLyricsResult;
import app.musicplayer.model.Track;
import app.musicplayer.util.ArtworkUrlNormalizer;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;

/** 验证不同在线歌词渠道的搜索、编码及歌词响应解析。 */
class LyricsProvidersTest {
    private static final Track TRACK = new Track(Path.of("周杰伦 - 晴天.mp3"));

    /** 用固定响应充当 HTTP 层，离线验证各歌词渠道的解析逻辑。 */
    private static LyricsHttp stub(Map<String, String> responses) {
        return (url, referer) -> {
            for (Map.Entry<String, String> entry : responses.entrySet()) {
                if (url.contains(entry.getKey())) {
                    return entry.getValue();
                }
            }
            throw new IllegalStateException("no stub for " + url);
        };
    }

    /** 验证网易云先搜索歌曲再读取歌词。 */
    @Test
    void neteaseSearchesSongThenFetchesLyric() {
        LyricsHttp http =
                stub(
                        Map.of(
                                "/api/search/get/web",
                                "{\"songs\":[{\"id\":186016,\"name\":\"晴天\",\"artists\":[{\"name\":\"周杰伦\"}],"
                                    + "\"album\":{\"name\":\"叶惠美\",\"picUrl\":\"https://p.example/cover.jpg\"}}]}",
                                "/api/song/lyric",
                                "{\"lrc\":{\"lyric\":\"[00:01.00]刮风这天\"}}"));

        Optional<OnlineLyricsResult> result = new NeteaseMusicProvider().search(TRACK, null, http);

        assertTrue(result.isPresent());
        assertTrue(result.get().rawLyrics().contains("刮风这天"));
        assertTrue(result.get().source().contains("网易云音乐"));
        assertEquals("https://p.example/cover.jpg", result.get().artworkUrl());
    }

    /** 验证 QQ 音乐先搜索歌曲再读取歌词。 */
    @Test
    void qqSearchesSongThenFetchesLyric() {
        LyricsHttp http =
                stub(
                        Map.of(
                                "client_search_cp",
                                "{\"song\":{\"list\":[{\"songmid\":\"0039MnYb0qxYhV\",\"songname\":\"晴天\","
                                    + "\"singer\":[{\"name\":\"周杰伦\"}],\"albummid\":\"002Neh8l0uciQZ\"}]}}",
                                "fcg_query_lyric_new",
                                "{\"lyric\":\"[00:01.00]故事的小黄花\"}"));

        Optional<OnlineLyricsResult> result = new QqMusicProvider().search(TRACK, null, http);

        assertTrue(result.isPresent());
        assertTrue(result.get().rawLyrics().contains("故事的小黄花"));
        assertTrue(result.get().source().contains("QQ音乐"));
        assertNotNull(result.get().artworkUrl());
        assertTrue(result.get().artworkUrl().contains("002Neh8l0uciQZ"));
    }

    /** 验证酷狗从播放信息读取歌词。 */
    @Test
    void kugouReadsLyricFromPlayData() {
        LyricsHttp http =
                stub(
                        Map.of(
                                "song_search_v2",
                                "{\"data\":{\"lists\":[{\"FileHash\":\"AAAA\",\"AlbumID\":\"1293\",\"SongName\":\"晴天\","
                                    + "\"SingerName\":\"周杰伦\",\"Image\":\"http://img.example/x.jpg\"}]}}",
                                "play/getdata",
                                "{\"lyrics\":\"[00:01.00]刮风这天\"}"));

        Optional<OnlineLyricsResult> result = new KugouMusicProvider().search(TRACK, null, http);

        assertTrue(result.isPresent());
        assertTrue(result.get().rawLyrics().contains("刮风这天"));
        assertTrue(result.get().source().contains("酷狗音乐"));
    }

    /** 验证酷狗播放信息没有歌词时转向歌词下载接口。 */
    @Test
    void kugouFallsBackToLyricsDownloadWhenPlayDataEmpty() {
        String encoded =
                Base64.getEncoder()
                        .encodeToString("[00:01.00]备用歌词".getBytes(StandardCharsets.UTF_8));
        LyricsHttp http =
                stub(
                        Map.of(
                                "song_search_v2",
                                "{\"data\":{\"lists\":[{\"FileHash\":\"AAAA\",\"AlbumID\":\"1293\",\"SongName\":\"晴天\","
                                    + "\"SingerName\":\"周杰伦\"}]}}",
                                "play/getdata",
                                "{}",
                                "lyrics.kugou.com/search",
                                "{\"candidates\":[{\"id\":\"123\",\"accesskey\":\"KEY\"}]}",
                                "lyrics.kugou.com/download",
                                "{\"content\":\"" + encoded + "\"}"));

        Optional<OnlineLyricsResult> result = new KugouMusicProvider().search(TRACK, null, http);

        assertTrue(result.isPresent());
        assertTrue(result.get().rawLyrics().contains("备用歌词"));
    }

    /** 验证 LRCLIB 优先选择同步歌词。 */
    @Test
    void lrclibPrefersSyncedOverPlainLyrics() {
        LyricsHttp http =
                stub(
                        Map.of(
                                "/api/search",
                                "[{\"trackName\":\"Other\",\"artistName\":\"X\",\"syncedLyrics\":\"\",\"plainLyrics\":\"plain\","
                                    + "},{\"trackName\":\"晴天\",\"artistName\":\"周杰伦\","
                                    + "\"syncedLyrics\":\"[00:01.00]lrc-line\",\"plainLyrics\":\"plain2\"}]"));

        Optional<OnlineLyricsResult> result = new LrclibLyricsProvider().search(TRACK, null, http);

        assertTrue(result.isPresent());
        assertTrue(result.get().rawLyrics().contains("lrc-line"));
        assertTrue(result.get().source().contains("LRCLIB"));
    }

    /** 验证 LRCLIB 没有候选时返回空结果。 */
    @Test
    void lrclibReturnsEmptyWhenNoCandidates() {
        LyricsHttp http = stub(Map.of("/api/search", "[]"));

        assertTrue(new LrclibLyricsProvider().search(TRACK, null, http).isEmpty());
    }

    /** 验证封面地址规范化：修复酷狗模板、升级 HTTPS、拒绝默认占位图、保留本地回环地址。 */
    @Test
    void artworkUrlNormalizerHandlesTemplatesPlaceholdersAndLoopback() {
        assertEquals(
                "https://imge.kugou.com/stdmusic/400/20250812/cover.jpg",
                ArtworkUrlNormalizer.normalize(
                        "http://imge.kugou.com/stdmusic/{size}/20250812/cover.jpg"));
        assertEquals(
                "https://p1.music.126.net/abc/123.jpg",
                ArtworkUrlNormalizer.normalize("http://p1.music.126.net/abc/123.jpg"));
        assertEquals(
                "https://is1-ssl.mzstatic.com/image/thumb/a/600x600bb.jpg",
                ArtworkUrlNormalizer.normalize(
                        "https://is1-ssl.mzstatic.com/image/thumb/a/100x100bb.jpg"));
        assertNull(
                ArtworkUrlNormalizer.normalize(
                        "https://p1.music.126.net/6y-UleORITEDbvrOLV0Q8A==/5639395138885805.jpg"));
        assertEquals(
                "http://127.0.0.1:8080/cover.png",
                ArtworkUrlNormalizer.normalize("http://127.0.0.1:8080/cover.png"));
        assertNull(ArtworkUrlNormalizer.normalize("not a valid url"));
    }

    /** 验证网易云能跳过嵌套 album.artist.id=0 陷阱，从 cloudsearch/song/detail 提取封面并生成双语候选。 */
    @Test
    void neteaseHandlesNestedArtistZeroIdAndGeneratesBilingualCandidates() {
        LyricsHttp http =
                stub(
                        Map.of(
                                "/api/cloudsearch/pc",
                                "{\"result\":{\"songs\":[{\"id\":150561,\"name\":\"蝴蝶\",\"dt\":283200,"
                                    + "\"ar\":[{\"id\":0,\"name\":\"陶喆\"}],"
                                    + "\"al\":{\"id\":15190,\"name\":\"黑色柳丁\"}}]}}",
                                "/api/song/detail",
                                "{\"songs\":[{\"id\":150561,\"album\":{\"picUrl\":\"http://p1.music.126.net/FLIHPqpkfUBimQZB370agQ==/109.jpg\"}}]}",
                                "/api/song/lyric",
                                "{\"lrc\":{\"lyric\":\"[00:01.00]When the world\\n[00:05.00]Like a butterfly\"},"
                                    + "\"tlyric\":{\"lyric\":\"[00:01.00]当这世界\\n[00:05.00]像一只蝴蝶\"}}"));

        List<OnlineLyricsResult> candidates =
                new NeteaseMusicProvider()
                        .searchCandidates(new Track(Path.of("陶喆 - 蝴蝶.mp3")), null, null, 4, http);

        assertEquals(2, candidates.size());
        assertEquals("网易云音乐", candidates.get(0).providerName());
        assertEquals("黑色柳丁", candidates.get(0).albumName());
        assertEquals(
                "https://p1.music.126.net/FLIHPqpkfUBimQZB370agQ==/109.jpg",
                candidates.get(0).artworkUrl());
        assertTrue(candidates.get(1).source().contains("双语"));
        assertTrue(candidates.get(1).rawLyrics().contains("When the world / 当这世界"));
    }

    /** 验证 QQ 音乐通过 musicu.fcg 提取歌曲 mid、800px 专辑封面及多版本候选。 */
    @Test
    void qqParsesMusicuSearchWithCoverAndCandidates() {
        LyricsHttp http =
                stub(
                        Map.of(
                                "u.y.qq.com/cgi-bin/musicu.fcg",
                                "{\"req\":{\"data\":{\"body\":{\"song\":{\"list\":[{\"mid\":\"000xg5lw0AoTVP\",\"name\":\"明年今日\","
                                    + "\"interval\":205,\"singer\":[{\"name\":\"陈奕迅\"}],"
                                    + "\"album\":{\"mid\":\"003yuBdQ0Vmcub\",\"name\":\"The Line-Up\"}}]}}}}}",
                                "fcg_query_lyric_new",
                                "{\"lyric\":\"[00:10.00]若这一束吊灯倾泻下来\"}"));

        List<OnlineLyricsResult> candidates =
                new QqMusicProvider()
                        .searchCandidates(
                                new Track(Path.of("陈奕迅 - 十年.mp3")),
                                null,
                                "陈奕迅 明年今日",
                                4,
                                http);

        assertEquals(1, candidates.size());
        assertEquals("QQ音乐", candidates.get(0).providerName());
        assertEquals("The Line-Up", candidates.get(0).albumName());
        assertEquals(
                "https://y.gtimg.cn/music/photo_new/T002R800x800M000003yuBdQ0Vmcub.jpg?max_age=2592000",
                candidates.get(0).artworkUrl());
        assertTrue(candidates.get(0).previewText().contains("若这一束吊灯倾泻下来"));
    }

    /** 验证酷狗 play/getdata 受限回退歌词接口时仍能清洗并返回搜索结果中的 {size} 封面。 */
    @Test
    void kugouNormalizesTemplateArtworkWhenPlayDataRestricted() {
        String encoded =
                Base64.getEncoder()
                        .encodeToString("[00:12.00]海阔天空".getBytes(StandardCharsets.UTF_8));
        LyricsHttp http =
                stub(
                        Map.of(
                                "song_search_v2",
                                "{\"data\":{\"lists\":[{\"FileHash\":\"BBBB\",\"AlbumID\":\"888\",\"SongName\":\"海阔天空\","
                                    + "\"SingerName\":\"Beyond\",\"AlbumName\":\"乐与怒\",\"Duration\":326,"
                                    + "\"Image\":\"http://imge.kugou.com/stdmusic/{size}/20250812/a.jpg\"}]}}",
                                "play/getdata",
                                "{\"data\":[],\"status\":0,\"err_code\":20010}",
                                "lyrics.kugou.com/search",
                                "{\"candidates\":[{\"id\":\"123\",\"accesskey\":\"KEY\"}]}",
                                "lyrics.kugou.com/download",
                                "{\"content\":\"" + encoded + "\"}"));

        Optional<OnlineLyricsResult> result =
                new KugouMusicProvider()
                        .search(new Track(Path.of("Beyond - 海阔天空.mp3")), null, http);

        assertTrue(result.isPresent());
        assertEquals(
                "https://imge.kugou.com/stdmusic/400/20250812/a.jpg",
                result.get().artworkUrl());
        assertEquals("乐与怒", result.get().albumName());
    }

    /** 验证 LRCLIB 支持多语种自由关键词搜索与去重。 */
    @Test
    void lrclibSupportsMultilingualCustomQueryAndDeduplication() {
        LyricsHttp http =
                stub(
                        Map.of(
                                "lrclib.net/api/search?q=",
                                "[{\"trackName\":\"Lemon\",\"artistName\":\"Kenshi Yonezu\",\"albumName\":\"STRAY SHEEP\",\"duration\":255,"
                                    + "\"syncedLyrics\":\"[00:02.00]夢ならばどれほどよかったでしょう\"},"
                                    + "{\"trackName\":\"Lemon\",\"artistName\":\"米津玄師\",\"duration\":255,"
                                    + "\"syncedLyrics\":\"[00:02.00]夢ならばどれほどよかったでしょう\"},"
                                    + "{\"trackName\":\"Lemon (English Ver.)\",\"artistName\":\"Cover\",\"duration\":255,"
                                    + "\"plainLyrics\":\"If it were all a dream\"}]"));

        List<OnlineLyricsResult> candidates =
                new LrclibLyricsProvider()
                        .searchCandidates(
                                new Track(Path.of("米津玄師 - Lemon.mp3")),
                                null,
                                "Lemon 米津玄師",
                                5,
                                http);

        assertEquals(2, candidates.size());
        assertTrue(candidates.get(0).isTimed());
    }

    /** 验证 iTunes 全球封面兜底可匹配外语歌曲并升级为 600px 封面。 */
    @Test
    void itunesProvidesGlobalArtworkFallback() {
        LyricsHttp http =
                stub(
                        Map.of(
                                "itunes.apple.com/search",
                                "{\"results\":[{\"trackName\":\"Shape of You\",\"artistName\":\"Ed Sheeran\","
                                    + "\"artworkUrl100\":\"http://is1-ssl.mzstatic.com/image/thumb/x/100x100bb.jpg\"}]}"));

        Optional<String> url =
                new ItunesArtworkProvider()
                        .searchArtwork(new Track(Path.of("Ed Sheeran - Shape of You.mp3")), null, http);

        assertEquals(
                Optional.of("https://is1-ssl.mzstatic.com/image/thumb/x/600x600bb.jpg"),
                url);
    }

    /** 验证协调器在 LRCLIB 命中无封面歌词时从 iTunes 自动补齐封面，并能并行汇聚多渠道候选。 */
    @Test
    void coordinatorFillsMissingArtworkAndAggregatesParallelCandidates() {
        OnlineLyricsProvider lrclibOnly =
                new OnlineLyricsProvider() {
                    @Override
                    public Optional<OnlineLyricsResult> search(
                            Track track, java.time.Duration duration, LyricsHttp http) {
                        return Optional.of(
                                new OnlineLyricsResult(
                                        "LRCLIB：Lemon",
                                        "[00:01.00]夢ならば",
                                        null,
                                        45,
                                        "LRCLIB",
                                        "Lemon",
                                        "米津玄師",
                                        "STRAY SHEEP",
                                        255000L,
                                        null));
                    }
                };
        OnlineLyricsProvider cantoneseProvider =
                new OnlineLyricsProvider() {
                    @Override
                    public Optional<OnlineLyricsResult> search(
                            Track track, java.time.Duration duration, LyricsHttp http) {
                        return Optional.empty();
                    }

                    @Override
                    public List<OnlineLyricsResult> searchCandidates(
                            Track track,
                            java.time.Duration duration,
                            String customQuery,
                            int limit,
                            LyricsHttp http) {
                        return List.of(
                                new OnlineLyricsResult(
                                        "QQ音乐：明年今日",
                                        "[00:02.00]若这一束吊灯倾泻下来",
                                        "https://y.gtimg.cn/music/photo_new/T002R800x800M000ABC.jpg",
                                        80,
                                        "QQ音乐",
                                        "明年今日",
                                        "陈奕迅",
                                        "The Line-Up",
                                        205000L,
                                        null));
                    }
                };
        LyricsHttp http =
                stub(
                        Map.of(
                                "itunes.apple.com/search",
                                "{\"results\":[{\"trackName\":\"Lemon\",\"artistName\":\"米津玄師\","
                                    + "\"artworkUrl100\":\"https://is1-ssl.mzstatic.com/image/thumb/y/100x100bb.jpg\"}]}"));

        OnlineLyricsCoordinator coordinator =
                new OnlineLyricsCoordinator(
                        List.of(lrclibOnly, cantoneseProvider), new ItunesArtworkProvider());

        Optional<LyricsLookupResult> best =
                coordinator.searchBest(new Track(Path.of("米津玄師 - Lemon.mp3")), null, http);
        assertTrue(best.isPresent());
        assertEquals(
                "https://is1-ssl.mzstatic.com/image/thumb/y/600x600bb.jpg",
                best.get().artworkUrl());

        var pool = Executors.newFixedThreadPool(2);
        try {
            List<OnlineLyricsResult> all =
                    coordinator.searchAllCandidates(
                            new Track(Path.of("陈奕迅 - 十年.mp3")), null, "十年 明年今日", 4, http, pool);
            assertEquals(2, all.size());
            assertEquals("QQ音乐", all.get(0).providerName());
        } finally {
            pool.shutdownNow();
        }
    }

    /** 验证 LrcParser 预览文本会跳过词曲作者行并提取前两句歌词。 */
    @Test
    void lrcParserPreviewSkipsCreditLines() {
        String lrc =
                "[00:00.00]作词：黄伟文\n"
                        + "[00:01.00]作曲：陈小霞\n"
                        + "[00:10.00]头沾湿 无可避免\n"
                        + "[00:14.00]伦敦总依恋雨点\n";
        assertEquals("头沾湿 无可避免 / 伦敦总依恋雨点", LrcParser.previewText(lrc));
    }
}
