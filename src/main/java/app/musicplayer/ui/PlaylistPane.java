package app.musicplayer.ui;

import app.musicplayer.artwork.DominantColorExtractor;
import app.musicplayer.model.Track;
import app.musicplayer.playlist.PlaylistSort;
import app.musicplayer.playlist.SortDirection;

import javafx.animation.Interpolator;
import javafx.animation.TranslateTransition;
import javafx.beans.binding.Bindings;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.util.Duration;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.prefs.Preferences;

/** 播放列表的视图组件，只处理控件和用户交互，不访问数据库或播放器。 */
public final class PlaylistPane extends VBox {
    private static final String PREF_SORT_TYPE = "playlist.sort.type";
    private static final String PREF_SORT_ORDER = "playlist.sort.order";

    private final TextField searchField = new TextField();
    private final ComboBox<PlaylistSort> sortTypeBox = new ComboBox<>();
    private final ComboBox<SortDirection> sortOrderBox = new ComboBox<>();
    private final ListView<Track> playlistView;
    private final boolean desktopMode;
    private final Set<MiniEqualizer> equalizers =
            Collections.newSetFromMap(new WeakHashMap<>());
    private Track currentTrack;
    private boolean playing;
    private Color accentColor = Color.web("#2CE6E6");
    private double audioEnergy;

