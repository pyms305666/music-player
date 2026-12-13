package app.musicplayer.ui;

import app.musicplayer.lyrics.LyricsMatching;
import app.musicplayer.model.OnlineLyricsResult;
import app.musicplayer.model.Track;
import app.musicplayer.util.JsonSupport;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Function;

/** 桌面端多版本歌词选择弹窗：并行汇聚四家渠道候选，支持自定义关键词搜寻粤语/国语/外语/Live 等版本并预览首两句歌词。 */
public final class LyricsPickerDialog {
    private LyricsPickerDialog() {}

    /** 打开模态窗口展示并筛选当前歌曲的多渠道歌词候选。 */
    public static void show(
            Stage owner,
            Track track,
            Function<String, CompletableFuture<List<OnlineLyricsResult>>> searchAction,
            Consumer<OnlineLyricsResult> onApply) {
        if (track == null) {
            return;
        }
        Stage dialog = new Stage();
        dialog.initOwner(owner);
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.setTitle("选择歌词版本");
        dialog.setMinWidth(520);
        dialog.setMinHeight(460);

        Label heading = new Label("选择歌词版本");
        heading.getStyleClass().add("playlist-heading");
        String subtitleText =
                track.artist() == null || track.artist().isBlank() || "未知歌手".equals(track.artist())
                        ? track.title()
                        : track.artist() + " - " + track.title();
        Label subtitle = new Label(subtitleText);
        subtitle.getStyleClass().add("muted-label");

        TextField queryField = new TextField(JsonSupport.queryText(track));
        queryField.setPromptText("输入歌名、歌手、语种（如 粤语 / 国语 / English / 日语）");
        HBox.setHgrow(queryField, Priority.ALWAYS);

        Button searchButton = new Button("搜索");
        searchButton.getStyleClass().add("primary-button");

        ProgressIndicator spinner = new ProgressIndicator();
        spinner.setPrefSize(20, 20);
        spinner.setMaxSize(20, 20);
        spinner.setVisible(false);
        spinner.setManaged(false);

        HBox searchRow = new HBox(8, queryField, searchButton, spinner);
        searchRow.setAlignment(Pos.CENTER_LEFT);

        Label statusLabel = new Label("正在搜索多渠道歌词候选...");
        statusLabel.getStyleClass().add("muted-label");

        ObservableList<OnlineLyricsResult> items = FXCollections.observableArrayList();
        ListView<OnlineLyricsResult> listView = new ListView<>(items);
        listView.getStyleClass().add("playlist-entries");
        listView.getSelectionModel().setSelectionMode(SelectionMode.SINGLE);
        listView.setPlaceholder(new Label("没有找到匹配的歌词候选，可尝试修改关键词重搜"));
        VBox.setVgrow(listView, Priority.ALWAYS);

        Button applyButton = new Button("应用选中歌词");
        applyButton.getStyleClass().add("primary-button");
        applyButton.setDisable(true);
        Button closeButton = new Button("关闭");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox footer = new HBox(10, statusLabel, spacer, applyButton, closeButton);
        footer.getStyleClass().add("playlist-footer");
        footer.setAlignment(Pos.CENTER_LEFT);

        listView.setCellFactory(ignored -> new CandidateCell());
        listView.getSelectionModel()
                .selectedItemProperty()
                .addListener((obs, oldVal, selected) -> applyButton.setDisable(selected == null));

        Runnable applySelected =
                () -> {
                    OnlineLyricsResult selected = listView.getSelectionModel().getSelectedItem();
                    if (selected != null) {
                        onApply.accept(selected);
                        dialog.close();
                    }
                };
        applyButton.setOnAction(event -> applySelected.run());
        closeButton.setOnAction(event -> dialog.close());
        listView.setOnMouseClicked(
                event -> {
                    if (event.getClickCount() == 2
                            && listView.getSelectionModel().getSelectedItem() != null) {
                        applySelected.run();
                    }
                });

        AtomicLong generation = new AtomicLong();
        Runnable triggerSearch =
                () -> {
                    long requestId = generation.incrementAndGet();
                    String query = queryField.getText();
                    spinner.setVisible(true);
                    spinner.setManaged(true);
                    searchButton.setDisable(true);
                    statusLabel.setText("正在并行搜索四家曲库...");
                    searchAction
                            .apply(query)
                            .whenComplete(
                                    (results, error) ->
                                            Platform.runLater(
                                                    () -> {
                                                        if (generation.get() != requestId
                                                                || !dialog.isShowing()) {
                                                            return;
                                                        }
                                                        spinner.setVisible(false);
                                                        spinner.setManaged(false);
                                                        searchButton.setDisable(false);
                                                        if (error != null || results == null) {
                                                            items.clear();
                                                            statusLabel.setText("搜索失败，请检查网络或更换关键词");
                                                            return;
                                                        }
                                                        items.setAll(results);
                                                        if (!results.isEmpty()) {
                                                            listView.getSelectionModel().select(0);
                                                            statusLabel.setText(
                                                                    "共找到 " + results.size() + " 条歌词候选");
                                                        } else {
                                                            statusLabel.setText("未找到歌词候选，可换个关键词重试");
                                                        }
                                                    }));
                };

        searchButton.setOnAction(event -> triggerSearch.run());
        queryField.setOnAction(event -> triggerSearch.run());

        VBox root = new VBox(12, heading, subtitle, searchRow, listView, footer);
        root.getStyleClass().addAll("desktop-root", "playlist-root", "lyrics-picker-root");
        root.setPadding(new Insets(18));

        Scene scene = new Scene(root, 620, 540);
        for (String path : List.of("/styles.css", "/styles-desktop.css", "/styles-playlists.css")) {
            scene.getStylesheets().add(LyricsPickerDialog.class.getResource(path).toExternalForm());
        }
        scene.setOnKeyPressed(
                event -> {
                    if (event.getCode() == KeyCode.ESCAPE) {
                        dialog.close();
                    }
                });

        dialog.setScene(scene);
        dialog.show();
        triggerSearch.run();
    }

