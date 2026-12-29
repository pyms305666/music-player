package app.musicplayer.lyrics;

import app.musicplayer.data.MusicDatabase;
import app.musicplayer.model.Lyrics;
import app.musicplayer.model.LyricsLookupResult;
import app.musicplayer.model.OnlineLyricsResult;
import app.musicplayer.model.Track;
import app.musicplayer.util.ArtworkUrlNormalizer;
import app.musicplayer.util.Hashing;
import app.musicplayer.util.LatestRequest;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** 桌面歌词与封面获取、缓存及多版本候选检索服务。自动修复历史空封面或失效模板地址，用 LatestRequest 管理异步查询。 */
public final class LyricsService implements AutoCloseable {
    private static final int CANDIDATES_PER_PROVIDER = 4;

    private final LatestRequest<LyricsLookupResult> requests = new LatestRequest<>();
    private final LatestRequest<List<OnlineLyricsResult>> candidateRequests = new LatestRequest<>();
    private final MusicDatabase database;
    private final Path lyricsCacheDir;
    private final OnlineLyricsCoordinator coordinator;
    // 记录发起自动查询时用户已经选到的版本。界面丢弃旧回调并不能阻止后台线程写库。
    private volatile long selectionVersion;
    private final ThreadLocal<Long> lookupDeadline = new ThreadLocal<>();
    private final HttpClient httpClient =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private final ExecutorService executor =
            Executors.newFixedThreadPool(
                    2,
                    runnable -> {
                        Thread thread = new Thread(runnable, "lyrics-search");
                        thread.setDaemon(true);
                        return thread;
                    });
    private final ExecutorService candidatePool =
            Executors.newFixedThreadPool(
                    4,
                    runnable -> {
                        Thread thread = new Thread(runnable, "lyrics-candidates");
                        thread.setDaemon(true);
                        return thread;
                    });