    /** 初始化本类型的状态和依赖；生命周期与资源归属见类型说明。 */
    public PlaylistPane(
            ObservableList<Track> tracks,
            Preferences preferences,
            Consumer<String> filterAction,
            Runnable sortAction,
            Consumer<Track> playAction,
            Consumer<Track> insertNext,
            Consumer<Track> details,
            Runnable removeAction,
            boolean desktopMode) {
        super(10);
        this.desktopMode = desktopMode;
        Label header = new Label(desktopMode ? "我的音乐" : "播放列表");
        header.getStyleClass().add("section-title");
        HBox headerRow = null;
        if (desktopMode) {
            Label countLabel = new Label();
            countLabel.getStyleClass().add("playlist-count");
            countLabel.textProperty().bind(Bindings.size(tracks).asString("%d 首"));
            headerRow = new HBox(8, header, countLabel);
            headerRow.getStyleClass().add("playlist-header");
            headerRow.setAlignment(Pos.CENTER_LEFT);
        }

        searchField.setPromptText("搜索歌曲、歌手或文件名");
        searchField.getStyleClass().add("search-field");
        searchField
                .textProperty()
                .addListener((observable, oldValue, newValue) -> filterAction.accept(newValue));

        sortTypeBox.getItems().setAll(PlaylistSort.values());
        sortTypeBox
                .getSelectionModel()
                .select(
                        PlaylistSort.fromLabel(
                                preferences.get(PREF_SORT_TYPE, PlaylistSort.TITLE.toString())));
        if (desktopMode) {
            sortTypeBox.setButtonCell(
                    new ListCell<>() {
                        /** 在 JavaFX 复用列表行时绑定当前对象或清空旧内容。 */
                        @Override
                        protected void updateItem(PlaylistSort sort, boolean empty) {
                            super.updateItem(sort, empty);
                            setText(
                                    empty || sort == null
                                            ? null
                                            : switch (sort) {
                                                case TITLE -> "歌名";
                                                case ARTIST -> "歌手";
                                                case FILE_NAME -> "文件名";
                                                case CREATED_AT -> "创建日期";
                                            });
                        }
                    });
        }
        sortTypeBox.setMaxWidth(Double.MAX_VALUE);
        sortTypeBox
                .valueProperty()
                .addListener(
                        (observable, oldValue, newValue) -> {
                            if (newValue != null) {
                                preferences.put(PREF_SORT_TYPE, newValue.toString());
                                sortAction.run();
                            }
                        });

        sortOrderBox.getItems().setAll(SortDirection.values());
        sortOrderBox
                .getSelectionModel()
                .select(
                        SortDirection.fromLabel(
                                preferences.get(
                                        PREF_SORT_ORDER, SortDirection.ASCENDING.toString())));
        sortOrderBox.setMaxWidth(Double.MAX_VALUE);
        sortOrderBox
                .valueProperty()
                .addListener(
                        (observable, oldValue, newValue) -> {
                            if (newValue != null) {
                                preferences.put(PREF_SORT_ORDER, newValue.toString());
                                sortAction.run();
                            }
                        });

        HBox sortRow;
        if (desktopMode) {
            Button directionButton = new Button();
            directionButton.getStyleClass().add("sort-direction-button");
            directionButton.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            directionButton.setGraphic(
                    sortOrderBox.getValue() == SortDirection.DESCENDING
                            ? UiIcons.sortDescending(14)
                            : UiIcons.sortAscending(14));
            directionButton.setTooltip(new Tooltip("切换排序方向"));
            directionButton.setAccessibleText("排序方向：" + sortOrderBox.getValue());
            directionButton.setOnAction(
                    event ->
                            sortOrderBox
                                    .getSelectionModel()
                                    .select(
                                            sortOrderBox.getValue() == SortDirection.ASCENDING
                                                    ? SortDirection.DESCENDING
                                                    : SortDirection.ASCENDING));
            sortOrderBox
                    .valueProperty()
                    .addListener(
                            (observable, oldValue, newValue) -> {
                                directionButton.setGraphic(
                                        newValue == SortDirection.DESCENDING
                                                ? UiIcons.sortDescending(14)
                                                : UiIcons.sortAscending(14));
                                directionButton.setAccessibleText("排序方向：" + newValue);
                            });
            sortRow = new HBox(8, sortTypeBox, directionButton);
        } else {
            sortRow = new HBox(8, sortTypeBox, sortOrderBox);
            HBox.setHgrow(sortOrderBox, Priority.ALWAYS);
        }
        sortRow.getStyleClass().add("sort-row");
        HBox.setHgrow(sortTypeBox, Priority.ALWAYS);

        playlistView = new ListView<>(tracks);
        if (desktopMode) playlistView.getStyleClass().add("playlist-view");
        playlistView.getSelectionModel().setSelectionMode(SelectionMode.SINGLE);
        if (desktopMode)
            playlistView.setCellFactory(
                    ignored ->
                            new ListCell<>() {
                                private final MiniEqualizer playingEqualizer = new MiniEqualizer();
                                private final Label title = new Label();
                                private final Label artist = new Label();
                                private final VBox text = new VBox(3, title, artist);
                                private final Label formatBadge = new Label();
                                private final HBox row =
                                        new HBox(10, playingEqualizer, text, formatBadge);
                                private final MenuItem removeItem = new MenuItem("从曲库移除");
                                private final MenuItem nextItem = new MenuItem("下一首播放");
                                private final MenuItem detailItem = new MenuItem("歌曲详情");
                                private final ContextMenu contextMenu = new ContextMenu(nextItem, detailItem, removeItem);

                                {
                                    equalizers.add(playingEqualizer);
                                    title.getStyleClass().add("playlist-track-title");
                                    artist.getStyleClass().add("playlist-track-artist");
                                    title.setMaxWidth(Double.MAX_VALUE);
                                    artist.setMaxWidth(Double.MAX_VALUE);
                                    formatBadge.managedProperty().bind(formatBadge.visibleProperty());
                                    HBox.setHgrow(text, Priority.ALWAYS);
                                    row.setAlignment(Pos.CENTER_LEFT);
                                    hoverProperty()
                                            .addListener(
                                                    (obs, oldVal, hovered) -> {
                                                        double targetX =
                                                                hovered && !isEmpty() ? 3.0 : 0.0;
                                                        TranslateTransition slide =
                                                                new TranslateTransition(
                                                                        Duration.millis(120), row);
                                                        slide.setToX(targetX);
                                                        slide.setInterpolator(Interpolator.EASE_OUT);
                                                        slide.play();
                                                    });
                                    nextItem.setOnAction(event -> insertNext.accept(getItem()));
                                    detailItem.setOnAction(event -> details.accept(getItem()));
                                    removeItem.setOnAction(
                                            event -> {
                                                if (getItem() != null) {
                                                    playlistView
                                                            .getSelectionModel()
                                                            .select(getItem());
                                                    removeAction.run();
                                                }
                                            });
                                }

                                /** 在 JavaFX 复用列表行时绑定当前对象或清空旧内容。 */
                                @Override
                                protected void updateItem(Track track, boolean empty) {
                                    super.updateItem(track, empty);
                                    getStyleClass().remove("currently-playing");
                                    if (empty || track == null) {
                                        row.setTranslateX(0.0);
                                        playingEqualizer.setVisible(false);
                                        playingEqualizer.setPlaying(false);
                                        AudioFormatBadge.applyStyle(formatBadge, null);
                                        setText(null);
                                        setGraphic(null);
                                        setContextMenu(null);
                                        return;
                                    }
                                    title.setText(track.title());
                                    artist.setText(track.artist());
                                    boolean isCurrent = track == currentTrack;
                                    playingEqualizer.setVisible(isCurrent);
                                    playingEqualizer.setAccentColor(accentColor);
                                    playingEqualizer.setEnergy(audioEnergy);
                                    playingEqualizer.setPlaying(isCurrent && playing);
                                    if (isCurrent) {
                                        getStyleClass().add("currently-playing");
                                    }
                                    AudioFormatBadge.AudioFormatInfo badgeInfo =
                                            AudioFormatBadge.resolve(track.path());
                                    AudioFormatBadge.applyStyle(formatBadge, badgeInfo);
                                    setText(null);
                                    setGraphic(row);
                                    setContextMenu(contextMenu);
                                }
                            });
        else
            playlistView.setCellFactory(
                    ignored ->
                            new ListCell<>() {
                                /** 在 JavaFX 复用列表行时绑定当前对象或清空旧内容。 */
                                @Override
                                protected void updateItem(Track track, boolean empty) {
                                    super.updateItem(track, empty);
                                    setText(empty || track == null ? null : track.toString());
                                }
                            });
        playlistView.setOnMouseClicked(
                event -> {
                    if (event.getClickCount() == 2) {
                        Track selected = playlistView.getSelectionModel().getSelectedItem();
                        if (selected != null) {
                            playAction.accept(selected);
                        }
                    }
                });
        if (desktopMode)
            playlistView.setOnKeyPressed(
                    event -> {
                        if (event.getCode() == KeyCode.ENTER) {
                            Track selected = playlistView.getSelectionModel().getSelectedItem();
                            if (selected != null) playAction.accept(selected);
                            event.consume();
                        } else if (event.getCode() == KeyCode.DELETE) {
                            if (playlistView.getSelectionModel().getSelectedItem() != null)
                                removeAction.run();
                            event.consume();
                        }
                    });

        if (desktopMode) getChildren().setAll(headerRow, searchField, sortRow, playlistView);
        else getChildren().setAll(header, searchField, sortRow, playlistView);
        getStyleClass().add("sidebar");
        setPadding(new Insets(8, 0, 18, 22));
        setMinWidth(240);
        setPrefWidth(320);
        VBox.setVgrow(playlistView, Priority.ALWAYS);
    }