    private static final class CandidateCell extends ListCell<OnlineLyricsResult> {
        private final Label providerBadge = new Label();
        private final Label titleLabel = new Label();
        private final Label timedBadge = new Label();
        private final Label coverBadge = new Label();
        private final Label durationLabel = new Label();
        private final Label albumLabel = new Label();
        private final Label previewLabel = new Label();
        private final HBox topRow =
                new HBox(8, providerBadge, titleLabel, timedBadge, coverBadge, durationLabel);
        private final VBox card = new VBox(4, topRow, albumLabel, previewLabel);

        CandidateCell() {
            providerBadge.getStyleClass().add("lyrics-picker-provider");
            titleLabel.getStyleClass().add("lyrics-picker-title");
            titleLabel.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(titleLabel, Priority.ALWAYS);
            timedBadge.getStyleClass().add("lyrics-picker-tag");
            coverBadge.getStyleClass().addAll("lyrics-picker-tag", "lyrics-picker-cover-tag");
            durationLabel.getStyleClass().add("muted-label");
            albumLabel.getStyleClass().add("muted-label");
            previewLabel.getStyleClass().add("lyrics-picker-preview");
            previewLabel.setWrapText(true);
            topRow.setAlignment(Pos.CENTER_LEFT);
            card.setPadding(new Insets(4, 2, 4, 2));
            coverBadge.managedProperty().bind(coverBadge.visibleProperty());
            albumLabel.managedProperty().bind(albumLabel.visibleProperty());
        }

        @Override
        protected void updateItem(OnlineLyricsResult item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setText(null);
                setGraphic(null);
                return;
            }
            String provider =
                    item.providerName().isBlank() ? item.source() : item.providerName();
            providerBadge.setText(provider);
            String title = item.trackName().isBlank() ? item.source() : item.trackName();
            String artist = item.artistName();
            titleLabel.setText(artist.isBlank() ? title : title + " — " + artist);
            timedBadge.setText(item.isTimed() ? "同步" : "纯文本");
            boolean hasCover = item.hasArtwork();
            coverBadge.setVisible(hasCover);
            if (hasCover) {
                coverBadge.setText("含封面");
            }
            durationLabel.setText(LyricsMatching.formatDuration(item.durationMillis()));

            boolean hasAlbum = !item.albumName().isBlank();
            albumLabel.setVisible(hasAlbum);
            if (hasAlbum) {
                albumLabel.setText("专辑：" + item.albumName());
            }
            String preview = item.previewText();
            previewLabel.setText(preview.isBlank() ? "（暂无歌词预览）" : preview);
            setText(null);
            setGraphic(card);
        }
    }
}
