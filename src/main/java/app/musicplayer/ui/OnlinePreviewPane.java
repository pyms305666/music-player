package app.musicplayer.ui;

import app.musicplayer.artwork.ArtworkPresenter;
import app.musicplayer.artwork.ArtworkService;
import app.musicplayer.model.LyricLine;
import app.musicplayer.model.LyricsLookupResult;
import app.musicplayer.model.OnlineTrackInfo;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * 预览拥有独立的文字和封面。播放页留在原处，预览期间照常接收进度和查词结果，
 * 返回时直接显示已更新的播放页，不再用在线结果覆盖播放器的时间轴或缓存。
 */
public final class OnlinePreviewPane extends VBox implements AutoCloseable {
    private final Label title = new Label();
    private final Label subtitle = new Label();
    private final Label words = new Label();
    private final ScrollPane scroll = new ScrollPane(words);
    private final ArtworkPresenter artwork;

    public OnlinePreviewPane(ArtworkService service, Runnable back) {
        super(14);
        setPadding(new Insets(20));
        setMinSize(0, 0);
        getStyleClass().add("online-preview");
        Button done = new Button("返回播放页");
        done.setOnAction(event -> back.run());
        Label hint = new Label("在线预览");
        hint.getStyleClass().add("playback-context-label");
        hint.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(hint, Priority.ALWAYS);
        HBox header = new HBox(10, hint, done);
        header.setAlignment(Pos.CENTER_LEFT);

        ImageView cover = new ImageView();
        cover.setFitWidth(90);
        cover.setFitHeight(90);
        cover.setPreserveRatio(true);
        artwork = new ArtworkPresenter(service, cover);
        title.getStyleClass().add("track-title");
        subtitle.getStyleClass().add("muted-label");
        VBox meta = new VBox(6, title, subtitle);
        meta.setMinWidth(0);
        HBox.setHgrow(meta, Priority.ALWAYS);
        HBox song = new HBox(14, cover, meta);
        song.setAlignment(Pos.CENTER_LEFT);

        words.setWrapText(true);
        words.setMaxWidth(Double.MAX_VALUE);
        words.setPadding(new Insets(12));
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setMinHeight(0);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        getChildren().addAll(header, song, scroll);
        hide();
    }

    public void show(OnlineTrackInfo track) {
        setVisible(true);
        setManaged(true);
        title.setText(track.title());
        subtitle.setText(track.subtitle());
        artwork.show(track.artworkUrl());
        message("正在加载预览歌词…");
    }

    public void display(LyricsLookupResult result) {
        if (result.artworkUrl() != null && !result.artworkUrl().isBlank()) {
            artwork.show(result.artworkUrl());
        }
        var lyrics = result.lyrics();
        message(lyrics.lines().isEmpty() ? lyrics.source() :
                String.join("\n\n", lyrics.lines().stream().map(LyricLine::text).toList()));
    }

    public void message(String value) {
        words.setText(value);
        scroll.setVvalue(0);
    }

    public void hide() {
        setVisible(false);
        setManaged(false);
        artwork.show(null);
    }

    @Override
    public void close() {
        artwork.close();
    }
}