    /** 返回该面板的对应控件，让外层连接业务事件。 */
    public TextField searchField() {
        return searchField;
    }

    /** 返回该面板的对应控件，让外层连接业务事件。 */
    public ComboBox<PlaylistSort> sortTypeBox() {
        return sortTypeBox;
    }

    /** 返回该面板的对应控件，让外层连接业务事件。 */
    public ComboBox<SortDirection> sortOrderBox() {
        return sortOrderBox;
    }

    /** 返回该面板的对应控件，让外层连接业务事件。 */
    public ListView<Track> playlistView() {
        return playlistView;
    }

    /** 设置当前播放歌曲标记，并刷新相关列表行。 */
    public void setCurrentTrack(Track track) {
        if (!desktopMode) return;
        currentTrack = track;
        playlistView.refresh();
    }

    /** 同步当前是否正在播放，驱动当前播放行的三柱音浪跳动或静止。 */
    public void setPlaying(boolean playing) {
        if (!desktopMode) return;
        this.playing = playing;
        for (MiniEqualizer eq : equalizers) {
            eq.setPlaying(playing && eq.isVisible());
        }
    }

    /** 同步封面主色到当前播放行音浪柱。 */
    public void setAccentColor(Color primary) {
        if (!desktopMode) return;
        this.accentColor = DominantColorExtractor.deriveAccentGlow(primary);
        for (MiniEqualizer eq : equalizers) {
            eq.setAccentColor(this.accentColor);
        }
    }

    /** 根据实时音频低频能量更新当前播放行音浪幅度。 */
    public void setAudioEnergy(double energy) {
        if (!desktopMode) return;
        this.audioEnergy = energy;
        for (MiniEqualizer eq : equalizers) {
            if (eq.isVisible()) {
                eq.setEnergy(energy);
            }
        }
    }

    /** 停止全部音浪动画，供应用退出时释放资源。 */
    public void stopAnimations() {
        playing = false;
        for (MiniEqualizer eq : equalizers) {
            eq.stop();
        }
    }
}
