package app.musicplayer.playlist;

import app.musicplayer.online.PlaylistImportService;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 共享歌单工作区。组织持久化、文件状态刷新、候选匹配与下载任务，并通过后台工作队列协调操作。 Serial background edits; all file checks and
 * database work are outside the UI thread.
 */
public final class PlaylistWorkspace implements AutoCloseable {
    public final PlaylistStore store;
    public final PlaylistDownloads downloads;
    private final Executor ui;
    private final PlaylistImportService importer = new PlaylistImportService();
    private final ExecutorService io =
            Executors.newSingleThreadExecutor(r -> new Thread(r, "playlist-library"));

    /** 初始化本类型的状态和依赖；生命周期与资源归属见类型说明。 */
    public PlaylistWorkspace(
            PlaylistStore store, Path scratch, PlaylistDownloads.Publisher publisher, Executor ui) {
        this.store = store;
        this.ui = ui;
        downloads = new PlaylistDownloads(store, scratch, publisher, ui);
    }

    /** 提交歌单工作区后台操作，将结果交给指定的界面执行器。 */
    public <T> CompletableFuture<T> work(Supplier<T> operation) {
        return CompletableFuture.supplyAsync(operation, io);
    }

    /** 读取或解析当前工作所需的数据。 */
    public CompletableFuture<NamedPlaylist> read(String link) {
        return work(() -> importer.load(link));
    }

    /** 读取已保存的歌单列表。 */
    public CompletableFuture<List<NamedPlaylist>> list() {
        return work(store::loadPlaylists);
    }

    /**
     * 一个歌单页面持有一个刷新器，状态只在 UI 线程读写。下载状态通知密集时，正在读取的
     * 快照先用于显示进度，期间收到的所有通知只触发一次补读，确保最终状态也能到达页面。
     */
    public final class ListRefresh {
        private final BiConsumer<List<NamedPlaylist>, Throwable> display;
        private CompletableFuture<List<NamedPlaylist>> reading;
        private boolean visible, pending;
        private final Consumer<String> changed =
                id -> {
                    if (reading == null) reload();
                    else pending = true;
                };

        public ListRefresh(BiConsumer<List<NamedPlaylist>, Throwable> display) {
            this.display = display;
        }

        /** 页面可见后接收下载状态，初次读取由页面在文件检查结束后发起。 */
        public void start() {
            visible = true;
            downloads.listen(changed);
        }

        /** 离开时丢弃旧快照和补读请求，下载本身继续运行。 */
        public void stop() {
            downloads.unlisten(changed);
            visible = false;
            reading = null;
            pending = false;
        }

        /** 用户编辑、导入后主动刷新时直接取新快照，之前排队的结果不得覆盖用户的新选择。 */
        public void reload() {
            if (!visible) return;
            pending = false;
            var request = list();
            reading = request;
            request.whenCompleteAsync(
                    (values, error) -> {
                        if (request != reading) return;
                        reading = null;
                        if (pending) reload();
                        display.accept(values, error);
                    },
                    ui);
        }
    }

    /** 检查歌单条目的位置可读性并刷新本地或缺失状态。 */
    public CompletableFuture<Void> refreshFiles(PlaylistFiles files) {
        return work(
                () -> {
                    Map<String, Boolean> readable = new HashMap<>();
                    for (var p : store.loadPlaylists())
                        if (!downloads.active(p.id()))
                            for (var e : p.entries()) {
                                if (e.state() == NamedPlaylist.State.READY
                                        && !readable.computeIfAbsent(e.location(), files::readable))
                                    store.updatePlaylistEntry(
                                            p.id(),
                                            e.pendingCopy(NamedPlaylist.State.MISSING)
                                                    .status(
                                                            NamedPlaylist.State.MISSING,
                                                            "本地文件已失效"));
                                else if (e.state() == NamedPlaylist.State.WAITING
                                        || e.state() == NamedPlaylist.State.DOWNLOADING)
                                    store.updatePlaylistEntry(
                                            p.id(),
                                            e.status(
                                                    NamedPlaylist.State.CANCELLED, "上次任务中断，可继续下载"));
                            }
                    return null;
                });
    }