    /** 桌面端用 java.net.http 实现 LyricsHttp；Android 端注入 CrawlerSession 实现。 */
    private final LyricsHttp lyricsHttp =
            new LyricsHttp() {
                /** 通过共享 HTTP 会话读取指定地址的响应文本。 */
                @Override
                public String fetch(String url, String referer) throws Exception {
                    Long limit = lookupDeadline.get();
                    long remaining =
                            limit == null
                                    ? TimeUnit.SECONDS.toNanos(12)
                                    : limit - System.nanoTime();
                    if (remaining <= 0) {
                        throw new java.util.concurrent.TimeoutException(
                                "Lyrics lookup deadline expired");
                    }
                    HttpRequest request =
                            HttpRequest.newBuilder(URI.create(url))
                                    .timeout(
                                            Duration.ofNanos(
                                                    Math.min(
                                                            TimeUnit.SECONDS.toNanos(12),
                                                            remaining)))
                                    .header("User-Agent", "Mozilla/5.0 SimpleMusicPlayer/1.0")
                                    .header("Referer", referer)
                                    .GET()
                                    .build();
                    HttpResponse<String> response;
                    try {
                        response =
                                httpClient.send(
                                        request,
                                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                    } catch (InterruptedException cancelled) {
                        Thread.currentThread().interrupt();
                        throw cancelled;
                    }
                    if (response.statusCode() < 200 || response.statusCode() >= 300) {
                        throw new IllegalStateException("HTTP " + response.statusCode());
                    }
                    return response.body();
                }
            };

    /** 初始化桌面歌词服务，使用默认四渠道歌词查询与 iTunes 封面兜底。 */
    public LyricsService(MusicDatabase database, Path lyricsCacheDir) {
        this(database, lyricsCacheDir, new OnlineLyricsCoordinator());
    }

    /** 允许测试注入可控协调器，离线验证缓存自愈与候选应用逻辑。 */
    LyricsService(
            MusicDatabase database, Path lyricsCacheDir, OnlineLyricsCoordinator coordinator) {
        this.database = database;
        this.lyricsCacheDir = lyricsCacheDir;
        this.coordinator = Objects.requireNonNull(coordinator);
        try {
            Files.createDirectories(lyricsCacheDir);
        } catch (IOException ignored) {
        }
    }

    /** 按桌面本地文件、缓存及在线规则取得歌词与封面，并对缺失或失效封面进行后台补全。 */
    public CompletableFuture<LyricsLookupResult> findLyrics(Track track, Duration duration) {
        long version = selectionVersion;
        return requests.submit(
                executor,
                () -> {
                    var cached = database.loadLyricsLookup(track);
                    if (cached.isPresent()) {
                        LyricsLookupResult entry = cached.get();
                        String normalizedArtwork = ArtworkUrlNormalizer.normalize(entry.artworkUrl());
                        if (normalizedArtwork != null) {
                            if (!normalizedArtwork.equals(entry.artworkUrl())) {
                                cacheLookup(version, track, entry.lyrics(), normalizedArtwork, false);
                            }
                            return new LyricsLookupResult(entry.lyrics(), normalizedArtwork);
                        }
                        String healedArtwork = healArtwork(track);
                        if (healedArtwork != null) {
                            cacheLookup(version, track, entry.lyrics(), healedArtwork, false);
                        }
                        return new LyricsLookupResult(entry.lyrics(), healedArtwork);
                    }
                    Optional<Lyrics> local = readLocalLyrics(track);
                    if (local.isEmpty()) {
                        local = readCachedLyrics(track);
                    }
                    if (local.isPresent()) {
                        Lyrics lyrics = local.get();
                        String artworkUrl = healArtwork(track);
                        cacheLookup(version, track, lyrics, artworkUrl, false);
                        return new LyricsLookupResult(lyrics, artworkUrl);
                    }
                    return lookupAndCache(track, duration, version);
                });
    }

    /** 在后台跳过缓存重新查询在线歌词与封面。 */
    public CompletableFuture<LyricsLookupResult> searchOnlineAsync(Track track, Duration duration) {
        long version = selectionVersion;
        return requests.submit(executor, () -> lookupAndCache(track, duration, version));
    }

    /** 并行检索多渠道多版本候选歌词，供用户选择粤语/国语/外语/Live 等不同版本。 */
    public CompletableFuture<List<OnlineLyricsResult>> searchCandidatesAsync(
            Track track, Duration duration, String customQuery) {
        return candidateRequests.submit(
                executor,
                () -> {
                    lookupDeadline.set(System.nanoTime() + TimeUnit.SECONDS.toNanos(12));
                    try {
                        return coordinator.searchAllCandidates(
                                track,
                                duration,
                                customQuery,
                                CANDIDATES_PER_PROVIDER,
                                lyricsHttp,
                                candidatePool);
                    } finally {
                        lookupDeadline.remove();
                    }
                });
    }

    /** 应用用户选中的歌词版本并持久化到数据库与文件缓存（若候选无封面则保留原封面）。 */
    public synchronized LyricsLookupResult applySelectedCandidate(
            Track track, OnlineLyricsResult candidate) {
        Objects.requireNonNull(track, "track");
        Objects.requireNonNull(candidate, "candidate");
        Lyrics lyrics = LrcParser.parse("联网歌词：" + candidate.source(), candidate.rawLyrics());
        String artworkUrl = candidate.normalizedArtworkUrl();
        database.saveLyrics(track, lyrics, artworkUrl);
        saveCachedLyrics(track, lyrics);
        selectionVersion++;
        return new LyricsLookupResult(lyrics, artworkUrl);
    }

    /**
     * 只有写入阶段与手选操作串行，网络查询不占锁。慢查询晚到时一并跳过 SQLite 和 .lrc，
     * 包括用旧歌词补封面的路径。读取本地歌词或修补封面时仍只更新数据库。
     */
    private synchronized void cacheLookup(
            long version, Track track, Lyrics lyrics, String artworkUrl, boolean writeFile) {
        if (version != selectionVersion || Thread.currentThread().isInterrupted()) return;
        database.saveLyrics(track, lyrics, artworkUrl);
        if (writeFile) saveCachedLyrics(track, lyrics);
    }

    /** 查询在线歌词并把有效结果保存到缓存。 */
    private LyricsLookupResult lookupAndCache(Track track, Duration duration, long version) {
        lookupDeadline.set(System.nanoTime() + TimeUnit.SECONDS.toNanos(15));
        try {
            Optional<LyricsLookupResult> result = coordinator.searchBest(track, duration, lyricsHttp);
            if (Thread.currentThread().isInterrupted()) {
                throw new java.util.concurrent.CancellationException();
            }
            result.ifPresent(
                    found -> cacheLookup(version, track, found.lyrics(), found.artworkUrl(), true));
            return result.orElseGet(
                    () -> LyricsLookupResult.lyricsOnly(Lyrics.empty("没有找到歌词，正在后台继续搜索")));
        } finally {
            lookupDeadline.remove();
        }
    }

    private String healArtwork(Track track) {
        if (track == null) {
            return null;
        }
        lookupDeadline.set(System.nanoTime() + TimeUnit.SECONDS.toNanos(6));
        try {
            return coordinator.findArtwork(track, null, lyricsHttp).orElse(null);
        } catch (Exception ignored) {
            return null;
        } finally {
            lookupDeadline.remove();
        }
    }

    /** 读取音频旁的同名 .lrc 文件，缺失时允许继续查询。 */
    private Optional<Lyrics> readLocalLyrics(Track track) {
        Path audioPath = track.path();
        String fileName = audioPath.getFileName().toString();
        int dot = fileName.lastIndexOf('.');
        if (dot <= 0) {
            return Optional.empty();
        }

        Path lrcPath = audioPath.resolveSibling(fileName.substring(0, dot) + ".lrc");
        if (!Files.isRegularFile(lrcPath)) {
            return Optional.empty();
        }

        try {
            String content = readLyricsText(lrcPath);
            return Optional.of(LrcParser.parse("本地歌词：" + lrcPath.getFileName(), content));
        } catch (IOException ignored) {
            return Optional.empty();
        }
    }

    /** 从数据库及歌词文件缓存读取已有结果。 */
    private Optional<Lyrics> readCachedLyrics(Track track) {
        Path cachePath = lyricsCachePath(track);
        if (!Files.isRegularFile(cachePath)) {
            return Optional.empty();
        }
        try {
            String content = Files.readString(cachePath, StandardCharsets.UTF_8);
            return Optional.of(LrcParser.parse("缓存歌词：" + cachePath.getFileName(), content));
        } catch (IOException ignored) {
            return Optional.empty();
        }
    }

    /** 保存歌词缓存及封面关联，供后续播放复用。 */
    private void saveCachedLyrics(Track track, Lyrics lyrics) {
        if (track == null
                || lyrics == null
                || lyrics.rawText() == null
                || lyrics.rawText().isBlank()) {
            return;
        }
        try {
            Files.createDirectories(lyricsCacheDir);
            Files.writeString(lyricsCachePath(track), lyrics.rawText(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    /** 根据歌曲身份生成歌词缓存文件位置。 */
    private Path lyricsCachePath(Track track) {
        String key = Hashing.sha1(track.path().toAbsolutePath().normalize().toString());
        return lyricsCacheDir.resolve(key + ".lrc");
    }

    /** 优先严格解码 UTF-8，旧中文歌词再使用 GB18030。 */
    private String readLyricsText(Path path) throws IOException {
        byte[] bytes = Files.readAllBytes(path);
        try {
            return StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException ignored) {
            return Charset.forName("GB18030").decode(ByteBuffer.wrap(bytes)).toString();
        }
    }

    /** 结束本组件或句柄的使用；具体资源归属见所属类型的说明。 */
    @Override
    public void close() {
        requests.close();
        candidateRequests.close();
        executor.shutdownNow();
        candidatePool.shutdownNow();
    }
}