    /** 保存当前数据或歌单状态，随后通知界面结果。 */
    public CompletableFuture<NamedPlaylist> save(NamedPlaylist incoming, String existingId) {
        return work(
                () -> {
                    if (existingId != null && downloads.active(existingId))
                        throw new IllegalStateException("请先取消该歌单的下载任务再更新");
                    synchronized (store) {
                        NamedPlaylist playlist = incoming;
                        if (existingId != null) {
                            var existing = store.findPlaylist(existingId).orElseThrow();
                            Map<String, ArrayDeque<NamedPlaylist.Entry>> old = new HashMap<>();
                            // 缺主 ID 的条目无法跨导入确认身份，沿用新行的独立 ID。
                            for (var e : existing.entries()) {
                                if (e.track().hasPrimaryId())
                                    old.computeIfAbsent(e.track().identity(), k -> new ArrayDeque<>())
                                            .add(e);
                            }
                            List<NamedPlaylist.Entry> merged = new ArrayList<>();
                            for (var e : incoming.entries()) {
                                var candidates = old.get(e.track().identity());
                                var prior = candidates == null ? null : candidates.poll();
                                if (prior != null)
                                    e =
                                            new NamedPlaylist.Entry(
                                                    prior.id(),
                                                    e.track(),
                                                    e.durationMillis(),
                                                    e.location(),
                                                    e.state(),
                                                    e.message(),
                                                    e.downloadTrack(),
                                                    e.userSelectedVersion());
                                merged.add(e);
                            }
                            playlist =
                                    incoming.configured(
                                                    existingId,
                                                    incoming.name(),
                                                    incoming.directory(),
                                                    incoming.recursive())
                                            .withEntries(merged);
                        }
                        store.savePlaylist(playlist);
                        return playlist;
                    }
                });
    }

    /** 查找歌单或为歌单歌曲产生可选择的下载候选。 */
    public CompletableFuture<List<app.musicplayer.model.OnlineTrackInfo>> candidates(
            NamedPlaylist.Entry entry) {
        return work(() -> downloads.candidates(entry));
    }

    /** 修改已保存歌单并保留其身份和顺序。 */
    public CompletableFuture<Void> edit(
            String id, java.util.function.UnaryOperator<NamedPlaylist> change) {
        return work(
                () -> {
                    if (downloads.active(id)) throw new IllegalStateException("请先取消该歌单的下载任务再编辑");
                    synchronized (store) {
                        store.savePlaylist(change.apply(store.findPlaylist(id).orElseThrow()));
                    }
                    return null;
                });
    }

    /** 删除当前选中对象，并处理对应持久化和界面状态。 */
    public CompletableFuture<Void> delete(String id) {
        return work(
                () -> {
                    if (downloads.active(id)) throw new IllegalStateException("请先取消该歌单的下载任务再删除");
                    store.deletePlaylist(id);
                    return null;
                });
    }

    /** 停止接收新工作，等待或取消本组件持有的任务并释放资源。 */
    public CompletableFuture<Void> shutdown() {
        importer.close();
        io.shutdown();
        return downloads
                .shutdown()
                .thenRunAsync(
                        () -> {
                            boolean interrupted = false;
                            while (!io.isTerminated())
                                try {
                                    io.awaitTermination(5, TimeUnit.SECONDS);
                                } catch (InterruptedException e) {
                                    interrupted = true;
                                }
                            if (interrupted) Thread.currentThread().interrupt();
                        });
    }

    /** 结束本组件或句柄的使用；具体资源归属见所属类型的说明。 */
    @Override
    public void close() {
        shutdown();
    }
}
